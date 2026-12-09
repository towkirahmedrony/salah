package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.model.AsrCalculationMethod
import io.github.towkirahmedrony.salah.core.model.LocationInfo
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationMethod
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Pins the AlAdhan endpoint contract: the documented path, the four query parameters, the user's own
 * coordinates and the calculation method and madhab the app already has configured.
 */
class AlAdhanEndpointTest {

    private val location: LocationInfo = checkNotNull(
        LocationInfo.create("Dhaka", 23.8103, 90.4125, "Asia/Dhaka"),
    )
    private val profile: PrayerCalculationProfile = PrayerCalculationProfile.DEFAULT_KARACHI_HANAFI
    private val request = PrayerScheduleRequest(
        date = LocalDate.of(2026, 12, 9),
        location = location,
        profile = profile,
    )

    @Test
    fun `builds the documented daily timings url from the configured request`() {
        assertEquals(
            "https://api.aladhan.com/v1/timings/09-12-2026" +
                "?latitude=23.810300&longitude=90.412500&method=1&school=1",
            AlAdhanEndpoint.timingUrl(request),
        )
    }

    @Test
    fun `pads a single digit day and month`() {
        assertEquals(
            "02-01-2026",
            AlAdhanEndpoint.datePath(LocalDate.of(2026, 1, 2)),
        )
    }

    @Test
    fun `keeps the sign of a western or southern coordinate`() {
        val western = checkNotNull(
            LocationInfo.create("Quito", -0.1807, -78.4678, "America/Guayaquil"),
        )
        val url = AlAdhanEndpoint.timingUrl(
            request.copy(location = western),
        )

        assertEquals(true, url.contains("latitude=-0.180700"))
        assertEquals(true, url.contains("longitude=-78.467800"))
    }

    @Test
    fun `maps every supported calculation method to its AlAdhan number`() {
        val expected = mapOf(
            PrayerCalculationMethod.KARACHI to 1,
            PrayerCalculationMethod.NORTH_AMERICA to 2,
            PrayerCalculationMethod.MUSLIM_WORLD_LEAGUE to 3,
            PrayerCalculationMethod.UMM_AL_QURA to 4,
            PrayerCalculationMethod.EGYPTIAN to 5,
            PrayerCalculationMethod.KUWAIT to 9,
            PrayerCalculationMethod.QATAR to 10,
            PrayerCalculationMethod.SINGAPORE to 11,
            PrayerCalculationMethod.TURKEY to 13,
            PrayerCalculationMethod.MOON_SIGHTING_COMMITTEE to 15,
            PrayerCalculationMethod.DUBAI to 16,
        )

        expected.forEach { (method, number) ->
            assertEquals(method.name, number, AlAdhanEndpoint.methodNumber(method))
        }
        // Exhaustive: every method the app can select has an explicit number.
        assertEquals(PrayerCalculationMethod.entries.toSet(), expected.keys)
    }

    @Test
    fun `maps the Asr convention to the school parameter`() {
        assertEquals(0, AlAdhanEndpoint.schoolNumber(AsrCalculationMethod.STANDARD))
        assertEquals(1, AlAdhanEndpoint.schoolNumber(AsrCalculationMethod.HANAFI))
    }
}
