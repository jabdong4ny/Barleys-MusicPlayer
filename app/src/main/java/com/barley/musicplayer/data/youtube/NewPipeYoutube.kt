package com.barley.musicplayer.data.youtube

import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * NewPipeExtractor의 YouTube 서비스. 검색과 NewPipe 기반 스트림 추출이 함께 쓰므로
 * 전역 초기화([NewPipe.init])는 여기서 한 번만 한다.
 */
@Singleton
class NewPipeYoutube @Inject constructor(okHttpClient: OkHttpClient) {

    init {
        NewPipe.init(NewPipeDownloaderImpl(okHttpClient))
    }

    val service: YoutubeService = ServiceList.YouTube
}
