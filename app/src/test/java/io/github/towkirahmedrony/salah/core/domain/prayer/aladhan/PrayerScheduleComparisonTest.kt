package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedWindowKind
import io.github.towkirahmedrony.salah.core.model.LocationInfo
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerSchedule
import io.github.towkirahmedrony.salah.core.model.PrayerTimeEntry
import io.github.towkirahmedrony.salah.core.model.ProhibitedBoundary
import io.github.towkirahmedrony.salah.core.model.ScheduleBoundaries
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import io.github.towkirahmedrony.salah.core.model.SolarEventEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pins the comparison used to decide whether an API schedule differs from the local one: every
 * supported value is compared, at minute resolution, and a missing derived boundary counts as a
 * difference rather than as agreement.
 */
class PrayerScheduleComparisonTest {

    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-09T01:00:00Z"), zone)
    private val date: LocalDate = LocalDate.of(2026, 12, 9)
    private val location: LocationInfo = checkNotNull(
        LocationInfo.create("Dhaka", 23.8103, 90.4125, "Asia/Dhaka"),
    )
    private val profile = PrayerCalculationProfile.DEFAULT_KARACHI_HANAFI

    private fun schedule(asr: LocalTime = LocalTime.of(15, 5)): PrayerSchedule = PrayerSchedule(
        date = date,
        location = location,
        profile = profile,
        prayers = listOf(
            PrayerTimeEntry(PrayerName.FAJR, date.atTime(5, 12).atZone(zone)),
            PrayerTimeEntry(PrayerName.DHUHR, date.atTime(11, 46).atZone(zone)),
            PrayerTimeEntry(PrayerName.ASR, date.atTime(asr).atZone(zone)),
            PrayerTimeEntry(PrayerName.MAGHRIB, date.atTime(17, 20).atZone(zone)),
            PrayerTimeEntry(PrayerName.ISHA, date.atTime(18, 38).atZone(zone)),
        ),
        solarEvents = listOf(
            SolarEventEntry(SolarEvent.SUNRISE, date.atTime(6, 28).atZone(zone)),
            SolarEventEntry(SolarEvent.SOLAR_NOON, date.atTime(11, 45).atZone(zone)),
            SolarEventEntry(SolarEvent.SUNSET, date.atTime(17, 16).atZone(zone)),
        ),
        generatedAt = clock.instant(),
    )

    private fun boundaries(
        sunriseWindowEnd: LocalTime = LocalTime.of(6, 48),
    ): ScheduleBoundaries = ScheduleBoundaries(
        solarMidnight = date.atTime(23, 45).atZone(zone),
        islamicMidnight = date.plusDays(1).atTime(0, 44).atZone(zone),
        lastThirdStartsAt = date.plusDays(1).atTime(2, 39).atZone(zone),
        ishraqStartsAt = date.atTime(6, 48).atZone(zone),
        duhaStartsAt = date.atTime(6, 48).atZone(zone),
        duhaEndsAt = date.atTime(11, 41).atZone(zone),
        awwabinStartsAt = date.atTime(17, 20).atZone(zone),
        awwabinEndsAt = date.atTime(18, 38).atZone(zone),
        tahajjudStartsAt = date.atTime(18, 38).atZone(zone),
        tahajjudEndsAt = date.plusDays(1).atTime(5, 14).atZone(zone),
        prohibited = listOf(
            ProhibitedBoundary(
                ProhibitedWindowKind.SUNRISE_ASCENT,
                date.atTime(6, 28).atZone(zone),
                date.atTime(sunriseWindowEnd).atZone(zone),
            ),
            ProhibitedBoundary(
                ProhibitedWindowKind.ZENITH_DECLINE,
                date.atTime(11, 40).atZone(zone),
                date.atTime(11, 46).atZone(zone),
            ),
            ProhibitedBoundary(
                ProhibitedWindowKind.SUNSET_SETTING,
                date.atTime(16, 56).atZone(zone),
                date.atTime(17, 16).atZone(zone),
            ),
        ),
    )

    private val comparison = PrayerScheduleComparison()

    @Test
    fun `two identical complete schedules have no differences`() {
        val result = comparison.compare(schedule(), boundaries(), schedule(), boundaries())

        assertTrue(result.matches)
        // 5 prayers + 3 solar events + 10 astronomical/nafl boundaries + 3 prohibited windows x 2.
        assertEquals(24, result.comparedFields)
    }

    @Test
    fun `a one-minute prayer difference is reported by field`() {
        val result = comparison.compare(
            schedule(),
            boundaries(),
            schedule(asr = LocalTime.of(15, 6)),
            boundaries(),
        )

        assertEquals(1, result.differences.size)
        assertEquals("prayer.asr", result.differences.single().field)
        assertEquals(LocalTime.of(15, 5), result.differences.single().local?.toLocalTime())
        assertEquals(LocalTime.of(15, 6), result.differences.single().remote?.toLocalTime())
    }

    @Test
    fun `a sub-minute difference is not a timetable difference`() {
        val result = comparison.compare(
            schedule(),
            boundaries(),
            schedule(asr = LocalTime.of(15, 5).plusSeconds(30)),
            boundaries(),
        )

        assertTrue(result.matches)
    }

    @Test
    fun `a moved prohibited boundary is a difference`() {
        val result = comparison.compare(
            schedule(),
            boundaries(),
            schedule(),
            boundaries(sunriseWindowEnd = LocalTime.of(6, 50)),
        )

        assertEquals(1, result.differences.size)
        assertEquals("prohibited.sunrise_ascent.end", result.differences.single().field)
    }

    @Test
    fun `a derived boundary present on only one side is a difference`() {
        val remote = boundaries().copy(islamicMidnight = null)

        val result = comparison.compare(schedule(), boundaries(), schedule(), remote)

        assertEquals("islamicMidnight", result.differences.single().field)
    }

    @Test
    fun `a missing boundary on both sides agrees`() {
        val withoutNight = ScheduleBoundaries()

        val result = comparison.compare(
            schedule(),
            withoutNight,
            schedule(),
            withoutNight,
        )

        assertTrue(result.matches)
    }
}
