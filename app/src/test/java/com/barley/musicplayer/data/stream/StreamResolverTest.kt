package com.barley.musicplayer.data.stream

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class StreamResolverTest {

    private class FakeSource(
        override val name: String,
        private val result: () -> ResolvedStream,
    ) : StreamSource {
        var calls = 0
        override suspend fun resolve(videoId: String): ResolvedStream {
            calls++
            return result()
        }
    }

    private fun ok(url: String) = FakeSource(url) { ResolvedStream(url, "desc-$url") }
    private fun failing(name: String) = FakeSource(name) { throw IOException("$name failed") }

    @Test
    fun `첫 방식이 성공하면 다음 방식은 시도하지 않는다`() = runTest {
        val first = ok("first")
        val second = ok("second")
        val resolver = StreamResolver(listOf(first, second))

        assertEquals("first", resolver.resolveUrl("vid"))
        assertEquals(0, second.calls)
    }

    @Test
    fun `첫 방식이 실패하면 다음 방식 결과를 쓴다`() = runTest {
        val first = failing("first")
        val second = ok("second")
        val resolver = StreamResolver(listOf(first, second))

        assertEquals("second", resolver.resolveUrl("vid"))
        assertEquals("desc-second", resolver.fetchDescription("vid"))
    }

    @Test
    fun `성공한 결과는 캐시해서 같은 영상은 다시 추출하지 않는다`() = runTest {
        var now = 0L
        val source = ok("only")
        val resolver = StreamResolver(listOf(source)) { now }

        resolver.resolveUrl("vid")
        resolver.fetchDescription("vid")
        assertEquals(1, source.calls)

        now += StreamResolver.CACHE_TTL_MILLIS + 1
        resolver.resolveUrl("vid")
        assertEquals(2, source.calls)
    }

    @Test
    fun `실패는 짧은 시간 동안 다시 추출하지 않고 같은 예외를 던진다`() = runTest {
        var now = 0L
        val first = failing("first")
        val second = failing("second")
        val resolver = StreamResolver(listOf(first, second)) { now }

        val firstError = runCatching { resolver.resolveUrl("vid") }.exceptionOrNull()
        now += StreamResolver.FAILURE_CACHE_TTL_MILLIS
        val secondError = runCatching { resolver.fetchDescription("vid") }.exceptionOrNull()

        assertSame(firstError, secondError)
        assertEquals(1, first.calls)
        assertEquals(1, second.calls)
    }

    @Test
    fun `실패 캐시가 지나면 다시 시도한다`() = runTest {
        var now = 0L
        var shouldFail = true
        val source = FakeSource("flaky") {
            if (shouldFail) throw IOException("temporary") else ResolvedStream("url", null)
        }
        val resolver = StreamResolver(listOf(source)) { now }

        runCatching { resolver.resolveUrl("vid") }
        shouldFail = false
        now += StreamResolver.FAILURE_CACHE_TTL_MILLIS + 1
        assertEquals("url", resolver.resolveUrl("vid"))
        assertEquals(2, source.calls)
    }

    @Test
    fun `실패 캐시는 영상별로 따로 둔다`() = runTest {
        val source = FakeSource("by-id") { throw IOException("fail") }
        val resolver = StreamResolver(listOf(source))

        runCatching { resolver.resolveUrl("a") }
        runCatching { resolver.resolveUrl("b") }
        assertEquals(2, source.calls)
    }

    @Test
    fun `모든 방식이 실패하면 각 실패를 담은 예외를 던진다`() = runTest {
        val resolver = StreamResolver(listOf(failing("a"), failing("b")))

        try {
            resolver.resolveUrl("vid")
            fail("예외가 나야 합니다")
        } catch (e: StreamUnavailableException) {
            assertEquals(listOf("a", "b"), e.failures.map { it.first })
        }
    }

    @Test(expected = CancellationException::class)
    fun `취소는 다음 방식으로 넘기지 않고 그대로 전파한다`() = runTest {
        val cancelled = FakeSource("cancel") { throw CancellationException("cancelled") }
        val second = ok("second")
        StreamResolver(listOf(cancelled, second)).resolveUrl("vid")
    }
}
