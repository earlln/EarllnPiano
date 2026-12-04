package com.earlln.piano.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCropTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val grey = 0xFF404040.toInt()

    /** A dark screen with a white page in the middle and some "music" on it. */
    private fun screenshot(w: Int, h: Int): IntArray {
        val px = IntArray(w * h) { grey }
        for (y in 40 until h - 40) for (x in 20 until w - 20) px[y * w + x] = white
        for (y in 120 until 140) for (x in 60 until w - 60) px[y * w + x] = black
        for (y in 300 until 320) for (x in 60 until w - 60) px[y * w + x] = black
        return px
    }

    @Test
    fun `a screenshot is cropped square to the page content`() {
        val w = 400
        val h = 600
        val detection = PageCrop.autoDetect(screenshot(w, h), w, h, 1.0, w, h)
        assertFalse(detection.photo)
        val q = detection.quad
        assertTrue(PageCrop.isAxisRect(q))
        // Inside the white page, around the two black bars.
        assertTrue(q[0].x >= 20 && q[0].x <= 60)
        assertTrue(q[0].y >= 40 && q[0].y <= 120)
        assertTrue(q[2].y >= 320 && q[2].y <= h - 40)
    }

    @Test
    fun `warp of the full image is the image`() {
        val px = IntArray(4) { if (it % 2 == 0) white else black }
        val out = PageCrop.warp(px, 2, 2, PageCrop.fullQuad(2, 2), 2, 2)
        assertEquals(px.toList(), out.toList())
    }

    @Test
    fun `enhance turns grey paper white`() {
        val w = 80
        val h = 80
        val px = IntArray(w * h) { 0xFFB0B0B0.toInt() }
        val out = PageCrop.enhance(px, w, h)
        assertEquals(0xFFFFFFFF.toInt(), out[w * 40 + 40])
    }
}
