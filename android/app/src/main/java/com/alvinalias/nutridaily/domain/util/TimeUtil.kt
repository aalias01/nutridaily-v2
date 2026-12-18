package com.alvinalias.nutridaily.domain.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object TimeUtil {
    fun nowUtcIso(): String = Instant.now().toString()

    fun todayLocalDayKey(zoneId: ZoneId = ZoneId.systemDefault()): String =
        LocalDate.now(zoneId).toString()

    fun defaultMealForHour(hour: Int = LocalTime.now().hour): String {
        return when (hour) {
            in 5..10 -> "breakfast"
            in 11..14 -> "lunch"
            in 17..20 -> "dinner"
            else -> "snack"
        }
    }

    fun addDays(dayKey: String, days: Long): String {
        return try {
            LocalDate.parse(dayKey).plusDays(days).toString()
        } catch (e: Exception) {
            dayKey
        }
    }

    fun daysBetween(startDayKey: String, endDayKey: String): Int {
        return try {
            java.time.temporal.ChronoUnit.DAYS.between(
                LocalDate.parse(startDayKey),
                LocalDate.parse(endDayKey)
            ).toInt()
        } catch (_: Exception) {
            0
        }
    }

    fun compareIsoTimestamps(a: String?, b: String?): Int {
        if (a == b) return 0
        if (a == null) return -1
        if (b == null) return 1
        val instantA = parseInstantOrNull(a)
        val instantB = parseInstantOrNull(b)
        return if (instantA != null && instantB != null) {
            instantA.compareTo(instantB)
        } else {
            a.compareTo(b)
        }
    }

    private fun parseInstantOrNull(raw: String): Instant? {
        return try {
            Instant.parse(raw)
        } catch (_: Exception) {
            try {
                java.time.OffsetDateTime.parse(raw).toInstant()
            } catch (_: Exception) {
                null
            }
        }
    }
}
