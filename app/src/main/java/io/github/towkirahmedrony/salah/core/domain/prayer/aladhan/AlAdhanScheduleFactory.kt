package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerSchedule
import io.github.towkirahmedrony.salah.core.model.PrayerTimeEntry
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import io.github.towkirahmedrony.salah.core.model.SolarEventEntry
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Maps validated AlAdhan timings onto the schedule type the whole app already consumes.
 *
 * This is the single translation point between the provider's vocabulary and Salah's. It does no
 * astronomy, no validation and no caching: the response is already validated and the local engine
 * has already produced the same day's schedule.
 *
 * **The one value AlAdhan does not publish: the solar transit.** AlAdhan's `Dhuhr` is the prayer
 * time — it carries the method's zawal correction — while Salah's `SOLAR_NOON` is the geometric
 * transit, which anchors the zenith prohibition. The transit is therefore taken from the local
 * engine's own offset-free solar event for the same coordinates, date and zone. Every other direct
 * value comes from the response.
 *
 * **Manual corrections are preserved.** The user's per-prayer minute adjustments are applied to the
 * provider's times exactly as the local engine applies them to its own output, so adopting a
 * validated API schedule never silently drops a correction the user configured.
 *
 * **Solar events carry no correction.** Sunrise, sunset and the transit are offset-free, matching
 * how the local provider publishes them, so a method or manual offset can never move them.
 */
class AlAdhanScheduleFactory(
    private val clock: Clock,
) {

    /**
     * Builds the API-based schedule for [request].
     *
     * @param solarNoon the local engine's true transit for the same request. Required because the
     *   response has no equivalent field and the prohibited-time calculation needs it.
     */
    fun build(
        request: PrayerScheduleRequest,
        timings: AlAdhanDailyTimings,
        solarNoon: ZonedDateTime,
    ): PrayerSchedule {
        require(timings.date == request.date) {
            "The timings are for ${timings.date}, not the requested ${request.date}."
        }
        val zone = request.location.zoneId
        val profile = request.profile

        return PrayerSchedule(
            date = request.date,
            location = request.location,
            profile = profile,
            prayers = listOf(
                prayerEntry(PrayerName.FAJR, timings.fajr, request.date, zone, profile),
                prayerEntry(PrayerName.DHUHR, timings.dhuhr, request.date, zone, profile),
                prayerEntry(PrayerName.ASR, timings.asr, request.date, zone, profile),
                prayerEntry(PrayerName.MAGHRIB, timings.maghrib, request.date, zone, profile),
                prayerEntry(PrayerName.ISHA, timings.isha, request.date, zone, profile),
            ),
            solarEvents = listOf(
                SolarEventEntry(SolarEvent.SUNRISE, timings.sunrise.onDate(request.date, zone)),
                SolarEventEntry(SolarEvent.SOLAR_NOON, solarNoon.withZoneSameInstant(zone)),
                SolarEventEntry(SolarEvent.SUNSET, timings.sunset.onDate(request.date, zone)),
            ),
            generatedAt = clock.instant(),
        )
    }

    /**
     * One obligatory prayer: the provider's clock time on the request's date, in the configured
     * zone, with the user's manual correction added and recorded on the entry.
     */
    private fun prayerEntry(
        prayer: PrayerName,
        time: LocalTime,
        date: LocalDate,
        zone: ZoneId,
        profile: PrayerCalculationProfile,
    ): PrayerTimeEntry {
        val correction = profile.adjustmentFor(prayer)
        return PrayerTimeEntry(
            prayer = prayer,
            time = time.onDate(date, zone).plusMinutes(correction.toLong()),
            adjustmentMinutes = correction,
        )
    }

    /** A clock time belongs to the schedule's civil date; it is never interpreted in the device zone. */
    private fun LocalTime.onDate(date: LocalDate, zone: ZoneId): ZonedDateTime =
        date.atTime(this).atZone(zone)
}
