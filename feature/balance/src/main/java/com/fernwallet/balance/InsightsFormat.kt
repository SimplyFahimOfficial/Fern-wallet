package com.fernwallet.balance

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The label of a period: the month it starts in ("Oct 26"). With a start day other than 1 a period runs from the
 * 15th to the 14th and is named for the month it begins in, the same way Home names it.
 */
internal fun monthLabel(start: Instant, zone: ZoneId, locale: Locale): String =
    DateTimeFormatter.ofPattern("LLL yy", locale).format(start.atZone(zone))

/** Dots instead of an amount while the user's "Hide balance" is on. */
internal const val HiddenAmount = "\u2022\u2022\u2022"
