package com.earlln.piano.library

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A point in image pixels. */
data class Pt(val x: Double, val y: Double)

/**
 * Automatic cropping for an imported page, ported from Earlln Sheet Music.
 *
 * 1. Find the paper: the largest bright region. On a screenshot that drops the status bar
 *    and toolbars; on a photo its four corners give the perspective to straighten.
 * 2. Inside the flattened paper, find where the ink is and trim the margins, ignoring thin
 *    strips stuck to the top or bottom edge (clock and battery, the home bar).
 *
 * Works on plain ARGB pixel arrays so it can be tested without a device. A quad is always
 * four corners in order: top-left, top-right, bottom-right, bottom-left.
 */
object PageCrop {

    /** Images are analysed at this size: small enough to be quick, large enough for thin print. */
    const val ANALYSIS = 800

    /** Longest side of a saved page. */
    const val MAX_OUT = 2400

    /** Longest side an imported photo is reduced to before anything else. */
    const val MAX_SRC = 3000

    data class Detection(val quad: List<Pt>, val photo: Boolean)

    /**
     * Finds the page in an image. [pixels] is the image reduced to analysis size
     * ([width] × [height]); [scale] is that reduction (analysis / original), and the quad
     * returned is in original-image coordinates.
     */
    fun autoDetect(pixels: IntArray, width: Int, height: Int, scale: Double, srcWidth: Int, srcHeight: Int): Detection {
        val lum = luminance(pixels)
        val paper = findPaper(lum, width, height)
        val size = quadSize(paper.quad)
        val fs = min(1.0, ANALYSIS.toDouble() / max(size.first, size.second))
        val ow = max(1, (size.first * fs).roundToInt())
        val oh = max(1, (size.second * fs).roundToInt())
        val flat = warp(pixels, width, height, paper.quad, ow, oh)
        val rect = contentRect(luminance(flat), ow, oh)
        var quadA = paper.quad
        if (rect != null) {
            val h = homography(ow, oh, paper.quad)
            quadA = listOf(
                Pt(rect[0].toDouble(), rect[1].toDouble()), Pt(rect[2].toDouble(), rect[1].toDouble()),
                Pt(rect[2].toDouble(), rect[3].toDouble()), Pt(rect[0].toDouble(), rect[3].toDouble()),
            ).map { applyH(h, it.x, it.y) }
        }
        val inverse = 1.0 / scale
        var quad = quadA.map { Pt((it.x * inverse).coerceIn(0.0, srcWidth.toDouble()), (it.y * inverse).coerceIn(0.0, srcHeight.toDouble())) }
        if (!paper.photo) quad = snapRect(quad)
        return Detection(quad, paper.photo)
    }

    fun fullQuad(width: Int, height: Int): List<Pt> =
        listOf(Pt(0.0, 0.0), Pt(width.toDouble(), 0.0), Pt(width.toDouble(), height.toDouble()), Pt(0.0, height.toDouble()))

    /** Rounds a near-rectangle to an exact axis-aligned one. */
    fun snapRect(q: List<Pt>): List<Pt> {
        val x0 = ((q[0].x + q[3].x) / 2).roundToInt().toDouble()
        val x1 = ((q[1].x + q[2].x) / 2).roundToInt().toDouble()
        val y0 = ((q[0].y + q[1].y) / 2).roundToInt().toDouble()
        val y1 = ((q[2].y + q[3].y) / 2).roundToInt().toDouble()
        return listOf(Pt(x0, y0), Pt(x1, y0), Pt(x1, y1), Pt(x0, y1))
    }

    fun isAxisRect(q: List<Pt>): Boolean {
        val e = 0.5
        return abs(q[0].y - q[1].y) < e && abs(q[3].y - q[2].y) < e &&
            abs(q[0].x - q[3].x) < e && abs(q[1].x - q[2].x) < e
    }

    /** The size the quad flattens to, width then height. */
    fun quadSize(q: List<Pt>): Pair<Int, Int> {
        val w = (dist(q[0], q[1]) + dist(q[3], q[2])) / 2
        val h = (dist(q[0], q[3]) + dist(q[1], q[2])) / 2
        return max(1, w.roundToInt()) to max(1, h.roundToInt())
    }

    /** The output size for a quad, its longest side kept within [MAX_OUT]. */
    fun outputSize(q: List<Pt>): Pair<Int, Int> {
        val (w, h) = quadSize(q)
        val s = min(1.0, MAX_OUT.toDouble() / max(w, h))
        return max(1, (w * s).roundToInt()) to max(1, (h * s).roundToInt())
    }

    private fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

    fun luminance(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
        val c = pixels[i]
        (((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
    }

    fun otsu(lum: IntArray): Int {
        val hist = DoubleArray(256)
        for (v in lum) hist[v]++
        val total = lum.size.toDouble()
        var sum = 0.0
        for (i in 0 until 256) sum += i * hist[i]
        var sumB = 0.0
        var wB = 0.0
        var best = 0.0
        var threshold = 128
        for (t in 0 until 256) {
            wB += hist[t]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                threshold = t
            }
        }
        return threshold
    }

    // --- perspective ----------------------------------------------------------

    /** The matrix taking the rectangle (0,0)-(w,h) onto [quad], for sampling source pixels. */
    fun homography(w: Int, h: Int, quad: List<Pt>): DoubleArray {
        val src = listOf(Pt(0.0, 0.0), Pt(w.toDouble(), 0.0), Pt(w.toDouble(), h.toDouble()), Pt(0.0, h.toDouble()))
        val a = Array(8) { DoubleArray(9) }
        for (i in 0 until 4) {
            val (u, v) = src[i]
            val (x, y) = quad[i]
            a[2 * i] = doubleArrayOf(u, v, 1.0, 0.0, 0.0, 0.0, -u * x, -v * x, x)
            a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, u, v, 1.0, -u * y, -v * y, y)
        }
        val s = solve(a)
        return doubleArrayOf(s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7], 1.0)
    }

    private fun solve(m: Array<DoubleArray>): DoubleArray {
        val n = m.size
        for (c in 0 until n) {
            var p = c
            for (r in c + 1 until n) if (abs(m[r][c]) > abs(m[p][c])) p = r
            val tmp = m[c]; m[c] = m[p]; m[p] = tmp
            val pivot = if (m[c][c] == 0.0) 1e-12 else m[c][c]
            for (r in 0 until n) {
                if (r == c) continue
                val f = m[r][c] / pivot
                if (f == 0.0) continue
                for (k in c..n) m[r][k] -= f * m[c][k]
            }
        }
        return DoubleArray(n) { i -> m[i][n] / (if (m[i][i] == 0.0) 1e-12 else m[i][i]) }
    }

    fun applyH(h: DoubleArray, x: Double, y: Double): Pt {
        val z = h[6] * x + h[7] * y + h[8]
        return Pt((h[0] * x + h[1] * y + h[2]) / z, (h[3] * x + h[4] * y + h[5]) / z)
    }

    /** Flattens [quad] of the source into an [outW] × [outH] image, bilinear sampled. */
    fun warp(src: IntArray, sw: Int, sh: Int, quad: List<Pt>, outW: Int, outH: Int): IntArray {
        val out = IntArray(outW * outH)
        val h = homography(outW, outH, quad)
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                val px = x + 0.5
                val py = y + 0.5
                val z = h[6] * px + h[7] * py + 1
                val sx = ((h[0] * px + h[1] * py + h[2]) / z - 0.5).coerceIn(0.0, sw - 1.001)
                val sy = ((h[3] * px + h[4] * py + h[5]) / z - 0.5).coerceIn(0.0, sh - 1.001)
                val x0 = sx.toInt()
                val y0 = sy.toInt()
                val fx = sx - x0
                val fy = sy - y0
                val x1 = min(x0 + 1, sw - 1)
                val y1 = min(y0 + 1, sh - 1)
                val c00 = src[y0 * sw + x0]
                val c10 = src[y0 * sw + x1]
                val c01 = src[y1 * sw + x0]
                val c11 = src[y1 * sw + x1]
                var rgb = 0
                for (shift in intArrayOf(16, 8, 0)) {
                    val a = (c00 shr shift) and 0xFF
                    val b = (c10 shr shift) and 0xFF
                    val c = (c01 shr shift) and 0xFF
                    val d = (c11 shr shift) and 0xFF
                    val top = a + (b - a) * fx
                    val bottom = c + (d - c) * fx
                    rgb = rgb or ((top + (bottom - top) * fy).roundToInt().coerceIn(0, 255) shl shift)
                }
                out[y * outW + x] = (0xFF shl 24) or rgb
            }
        }
        return out
    }

    // --- step 1: the paper ------------------------------------------------------

    data class Paper(val quad: List<Pt>, val photo: Boolean)

    fun findPaper(lum: IntArray, w: Int, h: Int): Paper {
        val threshold = otsu(lum)
        val label = IntArray(w * h)
        val stack = IntArray(w * h)
        var bestCount = 0
        var bestQuad: List<Pt>? = null
        var bestBox: IntArray? = null
        var id = 0
        for (start in 0 until w * h) {
            if (lum[start] <= threshold || label[start] != 0) continue
            id++
            var sp = 0
            var count = 0
            var tl = Int.MAX_VALUE; var br = Int.MIN_VALUE; var tr = Int.MIN_VALUE; var bl = Int.MAX_VALUE
            var tlP = Pt(0.0, 0.0); var brP = tlP; var trP = tlP; var blP = tlP
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            stack[sp++] = start
            label[start] = id
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                count++
                if (x + y < tl) { tl = x + y; tlP = Pt(x.toDouble(), y.toDouble()) }
                if (x + y > br) { br = x + y; brP = Pt(x + 1.0, y + 1.0) }
                if (x - y > tr) { tr = x - y; trP = Pt(x + 1.0, y.toDouble()) }
                if (x - y < bl) { bl = x - y; blP = Pt(x.toDouble(), y + 1.0) }
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (x > 0 && lum[p - 1] > threshold && label[p - 1] == 0) { label[p - 1] = id; stack[sp++] = p - 1 }
                if (x < w - 1 && lum[p + 1] > threshold && label[p + 1] == 0) { label[p + 1] = id; stack[sp++] = p + 1 }
                if (y > 0 && lum[p - w] > threshold && label[p - w] == 0) { label[p - w] = id; stack[sp++] = p - w }
                if (y < h - 1 && lum[p + w] > threshold && label[p + w] == 0) { label[p + w] = id; stack[sp++] = p + w }
            }
            if (count > bestCount) {
                bestCount = count
                bestQuad = listOf(tlP, trP, brP, blP)
                bestBox = intArrayOf(minX, minY, maxX + 1, maxY + 1)
            }
        }
        val full = fullQuad(w, h)
        if (bestQuad == null || bestBox == null || bestCount < w * h * 0.15) return Paper(full, false)

        val rect = listOf(
            Pt(bestBox[0].toDouble(), bestBox[1].toDouble()), Pt(bestBox[2].toDouble(), bestBox[1].toDouble()),
            Pt(bestBox[2].toDouble(), bestBox[3].toDouble()), Pt(bestBox[0].toDouble(), bestBox[3].toDouble()),
        )
        val tolerance = max(w, h) * 0.03
        val nearRect = bestQuad.indices.all { dist(bestQuad[it], rect[it]) < tolerance }
        // A bright region filling most of the image squarely is a screenshot.
        return if (nearRect) Paper(rect, false) else Paper(bestQuad, true)
    }

    // --- step 2: where the music is ---------------------------------------------

    /** The inked area of a flattened page as left, top, right, bottom; null when blank. */
    fun contentRect(lum: IntArray, w: Int, h: Int): IntArray? {
        val sorted = lum.copyOf().also { it.sort() }
        val paper = sorted[(sorted.size * 0.7).toInt().coerceAtMost(sorted.size - 1)]
        val inkThreshold = paper * 0.78
        val band = (min(w, h) * 0.012).roundToInt()

        val rows = IntArray(h)
        val cols = IntArray(w)
        for (y in band until h - band) for (x in band until w - band) if (lum[y * w + x] < inkThreshold) rows[y]++

        // A faint line running the full width near the top or bottom is an app toolbar's edge.
        var yStart = 0
        var yEnd = h
        val faint = paper - 12
        for (y in 0 until h) {
            if (y > h * 0.2 && y < h * 0.8) continue
            var n = 0
            for (x in 0 until w) if (lum[y * w + x] < faint) n++
            if (n >= w * 0.97) {
                if (y <= h * 0.2) yStart = y + 1 else if (y < yEnd) yEnd = y
            }
        }
        for (y in 0 until yStart) rows[y] = 0
        for (y in yEnd until h) rows[y] = 0

        val rowMin = max(2.0, w * 0.004)
        val gap = max(2, (h * 0.015).roundToInt())
        val blocks = mutableListOf<IntArray>()
        var current: IntArray? = null
        var lastInk = Int.MIN_VALUE / 2
        for (y in 0 until h) {
            if (rows[y] < rowMin) continue
            if (current != null && y - lastInk <= gap) {
                current[1] = y + 1
            } else {
                current = intArrayOf(y, y + 1)
                blocks += current
            }
            lastInk = y
        }
        if (blocks.isEmpty()) return null

        // Thin strips on the very edge — the status bar, the home bar — are not music.
        val thin = h * 0.025
        val edge = h * 0.04
        while (blocks.size > 1 && blocks[0][0] < edge && blocks[0][1] - blocks[0][0] < thin) blocks.removeAt(0)
        while (blocks.size > 1 && blocks.last()[1] > h - edge && blocks.last()[1] - blocks.last()[0] < thin) {
            blocks.removeAt(blocks.lastIndex)
        }

        val top = blocks.first()[0]
        val bottom = blocks.last()[1]
        for (y in top until bottom) for (x in band until w - band) if (lum[y * w + x] < inkThreshold) cols[x]++
        val colMin = max(1.0, (bottom - top) * 0.003)
        var left = 0
        var right = w
        while (left < w && cols[left] < colMin) left++
        while (right > left && cols[right - 1] < colMin) right--
        if (right <= left) return null

        val pad = (min(w, h) * 0.04).roundToInt()
        return intArrayOf(
            max(0, left - pad), max(yStart, top - pad),
            min(w, right + pad), min(yEnd, bottom + pad),
        )
    }

    // --- scan clean-up for photos ---------------------------------------------

    /**
     * Evens out the lighting of a photographed page: paper to white, ink to black, in grey.
     * The paper's brightness is estimated from a blurred copy, the brightest of each
     * neighbourhood, so shadows and gradients across the sheet disappear.
     */
    fun enhance(pixels: IntArray, w: Int, h: Int): IntArray {
        val lum = luminance(pixels)
        val sw = max(1, (w / 40.0).roundToInt())
        val sh = max(1, (h / 40.0).roundToInt())
        // Area-average down to the small grid.
        val small = DoubleArray(sw * sh)
        val counts = IntArray(sw * sh)
        for (y in 0 until h) {
            val sy = min(sh - 1, y * sh / h)
            for (x in 0 until w) {
                val sx = min(sw - 1, x * sw / w)
                small[sy * sw + sx] += lum[y * w + x].toDouble()
                counts[sy * sw + sx]++
            }
        }
        for (i in small.indices) if (counts[i] > 0) small[i] /= counts[i]
        // The brightest of each 3×3 neighbourhood, so ink does not darken the estimate.
        val bright = DoubleArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            var m = 0.0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx
                val yy = y + dy
                if (xx in 0 until sw && yy in 0 until sh) m = max(m, small[yy * sw + xx])
            }
            bright[y * sw + x] = m
        }
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val gy = ((y + 0.5) * sh / h - 0.5).coerceIn(0.0, sh - 1.0)
            val y0 = gy.toInt()
            val y1 = min(y0 + 1, sh - 1)
            val fy = gy - y0
            for (x in 0 until w) {
                val gx = ((x + 0.5) * sw / w - 0.5).coerceIn(0.0, sw - 1.0)
                val x0 = gx.toInt()
                val x1 = min(x0 + 1, sw - 1)
                val fx = gx - x0
                val topRow = bright[y0 * sw + x0] + (bright[y0 * sw + x1] - bright[y0 * sw + x0]) * fx
                val bottomRow = bright[y1 * sw + x0] + (bright[y1 * sw + x1] - bright[y1 * sw + x0]) * fx
                val background = max(40.0, topRow + (bottomRow - topRow) * fy)
                var v = lum[y * w + x] / background * 255.0
                v = (v - 90) * (255.0 / (240 - 90))
                val g = v.roundToInt().coerceIn(0, 255)
                out[y * w + x] = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            }
        }
        return out
    }
}
