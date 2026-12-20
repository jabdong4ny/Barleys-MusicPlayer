package com.barley.musicplayer.data.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AndroidKidsStreamSourceTest {

    private fun parse(json: String) = AndroidKidsStreamSource.parsePlayerResponse(json)

    private fun assertFails(json: String, messagePart: String) {
        try {
            parse(json)
            throw AssertionError("IOException이 나야 합니다")
        } catch (e: IOException) {
            assertTrue(e.message, e.message!!.contains(messagePart))
        }
    }

    @Test
    fun `URL이 있는 오디오 중 비트레이트가 가장 높은 것을 고른다`() {
        val stream = parse(
            """
            {"playabilityStatus":{"status":"OK"},
             "streamingData":{"adaptiveFormats":[
               {"itag":137,"mimeType":"video/mp4","bitrate":4000000,"url":"https://v/137"},
               {"itag":139,"mimeType":"audio/mp4; codecs=\"mp4a.40.5\"","bitrate":52864,"url":"https://a/139"},
               {"itag":251,"mimeType":"audio/webm; codecs=\"opus\"","bitrate":140000,"url":"https://a/251"},
               {"itag":140,"mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":133400,"url":"https://a/140"}
             ]},
             "videoDetails":{"shortDescription":"0:08 할로윈 초콜릿 vs 젤리\n"}}
            """.trimIndent(),
        )
        assertEquals("https://a/251", stream.url)
        assertEquals("0:08 할로윈 초콜릿 vs 젤리", stream.description)
    }

    @Test
    fun `서명 암호화된 오디오는 건너뛴다`() {
        val stream = parse(
            """
            {"playabilityStatus":{"status":"OK"},
             "streamingData":{"adaptiveFormats":[
               {"itag":251,"mimeType":"audio/webm","bitrate":140000,"signatureCipher":"s=abc&url=x"},
               {"itag":140,"mimeType":"audio/mp4","bitrate":133400,"url":"https://a/140"}
             ]}}
            """.trimIndent(),
        )
        assertEquals("https://a/140", stream.url)
        assertNull(stream.description)
    }

    @Test
    fun `URL 없는 SABR 전용 응답은 실패한다`() {
        assertFails(
            """
            {"playabilityStatus":{"status":"OK"},
             "streamingData":{"serverAbrStreamingUrl":"https://sabr","adaptiveFormats":[
               {"itag":251,"mimeType":"audio/webm","bitrate":140000}
             ]}}
            """.trimIndent(),
            "오디오 URL이 없습니다",
        )
    }

    @Test
    fun `재생 불가 상태면 사유와 함께 실패한다`() {
        assertFails(
            """{"playabilityStatus":{"status":"ERROR","reason":"동영상을 재생할 수 없습니다"}}""",
            "ERROR (동영상을 재생할 수 없습니다)",
        )
    }

    @Test
    fun `JSON이 아니면 IOException으로 실패한다`() {
        assertFails("<html>", "해석하지 못했습니다")
    }
}
