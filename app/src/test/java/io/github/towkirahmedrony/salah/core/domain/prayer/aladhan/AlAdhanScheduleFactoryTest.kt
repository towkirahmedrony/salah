package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.model.AsrCalculationMethod
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.LocationInfo
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationMethod
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerTimeEntry
import io.github.towkirahmedrony.salah.core.model.ProviderTimings
import io.github.towkirahmedrony.salah.core.model.ScheduleBoundaries
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import io.github.towkirahmedrony.salah.core.model.SolarEventEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Pins how a validated response becomes a Salah schedule, and that nothing is invented on the way. */
class AlAdhanScheduleFactoryTest {

    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    private val date: LocalDate = LocalDate.of(2026, 12, 9)
    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-09T01:00:00Z"), zone)
    private val location: LocationInfo = checkNotNull(
        LocationInfo.create("Dhaka", 23.8103, 90.4125, "Asia/Dhaka"),
    )
    private val profile = PrayerCalculationProfile(
        method = PrayerCalculationMethod.KARACHI,
        asrMethod = AsrCalculationMethod.HANAFI,
        adjustmentsMinutes = mapOf(PrayerName.FAJR to 2, PrayerName.DHUHR to -1),
    )
    private val request = PrayerScheduleRequest(date = date, location = location, profile = profile)

    private val timings = AlAdhanDailyTimings(
        date = date,
        fajr = LocalTime.of(5, 12),
        sunrise = LocalTime.of(6, 28),
        dhuhr = LocalTime.of(11, 46),
        asr = LocalTime.of(15, 5),
        maghrib = LocalTime.of(17, 20),
        isha = LocalTime.of(18, 38),
        sunset = LocalTime.of(17, 16),
        midnight = LocalTime.of(23, 44),
        lastThird = LocalTime.of(1, 49),
    )

    private val solarNoon = date.atTime(11, 45).atZone(zone)

    @Test
    fun `maps every prayer and solar event onto the request's date and zone`() {
        val schedule = AlAdhanScheduleFactory(clock).build(request, timings, solarNoon)

        assertEquals(date, schedule.date)
        assertEquals(location, schedule.location)
        assertEquals(profile, schedule.profile)
        assertEquals(clock.instant(), schedule.generatedAt)
        assertEquals(5, schedule.prayers.size)
        assertEquals(3, schedule.solarEvents.size)
        assertEquals(date.atTime(17, 20).atZone(zone), schedule.timeOf(PrayerName.MAGHRIB))
        assertEquals(date.atTime(18, 38).atZone(zone), schedule.timeOf(PrayerName.ISHA))
        assertEquals(date.atTime(6, 28).atZone(zone), schedule.timeOf(SolarEvent.SUNRISE))
        assertEquals(date.atTime(17, 16).atZone(zone), schedule.timeOf(SolarEvent.SUNSET))
        assertEquals(solarNoon, schedule.timeOf(SolarEvent.SOLAR_NOON))
    }

    @Test
    fun `applies the user's manual corrections exactly once and records them`() {
        val schedule = AlAdhanScheduleFactory(clock).build(request, timings, solarNoon)

        assertEquals(date.atTime(5, 14).atZone(zone), schedule.timeOf(PrayerName.FAJR))
        assertEquals(date.atTime(11, 45).atZone(zone), schedule.timeOf(PrayerName.DHUHR))
        assertEquals(2, schedule.prayers.first { it.prayer == PrayerName.FAJR }.adjustmentMinutes)
        assertEquals(-1, schedule.prayers.first { it.prayer == PrayerName.DHUHR }.adjustmentMinutes)
        assertEquals(0, schedule.prayers.first { it.prayer == PrayerName.ASR }.adjustmentMinutes)
    }

    @Test
    fun `never moves a solar event with a prayer correction`() {
        val schedule = AlAdhanScheduleFactory(clock).build(request, timings, solarNoon)

        assertEquals(date.atTime(6, 28).atZone(zone), schedule.timeOf(SolarEvent.SUNRISE))
        assertEquals(date.atTime(17, 16).atZone(zone), schedule.timeOf(SolarEvent.SUNSET))
        assertEquals(solarNoon, schedule.timeOf(SolarEvent.SOLAR_NOON))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `refuses to build a schedule for a different date`() {
        AlAdhanScheduleFactory(clock).build(
            request = request,
            timings = timings.copy(date = date.minusDays(1)),
            solarNoon = solarNoon,
        )
    }

    @Test
    fun `the cached record rehydrates the provider's times with the request's own location`() {
        val schedule = AlAdhanScheduleFactory(clock).build(request, timings, solarNoon)
        val record = CachedDailySchedule(
            schemaVersion = PrayerScheduleConfiguration.SCHEMA_VERSION,
            date = date,
            configurationId = PrayerScheduleConfiguration.id(request),
            locationLabel = location.label,
            latitude = location.latitude,
            longitude = location.longitude,
            timeZoneId = location.timeZoneId,
            profile = profile,
            prayers = schedule.prayers,
            solarEvents = schedule.solarEvents,
            providerTimings = ProviderTimings(),
            boundaries = ScheduleBoundaries(),
            fetchedAt = clock.instant(),
        )

        val restored = record.toPrayerSchedule(location)

        assertEquals(schedule.prayers, restored.prayers)
        assertEquals(schedule.solarEvents, restored.solarEvents)
        assertEquals(location, restored.location)
        assertEquals(profile, restored.profile)
        assertEquals(clock.instant(), restored.generatedAt)
    }

    @Test
    fun `the cached prayer entries keep their recorded correction`() {
        val schedule = AlAdhanScheduleFactory(clock).build(request, timings, solarNoon)
        val entry = schedule.prayers.first { it.prayer == PrayerName.FAJR }

        assertEquals(
            PrayerTimeEntry(PrayerName.FAJR, date.atTime(5, 14).atZone(zone), 2),
            entry,
        )
        assertEquals(
            SolarEventEntry(SolarEvent.SUNSET, date.atTime(17, 16).atZone(zone)),
            schedule.solarEvents.first { it.event == SolarEvent.SUNSET },
        )
    }
}
