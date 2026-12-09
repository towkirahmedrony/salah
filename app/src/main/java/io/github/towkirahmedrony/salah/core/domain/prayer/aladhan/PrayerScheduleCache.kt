package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.DailySyncState
import io.github.towkirahmedrony.salah.core.model.LocationInfo
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import kotlinx.coroutines.flow.Flow
import java.util.Locale

/**
 * The identity of one synchronisable configuration.
 *
 * Two requests may share a cached API schedule only when every input that can move a time is equal:
 * the coordinates, the IANA zone and the calculation profile (method, Asr convention, high-latitude
 * rule and every non-zero manual correction). The fingerprint is a readable string rather than a
 * hash so a cache record can be inspected without a lookup table; it is **never logged**, because it
 * contains the user's coordinates.
 *
 * A change to any component produces a different id, which is what makes "once per day per
 * configuration" and cache invalidation fall out of one comparison instead of a list of rules that
 * can each be forgotten.
 */
object PrayerScheduleConfiguration {

    /** The cache schema this build writes and understands. Any other version is ignored. */
    const val SCHEMA_VERSION: Int = 1

    fun id(location: LocationInfo, profile: PrayerCalculationProfile): String = buildString {
        append(coordinate(location.latitude))
        append(',')
        append(coordinate(location.longitude))
        append('@')
        append(location.timeZoneId)
        append('|')
        append(profile.method.name)
        append('|')
        append(profile.asrMethod.name)
        append('|')
        append(profile.highLatitudeRule.name)
        profile.adjustmentsMinutes
            .filterValues { it != 0 }
            .toSortedMap()
            .forEach { (prayer, minutes) ->
                append('|')
                append(prayer.name)
                append(':')
                append(minutes)
            }
    }

    /** The fingerprint of [request]'s configuration. */
    fun id(request: PrayerScheduleRequest): String = id(request.location, request.profile)

    private fun coordinate(value: Double): String = String.format(Locale.ROOT, "%.6f", value)
}

/**
 * True when [record] may be served for [request].
 *
 * Every condition is required: the same civil date, the same configuration fingerprint, the same
 * profile and the same coordinates/zone metadata. A record for yesterday, another city or settings
 * the user has since changed is never shown, whatever the times in it look like.
 */
fun CachedDailySchedule.matches(request: PrayerScheduleRequest): Boolean =
    schemaVersion == PrayerScheduleConfiguration.SCHEMA_VERSION &&
        date == request.date &&
        configurationId == PrayerScheduleConfiguration.id(request) &&
        profile == request.profile &&
        timeZoneId == request.location.timeZoneId &&
        latitude == request.location.latitude &&
        longitude == request.location.longitude

/**
 * The cached complete schedules, as a port.
 *
 * [observe] is what makes the UI react: the unified repository collects it and re-emits as soon as a
 * synchronisation stores a new schedule, so Home, the timetable, Ramadan, the widget and the
 * reminders all move to the API schedule together, without any screen polling.
 */
interface PrayerScheduleCache {

    /** Emits the stored record, or `null` when none is usable. Re-emits on every write. */
    fun observe(): Flow<CachedDailySchedule?>

    /** Reads the stored record once, or `null`. */
    suspend fun read(): CachedDailySchedule?

    /** Replaces the stored record atomically. */
    suspend fun write(record: CachedDailySchedule)

    /** Removes the stored record. Never called because a *request* failed. */
    suspend fun clear()
}

/**
 * The daily attempt record, as a port.
 *
 * Kept separate from the schedule so recording an attempt cannot overwrite a valid cached schedule,
 * and a cached schedule can be invalidated without forgetting that today's request already ran.
 */
interface DailySyncStateStore {

    suspend fun readState(): DailySyncState?

    suspend fun writeState(state: DailySyncState)
}
