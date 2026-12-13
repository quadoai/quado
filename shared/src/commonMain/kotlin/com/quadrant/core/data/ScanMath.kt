package com.quadrant.core.data

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The arithmetic behind the document scanner, on plain ARGB pixel arrays so the phone and the
 * desktop share one implementation: find the sheet of paper in a photo, straighten it, and make
 * it look scanned rather than photographed.
 *
 * Corners come back as eight numbers, x then y for top left, top right, bottom right and bottom
 * left, each a fraction of the picture's width or height.
 */
object ScanMath {

    enum class Look(val label: String) { CLEAN("Clean"), GREY("Grey"), MONO("Black and white"), PHOTO("Photo") }

    /** The whole picture, pulled in a little: what to offer when no page could be found. */
    val FULL = floatArrayOf(0.04f, 0.04f, 0.96f, 0.04f, 0.96f, 0.96f, 0.04f, 0.96f)

    private fun lum(p: Int): Int = ((p shr 16 and 0xff) * 299 + (p shr 8 and 0xff) * 587 + (p and 0xff) * 114) / 1000

    /**
     * Where the page is. The picture is split into paper and not paper (bright and nearly grey,
     * against whatever it lies on), the biggest patch of paper is kept, and of the points at its
     * edge the four that enclose the most area are the corners. A small picture (a few hundred
     * pixels across) is plenty; the corners are fractions, so they fit the full size photo.
     */
    fun findCorners(px: IntArray, w: Int, h: Int): FloatArray {
        if (w < 8 || h < 8) return FULL.copyOf()
        // Otsu's threshold on brightness: the split that best separates two groups.
        val hist = IntArray(256)
        for (p in px) hist[lum(p)]++
        val total = px.size
        var sumAll = 0.0
        for (i in 0..255) sumAll += i.toDouble() * hist[i]
        var sumB = 0.0; var wB = 0; var best = 0.0; var threshold = 128
        for (t in 0..255) {
            wB += hist[t]; if (wB == 0) continue
            val wF = total - wB; if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB; val mF = (sumAll - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; threshold = t }
        }
        val mask = BooleanArray(total) { i ->
            val p = px[i]
            val r = p shr 16 and 0xff; val g = p shr 8 and 0xff; val b = p and 0xff
            lum(p) > threshold && max(r, max(g, b)) - min(r, min(g, b)) < 80
        }
        // Close small gaps (text, lines on the page) so the sheet is one patch.
        val closed = dilate(erode(dilate(mask, w, h), w, h), w, h)
        val biggest = largestPatch(closed, w, h) ?: return FULL.copyOf()
        if (biggest.size < total * 0.12) return FULL.copyOf()
        // Edge candidates: the furthest point of the patch in each of 24 directions.
        val cands = ArrayList<IntArray>()
        for (k in 0 until 24) {
            val a = kotlin.math.PI * 2 * k / 24
            val dx = cos(a); val dy = sin(a)
            var bi = -1; var bv = Double.NEGATIVE_INFINITY
            for (i in biggest) { val v = (i % w) * dx + (i / w) * dy; if (v > bv) { bv = v; bi = i } }
            if (bi >= 0) cands += intArrayOf(bi % w, bi / w)
        }
        val cx = cands.sumOf { it[0] }.toDouble() / cands.size
        val cy = cands.sumOf { it[1] }.toDouble() / cands.size
        val pts = cands.distinctBy { it[0] * 100003 + it[1] }.sortedBy { atan2(it[1] - cy, it[0] - cx) }
        if (pts.size < 4) return FULL.copyOf()
        var bestArea = -1.0; var quad = pts.take(4)
        val n = pts.size
        for (a in 0 until n) for (b in a + 1 until n) for (c in b + 1 until n) for (d in c + 1 until n) {
            val q = listOf(pts[a], pts[b], pts[c], pts[d])
            val area = area(q)
            if (area > bestArea) { bestArea = area; quad = q }
        }
        if (bestArea < w.toDouble() * h * 0.12) return FULL.copyOf()
        // A sheet of paper fills its outline and has corners near square; an L of bright wall,
        // a window or a white desk does not. Then the whole photo is the honest guess.
        if (biggest.size / bestArea < 0.85) return FULL.copyOf()
        for (i in 0 until 4) {
            val a = quad[(i + 3) % 4]; val b = quad[i]; val c = quad[(i + 1) % 4]
            val v1x = (a[0] - b[0]).toDouble(); val v1y = (a[1] - b[1]).toDouble()
            val v2x = (c[0] - b[0]).toDouble(); val v2y = (c[1] - b[1]).toDouble()
            val cos = (v1x * v2x + v1y * v2y) / (hypot(v1x, v1y) * hypot(v2x, v2y)).coerceAtLeast(1e-9)
            if (abs(cos) > 0.64) return FULL.copyOf() // outside roughly 50° to 130°
        }
        // A hair inside the edge, so no sliver of the desk survives the straightening.
        val qx = quad.sumOf { it[0] }.toFloat() / 4; val qy = quad.sumOf { it[1] }.toFloat() / 4
        return order(quad.map { floatArrayOf((it[0] + (qx - it[0]) * 0.012f) / (w - 1), (it[1] + (qy - it[1]) * 0.012f) / (h - 1)) })
    }

    private fun area(q: List<IntArray>): Double {
        var s = 0.0
        for (i in q.indices) { val p = q[i]; val r = q[(i + 1) % q.size]; s += p[0].toDouble() * r[1] - r[0].toDouble() * p[1] }
        return abs(s) / 2
    }

    /** Four points as top left, top right, bottom right, bottom left. */
    fun order(points: List<FloatArray>): FloatArray {
        val tl = points.minBy { it[0] + it[1] }
        val br = points.maxBy { it[0] + it[1] }
        val rest = points.filter { it !== tl && it !== br }
        val tr = rest.maxByOrNull { it[0] - it[1] } ?: points.maxBy { it[0] - it[1] }
        val bl = rest.firstOrNull { it !== tr } ?: points.minBy { it[0] - it[1] }
        return floatArrayOf(tl[0], tl[1], tr[0], tr[1], br[0], br[1], bl[0], bl[1])
    }

    private fun dilate(m: BooleanArray, w: Int, h: Int) = BooleanArray(m.size) { i ->
        val x = i % w; val y = i / w
        m[i] || (x > 0 && m[i - 1]) || (x < w - 1 && m[i + 1]) || (y > 0 && m[i - w]) || (y < h - 1 && m[i + w])
    }

    private fun erode(m: BooleanArray, w: Int, h: Int) = BooleanArray(m.size) { i ->
        val x = i % w; val y = i / w
        m[i] && (x == 0 || m[i - 1]) && (x == w - 1 || m[i + 1]) && (y == 0 || m[i - w]) && (y == h - 1 || m[i + w])
    }

    private fun largestPatch(m: BooleanArray, w: Int, h: Int): IntArray? {
        val seen = BooleanArray(m.size)
        var best: IntArray? = null
        val stack = IntArray(m.size)
        val found = IntArray(m.size)
        for (start in m.indices) {
            if (!m[start] || seen[start]) continue
            var top = 0; var count = 0
            stack[top++] = start; seen[start] = true
            while (top > 0) {
                val i = stack[--top]
                found[count++] = i
                val x = i % w
                if (x > 0 && m[i - 1] && !seen[i - 1]) { seen[i - 1] = true; stack[top++] = i - 1 }
                if (x < w - 1 && m[i + 1] && !seen[i + 1]) { seen[i + 1] = true; stack[top++] = i + 1 }
                if (i >= w && m[i - w] && !seen[i - w]) { seen[i - w] = true; stack[top++] = i - w }
                if (i < m.size - w && m[i + w] && !seen[i + w]) { seen[i + w] = true; stack[top++] = i + w }
            }
            if (count > (best?.size ?: 0)) best = found.copyOf(count)
        }
        return best
    }

    /** How big the straightened page should be, in pixels, for corners in a [w] by [h] photo. */
    fun outputSize(corners: FloatArray, w: Int, h: Int, maxEdge: Int = 2400): Pair<Int, Int> {
        fun d(a: Int, b: Int) = hypot(((corners[a * 2] - corners[b * 2]) * w).toDouble(), ((corners[a * 2 + 1] - corners[b * 2 + 1]) * h).toDouble())
        // The average of opposite edges; a photo taken at an angle shortens the far ones.
        var ow = (d(0, 1) + d(3, 2)) / 2; var oh = (d(0, 3) + d(1, 2)) / 2
        // A page that is nearly A4 or Letter almost certainly is one: use its true shape.
        val long = max(ow, oh); val short = min(ow, oh)
        val ratio = long / short
        listOf(1.4142, 1.2941).minBy { abs(it - ratio) }.takeIf { abs(it - ratio) / it < 0.1 }?.let { r ->
            if (oh >= ow) ow = oh / r else oh = ow / r
        }
        val scale = min(1.0, maxEdge / max(ow, oh))
        ow *= scale; oh *= scale
        return max(16, ow.roundToInt()) to max(16, oh.roundToInt())
    }

    /**
     * The page inside [corners], straightened into an [ow] by [oh] rectangle: each output pixel
     * is traced back through the perspective to the photo and blended from its neighbours.
     */
    fun warp(px: IntArray, w: Int, h: Int, corners: FloatArray, ow: Int, oh: Int): IntArray {
        val src = DoubleArray(8) { i -> corners[i].toDouble() * (if (i % 2 == 0) w - 1 else h - 1) }
        val hm = homography(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), src)
        val out = IntArray(ow * oh)
        for (y in 0 until oh) {
            val v = (y + 0.5) / oh
            for (x in 0 until ow) {
                val u = (x + 0.5) / ow
                val z = hm[6] * u + hm[7] * v + 1.0
                val sx = (hm[0] * u + hm[1] * v + hm[2]) / z
                val sy = (hm[3] * u + hm[4] * v + hm[5]) / z
                out[y * ow + x] = sample(px, w, h, sx, sy)
            }
        }
        return out
    }

    private fun sample(px: IntArray, w: Int, h: Int, x: Double, y: Double): Int {
        val cx = x.coerceIn(0.0, w - 1.0); val cy = y.coerceIn(0.0, h - 1.0)
        val x0 = cx.toInt(); val y0 = cy.toInt()
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val fx = cx - x0; val fy = cy - y0
        val a = px[y0 * w + x0]; val b = px[y0 * w + x1]; val c = px[y1 * w + x0]; val d = px[y1 * w + x1]
        var res = 0xff shl 24
        for (s in intArrayOf(16, 8, 0)) {
            val top = (a shr s and 0xff) * (1 - fx) + (b shr s and 0xff) * fx
            val bot = (c shr s and 0xff) * (1 - fx) + (d shr s and 0xff) * fx
            res = res or ((top * (1 - fy) + bot * fy).roundToInt().coerceIn(0, 255) shl s)
        }
        return res
    }

    /** The projective map taking the four points [from] onto [to] (x, y pairs), as eight numbers. */
    private fun homography(from: DoubleArray, to: DoubleArray): DoubleArray {
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val x = from[i * 2]; val y = from[i * 2 + 1]; val u = to[i * 2]; val v = to[i * 2 + 1]
            a[i * 2] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
            a[i * 2 + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
        }
        for (col in 0 until 8) {
            val pivot = (col until 8).maxBy { abs(a[it][col]) }
            val t = a[col]; a[col] = a[pivot]; a[pivot] = t
            val p = a[col][col].takeIf { abs(it) > 1e-12 } ?: 1e-12
            for (k in col until 9) a[col][k] /= p
            for (r in 0 until 8) if (r != col) {
                val f = a[r][col]
                if (f != 0.0) for (k in col until 9) a[r][k] -= f * a[col][k]
            }
        }
        return DoubleArray(8) { a[it][8] }
    }

    /**
     * Makes a photographed page look scanned. The paper's own brightness is measured across the
     * page (the brightest of each small block, smoothed), and every pixel is divided by it: shadows
     * and a yellow lamp fall away, and the paper comes out white while the ink keeps its colour.
     */
    fun enhance(px: IntArray, w: Int, h: Int, look: Look): IntArray {
        if (look == Look.PHOTO) return px.copyOf()
        val block = max(8, max(w, h) / 40)
        val bw = (w + block - 1) / block; val bh = (h + block - 1) / block
        val grid = Array(3) { FloatArray(bw * bh) }
        for (by in 0 until bh) for (bx in 0 until bw) {
            // A high percentile rather than the very brightest, so a speck of glare doesn't count.
            val rs = IntArray(256); val gs = IntArray(256); val bs = IntArray(256); var n = 0
            val y1 = min(h, (by + 1) * block); val x1 = min(w, (bx + 1) * block)
            var y = by * block
            while (y < y1) {
                var x = bx * block
                while (x < x1) { val p = px[y * w + x]; rs[p shr 16 and 0xff]++; gs[p shr 8 and 0xff]++; bs[p and 0xff]++; n++; x += 2 }
                y += 2
            }
            fun pct(hh: IntArray): Float { var acc = 0; val goal = n * 0.9; for (i in 0..255) { acc += hh[i]; if (acc >= goal) return i.toFloat() }; return 255f }
            grid[0][by * bw + bx] = pct(rs); grid[1][by * bw + bx] = pct(gs); grid[2][by * bw + bx] = pct(bs)
        }
        repeat(2) { for (g in grid) blur(g, bw, bh) }
        val out = IntArray(px.size)
        for (y in 0 until h) {
            val gy = ((y + 0.5f) / block - 0.5f).coerceIn(0f, bh - 1f)
            val y0 = gy.toInt(); val y1 = min(y0 + 1, bh - 1); val fy = gy - y0
            for (x in 0 until w) {
                val gx = ((x + 0.5f) / block - 0.5f).coerceIn(0f, bw - 1f)
                val x0 = gx.toInt(); val x1 = min(x0 + 1, bw - 1); val fx = gx - x0
                val p = px[y * w + x]
                val ch = IntArray(3)
                for (c in 0..2) {
                    val g = grid[c]
                    val bg = (g[y0 * bw + x0] * (1 - fx) + g[y0 * bw + x1] * fx) * (1 - fy) + (g[y1 * bw + x0] * (1 - fx) + g[y1 * bw + x1] * fx) * fy
                    val v = (p shr (16 - c * 8) and 0xff) * 255f / max(bg, 40f)
                    // Deepen the ink a touch and let the paper reach white.
                    ch[c] = ((v - 30f) * 255f / 215f).roundToInt().coerceIn(0, 255)
                }
                out[y * w + x] = when (look) {
                    Look.CLEAN -> (0xff shl 24) or (ch[0] shl 16) or (ch[1] shl 8) or ch[2]
                    Look.GREY -> { val l = (ch[0] * 299 + ch[1] * 587 + ch[2] * 114) / 1000; (0xff shl 24) or (l shl 16) or (l shl 8) or l }
                    else -> {
                        val l = (ch[0] * 299 + ch[1] * 587 + ch[2] * 114) / 1000
                        val m = when { l < 150 -> 0; l > 205 -> 255; else -> (l - 150) * 255 / 55 }
                        (0xff shl 24) or (m shl 16) or (m shl 8) or m
                    }
                }
            }
        }
        return out
    }

    private fun blur(g: FloatArray, w: Int, h: Int) {
        val src = g.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { s += src[yy * w + xx]; n++ }
            }
            g[y * w + x] = s / n
        }
    }

    /**
     * [px] turned [degrees] clockwise about its centre, the same size, for straightening a page
     * that was photographed a little crooked. What turns in from outside is white, like paper.
     */
    fun rotateBy(px: IntArray, w: Int, h: Int, degrees: Float): IntArray {
        if (abs(degrees) < 0.05f) return px.copyOf()
        val a = degrees.toDouble() * kotlin.math.PI / 180.0
        val c = cos(a); val s = sin(a)
        val cx = (w - 1) / 2.0; val cy = (h - 1) / 2.0
        val out = IntArray(px.size)
        val white = 0xffffffff.toInt()
        for (y in 0 until h) {
            val dy = y - cy
            for (x in 0 until w) {
                val dx = x - cx
                // Where this output pixel came from: the inverse turn.
                val sx = c * dx + s * dy + cx
                val sy = -s * dx + c * dy + cy
                out[y * w + x] = if (sx < 0 || sy < 0 || sx > w - 1 || sy > h - 1) white else sample(px, w, h, sx, sy)
            }
        }
        return out
    }

    /** [px] turned a quarter turn clockwise; the new width is the old height. */
    fun rotate(px: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = px[y * w + x]
        return out
    }
}

/** Which pages someone meant by "1 to 3, 5, 8 onwards". */
object PageRanges {
    /**
     * Page numbers counting from 1, as typed: single pages, and runs written "1-3", "1 to 3",
     * "8-" or "8 onwards". Returns 0 based indexes in the order given, or null when nothing in
     * it is a page of a [total] page document.
     */
    fun parse(text: String, total: Int): List<Int>? {
        val out = LinkedHashSet<Int>()
        val parts = text.lowercase().replace(Regex("""\band\b"""), ",").split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        for (part in parts) {
            val m = Regex("""^(\d+)\s*(?:-|–|to|through)\s*(\d+)?\s*(?:onwards?)?$""").find(part)
            val open = Regex("""^(\d+)\s*(?:onwards?|\+)$""").find(part)
            when {
                m != null -> {
                    val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toIntOrNull() ?: total
                    val range = if (a <= b) a..b else b..a
                    for (p in range) if (p in 1..total) out += p - 1
                }
                open != null -> for (p in open.groupValues[1].toInt()..total) if (p >= 1) out += p - 1
                part.toIntOrNull() != null -> part.toInt().let { if (it in 1..total) out += it - 1 }
                else -> return null
            }
        }
        return out.toList().ifEmpty { null }
    }
}
