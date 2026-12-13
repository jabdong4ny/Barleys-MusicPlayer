package com.barley.musicplayer.data.stream

import android.text.Html
import com.barley.musicplayer.data.youtube.NewPipeYoutube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * NewPipeExtractor로 스트림을 추출하는 방식. YouTube 공식 API가 아닌 비공식 방법이라
 * YouTube 쪽 변경으로 깨질 수 있다.
 */
@Singleton
class NewPipeStreamSource @Inject constructor(
    private val newPipe: NewPipeYoutube,
) : StreamSource {

    override val name: String = "NewPipeExtractor"

    override suspend fun resolve(videoId: String): ResolvedStream = withContext(Dispatchers.IO) {
        // ResolvingDataSource.Resolver는 IOException만 ExoPlayer의 정상적인 재생 오류 처리로
        // 이어진다. 다른 예외가 그대로 새어나가면 플레이어가 복구되지 않는 상태로 멈출 수 있어서
        // 여기서 전부 IOException으로 감싼다.
        try {
            val watchUrl = "https://www.youtube.com/watch?v=$videoId"
            val extractor = newPipe.service.getStreamExtractor(watchUrl)
            extractor.fetchPage()
            val bestAudio = extractor.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                .maxByOrNull { it.averageBitrate }
                ?: extractor.audioStreams.maxByOrNull { it.averageBitrate }
            // 오디오 전용 스트림 없이 오디오+비디오가 합쳐진 360p MP4 하나만 내려올 때가 있다.
            // 그럴 땐 그 스트림을 쓰고, 비디오 트랙은 플레이어에서 꺼둔다.
            val fallbackMuxed = if (bestAudio == null) {
                extractor.videoStreams
                    .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                    .minByOrNull { it.height }
            } else {
                null
            }
            val streamUrl = (bestAudio?.content ?: fallbackMuxed?.content)
                ?: throw IOException("오디오 스트림이 없습니다")
            val description = extractor.description?.toPlainText()?.takeIf { it.isNotBlank() }
            ResolvedStream(streamUrl, description)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("스트림을 가져오지 못했습니다: ${e.message}", e)
        }
    }

    // 유튜브 영상 설명은 보통 HTML(<br>, <a> 등)로 내려와서, 화면에는 일반 텍스트로 바꿔서 보여준다.
    private fun Description.toPlainText(): String? {
        val raw = content ?: return null
        return if (type == Description.HTML) {
            Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()
        } else {
            raw.trim()
        }
    }
}
