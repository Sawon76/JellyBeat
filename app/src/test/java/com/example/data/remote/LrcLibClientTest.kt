package com.example.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcLibClientTest {

    private val client = LrcLibClient()

    @Test
    fun parseLrcLines_honorsOffsetAndStripsInlineWordTags() {
        val lrc = """
            [offset:500]
            [00:10.50]<00:10.50>Hello <00:11.00>world
            [00:15.00]Second line
        """.trimIndent()

        val lines = client.parseLrcLines(lrc)
        assertEquals(2, lines.size)
        assertEquals(10_000L, lines[0].timeMs)
        assertEquals("Hello world", lines[0].text)
        assertEquals(14_500L, lines[1].timeMs)
        assertEquals("Second line", lines[1].text)
    }

    @Test
    fun parseTtmlLines_parsesNestedSpansAndTimestamps() {
        val ttml = """
            <?xml version="1.0" encoding="utf-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><div>
                <p begin="00:12.345" end="00:15.000"><span>First</span> <span>line</span> &amp; more</p>
                <p begin="18.5s" end="21.0s">Second line</p>
              </div></body>
            </tt>
        """.trimIndent()

        val lines = client.parseTtmlLines(ttml)
        assertEquals(2, lines.size)
        assertEquals(12_345L, lines[0].timeMs)
        assertEquals("First line & more", lines[0].text)
        assertEquals(18_500L, lines[1].timeMs)
        assertEquals("Second line", lines[1].text)
    }
}
