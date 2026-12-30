package com.yenaly.han1meviewer.logic.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HanimeResolutionTest {

    @Test
    fun `parses numeric and named quality heights`() {
        assertEquals(2160, HanimeResolution.parseHeight("4K"))
        assertEquals(2160, HanimeResolution.parseHeight("2160"))
        assertEquals(2160, HanimeResolution.parseHeight("2160p"))
        assertEquals(4320, HanimeResolution.parseHeight("8K"))
        assertEquals(1080, HanimeResolution.parseHeight("1080P"))
        assertEquals(720, HanimeResolution.parseHeight(" 720p "))
    }

    @Test
    fun `returns null for unknown or invalid heights`() {
        assertNull(HanimeResolution.parseHeight(null))
        assertNull(HanimeResolution.parseHeight(" "))
        assertNull(HanimeResolution.parseHeight("Unknown"))
        assertNull(HanimeResolution.parseHeight("0P"))
    }

    @Test
    fun `keeps resolutions sorted from highest to lowest`() {
        val resolution = HanimeResolution()
        resolution.parseResolution("720", "https://example.test/720.mp4", "video/mp4")
        resolution.parseResolution("4K", "https://example.test/4k.mp4", "video/mp4")
        resolution.parseResolution("1080P", "https://example.test/1080.mp4", "video/mp4")

        assertEquals(
            listOf("4K", "1080P", "720P"),
            resolution.toResolutionLinkMap().keys.toList(),
        )
    }
}
