package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.ExtrasJson
import com.quadrant.core.data.VaultItem
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The vault on the computer (Ultra): documents sealed with AES-256-GCM under a key made
 * from a vault password of the person's own. A computer has no fingerprint reader to lean on
 * the way the phone does, so the password is the lock; without it the files are noise. It is
 * never stored — only a check that a typed password is the right one. Nothing in the vault is
 * synced or put in a backup.
 */
class DesktopVault(private val dir: File) {
    private val index get() = File(dir, "index.sealed")
    private val check get() = File(dir, "check")
    private var key: SecretKeySpec? = null

    val isSetUp: Boolean get() = check.exists()
    val isOpen: Boolean get() = key != null

    private fun derive(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, 210_000, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    /** First use: choose the password. */
    fun setUp(password: String) {
        dir.mkdirs()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val k = derive(password.toCharArray(), salt)
        check.writeBytes(salt + seal(k, "quado-vault".toByteArray()))
        key = k
        writeIndex(emptyList())
    }

    /** True when [password] opens the vault. */
    fun open(password: String): Boolean {
        val raw = runCatching { check.readBytes() }.getOrNull() ?: return false
        val k = derive(password.toCharArray(), raw.copyOfRange(0, 16))
        val ok = runCatching { String(unseal(k, raw.copyOfRange(16, raw.size))) == "quado-vault" }.getOrDefault(false)
        if (ok) key = k
        return ok
    }

    fun close() { key = null; File(dir, "open").deleteRecursively() }

    fun items(): List<VaultItem> = runCatching { stored() }.getOrDefault(emptyList()).sortedByDescending { it.addedAt }

    /** The index as stored; throws when it can't be read, so a change never saves an empty list over it. */
    private fun stored(): List<VaultItem> {
        val k = key ?: return emptyList()
        return ExtrasJson.decodeVault(String(unseal(k, index.readBytes())))
    }

    private fun writeIndex(list: List<VaultItem>) { writeAtomic(index, seal(key!!, ExtrasJson.encodeVault(list).toByteArray())) }

    fun add(file: File): VaultItem {
        val k = key ?: error("The vault is locked")
        val mime = runCatching { java.nio.file.Files.probeContentType(file.toPath()) }.getOrNull() ?: "application/octet-stream"
        val item = VaultItem(name = file.name, mime = mime, bytes = file.length())
        val before = stored()
        File(dir, item.id + ".sealed").writeBytes(seal(k, file.readBytes()))
        writeIndex(before + item)
        return item
    }

    /** The plain file, in a corner of the vault folder that's wiped when the vault closes. */
    fun open(item: VaultItem): File {
        val k = key ?: error("The vault is locked")
        val out = File(File(dir, "open").apply { mkdirs() }, item.name.replace(Regex("""[/\\:*?"<>|]"""), "_"))
        out.writeBytes(unseal(k, File(dir, item.id + ".sealed").readBytes()))
        out.deleteOnExit()
        return out
    }

    fun delete(id: String) {
        val before = stored()
        writeIndex(before.filterNot { it.id == id })
        File(dir, "$id.sealed").delete()
    }

    companion object {
        /** Plain copies a crash left behind (D8): wiped when Quado starts, before anything opens. */
        fun wipeOpen(root: File) { File(root, "vault/open").deleteRecursively() }
    }

    private fun seal(k: SecretKeySpec, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(plain)
    }

    private fun unseal(k: SecretKeySpec, sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, sealed.copyOfRange(0, 12))) }
        return c.doFinal(sealed, 12, sealed.size - 12)
    }
}

@Composable
fun VaultOverlay(state: AppState, onClose: () -> Unit) {
    val vault = remember { DesktopVault(File(Attachments.root, "vault")) }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf(emptyList<VaultItem>()) }
    var open by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { vault.close() } }
    Overlay({ vault.close(); onClose() }, width = 600) {
        Column {
            OverlayHeader("Vault", { vault.close(); onClose() }) {
                if (open) Chip("Add documents…") {
                    val failed = Attachments.choose("Documents for the vault", emptyList()).count { f -> runCatching { vault.add(f) }.isFailure }
                    items = vault.items()
                    state.say(if (failed == 0) "Sealed in the vault" else if (failed == 1) "One document couldn't be sealed" else "$failed documents couldn't be sealed")
                }
            }
            Text("Encrypted on this computer · never synced or backed up", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            when {
                !open && !vault.isSetUp -> {
                    Text("Choose a vault password. It isn't stored anywhere. If it's forgotten, the documents can't be opened again.", color = TextSecondary, fontSize = 12.5.sp)
                    Spacer(Modifier.height(8.dp))
                    PasswordField(password, { password = it }, "Vault password")
                    Spacer(Modifier.height(6.dp))
                    PasswordField(again, { again = it }, "The same again")
                    problem?.let { Text(it, color = Danger, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(10.dp))
                    Row { Spacer(Modifier.weight(1f)); Btn("Create the vault", enabled = password.length >= 6) {
                        if (password != again) problem = "Those two don't match." else { vault.setUp(password); password = ""; again = ""; open = true; items = vault.items() }
                    } }
                    if (password.isNotEmpty() && password.length < 6) Text("At least six characters.", color = TextMuted, fontSize = 11.sp)
                }
                !open -> {
                    PasswordField(password, { password = it }, "Vault password") { if (vault.open(password)) { open = true; items = vault.items(); password = "" } else problem = "That isn't the vault password." }
                    problem?.let { Text(it, color = Danger, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(10.dp))
                    Row { Spacer(Modifier.weight(1f)); Btn("Unlock") { if (vault.open(password)) { open = true; items = vault.items(); password = "" } else problem = "That isn't the vault password." } }
                }
                items.isEmpty() -> Empty("Nothing here yet. Add a passport scan, a contract, a medical record, anything you'd rather keep behind a lock.")
                else -> Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, color = TextPrimary, fontSize = 13.sp, maxLines = 1)
                                Text("${item.bytes / 1024} KB · added ${com.quadrant.core.time.Dates.relative(item.addedAt)}", color = TextMuted, fontSize = 10.5.sp)
                            }
                            Chip("Open") {
                                val f = runCatching { vault.open(item) }.getOrNull()
                                if (f == null) state.say("That document couldn't be opened")
                                else if (item.name.endsWith(".pdf", true)) state.viewingPdf = f to item.name
                                else runCatching { java.awt.Desktop.getDesktop().open(f) }
                            }
                            Spacer(Modifier.width(6.dp))
                            Chip("Delete") { state.ask(ConfirmSpec("Delete “${item.name}”?", "It's removed from the vault for good.") { runCatching { vault.delete(item.id) }.onFailure { state.say("The vault's list couldn't be read, so nothing was deleted") }; items = vault.items() }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordField(value: String, onValue: (String) -> Unit, placeholder: String, onEnter: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Surface2).padding(horizontal = 10.dp, vertical = 8.dp)) {
        if (value.isEmpty()) Text(placeholder, color = TextMuted, fontSize = 13.sp)
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = onValue, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 13.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onEnter?.invoke() }),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
