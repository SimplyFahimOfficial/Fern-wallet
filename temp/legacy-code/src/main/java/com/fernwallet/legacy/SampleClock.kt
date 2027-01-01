package com.fernwallet.legacy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import com.fernwallet.base.resource.AndroidResourceProvider
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.base.time.impl.StandardTimeConverter
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.ui.time.impl.AndroidDevicePreferences
import com.fernwallet.ui.time.impl.FernTimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

private object SampleTimeProvider : TimeProvider {
    private val now = Instant.parse("2026-03-14T12:00:00Z")
    override fun getZoneId(): ZoneId = ZoneOffset.UTC
    override fun utcNow(): Instant = now
    override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
    override fun localDateNow(): LocalDate = localNow().toLocalDate()
    override fun localTimeNow(): LocalTime = localNow().toLocalTime()
}

/** A fixed "today" for sample screens, so their screenshots don't change with the real date. */
@Composable
fun SampleClock(content: @Composable () -> Unit) {
    val converter = StandardTimeConverter(SampleTimeProvider)
    CompositionLocalProvider(
        LocalTimeProvider provides SampleTimeProvider,
        LocalTimeConverter provides converter,
        LocalTimeFormatter provides FernTimeFormatter(
            resourceProvider = AndroidResourceProvider(LocalContext.current),
            timeProvider = SampleTimeProvider,
            converter = converter,
            devicePreferences = AndroidDevicePreferences(LocalContext.current),
        ),
        content = content,
    )
}
