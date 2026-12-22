@file:Suppress("MaxLineLength")

package com.fernwallet.data.media.logoimport

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** A website in memory: replies come from [routes] through an OkHttp interceptor, so nothing leaves the JVM. */
class FakeWeb {
    class Reply(
        val code: Int = 200,
        val body: ByteArray = ByteArray(0),
        val type: String = "text/html",
        val location: String? = null
    )

    val routes = mutableMapOf<String, Reply>()
    val requests = CopyOnWriteArrayList<String>()
    val headerNames = CopyOnWriteArrayList<String>()
    val sawCancel = AtomicBoolean(false)
    var hangOn: String? = null

    /** URL -> how many more requests fail with a network error before it answers (or forever with [Int.MAX_VALUE]). */
    val failing = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun html(url: String, html: String): FakeWeb = apply { routes[url] = Reply(body = html.toByteArray()) }
    fun image(url: String, bytes: ByteArray, type: String = "image/png"): FakeWeb = apply {
        routes[url] = Reply(body = bytes, type = type)
    }
    fun redirect(url: String, to: String, code: Int = 302): FakeWeb = apply {
        routes[url] = Reply(code = code, location = to)
    }

    val client = GuardedHttp.defaultClient().newBuilder().addInterceptor { chain ->
        val request = chain.request()
        requests += request.url.toString()
        headerNames += request.headers.names()
        val remaining = failing[request.url.toString()] ?: 0
        if (remaining > 0) {
            failing[request.url.toString()] = if (remaining == Int.MAX_VALUE) remaining else remaining - 1
            throw IOException("no connection")
        }
        if (request.url.toString() == hangOn) {
            while (!chain.call().isCanceled()) Thread.sleep(5)
            sawCancel.set(true)
            throw IOException("Canceled")
        }
        val reply = routes[request.url.toString()] ?: Reply(code = 404)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(reply.code).message("fake")
            .apply { reply.location?.let { header("Location", it) } }
            .body(reply.body.toResponseBody(reply.type.toMediaType())).build()
    }.build()

    fun session(
        budget: FetchBudget = FetchBudget(),
        canDecode: (ByteArray) -> Boolean = { true },
        timeoutMs: Long = Limits.SessionTimeoutMs,
    ): LogoImportSession =
        LogoImportSession(GuardedHttp(client, budget), canDecode, timeoutMs = timeoutMs)
}
