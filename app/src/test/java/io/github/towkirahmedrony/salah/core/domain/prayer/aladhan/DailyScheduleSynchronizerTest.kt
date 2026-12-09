package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.dataset.remote.NetworkFailureKind
import io.github.towkirahmedrony.salah.core.domain.network.NetworkStatusProvider
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerTimesProvider
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerTimesProviderResult
import io.github.towkirahmedrony.salah.core.domain.prayer.ProviderAvailability
import io.github.towkirahmedrony.salah.core.domain.prohibited.ConfiguredProhibitedRuleSet
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.DailySyncOutcome
import io.github.towkirahmedrony.salah.core.model.DailySyncState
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
import io.github.towkirahmedrony.salah.core.model.UnavailabilityReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pins the daily synchronisation policy: one request per day per configuration, recorded before the
 * request; a validated difference becomes the override; an equal schedule leaves local calculation
 * in force; and no failure can delete a valid cached schedule.
 */
class DailyScheduleSynchronizerTest {

    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    private val date: LocalDate = LocalDate.of(2026, 12, 9)
    private val tomorrow: LocalDate = date.plusDays(1)
    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-09T01:00:00Z"), zone)
    private val location: LocationInfo = checkNotNull(
        LocationInfo.create("Dhaka", 23.8103, 90.4125, "Asia/Dhaka"),
    )
    private val profile: PrayerCalculationProfile = PrayerCalculationProfile.DEFAULT_KARACHI_HANAFI
    private val request = PrayerScheduleRequest(date = date, location = location, profile = profile)
    private val configurationId = PrayerScheduleConfiguration.id(request)

    // Fixtures ----------------------------------------------------------------

    private fun schedule(on: LocalDate, fajr: LocalTime = LocalTime.of(5, 12)): PrayerSchedule =
        PrayerSchedule(
            date = on,
            location = location,
            profile = profile,
            prayers = listOf(
                PrayerTimeEntry(PrayerName.FAJR, on.atTime(fajr).atZone(zone)),
                PrayerTimeEntry(PrayerName.DHUHR, on.atTime(11, 46).atZone(zone)),
                PrayerTimeEntry(PrayerName.ASR, on.atTime(15, 5).atZone(zone)),
                PrayerTimeEntry(PrayerName.MAGHRIB, on.atTime(17, 20).atZone(zone)),
                PrayerTimeEntry(PrayerName.ISHA, on.atTime(18, 38).atZone(zone)),
            ),
            solarEvents = listOf(
                SolarEventEntry(SolarEvent.SUNRISE, on.atTime(6, 28).atZone(zone)),
                SolarEventEntry(SolarEvent.SOLAR_NOON, on.atTime(11, 45).atZone(zone)),
                SolarEventEntry(SolarEvent.SUNSET, on.atTime(17, 16).atZone(zone)),
            ),
            generatedAt = clock.instant(),
        )

    private fun timings(fajr: LocalTime = LocalTime.of(5, 12)): AlAdhanDailyTimings =
        AlAdhanDailyTimings(
            date = date,
            fajr = fajr,
            sunrise = LocalTime.of(6, 28),
            dhuhr = LocalTime.of(11, 46),
            asr = LocalTime.of(15, 5),
            maghrib = LocalTime.of(17, 20),
            isha = LocalTime.of(18, 38),
            sunset = LocalTime.of(17, 16),
            midnight = LocalTime.of(23, 44),
            imsak = LocalTime.of(5, 2),
            firstThird = LocalTime.of(21, 40),
            lastThird = LocalTime.of(1, 49),
        )

    private fun cachedRecord(
        on: LocalDate = date,
        id: String = configurationId,
    ): CachedDailySchedule = CachedDailySchedule(
        schemaVersion = PrayerScheduleConfiguration.SCHEMA_VERSION,
        date = on,
        configurationId = id,
        locationLabel = location.label,
        latitude = location.latitude,
        longitude = location.longitude,
        timeZoneId = location.timeZoneId,
        profile = profile,
        prayers = emptyList(),
        solarEvents = emptyList(),
        providerTimings = ProviderTimings(),
        boundaries = ScheduleBoundaries(),
        fetchedAt = clock.instant(),
    )

    private fun synchronizer(
        source: AlAdhanRemoteDataSource,
        cache: FakeCache = FakeCache(),
        state: FakeSyncState = FakeSyncState(),
        network: NetworkStatusProvider = FakeNetwork(),
        schedules: Map<LocalDate, PrayerSchedule> = mapOf(
            date to schedule(date),
            tomorrow to schedule(tomorrow),
        ),
    ): DailyScheduleSynchronizer = DailyScheduleSynchronizer(
        source = source,
        cache = cache,
        syncState = state,
        localProvider = ScriptedLocalProvider(schedules),
        scheduleFactory = AlAdhanScheduleFactory(clock),
        boundaries = ScheduleBoundaryCalculator(ruleSet = ConfiguredProhibitedRuleSet.DEFAULT),
        comparison = PrayerScheduleComparison(),
        networkStatus = network,
        logger = RecordingLogger(),
        clock = clock,
    )

    // Tests -------------------------------------------------------------------

    @Test
    fun `adopts a differing API schedule and caches the complete day`() = runTest {
        val cache = FakeCache()
        val state = FakeSyncState()
        val synchronizer = synchronizer(
            source = FakeSource(AlAdhanFetch.Success(timings(fajr = LocalTime.of(5, 14)))),
            cache = cache,
            state = state,
        )

        val result = synchronizer.synchronize(DailySyncTrigger.APP_START, request)

        assertTrue(result is DailySyncResult.Adopted)
        val differences = (result as DailySyncResult.Adopted).differences
        assertEquals(1, differences.size)
        assertEquals("prayer.fajr", differences.single().field)

        val record = checkNotNull(cache.state.value)
        assertEquals(date, record.date)
        assertEquals(5, record.prayers.size)
        assertEquals(3, record.solarEvents.size)
        assertEquals(3, record.boundaries.prohibited.size)
        assertNotNull(record.boundaries.islamicMidnight)
        assertEquals(record.boundaries.duhaStartsAt, record.boundaries.ishraqStartsAt)
        assertEquals(
            date.atTime(5, 14).atZone(zone),
            record.prayers.first { it.prayer == PrayerName.FAJR }.time,
        )
        // AlAdhan has no transit; the local engine's offset-free noon anchors the zenith window.
        assertEquals(date.atTime(11, 45).atZone(zone), record.solarEvents.first { it.event == SolarEvent.SOLAR_NOON }.time)
        // The provider's extra times are recorded with it.
        assertEquals(date.atTime(23, 44).atZone(zone), record.providerTimings.midnight)
        assertEquals(tomorrow.atTime(1, 49).atZone(zone), record.providerTimings.lastThirdStartsAt)

        assertEquals(DailySyncOutcome.ADOPTED, state.value?.outcome)
        assertEquals(date, state.value?.lastAttemptDate)
        assertEquals(date, state.value?.lastSuccessDate)
    }

    @Test
    fun `keeps local calculation when the schedule matches minute for minute`() = runTest {
        val cache = FakeCache()
        val state = FakeSyncState()
        val synchronizer = synchronizer(
            source = FakeSource(AlAdhanFetch.Success(timings())),
            cache = cache,
            state = state,
        )

        val result = synchronizer.synchronize(DailySyncTrigger.FOREGROUND, request)

        assertTrue(result is DailySyncResult.LocalScheduleKept)
        assertEquals(24, (result as DailySyncResult.LocalScheduleKept).comparedFields)
        assertEquals(0, cache.writes)
        assertNull(cache.state.value)
        assertEquals(DailySyncOutcome.LOCAL_MATCHED, state.value?.outcome)
        assertEquals(date, state.value?.lastSuccessDate)
    }

    @Test
    fun `does not request twice for the same day and configuration`() = runTest {
        val source = FakeSource(AlAdhanFetch.Success(timings(fajr = LocalTime.of(5, 14))))
        val synchronizer = synchronizer(source = source)

        synchronizer.synchronize(DailySyncTrigger.APP_START, request)
        val second = synchronizer.synchronize(DailySyncTrigger.FOREGROUND, request)

        assertEquals(1, source.requests.size)
        assertEquals(DailySyncSkipReason.ALREADY_ATTEMPTED, (second as DailySyncResult.Skipped).reason)
    }

    @Test
    fun `records the attempt before the request is sent`() = runTest {
        val state = FakeSyncState()
        var attemptWhenFetched: LocalDate? = null
        val source = FakeSource(
            response = AlAdhanFetch.Success(timings(fajr = LocalTime.of(5, 14))),
            onFetch = { attemptWhenFetched = state.value?.lastAttemptDate },
        )

        synchronizer(source = source, state = state)
            .synchronize(DailySyncTrigger.APP_START, request)

        assertEquals(date, attemptWhenFetched)
        assertEquals(date, state.value?.lastAttemptDate)
    }

    @Test
    fun `a changed calculation profile is a new configuration and is checked`() = runTest {
        val source = FakeSource(AlAdhanFetch.Success(timings()))
        val synchronizer = synchronizer(source = source)

        synchronizer.synchronize(DailySyncTrigger.APP_START, request)
        synchronizer.synchronize(
            DailySyncTrigger.FOREGROUND,
            request.copy(profile = profile.copy(method = PrayerCalculationMethod.NORTH_AMERICA)),
        )

        assertEquals(2, source.requests.size)
    }

    @Test
    fun `a failure leaves a valid cached schedule untouched`() = runTest {
        val seeded = cachedRecord()
        val cache = FakeCache(seeded)
        val synchronizer = synchronizer(
            source = FakeSource(AlAdhanFetch.Failed(NetworkFailureKind.TIMEOUT, "timed out")),
            cache = cache,
        )

        val result = synchronizer.synchronize(DailySyncTrigger.FOREGROUND, request)

        assertTrue(result is DailySyncResult.Failed)
        assertEquals(DailySyncFailureReason.REQUEST_FAILED, (result as DailySyncResult.Failed).reason)
        assertSame(seeded, cache.state.value)
        assertEquals(0, cache.writes)
        assertEquals(0, cache.clears)
    }

    @Test
    fun `an invalid response is rejected and never becomes the schedule`() = runTest {
        val cache = FakeCache()
        val state = FakeSyncState()
        val synchronizer = synchronizer(
            source = FakeSource(AlAdhanFetch.Rejected(AlAdhanRejection.WRONG_DATE, "10-12-2026")),
            cache = cache,
            state = state,
        )

        val result = synchronizer.synchronize(DailySyncTrigger.APP_START, request)

        assertEquals(DailySyncFailureReason.INVALID_RESPONSE, (result as DailySyncResult.Failed).reason)
        assertEquals(0, cache.writes)
        assertNull(cache.state.value)
        assertEquals(DailySyncOutcome.REJECTED, state.value?.outcome)
    }

    @Test
    fun `an offline device sends no request and records no attempt`() = runTest {
        val source = FakeSource(AlAdhanFetch.Success(timings()))
        val state = FakeSyncState()
        val synchronizer = synchronizer(
            source = source,
            state = state,
            network = FakeNetwork(online = false),
        )

        val result = synchronizer.synchronize(DailySyncTrigger.APP_START, request)

        assertEquals(DailySyncSkipReason.OFFLINE, (result as DailySyncResult.Skipped).reason)
        assertEquals(0, source.requests.size)
        assertNull(state.value?.lastAttemptDate)
        assertEquals(DailySyncOutcome.OFFLINE, state.value?.outcome)
    }

    @Test
    fun `a cached schedule for another date is invalidated before the request`() = runTest {
        val cache = FakeCache(cachedRecord(on = date.minusDays(1)))
        val synchronizer = synchronizer(
            source = FakeSource(AlAdhanFetch.Failed(NetworkFailureKind.CONNECTION, "unreachable")),
            cache = cache,
        )

        synchronizer.synchronize(DailySyncTrigger.APP_START, request)

        assertEquals(1, cache.clears)
        assertNull(cache.state.value)
    }

    @Test
    fun `a cached schedule for another configuration is invalidated`() = runTest {
        val cache = FakeCache(cachedRecord(id = "another-configuration"))
        val synchronizer = synchronizer(
            source = FakeSource(AlAdhanFetch.Success(timings(fajr = LocalTime.of(5, 14)))),
            cache = cache,
        )

        synchronizer.synchronize(DailySyncTrigger.APP_START, request)

        assertEquals(1, cache.clears)
        assertEquals(configurationId, cache.state.value?.configurationId)
    }

    @Test
    fun `a local calculation that cannot produce the day sends no request`() = runTest {
        val source = FakeSource(AlAdhanFetch.Success(timings()))
        val state = FakeSyncState()
        val synchronizer = synchronizer(
            source = source,
            state = state,
            schedules = emptyMap(),
        )

        val result = synchronizer.synchronize(DailySyncTrigger.APP_START, request)

        assertTrue(result is DailySyncResult.Failed)
        assertEquals(
            DailySyncFailureReason.LOCAL_SCHEDULE_UNAVAILABLE,
            (result as DailySyncResult.Failed).reason,
        )
        assertEquals(0, source.requests.size)
        assertNull(state.value?.lastAttemptDate)
    }

    // Fakes -------------------------------------------------------------------

    private class FakeSource(
        private val response: AlAdhanFetch,
        private val onFetch: () -> Unit = {},
    ) : AlAdhanRemoteDataSource {
        val requests = mutableListOf<PrayerScheduleRequest>()
        override val providerId: String = "aladhan"

        override suspend fun fetch(request: PrayerScheduleRequest): AlAdhanFetch {
            requests += request
            onFetch()
            return response
        }
    }

    private class FakeCache(initial: CachedDailySchedule? = null) : PrayerScheduleCache {
        val state = MutableStateFlow(initial)
        var writes: Int = 0
        var clears: Int = 0

        override fun observe(): Flow<CachedDailySchedule?> = state

        override suspend fun read(): CachedDailySchedule? = state.value

        override suspend fun write(record: CachedDailySchedule) {
            writes += 1
            state.value = record
        }

        override suspend fun clear() {
            clears += 1
            state.value = null
        }
    }

    private class FakeSyncState(initial: DailySyncState? = null) : DailySyncStateStore {
        var value: DailySyncState? = initial
            private set

        override suspend fun readState(): DailySyncState? = value

        override suspend fun writeState(state: DailySyncState) {
            value = state
        }
    }

    private class FakeNetwork(private val online: Boolean = true) : NetworkStatusProvider {
        override suspend fun isOnline(): Boolean = online
    }

    private class ScriptedLocalProvider(
        private val schedules: Map<LocalDate, PrayerSchedule>,
    ) : PrayerTimesProvider {
        override val id: String = "local-adhan-kotlin"
        override val source: PrayerTimeSource = PrayerTimeSource.LOCAL_CALCULATION
        override val isAvailableOffline: Boolean = true

        override fun availability(): ProviderAvailability = ProviderAvailability.CONFIGURED

        override suspend fun schedule(request: PrayerScheduleRequest): PrayerTimesProviderResult =
            schedules[request.date]?.let { PrayerTimesProviderResult.Success(it) }
                ?: PrayerTimesProviderResult.Unavailable(
                    reason = UnavailabilityReason.CALCULATION_NOT_POSSIBLE,
                    detail = "not scripted",
                )
    }

    private class RecordingLogger : DiagnosticsLogger {
        val events = mutableListOf<String>()

        override fun info(event: String, details: Map<String, Any?>) {
            events += event
        }

        override fun warn(event: String, details: Map<String, Any?>) {
            events += event
        }

        override fun error(event: String, throwable: Throwable?, details: Map<String, Any?>) {
            events += event
        }
    }
}
