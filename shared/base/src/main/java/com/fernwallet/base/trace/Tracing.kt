package com.fernwallet.base.trace

import android.os.Build
import android.os.Trace
import java.util.concurrent.atomic.AtomicInteger

private val nextCookie = AtomicInteger()

/**
 * Names a span in system traces so benchmarks can time it (`TraceSectionMetric`). Free when no
 * trace is recording. Async, because these spans suspend and resume on other threads. Before
 * API 29 the platform has no async sections, so nothing is recorded there.
 */
inline fun <T> traceAsync(name: String, block: () -> T): T {
    val cookie = beginTrace(name)
    try {
        return block()
    } finally {
        endTrace(name, cookie)
    }
}

@PublishedApi
internal fun beginTrace(name: String): Int {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1
    val cookie = nextCookie.incrementAndGet() and Int.MAX_VALUE
    Trace.beginAsyncSection(name, cookie)
    return cookie
}

@PublishedApi
internal fun endTrace(name: String, cookie: Int) {
    if (cookie >= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Trace.endAsyncSection(name, cookie)
}
