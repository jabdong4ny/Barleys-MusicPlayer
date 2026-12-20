package com.barley.musicplayer.di

import com.barley.musicplayer.data.stream.AndroidKidsStreamSource
import com.barley.musicplayer.data.stream.NewPipeStreamSource
import com.barley.musicplayer.data.stream.StreamResolver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StreamModule {

    /**
     * 스트림 추출 방식 목록. 앞에서부터 차례로 시도하고, 실패하면 다음 방식으로 넘어간다.
     * 새 추출 방식은 [com.barley.musicplayer.data.stream.StreamSource]를 구현해 여기 목록에 추가한다.
     */
    @Provides
    @Singleton
    fun provideStreamResolver(
        newPipe: NewPipeStreamSource,
        androidKids: AndroidKidsStreamSource,
    ): StreamResolver = StreamResolver(
        listOf(
            newPipe,
            // 아동용 영상처럼 NewPipeExtractor가 오디오 스트림을 못 받는 경우의 대체 방식
            androidKids,
        ),
    )
}
