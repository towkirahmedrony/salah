package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedWindowKind
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerSchedule
import io.github.towkirahmedrony.salah.core.model.ScheduleBoundaries
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * One value that differs between the local and the API schedule.
 *
 * [local] or [remote] may be `null` when one schedule states the boundary and the other cannot.
 * A missing derived boundary on one side is a real difference, not an omission: it means the two
 * schedules do not describe the same day.
 */
data class ScheduleDifference(
    val field: String,
    val local: ZonedDateTime?,
    val remote: ZonedDateTime?,
)

/** The outcome of comparing two complete schedules. */
data class ScheduleComparisonResult(
    val differences: List<ScheduleDifference>,
    /** How many values were compared, whether or not they differed. */
    val comparedFields: Int,
) {
    val matches: Boolean get() = differences.isEmpty()
}

/**
 * Compares two complete daily schedules, not five prayer times.
 *
 * Both sides are reduced to the *same* set of fields first — the five prayers, sunrise, the transit,
 * sunset, the three prohibited windows, solar midnight, Islamic midnight, the last third, Ishraq,
 * Duha, Awwabin and Tahajjud — and then compared **minute for minute**. A difference of seconds
 * between two engines that round differently is not a difference a timetable can show, so only the
 * minute matters.
 *
 * Both sides must already describe the same date, coordinates, zone, method, madhab, offsets and
 * calculation conventions; the synchroniser is responsible for that, and only compares a local
 * schedule with an API schedule built from the same request.
 *
 * The comparison never decides anything except "do these agree?". Adopting one side over the other
 * is the synchroniser's policy.
 */
class PrayerScheduleComparison {

    fun compare(
        local: PrayerSchedule,
        localBoundaries: ScheduleBoundaries,
        remote: PrayerSchedule,
        remoteBoundaries: ScheduleBoundaries,
    ): ScheduleComparisonResult {
        val localValues = valuesOf(local, localBoundaries)
        val remoteValues = valuesOf(remote, remoteBoundaries)
        val keys = (localValues.keys + remoteValues.keys).sorted()

        val differences = keys.mapNotNull { key ->
            val localTime = localValues[key]
            val remoteTime = remoteValues[key]
            if (sameMinute(localTime, remoteTime)) {
                null
            } else {
                ScheduleDifference(field = key, local = localTime, remote = remoteTime)
            }
        }

        return ScheduleComparisonResult(differences = differences, comparedFields = keys.size)
    }

    /** Every comparable value of one schedule, keyed by a stable field name. */
    private fun valuesOf(
        schedule: PrayerSchedule,
        boundaries: ScheduleBoundaries,
    ): Map<String, ZonedDateTime?> = buildMap {
        PrayerName.entries.forEach { prayer ->
            put("prayer.${prayer.name.lowercase()}", schedule.timeOf(prayer))
        }
        SolarEvent.entries.forEach { event ->
            put("solar.${event.name.lowercase()}", schedule.timeOf(event))
        }

        put("solarMidnight", boundaries.solarMidnight)
        put("islamicMidnight", boundaries.islamicMidnight)
        put("lastThird", boundaries.lastThirdStartsAt)
        put("ishraq", boundaries.ishraqStartsAt)
        put("duha.start", boundaries.duhaStartsAt)
        put("duha.end", boundaries.duhaEndsAt)
        put("awwabin.start", boundaries.awwabinStartsAt)
        put("awwabin.end", boundaries.awwabinEndsAt)
        put("tahajjud.start", boundaries.tahajjudStartsAt)
        put("tahajjud.end", boundaries.tahajjudEndsAt)

        ProhibitedWindowKind.entries.forEach { kind ->
            val window = boundaries.prohibitedWindow(kind)
            put("prohibited.${kind.name.lowercase()}.start", window?.startsAt)
            put("prohibited.${kind.name.lowercase()}.end", window?.endsAt)
        }
    }

    /**
     * Minute-level equality.
     *
     * Both instants are truncated to the minute in their own zone and compared as instants. Two
     * `null`s are equal; one `null` is not equal to any time.
     */
    private fun sameMinute(first: ZonedDateTime?, second: ZonedDateTime?): Boolean = when {
        first == null && second == null -> true
        first == null || second == null -> false
        else -> first.truncatedTo(ChronoUnit.MINUTES).toInstant() ==
            second.truncatedTo(ChronoUnit.MINUTES).toInstant()
    }
}
