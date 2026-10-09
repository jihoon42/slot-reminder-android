package com.slotremind.app.support

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The zones the iOS tables use: one without DST, one whose summer time ends on Sunday 2026-10-25, one at +05:45. */
object Zones {
    val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    val paris: ZoneId = ZoneId.of("Europe/Paris")
    val kathmandu: ZoneId = ZoneId.of("Asia/Kathmandu")
    val newYork: ZoneId = ZoneId.of("America/New_York")
    val utc: ZoneId = ZoneId.of("UTC")
}

/** A wall-clock time in a zone, as the iOS tables write one. Never a time inside a repeated DST hour. */
fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0, zone: ZoneId = Zones.seoul): Instant =
    LocalDateTime.of(year, month, day, hour, minute, second).atZone(zone).toInstant()

/** A wall-clock time on a day of October 2026 in Seoul, the iOS tables' default. */
fun october(day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0, zone: ZoneId = Zones.seoul): Instant =
    at(2026, 10, day, hour, minute, second, zone)

fun octoberDay(day: Int): LocalDate = LocalDate.of(2026, 10, day)

/** An RFC 3339 instant; a typo fails the test at once. */
fun instant(text: String): Instant = Instant.parse(text)
