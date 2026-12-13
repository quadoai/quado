package com.quadrant.desktop

import com.quadrant.ui.*

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The words on a picture, read on this computer by the reader the system already has — so
 * the installers carry no model, and nothing leaves the machine:
 *
 *  - Windows 10 and 11: the built-in OCR engine (Windows.Media.Ocr), through PowerShell.
 *  - macOS: the Vision framework, through a short JavaScript-for-Automation script.
 *  - Linux: Tesseract, when it is installed (`tesseract` on the PATH).
 *
 * Each returns plain lines; the shared importers decide what they are.
 */
object TextReader {

    private val os = System.getProperty("os.name").lowercase()

    /** Lines read from [image], or a failure whose message can be shown as it is. */
    fun read(image: File): Result<List<String>> = runCatching {
        val out = when {
            os.contains("win") -> run(listOf("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", WINDOWS), image)
            os.contains("mac") -> run(listOf("osascript", "-l", "JavaScript", "-e", MAC, image.absolutePath), image)
            else -> {
                if (!onPath("tesseract")) error("Reading pictures on Linux uses Tesseract. Install it (for example: sudo dnf install tesseract, or sudo apt install tesseract-ocr) and try again.")
                run(listOf("tesseract", image.absolutePath, "stdout", "--psm", "4"), image)
            }
        }
        out.lines().map { it.trim() }.filter { it.isNotBlank() }
    }

    /**
     * Lines with where they are (left, top, right, bottom as fractions of the picture), for
     * laying a searchable layer over a page. Only Tesseract reports positions; elsewhere this
     * fails and the caller spreads the plain lines down the page instead.
     */
    fun readBoxes(image: File): Result<List<Pair<String, FloatArray>>> = runCatching {
        if (os.contains("win") || os.contains("mac") || !onPath("tesseract")) error("No positions here")
        val img = javax.imageio.ImageIO.read(image) ?: error("Unreadable picture")
        val tsv = run(listOf("tesseract", image.absolutePath, "stdout", "--psm", "4", "tsv"), image)
        data class Word(val key: String, val text: String, val l: Int, val t: Int, val w: Int, val h: Int)
        val words = tsv.lines().drop(1).mapNotNull { line ->
            val c = line.split('\t')
            if (c.size < 12 || c[0] != "5" || c[11].isBlank()) null
            else Word("${c[2]}-${c[3]}-${c[4]}", c[11], c[6].toInt(), c[7].toInt(), c[8].toInt(), c[9].toInt())
        }
        words.groupBy { it.key }.values.map { ws ->
            val l = ws.minOf { it.l }; val t = ws.minOf { it.t }; val r = ws.maxOf { it.l + it.w }; val b = ws.maxOf { it.t + it.h }
            ws.joinToString(" ") { it.text } to floatArrayOf(l.toFloat() / img.width, t.toFloat() / img.height, r.toFloat() / img.width, b.toFloat() / img.height)
        }
    }

    private fun run(command: List<String>, image: File): String {
        val process = ProcessBuilder(command).redirectErrorStream(false).apply {
            environment()["QUADO_IMAGE"] = image.absolutePath
        }.start()
        val text = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val errors = process.errorStream.bufferedReader().readText()
        if (!process.waitFor(90, TimeUnit.SECONDS)) { process.destroyForcibly(); error("Reading the picture took too long.") }
        if (process.exitValue() != 0 && text.isBlank()) error("This computer couldn't read that picture. ${errors.lineSequence().firstOrNull().orEmpty()}".trim())
        return text
    }

    private fun onPath(name: String): Boolean =
        System.getenv("PATH").orEmpty().split(File.pathSeparator).any { File(it, name).canExecute() }

    /** Windows.Media.Ocr from Windows PowerShell 5.1; the path comes in through QUADO_IMAGE. */
    private val WINDOWS = """
        [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
        Add-Type -AssemblyName System.Runtime.WindowsRuntime
        ${'$'}null = [Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime]
        ${'$'}null = [Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType = WindowsRuntime]
        ${'$'}null = [Windows.Graphics.Imaging.BitmapDecoder, Windows.Graphics, ContentType = WindowsRuntime]
        ${'$'}asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
        function Await(${'$'}op, ${'$'}type) { ${'$'}t = ${'$'}asTask.MakeGenericMethod(${'$'}type).Invoke(${'$'}null, @(${'$'}op)); ${'$'}t.Wait(-1) | Out-Null; ${'$'}t.Result }
        ${'$'}file = Await ([Windows.Storage.StorageFile]::GetFileFromPathAsync(${'$'}env:QUADO_IMAGE)) ([Windows.Storage.StorageFile])
        ${'$'}stream = Await (${'$'}file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
        ${'$'}decoder = Await ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync(${'$'}stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
        ${'$'}bitmap = Await (${'$'}decoder.GetSoftwareBitmapAsync()) ([Windows.Graphics.Imaging.SoftwareBitmap])
        ${'$'}engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages()
        ${'$'}result = Await (${'$'}engine.RecognizeAsync(${'$'}bitmap)) ([Windows.Media.Ocr.OcrResult])
        ${'$'}result.Lines | ForEach-Object { ${'$'}_.Text }
    """.trimIndent()

    /** Apple's Vision text recogniser, from JavaScript for Automation; the path is argv[0]. */
    private val MAC = """
        ObjC.import('Foundation'); ObjC.import('Vision');
        function run(argv) {
          const url = $.NSURL.fileURLWithPath(argv[0]);
          const handler = $.VNImageRequestHandler.alloc.initWithURLOptions(url, $({}));
          const request = $.VNRecognizeTextRequest.alloc.init;
          request.recognitionLevel = 0;
          request.usesLanguageCorrection = true;
          handler.performRequestsError($([request]), null);
          const results = request.results;
          const lines = [];
          for (let i = 0; i < results.count; i++) {
            const best = results.objectAtIndex(i).topCandidates(1);
            if (best.count > 0) lines.push(best.objectAtIndex(0).string.js);
          }
          return lines.join('\n');
        }
    """.trimIndent()
}
