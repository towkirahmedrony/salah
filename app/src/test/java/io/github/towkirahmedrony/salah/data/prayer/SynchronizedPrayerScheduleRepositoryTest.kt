package io.github.towkirahmedrony.salah.data.prayer

import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleState
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleCache
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleConfiguration
import io.github.towkirahmedrony.salah.core.domain.repository.PrayerScheduleRepository
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.DataSourceInfo
import io.github.towkirahmedrony.salah.core.model.LocationInfo
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationMethod
import io.github.towkirahmedrony.salah.core.model.PrayerCalculationProfile
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerSchedule
import io.github.towkirahmedrony.salah.core.model.PrayerTimeEntry
import io.github.towkirahmedrony.salah.core.model.PrayerTimeSource
import io.github.towkirahmedrony.salah.core.model.ProviderTimings
import io.github.towkirahmedrony.salah.core.model.ScheduleBoundaries
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import io.github.towkirahmedrony.salah.core.model.SolarEventEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pins the unified provider: a matching validated API schedule is served to every consumer, an
 * absent, stale or differently configured record falls back to local calculation, and storing a new
 * schedule re-emits without the caller re-asking.
 */
class SynchronizedPrayerScheduleRepositoryTest {

    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    private val date: LocalDate = LocalDate.of(2026, 12, 9)
    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-09T01:00:00Z"), zone)
    private val location: LocationInfo = checkNotNull(
        LocationInfo.create("Dhaka", 23.8103, 90.4125, "Asia/Dhaka"),
    )
    private val profile: PrayerCalculationProfile = PrayerCalculationProfile.DEFAULT_KARACHI_HANAFI
    private val request = PrayerScheduleRequest(date = date, location = location, profile = profile)
    private val localOrigin = DataSourceInfo(
        source = PrayerTimeSource.LOCAL_CALCULATION,
        providerId = "local-adhan-kotlin",
        observedAt = clock.instant(),
        isAvailableOffline = true,
    )

    private fun schedule(fajr: LocalTime = LocalTime.of(5, 12)): PrayerSchedule = PrayerSchedule(
        date = date,
        location = location,
        profile = profile,
        prayers = listOf(
            PrayerTimeEntry(PrayerName.FAJR, date.atTime(fajr).atZone(zone)),
            PrayerTimeEntry(PrayerName.DHUHR, date.atTime(11, 46).atZone(zone)),
            PrayerTimeEntry(PrayerName.ASR, date.atTime(15, 5).atZone(zone)),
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

    private fun cached(
        schedule: PrayerSchedule = schedule(fajr = LocalTime.of(5, 14)),
        on: LocalDate = date,
        withProfile: PrayerCalculationProfile = profile,
    ): CachedDailySchedule = CachedDailySchedule(
        schemaVersion = PrayerScheduleConfiguration.SCHEMA_VERSION,
        date = on,
        configurationId = PrayerScheduleConfiguration.id(location, withProfile),
        locationLabel = location.label,
        latitude = location.latitude,
        longitude = location.longitude,
        timeZoneId = location.timeZoneId,
        profile = withProfile,
        prayers = schedule.prayers,
        solarEvents = schedule.solarEvents,
        providerTimings = ProviderTimings(),
        boundaries = ScheduleBoundaries(),
        fetchedAt = Instant.parse("2026-12-09T02:00:00Z"),
    )

    @Test
    fun `serves the validated API schedule for the exact request`() = runTest {
        val local = StubLocalScheduleRepository(
            PrayerScheduleState.Available(schedule(), localOrigin),
        )
        val cache = FakeCache(cached())
        val repository = SynchronizedPrayerScheduleRepository(local, cache, RecordingLogger())

        val state = repository.ensureSchedule(request).first()

        val available = state as PrayerScheduleState.Available
        assertEquals(PrayerTimeSource.REMOTE_API, available.origin.source)
        assertEquals("aladhan", available.origin.providerId)
        assertTrue(available.origin.isAvailableOffline)
        assertEquals(date.atTime(5, 14).atZone(zone), available.schedule.timeOf(PrayerName.FAJR))
        assertEquals(location, available.schedule.location)
        assertEquals(0, local.calls)
    }

    @Test
    fun `falls back to local calculation when nothing is cached`() = runTest {
        val local = StubLocalScheduleRepository(
            PrayerScheduleState.Available(schedule(), localOrigin),
        )
        val repository = SynchronizedPrayerScheduleRepository(local, FakeCache(), RecordingLogger())

        val state = repository.ensureSchedule(request).first()

        val available = state as PrayerScheduleState.Available
        assertEquals(PrayerTimeSource.LOCAL_CALCULATION, available.origin.source)
        assertEquals(date.atTime(5, 12).atZone(zone), available.schedule.timeOf(PrayerName.FAJR))
        assertEquals(1, local.calls)
    }

    @Test
    fun `ignores a cached schedule for another date`() = runTest {
        val local = StubLocalScheduleRepository(
            PrayerScheduleState.Available(schedule(), localOrigin),
        )
        val repository = SynchronizedPrayerScheduleRepository(
            local,
            FakeCache(cached(on = date.minusDays(1))),
            RecordingLogger(),
        )

        val available = repository.ensureSchedule(request).first() as PrayerScheduleState.Available

        assertEquals(PrayerTimeSource.LOCAL_CALCULATION, available.origin.source)
        assertEquals(1, local.calls)
    }

    @Test
    fun `ignores a cached schedule for another calculation profile`() = runTest {
        val otherProfile = profile.copy(method = PrayerCalculationMethod.NORTH_AMERICA)
        val local = StubLocalScheduleRepository(
            PrayerScheduleState.Available(schedule(), localOrigin),
        )
        val repository = SynchronizedPrayerScheduleRepository(
            local,
            FakeCache(cached(withProfile = otherProfile)),
            RecordingLogger(),
        )

        val available = repository.ensureSchedule(request).first() as PrayerScheduleState.Available

        assertEquals(PrayerTimeSource.LOCAL_CALCULATION, available.origin.source)
    }

    @Test
    fun `refresh returns the cached API schedule without recalculating`() = runTest {
        val local = StubLocalScheduleRepository(
            PrayerScheduleState.Available(schedule(), localOrigin),
        )
        val repository = SynchronizedPrayerScheduleRepository(local, FakeCache(cached()), RecordingLogger())

        val state = repository.refresh(request)

        assertEquals(
            PrayerTimeSource.REMOTE_API,
            (state as PrayerScheduleState.Available).origin.source,
        )
        assertEquals(0, local.calls)
    }

    @Test
    fun `reacts when a new schedule is stored, without being asked again`() = runTest {
        val local = StubLocalScheduleRepository(
            PrayerScheduleState.Available(schedule(), localOrigin),
        )
        val cache = FakeCache()
        val repository = SynchronizedPrayerScheduleRepository(local, cache, RecordingLogger())
        val emissions = mutableListOf<PrayerScheduleState>()

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.ensureSchedule(request).collect { emissions += it }
        }
        advanceUntilIdle()
        assertEquals(
            PrayerTimeSource.LOCAL_CALCULATION,
            (emissions.last() as PrayerScheduleState.Available).origin.source,
        )

        cache.state.value = cached()
        advanceUntilIdle()

        val latest = emissions.last() as PrayerScheduleState.Available
        assertEquals(PrayerTimeSource.REMOTE_API, latest.origin.source)
        assertEquals(date.atTime(5, 14).atZone(zone), latest.schedule.timeOf(PrayerName.FAJR))
    }

    private class StubLocalScheduleRepository(
        private val state: PrayerScheduleState,
    ) : PrayerScheduleRepository {
        var calls: Int = 0

        override fun ensureSchedule(request: PrayerScheduleRequest?): Flow<PrayerScheduleState> = flow {
            calls += 1
            emit(state)
        }

        override suspend fun refresh(request: PrayerScheduleRequest?): PrayerScheduleState {
            calls += 1
            return state
        }
    }

    private class FakeCache(initial: CachedDailySchedule? = null) : PrayerScheduleCache {
        val state = MutableStateFlow(initial)

        override fun observe(): Flow<CachedDailySchedule?> = state

        override suspend fun read(): CachedDailySchedule? = state.value

        override suspend fun write(record: CachedDailySchedule) {
            state.value = record
        }

        override suspend fun clear() {
            state.value = null
        }
    }

    private class RecordingLogger : DiagnosticsLogger {
        override fun info(event: String, details: Map<String, Any?>) = Unit

        override fun warn(event: String, details: Map<String, Any?>) = Unit

        override fun error(event: String, throwable: Throwable?, details: Map<String, Any?>) = Unit
    }
}
