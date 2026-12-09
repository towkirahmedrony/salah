package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.nafl.NaflPrayerCalculator
import io.github.towkirahmedrony.salah.core.domain.night.NightPeriodCalculator
import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedPeriodCalculator
import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedRuleSet
import io.github.towkirahmedrony.salah.core.domain.solar.SolarDayResolver
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.ProviderTimings
import io.github.towkirahmedrony.salah.core.model.ProhibitedBoundary
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerSchedule
import io.github.towkirahmedrony.salah.core.model.ScheduleBoundaries
import io.github.towkirahmedrony.salah.core.model.SolarDayState
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Materialises **every** derived boundary Salah can state for one schedule.
 *
 * It owns no arithmetic of its own: it calls the same four calculators the screens call
 * (`ProhibitedPeriodCalculator`, `NightPeriodCalculator`, `NaflPrayerCalculator`,
 * `SolarDayResolver`) with the same rule set, so a boundary recorded during synchronisation is
 * exactly the boundary a screen would derive from the same schedule.
 *
 * The two anchors that are not on one day's schedule are supplied explicitly:
 *
 *  - the **following** Fajr closes the night interval, so Islamic midnight, the last third and
 *    Tahajjud's end can be stated; without it those three are `null`, not approximated;
 *  - the schedule's solar events anchor the three prohibited windows and the solar midnight.
 *
 * A schedule that cannot anchor a window (an incomplete schedule, missing solar events) yields no
 * windows rather than a partial, misleading set.
 */
class ScheduleBoundaryCalculator(
    private val ruleSet: ProhibitedRuleSet,
    private val prohibitedCalculator: ProhibitedPeriodCalculator = ProhibitedPeriodCalculator(),
    private val naflCalculator: NaflPrayerCalculator = NaflPrayerCalculator(),
    private val solarDayResolver: SolarDayResolver = SolarDayResolver(),
    private val nightPeriodCalculator: NightPeriodCalculator = NightPeriodCalculator(),
) {

    /**
     * Every derived boundary for [schedule].
     *
     * @param followingFajr the next local date's effective Fajr, or `null` when it has not been
     *   produced. It is the only cross-day input.
     */
    fun calculate(
        schedule: PrayerSchedule,
        followingFajr: ZonedDateTime? = null,
    ): ScheduleBoundaries {
        val prohibited = try {
            prohibitedCalculator.calculate(schedule, ruleSet)
        } catch (error: IllegalArgumentException) {
            emptyList()
        }

        val solarDay = (solarDayResolver.resolve(schedule) as? SolarDayState.Available)?.day

        val zone = schedule.zoneId
        val maghrib = schedule.timeOf(PrayerName.MAGHRIB)
        val fajr = followingFajr?.withZoneSameInstant(zone)
        val night = if (maghrib != null && fajr != null && fajr.isAfter(maghrib)) {
            nightPeriodCalculator.periods(maghrib, fajr)
        } else {
            null
        }

        val nafl = naflCalculator.calculate(
            schedule = schedule,
            prohibited = prohibited,
            ishaStartsAt = schedule.timeOf(PrayerName.ISHA),
            lastThirdStartsAt = night?.lastThirdStartsAt,
            fajrEndsAt = fajr,
        )

        return ScheduleBoundaries(
            solarMidnight = solarDay?.solarMidnight,
            islamicMidnight = night?.islamicMidnight,
            lastThirdStartsAt = night?.lastThirdStartsAt,
            // Ishraq is the opening of Duha under the application's documented convention; see
            // docs/NAFL_PRAYERS.md. It is named here so the complete schedule states it explicitly.
            ishraqStartsAt = nafl.duha?.startsAt,
            duhaStartsAt = nafl.duha?.startsAt,
            duhaEndsAt = nafl.duha?.endsAt,
            awwabinStartsAt = nafl.awwabin?.startsAt,
            awwabinEndsAt = nafl.awwabin?.endsAt,
            tahajjudStartsAt = nafl.tahajjud?.startsAt,
            tahajjudEndsAt = nafl.tahajjud?.endsAt,
            prohibited = prohibited.map { window ->
                ProhibitedBoundary(
                    kind = window.kind,
                    startsAt = window.startsAt,
                    endsAt = window.endsAt,
                )
            },
        )
    }

    /**
     * Converts the provider's own extra clock times onto the schedule's date and zone.
     *
     * Only `Midnight`, `Firstthird` and `Lastthird` can legitimately fall after midnight; a clock
     * time earlier than sunset is therefore placed on the following day, so the recorded instant is
     * the one the provider meant rather than a time seven hours earlier.
     */
    fun providerTimings(
        timings: AlAdhanDailyTimings,
        date: LocalDate,
        zone: ZoneId,
    ): ProviderTimings {
        val sunset = timings.sunset
        fun afterSunset(time: LocalTime?): ZonedDateTime? {
            val value = time ?: return null
            val instants = date.atTime(value).atZone(zone)
            return if (value.isBefore(sunset)) instants.plusDays(1) else instants
        }

        return ProviderTimings(
            midnight = afterSunset(timings.midnight),
            imsak = timings.imsak?.let { date.atTime(it).atZone(zone) },
            firstThirdStartsAt = afterSunset(timings.firstThird),
            lastThirdStartsAt = afterSunset(timings.lastThird),
        )
    }

    /**
     * Builds the cache record for a validated response.
     *
     * A single place assembles the record, so the schedule, its provider times and its derived
     * boundaries are always written together and cannot describe different days.
     */
    fun cachedSchedule(
        schedule: PrayerSchedule,
        providerTimings: ProviderTimings,
        boundaries: ScheduleBoundaries,
        configurationId: String,
        fetchedAt: java.time.Instant,
        schemaVersion: Int,
    ): CachedDailySchedule = CachedDailySchedule(
        schemaVersion = schemaVersion,
        date = schedule.date,
        configurationId = configurationId,
        locationLabel = schedule.location.label,
        latitude = schedule.location.latitude,
        longitude = schedule.location.longitude,
        timeZoneId = schedule.location.timeZoneId,
        profile = schedule.profile,
        prayers = schedule.prayers,
        solarEvents = schedule.solarEvents,
        providerTimings = providerTimings,
        boundaries = boundaries,
        fetchedAt = fetchedAt,
    )
}
