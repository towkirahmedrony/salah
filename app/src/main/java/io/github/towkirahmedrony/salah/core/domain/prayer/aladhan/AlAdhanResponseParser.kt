package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.dataset.remote.JsonReader
import io.github.towkirahmedrony.salah.core.domain.dataset.remote.JsonValue
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * The timings AlAdhan returned for one day, parsed but not yet mapped to a schedule.
 *
 * Every field is a **local clock time at the requested location**, which is how the API answers.
 * They are combined with the request's date and zone by [AlAdhanScheduleFactory]; a clock time is
 * never interpreted in the device's zone.
 *
 * The optional fields are the ones Salah records without using as its own boundaries — see
 * `ProviderTimings`.
 */
data class AlAdhanDailyTimings(
    val date: LocalDate,
    val fajr: LocalTime,
    val sunrise: LocalTime,
    val dhuhr: LocalTime,
    val asr: LocalTime,
    val maghrib: LocalTime,
    val isha: LocalTime,
    val sunset: LocalTime,
    val midnight: LocalTime? = null,
    val imsak: LocalTime? = null,
    val firstThird: LocalTime? = null,
    val lastThird: LocalTime? = null,
    val timeZoneId: String? = null,
)

/** Why a response was refused. Each code names a distinct defect, so none is summarised away. */
enum class AlAdhanRejection {
    /** The body is not one JSON document. */
    INVALID_JSON,

    /** The document reported a provider-side failure (`code` other than 200). */
    PROVIDER_ERROR,

    /** `data`, `data.timings` or a required timing field is absent. */
    MISSING_FIELD,

    /** A field is present but is not an `HH:mm` clock time. */
    INVALID_TIME,

    /** The response described a different civil date than the one requested. */
    WRONG_DATE,

    /** The response declared a different IANA zone than the configured location's. */
    TIMEZONE_MISMATCH,
}

/** The outcome of parsing one response body. */
sealed interface AlAdhanParseResult {

    data class Success(val timings: AlAdhanDailyTimings) : AlAdhanParseResult

    data class Rejected(val reason: AlAdhanRejection, val detail: String) : AlAdhanParseResult
}

/**
 * Parses an AlAdhan `timings` response and refuses anything Salah cannot stand behind.
 *
 * **Total, never throwing.** Every malformed input becomes an [AlAdhanParseResult.Rejected] value,
 * because the body arrives over a network from a service this app does not control and "the response
 * was invalid" must be an ordinary outcome of a background job, not an exception.
 *
 * **What is required.** `code = 200`, a `data.timings` object, the five prayers, sunrise and sunset,
 * each in `HH:mm` form (AlAdhan also suffixes a zone abbreviation in parentheses, which is
 * accepted and ignored), and a `data.date.gregorian.date` equal to the requested local date. A wrong
 * date is refused rather than reinterpreted: showing yesterday's times as today's is the one error a
 * timetable must never make.
 *
 * **The declared zone.** AlAdhan echoes the location's IANA zone in `meta.timezone`. When it is
 * present it is compared with the configured zone, and a mismatch is refused, so a response cannot
 * move the times into a different civil day through a zone the app did not ask for. A response that
 * omits the field is accepted, since the app itself does all conversions in the configured zone.
 */
class AlAdhanResponseParser {

    fun parse(
        body: String,
        expectedDate: LocalDate,
        expectedZone: ZoneId? = null,
    ): AlAdhanParseResult {
        val root = JsonReader.parse(body)
            ?: return AlAdhanParseResult.Rejected(
                AlAdhanRejection.INVALID_JSON,
                "The response body is not a single JSON document.",
            )

        val code = root.intOrNull("code")
        if (code != null && code != OK_CODE) {
            val status = root.stringOrNull("status")
            return AlAdhanParseResult.Rejected(
                AlAdhanRejection.PROVIDER_ERROR,
                "The provider answered code $code${status?.let { " ($it)" }.orEmpty()}.",
            )
        }

        val data = root.child("data")
            ?: return missing("data")
        val timings = data.child("timings")
            ?: return missing("data.timings")

        val responseDate = data.child("date")
            ?.child("gregorian")
            ?.stringOrNull("date")
            ?: return missing("data.date.gregorian.date")

        val parsedDate = try {
            LocalDate.parse(responseDate.trim(), DATE_FORMAT)
        } catch (error: DateTimeParseException) {
            return AlAdhanParseResult.Rejected(
                AlAdhanRejection.WRONG_DATE,
                "The response date '$responseDate' is not a dd-MM-yyyy date.",
            )
        }
        if (parsedDate != expectedDate) {
            return AlAdhanParseResult.Rejected(
                AlAdhanRejection.WRONG_DATE,
                "The response describes $parsedDate, not the requested $expectedDate.",
            )
        }

        val declaredZone = data.child("meta")?.stringOrNull("timezone")
        if (expectedZone != null && declaredZone != null) {
            val zone = try {
                ZoneId.of(declaredZone.trim())
            } catch (error: DateTimeException) {
                null
            }
            if (zone != null && zone != expectedZone) {
                return AlAdhanParseResult.Rejected(
                    AlAdhanRejection.TIMEZONE_MISMATCH,
                    "The response is expressed in $declaredZone, not the configured $expectedZone.",
                )
            }
        }

        val required = mutableMapOf<String, LocalTime>()
        for (name in REQUIRED_FIELDS) {
            when (val read = readTime(timings, name)) {
                is TimeRead.Missing -> return missing("data.timings.$name")
                is TimeRead.Invalid -> return AlAdhanParseResult.Rejected(
                    AlAdhanRejection.INVALID_TIME,
                    "data.timings.$name is not an HH:mm clock time.",
                )

                is TimeRead.Value -> required[name] = read.time
            }
        }

        return AlAdhanParseResult.Success(
            AlAdhanDailyTimings(
                date = parsedDate,
                fajr = required.getValue(FAJR),
                sunrise = required.getValue(SUNRISE),
                dhuhr = required.getValue(DHUHR),
                asr = required.getValue(ASR),
                maghrib = required.getValue(MAGHRIB),
                isha = required.getValue(ISHA),
                sunset = required.getValue(SUNSET),
                midnight = optionalTime(timings, MIDNIGHT),
                imsak = optionalTime(timings, IMSAK),
                firstThird = optionalTime(timings, FIRST_THIRD),
                lastThird = optionalTime(timings, LAST_THIRD),
                timeZoneId = declaredZone?.trim()?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    private fun missing(field: String): AlAdhanParseResult.Rejected =
        AlAdhanParseResult.Rejected(AlAdhanRejection.MISSING_FIELD, "The response has no $field.")

    /** Reads a required or optional field, distinguishing "absent" from "present but malformed". */
    private fun readTime(timings: JsonValue, name: String): TimeRead {
        val raw = timings.stringOrNull(name) ?: return TimeRead.Missing
        val match = CLOCK_TIME.matchEntire(raw.trim()) ?: return TimeRead.Invalid
        val hour = match.groupValues[1].toIntOrNull() ?: return TimeRead.Invalid
        val minute = match.groupValues[2].toIntOrNull() ?: return TimeRead.Invalid
        if (hour > MAX_HOUR || minute > MAX_MINUTE) return TimeRead.Invalid
        return TimeRead.Value(LocalTime.of(hour, minute))
    }

    /** An optional field: absent or malformed both read as "not provided", never as an error. */
    private fun optionalTime(timings: JsonValue, name: String): LocalTime? =
        (readTime(timings, name) as? TimeRead.Value)?.time

    private sealed interface TimeRead {
        data class Value(val time: LocalTime) : TimeRead

        data object Missing : TimeRead

        data object Invalid : TimeRead
    }

    private companion object {
        const val OK_CODE = 200
        const val MAX_HOUR = 23
        const val MAX_MINUTE = 59

        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ROOT)

        /**
         * `HH:mm`, optionally followed by the zone abbreviation AlAdhan appends in parentheses.
         *
         * The abbreviation is ignored on purpose: the request is made for a configured IANA zone and
         * every conversion uses that zone, so trusting a three-letter abbreviation would introduce a
         * second, ambiguous source of truth.
         */
        val CLOCK_TIME = Regex("""^(\d{1,2}):(\d{2})(?:\s*\([^)]*\))?$""")

        // AlAdhan capitalises its field names exactly like this.
        const val FAJR = "Fajr"
        const val SUNRISE = "Sunrise"
        const val DHUHR = "Dhuhr"
        const val ASR = "Asr"
        const val MAGHRIB = "Maghrib"
        const val ISHA = "Isha"
        const val SUNSET = "Sunset"
        const val MIDNIGHT = "Midnight"
        const val IMSAK = "Imsak"
        const val FIRST_THIRD = "Firstthird"
        const val LAST_THIRD = "Lastthird"

        val REQUIRED_FIELDS = listOf(FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA, SUNSET)
    }
}
