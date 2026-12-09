package io.github.towkirahmedrony.salah.core.model

import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedWindowKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Times the AlAdhan response carries that Salah records but does not use as its own boundaries.
 *
 * The provider computes `Midnight` between sunset and sunrise, while Salah's Islamic midnight is
 * the midpoint of the **effective** Maghrib-to-Fajr interval (see `docs/SOLAR_AND_NIGHT_PERIODS.md`).
 * Keeping the provider's values beside the schedule records the complete response without letting a
 * second convention become a calculation input: every Islamic boundary the app shows is derived by
 * `ScheduleBoundaryCalculator` from the timetable itself.
 *
 * @param midnight the provider's own mid-night.
 * @param imsak the provider's precautionary Imsak, when it returns one.
 * @param firstThirdStartsAt the provider's first third of the night.
 * @param lastThirdStartsAt the provider's last third of the night.
 */
data class ProviderTimings(
    val midnight: ZonedDateTime? = null,
    val imsak: ZonedDateTime? = null,
    val firstThirdStartsAt: ZonedDateTime? = null,
    val lastThirdStartsAt: ZonedDateTime? = null,
)

/** One prohibited window as recorded in a cached schedule. A value, not a rule set. */
data class ProhibitedBoundary(
    val kind: ProhibitedWindowKind,
    val startsAt: ZonedDateTime,
    val endsAt: ZonedDateTime,
)

/**
 * Every derived astronomical and Islamic boundary for one schedule.
 *
 * Each value is produced by the same calculator the screens use — `SolarDayResolver`,
 * `NightPeriodCalculator`, `ProhibitedPeriodCalculator` and `NaflPrayerCalculator` — from the
 * schedule's own solar events and prayer times. A `null` means the boundary genuinely cannot be
 * stated (for example the following day's Fajr is not known), never that it was guessed.
 *
 * **Ishraq.** Salah has no separate Ishraq period: its established convention treats the beginning
 * of Duha — the instant the post-sunrise prohibition ends — as the Ishraq time, and
 * `docs/NAFL_PRAYERS.md` records that choice. [ishraqStartsAt] therefore names that instant
 * explicitly instead of inventing a second, overlapping window.
 */
data class ScheduleBoundaries(
    val solarMidnight: ZonedDateTime? = null,
    val islamicMidnight: ZonedDateTime? = null,
    val lastThirdStartsAt: ZonedDateTime? = null,
    val ishraqStartsAt: ZonedDateTime? = null,
    val duhaStartsAt: ZonedDateTime? = null,
    val duhaEndsAt: ZonedDateTime? = null,
    val awwabinStartsAt: ZonedDateTime? = null,
    val awwabinEndsAt: ZonedDateTime? = null,
    val tahajjudStartsAt: ZonedDateTime? = null,
    val tahajjudEndsAt: ZonedDateTime? = null,
    val prohibited: List<ProhibitedBoundary> = emptyList(),
) {
    /** The recorded window of [kind], or `null` when the rule set does not produce one. */
    fun prohibitedWindow(kind: ProhibitedWindowKind): ProhibitedBoundary? =
        prohibited.firstOrNull { it.kind == kind }
}

/**
 * A validated AlAdhan schedule for one day and one configuration, as persisted in DataStore.
 *
 * The record holds the **complete** day: the five obligatory prayers, sunrise, sunset and the solar
 * transit, the provider's extra astronomical times, and every derived Islamic boundary Salah can
 * state for that day. It is keyed by [configurationId], which is a fingerprint of the coordinates,
 * the zone and the calculation profile, so a record can never be served for another place or other
 * settings.
 *
 * The location itself is deliberately **not** stored: the schedule is always rehydrated with the
 * request's own [LocationInfo], so the user's selected area, locality and provenance survive
 * untouched and no second copy of that data can drift from the store.
 *
 * @param schemaVersion the cache schema this record was written with; a record with any other
 *   version is ignored rather than interpreted.
 * @param date the civil date at the configured location.
 * @param configurationId fingerprint of coordinates, zone and calculation profile.
 * @param locationLabel the configured location's display label, recorded for diagnostics.
 * @param latitude the configured latitude the schedule was fetched for.
 * @param longitude the configured longitude the schedule was fetched for.
 * @param timeZoneId the configured IANA zone the times are expressed in.
 * @param profile the calculation profile the request was made under.
 * @param prayers the five obligatory prayers with the user's manual corrections applied.
 * @param solarEvents sunrise, the solar transit and sunset, free of prayer offsets.
 * @param providerTimings the provider's extra times, recorded but not used as app boundaries.
 * @param boundaries every derived boundary for this schedule.
 * @param fetchedAt when the response was accepted.
 */
data class CachedDailySchedule(
    val schemaVersion: Int,
    val date: LocalDate,
    val configurationId: String,
    val locationLabel: String,
    val latitude: Double,
    val longitude: Double,
    val timeZoneId: String,
    val profile: PrayerCalculationProfile,
    val prayers: List<PrayerTimeEntry>,
    val solarEvents: List<SolarEventEntry>,
    val providerTimings: ProviderTimings,
    val boundaries: ScheduleBoundaries,
    val fetchedAt: Instant,
) {
    /**
     * Rehydrates the schedule for the request's own location.
     *
     * Only [location] and the generation instant are supplied here; every time is the one the
     * provider returned (plus the user's manual corrections), unchanged.
     */
    fun toPrayerSchedule(location: LocationInfo): PrayerSchedule = PrayerSchedule(
        date = date,
        location = location,
        profile = profile,
        prayers = prayers,
        solarEvents = solarEvents,
        generatedAt = fetchedAt,
    )
}

/** How one day's synchronisation ended. Persisted, so the next launch can explain the last one. */
enum class DailySyncOutcome {
    /** No attempt has ever been recorded. */
    NEVER,

    /** An attempt was recorded and the request had not completed when the process stopped. */
    IN_PROGRESS,

    /** The API schedule differed and became the active override. */
    ADOPTED,

    /** The API schedule matched the local one minute for minute, so local calculation stays active. */
    LOCAL_MATCHED,

    /** The response was refused: wrong date, missing field, malformed time or the provider's error. */
    REJECTED,

    /** The request failed (timeout, connection, server error). */
    FAILED,

    /** The device was clearly offline, so no request was attempted. */
    OFFLINE,

    /** The provider is not configured at all. */
    NOT_CONFIGURED,
}

/**
 * What Salah remembers about synchronisation, independent of the cached schedule.
 *
 * The attempt fields exist for exactly one purpose: a day's attempt is recorded **before** the
 * request is sent, so a failed or interrupted request cannot turn every foreground trip into a new
 * request. The success fields record the last schedule actually accepted.
 */
data class DailySyncState(
    val lastAttemptDate: LocalDate? = null,
    val lastAttemptConfigurationId: String? = null,
    val lastAttemptAt: Instant? = null,
    val lastSuccessDate: LocalDate? = null,
    val lastSuccessConfigurationId: String? = null,
    val lastSuccessAt: Instant? = null,
    val outcome: DailySyncOutcome = DailySyncOutcome.NEVER,
    val detail: String? = null,
)
