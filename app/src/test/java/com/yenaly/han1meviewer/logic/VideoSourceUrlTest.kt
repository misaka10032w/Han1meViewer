package com.yenaly.han1meviewer.logic

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoSourceUrlTest {

    private fun source(html: String) = Jsoup.parse(html).selectFirst("source")!!

    @Test
    fun `reads data-src used by the new player markup`() {
        val source = source(
            """<video id="player"><source data-src="https://vdownload.hembed.com/1-720p.mp4?secure=a" type="video/mp4" size="720"></video>"""
        )

        assertEquals(
            "https://vdownload.hembed.com/1-720p.mp4?secure=a",
            source.videoSourceUrl(),
        )
    }

    @Test
    fun `falls back to src for the old player markup`() {
        val source = source(
            """<video id="player"><source src="https://vdownload.hembed.com/1-720p.mp4?secure=a" type="video/mp4" size="720"></video>"""
        )

        assertEquals(
            "https://vdownload.hembed.com/1-720p.mp4?secure=a",
            source.videoSourceUrl(),
        )
    }

    @Test
    fun `prefers data-src when both attributes exist`() {
        val source = source(
            """<video id="player"><source src="https://cdn.example/placeholder.mp4" data-src="https://vdownload.hembed.com/1-720p.mp4?secure=a"></video>"""
        )

        assertEquals(
            "https://vdownload.hembed.com/1-720p.mp4?secure=a",
            source.videoSourceUrl(),
        )
    }
}
