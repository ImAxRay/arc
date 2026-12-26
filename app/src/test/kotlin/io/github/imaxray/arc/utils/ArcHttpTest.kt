package io.github.imaxray.arc.utils

import io.github.imaxray.arc.utils.ArcHttp.awaitResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

class ArcHttpTest {
    @Test
    fun `derived clients share base connection pool and dispatcher`() {
        val derived = ArcHttp.newBuilder().readTimeout(5, TimeUnit.SECONDS).build()
        assertSame(ArcHttp.client.connectionPool, derived.connectionPool)
        assertSame(ArcHttp.client.dispatcher, derived.dispatcher)
    }

    @Test
    fun `awaitResponse cancels underlying OkHttp call when coroutine is cancelled`() = runBlocking {
        withTimeout(5_000L) {
            ServerSocket(0).use { server ->
                server.soTimeout = 4_000
                val client = ArcHttp.newBuilder().readTimeout(10, TimeUnit.SECONDS).build()
                val call = client.newCall(Request.Builder().url("http://127.0.0.1:${server.localPort}/hang").build())
                var cancelled = false
                val job =
                    launch(Dispatchers.IO) {
                        try {
                            call.awaitResponse().close()
                        } catch (e: CancellationException) {
                            cancelled = true
                            throw e
                        }
                    }
                val accepted = withContext(Dispatchers.IO) { server.accept() }
                try {
                    job.cancel()
                    job.join()
                    assertTrue("Expected OkHttp call to be cancelled", call.isCanceled())
                    assertTrue("Expected coroutine cancellation", cancelled)
                } finally {
                    accepted.close()
                }
            }
        }
    }
}
