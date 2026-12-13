package com.barley.musicplayer.data.stream

import android.util.Log
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * 등록된 [StreamSource]들을 순서대로 시도해, 처음 성공한 결과를 돌려준다.
 * 재생/설명 표시 쪽은 이 클래스만 알면 되고, 실제 추출 방식은 몰라도 된다.
 *
 * 스트림 추출은 무거운 작업이라(플레이어 JS 다운로드/해석 등), ExoPlayer가 같은 곡을 다시 열 때마다
 * (탐색/재시도/프리버퍼 등) 새로 돌리지 않도록 성공한 결과는 캐시해 재사용한다.
 * 실패한 결과도 [FAILURE_CACHE_TTL_MILLIS] 동안 기억한다. 그러지 않으면 ExoPlayer의 자동 재시도와
 * 설명 조회가 매번 모든 방식을 처음부터 다시 돌려, 재생 불가 영상 하나에 수 초씩 여러 번 낭비한다.
 * 실패 캐시는 짧게 둬서, 일시적인 네트워크 오류 뒤에 사용자가 다시 누르면 곧 새로 시도하게 한다.
 */
class StreamResolver(
    private val sources: List<StreamSource>,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val cache = ConcurrentHashMap<String, Cached>()
    private val failureCache = ConcurrentHashMap<String, CachedFailure>()

    init {
        require(sources.isNotEmpty()) { "StreamSource가 하나 이상 필요합니다" }
    }

    suspend fun resolve(videoId: String): ResolvedStream {
        cache[videoId]?.let { cached ->
            if (clock() - cached.resolvedAtMillis <= CACHE_TTL_MILLIS) return cached.stream
        }
        failureCache[videoId]?.let { failed ->
            if (clock() - failed.failedAtMillis <= FAILURE_CACHE_TTL_MILLIS) throw failed.exception
            failureCache.remove(videoId, failed)
        }

        val failures = mutableListOf<Pair<String, Exception>>()
        for (source in sources) {
            try {
                val stream = source.resolve(videoId)
                if (failures.isNotEmpty()) {
                    Log.i(TAG, "videoId=$videoId resolved by fallback source '${source.name}'")
                }
                cache[videoId] = Cached(stream, clock())
                failureCache.remove(videoId)
                return stream
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "source '${source.name}' failed for videoId=$videoId: ${e.message}")
                failures += source.name to e
            }
        }
        val exception = StreamUnavailableException(
            "재생할 수 있는 스트림을 찾지 못했습니다 (아동용·라이브 영상은 YouTube 제한으로 막혀 있을 수 있어요)",
            failures,
        )
        failureCache[videoId] = CachedFailure(exception, clock())
        throw exception
    }

    suspend fun resolveUrl(videoId: String): String = resolve(videoId).url

    suspend fun fetchDescription(videoId: String): String? = resolve(videoId).description

    private data class Cached(val stream: ResolvedStream, val resolvedAtMillis: Long)

    private data class CachedFailure(val exception: StreamUnavailableException, val failedAtMillis: Long)

    companion object {
        private const val TAG = "StreamResolver"
        const val CACHE_TTL_MILLIS = 4 * 60 * 60 * 1000L // 4시간 (YouTube 스트림 URL 평균 유효 기간보다 짧게)
        const val FAILURE_CACHE_TTL_MILLIS = 30 * 1000L // 30초 (ExoPlayer 재시도 구간은 덮고, 사용자의 재시도는 막지 않게)
    }
}
