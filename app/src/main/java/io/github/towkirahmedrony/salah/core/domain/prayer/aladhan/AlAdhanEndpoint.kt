package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.model.AsrCalculationMethod
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationMethod
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The AlAdhan daily-timings endpoint, and nothing else.
 *
 * AlAdhan (https://aladhan.com/prayer-times-api) publishes one document per calendar day:
 * `GET https://api.aladhan.com/v1/timings/{DD-MM-YYYY}?latitude=&longitude=&method=&school=`.
 * No API key and no registration are involved.
 *
 * The endpoint is built from the **user's own** configured coordinates and calculation settings.
 * Nothing here substitutes a default coordinate or a default method: those come from the request,
 * which is assembled from the same location and profile the local engine calculated with.
 *
 * `method` is AlAdhan's calculation-method number and `school` is its Asr convention (0 = Shafi'i,
 * standard shadow; 1 = Hanafi, twice the shadow). Both are mapped explicitly, and the mapping is
 * exhaustive over the enums, so adding a calculation method cannot silently fall back to another
 * one.
 */
object AlAdhanEndpoint {

    /** Versioned API root. The only provider Salah contacts for prayer times. */
    const val BASE_URL: String = "https://api.aladhan.com/v1"

    /** AlAdhan expects the day, month and year in that order, zero-padded. */
    private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT)

    /** The absolute URL for [request]'s day, location and profile. */
    fun timingUrl(request: PrayerScheduleRequest): String {
        val location = request.location
        return buildString {
            append(BASE_URL)
            append("/timings/")
            append(datePath(request.date))
            append("?latitude=")
            append(coordinate(location.latitude))
            append("&longitude=")
            append(coordinate(location.longitude))
            append("&method=")
            append(methodNumber(request.profile.method))
            append("&school=")
            append(schoolNumber(request.profile.asrMethod))
        }
    }

    /** [date] as the `DD-MM-YYYY` path segment AlAdhan documents. */
    fun datePath(date: LocalDate): String = DATE_FORMAT.format(date)

    /**
     * Six decimal places, about 0.1 m.
     *
     * AlAdhan accepts floating-point coordinates; the extra digits cost nothing and mean the request
     * describes the same point the local engine calculated for, not a rounded approximation of it.
     * [Locale.ROOT] keeps the decimal separator a dot on every device.
     */
    internal fun coordinate(value: Double): String = String.format(Locale.ROOT, "%.6f", value)

    /** AlAdhan's calculation-method number for Salah's selected method. */
    fun methodNumber(method: PrayerCalculationMethod): Int = when (method) {
        PrayerCalculationMethod.KARACHI -> 1
        PrayerCalculationMethod.NORTH_AMERICA -> 2
        PrayerCalculationMethod.MUSLIM_WORLD_LEAGUE -> 3
        PrayerCalculationMethod.UMM_AL_QURA -> 4
        PrayerCalculationMethod.EGYPTIAN -> 5
        PrayerCalculationMethod.KUWAIT -> 9
        PrayerCalculationMethod.QATAR -> 10
        PrayerCalculationMethod.SINGAPORE -> 11
        PrayerCalculationMethod.TURKEY -> 13
        PrayerCalculationMethod.MOON_SIGHTING_COMMITTEE -> 15
        PrayerCalculationMethod.DUBAI -> 16
    }

    /** AlAdhan's `school` parameter: 0 for the standard Asr, 1 for the Hanafi convention. */
    fun schoolNumber(asrMethod: AsrCalculationMethod): Int = when (asrMethod) {
        AsrCalculationMethod.STANDARD -> 0
        AsrCalculationMethod.HANAFI -> 1
    }
}
