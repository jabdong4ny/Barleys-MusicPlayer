package com.barley.musicplayer.data.stream

import java.io.IOException

/**
 * videoId 하나를 실제로 재생 가능한 오디오 스트림으로 바꿔주는 추출 방식 하나.
 *
 * 재생 쪽([StreamResolver] 사용자)은 어떤 방식(NewPipeExtractor, 다른 YouTube 클라이언트 등)으로
 * 스트림을 얻었는지 알 필요가 없다. YouTube 쪽 변경으로 한 방식이 막히면 다른 구현을 추가해
 * [StreamResolver]의 목록에 넣기만 하면 된다.
 */
interface StreamSource {

    /** 로그에 남길 짧은 이름. */
    val name: String

    /**
     * 스트림을 추출한다. 이 방식으로 재생할 수 없으면 [IOException]을 던진다.
     * 그러면 [StreamResolver]가 다음 방식으로 넘어간다.
     */
    suspend fun resolve(videoId: String): ResolvedStream
}

/**
 * 추출 결과.
 *
 * @param url ExoPlayer가 그대로 열 수 있는 HTTP(S) URL. 오디오 전용 스트림이 없으면 오디오+비디오 합본일 수 있다.
 * @param description 영상 설명(챕터 파싱용). 가져오지 못했으면 null.
 */
data class ResolvedStream(
    val url: String,
    val description: String?,
)

/** 등록된 모든 [StreamSource]가 실패해서 이 영상은 재생할 방법이 없을 때 던진다. */
class StreamUnavailableException(
    message: String,
    val failures: List<Pair<String, Exception>>,
) : IOException(message, failures.lastOrNull()?.second)
