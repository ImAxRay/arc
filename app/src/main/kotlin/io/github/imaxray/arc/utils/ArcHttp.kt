package io.github.imaxray.arc.utils

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

/**
 * Shared base OkHttpClient so feature clients created with [newBuilder] share one
 * connection pool and dispatcher thread pool instead of allocating 20+ independent pools.
 */
object ArcHttp {
    val client: OkHttpClient by lazy { OkHttpClient.Builder().build() }

    fun newBuilder(): OkHttpClient.Builder = client.newBuilder()

    /**
     * Executes [this] call asynchronously and cancels the underlying OkHttp [Call] immediately
     * if the suspending coroutine is cancelled (e.g. on `withTimeoutOrNull`).
     */
    suspend fun Call.awaitResponse(): Response =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                runCatching { cancel() }
            }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response) { _, value, _ ->
                                runCatching { value.close() }
                            }
                        } else {
                            runCatching { response.close() }
                        }
                    }
                },
            )
        }
}
