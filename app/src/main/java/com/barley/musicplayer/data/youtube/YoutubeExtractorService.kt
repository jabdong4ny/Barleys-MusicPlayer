package com.barley.musicplayer.data.youtube

import android.net.Uri
import com.barley.musicplayer.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * YouTube 공식 API가 아닌 NewPipeExtractor를 이용해 검색한다.
 * (재생용 스트림 추출은 [com.barley.musicplayer.data.stream.StreamResolver]가 맡는다)
 * (YouTube 이용약관상 비공식 방법이며, 추출 방식이 YouTube 쪽 변경으로 깨질 수 있다)
 */
@Singleton
class YoutubeExtractorService @Inject constructor(newPipe: NewPipeYoutube) {

    private val youtubeService = newPipe.service

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        val extractor = youtubeService.getSearchExtractor(query)
        extractor.fetchPage()
        extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            // 라이브 방송은 일반 오디오 스트림이 없어 이 앱(HLS 미지원)에서는 재생할 수 없다.
            // streamType 플래그가 검색 단계에서는 부정확할 때가 있어, 재생시간 0(=라이브/미정)도 함께 걸러낸다.
            .filter {
                (it.streamType == StreamType.VIDEO_STREAM || it.streamType == StreamType.AUDIO_STREAM) &&
                    it.duration > 0
            }
            .map { it.toTrack() }
    }

    private fun StreamInfoItem.toTrack(): Track {
        val videoId = Uri.parse(url).getQueryParameter("v") ?: url.substringAfterLast("/")
        return Track(
            videoId = videoId,
            title = name,
            uploaderName = uploaderName ?: "",
            thumbnailUrl = thumbnails.maxByOrNull { it.height }?.url,
            durationSeconds = duration.coerceAtLeast(0),
        )
    }
}
