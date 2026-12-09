package io.github.towkirahmedrony.salah.data.prayer.cache

import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedWindowKind
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleConfiguration
import io.github.towkirahmedrony.salah.core.model.AsrCalculationMethod
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.DailySyncOutcome
import io.github.towkirahmedrony.salah.core.model.DailySyncState
import io.github.towkirahmedrony.salah.core.model.HighLatitudeRule
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationMethod
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerTimeEntry
import io.github.towkirahmedrony.salah.core.model.ProhibitedBoundary
import io.github.towkirahmedrony.salah.core.model.ProviderTimings
import io.github.towkirahmedrony.salah.core.model.ScheduleBoundaries
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import io.github.towkirahmedrony.salah.core.model.SolarEventEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * The on-disk form of the complete daily schedule and the daily sync state.
 *
 * **Why a line format rather than JSON.** Salah already contains a small, total JSON *reader* for
 * the Supabase publication path but no writer, and adding a serializer dependency for one record
 * would be a library earning nothing. The record is a flat map of scalars, so `key=value` lines are
 * exact, human-inspectable and round-trip without a schema library. The version field is the
 * contract: any other version is ignored rather than interpreted, which is what lets a future
 * change alter the format safely.
 *
 * **Total on read.** Any defect — a missing field, an unparsable date, a bad enum name, an
 * unfinished escape — yields `null`, and the caller treats that as "no cache". A corrupt record can
 * therefore never break the prayer schedule; the local calculation simply takes over.
 *
 * **What is stored.** Every direct time of the day, the provider's extra astronomical times, every
 * derived Islamic boundary, and the metadata needed to decide whether the record still applies
 * (schema, date, configuration fingerprint, coordinates, zone, profile, fetch timestamp).
 */
internal object StoredScheduleCodec {

    private const val SCHEMA: Int = PrayerScheduleConfiguration.SCHEMA_VERSION

    // Encoding -----------------------------------------------------------------

    fun encodeSchedule(record: CachedDailySchedule): String = buildString {
        line("schema", record.schemaVersion.toString())
        line("date", record.date.toString())
        line("config", record.configurationId)
        line("label", record.locationLabel)
        line("lat", record.latitude.toString())
        line("lon", record.longitude.toString())
        line("zone", record.timeZoneId)
        line("method", record.profile.method.name)
        line("asr", record.profile.asrMethod.name)
        line("highLat", record.profile.highLatitudeRule.name)
        record.profile.adjustmentsMinutes
            .filterValues { it != 0 }
            .toSortedMap()
            .forEach { (prayer, minutes) ->
                line("adjustment.${prayer.name}", minutes.toString())
            }
        record.prayers.forEach { entry ->
            line("prayer.${entry.prayer.name}", entry.time.toString())
        }
        record.solarEvents.forEach { entry ->
            line("solar.${entry.event.name}", entry.time.toString())
        }
        line("provider.midnight", record.providerTimings.midnight?.toString())
        line("provider.imsak", record.providerTimings.imsak?.toString())
        line("provider.firstThird", record.providerTimings.firstThirdStartsAt?.toString())
        line("provider.lastThird", record.providerTimings.lastThirdStartsAt?.toString())
        line("boundary.solarMidnight", record.boundaries.solarMidnight?.toString())
        line("boundary.islamicMidnight", record.boundaries.islamicMidnight?.toString())
        line("boundary.lastThird", record.boundaries.lastThirdStartsAt?.toString())
        line("boundary.ishraq", record.boundaries.ishraqStartsAt?.toString())
        line("boundary.duha.start", record.boundaries.duhaStartsAt?.toString())
        line("boundary.duha.end", record.boundaries.duhaEndsAt?.toString())
        line("boundary.awwabin.start", record.boundaries.awwabinStartsAt?.toString())
        line("boundary.awwabin.end", record.boundaries.awwabinEndsAt?.toString())
        line("boundary.tahajjud.start", record.boundaries.tahajjudStartsAt?.toString())
        line("boundary.tahajjud.end", record.boundaries.tahajjudEndsAt?.toString())
        record.boundaries.prohibited.forEach { window ->
            line("prohibited.${window.kind.name}.start", window.startsAt.toString())
            line("prohibited.${window.kind.name}.end", window.endsAt.toString())
        }
        line("fetchedAt", record.fetchedAt.toString())
    }

    fun encodeSyncState(state: DailySyncState): String = buildString {
        line("schema", SCHEMA.toString())
        line("lastAttemptDate", state.lastAttemptDate?.toString())
        line("lastAttemptConfig", state.lastAttemptConfigurationId)
        line("lastAttemptAt", state.lastAttemptAt?.toString())
        line("lastSuccessDate", state.lastSuccessDate?.toString())
        line("lastSuccessConfig", state.lastSuccessConfigurationId)
        line("lastSuccessAt", state.lastSuccessAt?.toString())
        line("outcome", state.outcome.name)
        line("detail", state.detail)
    }

    // Decoding -----------------------------------------------------------------

    fun decodeSchedule(text: String): CachedDailySchedule? = try {
        decodeScheduleStrict(parse(text))
    } catch (error: RuntimeException) {
        null
    }

    fun decodeSyncState(text: String): DailySyncState? = try {
        decodeSyncStateStrict(parse(text))
    } catch (error: RuntimeException) {
        null
    }

    private fun decodeScheduleStrict(fields: Map<String, String>): CachedDailySchedule {
        require(fields.required("schema").toInt() == SCHEMA) {
            "Unknown cache schema."
        }
        val profile = PrayerCalculationProfile(
            method = PrayerCalculationMethod.valueOf(fields.required("method")),
            asrMethod = AsrCalculationMethod.valueOf(fields.required("asr")),
            highLatitudeRule = HighLatitudeRule.valueOf(fields.required("highLat")),
            adjustmentsMinutes = fields.adjustments(),
        )
        val prayers = PrayerName.entries.map { prayer ->
            PrayerTimeEntry(
                prayer = prayer,
                time = ZonedDateTime.parse(fields.required("prayer.${prayer.name}")),
                adjustmentMinutes = profile.adjustmentFor(prayer),
            )
        }
        val solarEvents = SolarEvent.entries.map { event ->
            SolarEventEntry(
                event = event,
                time = ZonedDateTime.parse(fields.required("solar.${event.name}")),
            )
        }

        return CachedDailySchedule(
            schemaVersion = fields.required("schema").toInt(),
            date = LocalDate.parse(fields.required("date")),
            configurationId = fields.required("config"),
            locationLabel = fields.required("label"),
            latitude = fields.required("lat").toDouble(),
            longitude = fields.required("lon").toDouble(),
            timeZoneId = fields.required("zone"),
            profile = profile,
            prayers = prayers,
            solarEvents = solarEvents,
            providerTimings = ProviderTimings(
                midnight = fields.optionalZoned("provider.midnight"),
                imsak = fields.optionalZoned("provider.imsak"),
                firstThirdStartsAt = fields.optionalZoned("provider.firstThird"),
                lastThirdStartsAt = fields.optionalZoned("provider.lastThird"),
            ),
            boundaries = ScheduleBoundaries(
                solarMidnight = fields.optionalZoned("boundary.solarMidnight"),
                islamicMidnight = fields.optionalZoned("boundary.islamicMidnight"),
                lastThirdStartsAt = fields.optionalZoned("boundary.lastThird"),
                ishraqStartsAt = fields.optionalZoned("boundary.ishraq"),
                duhaStartsAt = fields.optionalZoned("boundary.duha.start"),
                duhaEndsAt = fields.optionalZoned("boundary.duha.end"),
                awwabinStartsAt = fields.optionalZoned("boundary.awwabin.start"),
                awwabinEndsAt = fields.optionalZoned("boundary.awwabin.end"),
                tahajjudStartsAt = fields.optionalZoned("boundary.tahajjud.start"),
                tahajjudEndsAt = fields.optionalZoned("boundary.tahajjud.end"),
                prohibited = fields.prohibitedBoundaries(),
            ),
            fetchedAt = Instant.parse(fields.required("fetchedAt")),
        )
    }

    private fun decodeSyncStateStrict(fields: Map<String, String>): DailySyncState {
        require(fields.required("schema").toInt() == SCHEMA) {
            "Unknown sync-state schema."
        }
        return DailySyncState(
            lastAttemptDate = fields.optionalDate("lastAttemptDate"),
            lastAttemptConfigurationId = fields["lastAttemptConfig"],
            lastAttemptAt = fields.optionalInstant("lastAttemptAt"),
            lastSuccessDate = fields.optionalDate("lastSuccessDate"),
            lastSuccessConfigurationId = fields["lastSuccessConfig"],
            lastSuccessAt = fields.optionalInstant("lastSuccessAt"),
            outcome = fields["outcome"]
                ?.let { name -> DailySyncOutcome.entries.firstOrNull { it.name == name } }
                ?: DailySyncOutcome.NEVER,
            detail = fields["detail"],
        )
    }

    /** Rebuilds every recorded window; a half-written window is corruption, not a shorter list. */
    private fun Map<String, String>.prohibitedBoundaries(): List<ProhibitedBoundary> =
        ProhibitedWindowKind.entries.mapNotNull { kind ->
            val start = optionalZoned("prohibited.${kind.name}.start")
            val end = optionalZoned("prohibited.${kind.name}.end")
            when {
                start == null && end == null -> null
                start == null || end == null -> throw IllegalArgumentException(
                    "A prohibited window was recorded with only one boundary.",
                )

                else -> ProhibitedBoundary(kind = kind, startsAt = start, endsAt = end)
            }
        }

    private fun Map<String, String>.adjustments(): Map<PrayerName, Int> = buildMap {
        PrayerName.entries.forEach { prayer ->
            val minutes = this@adjustments["adjustment.${prayer.name}"]?.toInt() ?: return@forEach
            if (minutes != 0) put(prayer, minutes)
        }
    }

    private fun Map<String, String>.optionalZoned(key: String): ZonedDateTime? =
        this[key]?.let(ZonedDateTime::parse)

    private fun Map<String, String>.optionalDate(key: String): LocalDate? =
        this[key]?.let(LocalDate::parse)

    private fun Map<String, String>.optionalInstant(key: String): Instant? =
        this[key]?.let(Instant::parse)

    private fun Map<String, String>.required(key: String): String = getValue(key)

    // Field format -------------------------------------------------------------

    private fun parse(text: String): Map<String, String> {
        val fields = LinkedHashMap<String, String>()
        text.lineSequence().forEach { raw ->
            if (raw.isBlank()) return@forEach
            val separator = raw.indexOf('=')
            require(separator > 0) { "Malformed field." }
            fields[raw.substring(0, separator)] = unescape(raw.substring(separator + 1))
        }
        return fields
    }

    private fun StringBuilder.line(key: String, value: String?) {
        if (value == null) return
        append(key).append('=').append(escape(value)).append('\n')
    }

    /** `=`, line breaks and the escape character itself are the only characters that need escaping. */
    private fun escape(value: String): String = buildString {
        value.forEach { character ->
            when (character) {
                '\\' -> append("\\\\")
                '=' -> append("\\e")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(character)
            }
        }
    }

    private fun unescape(value: String): String {
        val builder = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val character = value[index++]
            if (character != '\\') {
                builder.append(character)
                continue
            }
            require(index < value.length) { "A field ended with an unfinished escape." }
            when (val escape = value[index++]) {
                '\\' -> builder.append('\\')
                'e' -> builder.append('=')
                'n' -> builder.append('\n')
                'r' -> builder.append('\r')
                else -> throw IllegalArgumentException("Unknown escape.")
            }
        }
        return builder.toString()
    }
}
