package com.barley.musicplayer.data.stream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * YouTube Kids 안드로이드 앱(ANDROID_KIDS 클라이언트)인 척 player API를 직접 호출해 스트림을 얻는 방식.
 *
 * 아동용(made for kids) 영상은 NewPipeExtractor로는 오디오 스트림을 받지 못하지만, 이 클라이언트로
 * 요청하면 바로 열 수 있는 오디오 URL을 준다. NewPipeExtractor가 실패했을 때만 쓰는 대체 방식이다.
 *
 * 비공식 방식이라 언제든 막힐 수 있다. 특히 [CLIENT_VERSION]에 민감해서, 더 최신 버전(10.47.x)으로
 * 요청하면 URL 없이 SABR 전용 응답이 온다. 막히면 이 방식만 실패하고 [StreamResolver]의 다음 방식으로 넘어간다.
 */
@Singleton
class AndroidKidsStreamSource @Inject constructor(
    private val client: OkHttpClient,
) : StreamSource {

    override val name: String = "ANDROID_KIDS"

    override suspend fun resolve(videoId: String): ResolvedStream = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(PLAYER_URL)
            .post(requestBody(videoId).toRequestBody(JSON))
            .header("User-Agent", USER_AGENT)
            .header("X-YouTube-Client-Name", CLIENT_ID)
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("ANDROID_KIDS player 요청 실패: HTTP ${response.code}")
            response.body?.string() ?: throw IOException("ANDROID_KIDS player 응답이 비어 있습니다")
        }
        parsePlayerResponse(body)
    }

    companion object {
        private const val PLAYER_URL = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"
        private const val CLIENT_NAME = "ANDROID_KIDS"
        private const val CLIENT_ID = "18"
        const val CLIENT_VERSION = "10.25.1"
        private const val USER_AGENT =
            "com.google.android.apps.youtube.kids/$CLIENT_VERSION (Linux; U; Android 14) gzip"
        private val JSON = "application/json".toMediaType()

        private fun requestBody(videoId: String): String = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", CLIENT_NAME)
                        .put("clientVersion", CLIENT_VERSION)
                        .put("androidSdkVersion", 34)
                        .put("osName", "Android")
                        .put("osVersion", "14")
                        .put("hl", "ko")
                        .put("gl", "KR"),
                ),
            )
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .toString()

        /**
         * player 응답 JSON에서 URL이 바로 들어 있는 오디오 전용 포맷 중 비트레이트가 가장 높은 것을 고른다.
         * 서명 암호화(signatureCipher)된 포맷이나 SABR 전용 응답은 쓸 수 없으므로 실패로 처리한다.
         */
        internal fun parsePlayerResponse(json: String): ResolvedStream {
            try {
                val root = JSONObject(json)
                val playability = root.optJSONObject("playabilityStatus")
                val status = playability?.optString("status")
                if (status != "OK") {
                    val reason = playability?.optString("reason")?.takeIf { it.isNotBlank() }
                    throw IOException("ANDROID_KIDS 재생 불가: $status${reason?.let { " ($it)" } ?: ""}")
                }
                val formats = root.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
                    ?: throw IOException("ANDROID_KIDS 응답에 스트림 정보가 없습니다")
                val bestAudio = (0 until formats.length())
                    .map { formats.getJSONObject(it) }
                    .filter { it.optString("mimeType").startsWith("audio/") && it.optString("url").isNotBlank() }
                    .maxByOrNull { it.optLong("bitrate") }
                    ?: throw IOException("ANDROID_KIDS 응답에 바로 열 수 있는 오디오 URL이 없습니다")
                val description = root.optJSONObject("videoDetails")
                    ?.optString("shortDescription")
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                return ResolvedStream(bestAudio.getString("url"), description)
            } catch (e: JSONException) {
                throw IOException("ANDROID_KIDS 응답을 해석하지 못했습니다: ${e.message}", e)
            }
        }
    }
}
