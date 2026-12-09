package io.github.towkirahmedrony.salah.data.prayer.cache

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleConfiguration
import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedWindowKind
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Exercises the real DataStore implementation of the schedule cache.
 *
 * What matters here is what the synchroniser depends on: the complete day survives a restart, every
 * direct and derived value round-trips, the daily attempt record is stored separately, and a record
 * this build cannot understand reads as "no cache" instead of a broken schedule.
 */
class DataStorePrayerScheduleStoreTest {

    @get:Rule
    val temporaryFolder: TemporaryFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: DataStorePrayerScheduleStore

    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    private val date: LocalDate = LocalDate.of(2026, 12, 9)
    private val fetchedAt: Instant = Instant.parse("2026-12-09T01:00:00Z")
    private val profile = PrayerCalculationProfile(
        method = PrayerCalculationMethod.KARACHI,
        asrMethod = AsrCalculationMethod.HANAFI,
        highLatitudeRule = HighLatitudeRule.AUTOMATIC,
        adjustmentsMinutes = mapOf(PrayerName.FAJR to 2),
    )

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            temporaryFolder.newFile("salah-schedule.preferences_pb")
        }
        store = DataStorePrayerScheduleStore(dataStore = dataStore, logger = RecordingLogger())
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun record(
        on: LocalDate = date,
        configurationId: String = CONFIGURATION_ID,
    ): CachedDailySchedule = CachedDailySchedule(
        schemaVersion = PrayerScheduleConfiguration.SCHEMA_VERSION,
        date = on,
        configurationId = configurationId,
        locationLabel = "Dhaka, Bangladesh",
        latitude = 23.8103,
        longitude = 90.4125,
        timeZoneId = "Asia/Dhaka",
        profile = profile,
        prayers = listOf(
            PrayerTimeEntry(PrayerName.FAJR, on.atTime(5, 14).atZone(zone), 2),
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
        providerTimings = ProviderTimings(
            midnight = on.atTime(23, 44).atZone(zone),
            imsak = on.atTime(5, 2).atZone(zone),
            firstThirdStartsAt = on.atTime(21, 40).atZone(zone),
            lastThirdStartsAt = on.plusDays(1).atTime(1, 49).atZone(zone),
        ),
        boundaries = ScheduleBoundaries(
            solarMidnight = on.atTime(23, 45).atZone(zone),
            islamicMidnight = on.plusDays(1).atTime(0, 44).atZone(zone),
            lastThirdStartsAt = on.plusDays(1).atTime(2, 39).atZone(zone),
            ishraqStartsAt = on.atTime(6, 48).atZone(zone),
            duhaStartsAt = on.atTime(6, 48).atZone(zone),
            duhaEndsAt = on.atTime(11, 41).atZone(zone),
            awwabinStartsAt = on.atTime(17, 20).atZone(zone),
            awwabinEndsAt = on.atTime(18, 38).atZone(zone),
            tahajjudStartsAt = on.atTime(18, 38).atZone(zone),
            tahajjudEndsAt = on.plusDays(1).atTime(5, 14).atZone(zone),
            prohibited = listOf(
                ProhibitedBoundary(
                    ProhibitedWindowKind.SUNRISE_ASCENT,
                    on.atTime(6, 28).atZone(zone),
                    on.atTime(6, 48).atZone(zone),
                ),
                ProhibitedBoundary(
                    ProhibitedWindowKind.ZENITH_DECLINE,
                    on.atTime(11, 40).atZone(zone),
                    on.atTime(11, 46).atZone(zone),
                ),
                ProhibitedBoundary(
                    ProhibitedWindowKind.SUNSET_SETTING,
                    on.atTime(16, 56).atZone(zone),
                    on.atTime(17, 16).atZone(zone),
                ),
            ),
        ),
        fetchedAt = fetchedAt,
    )

    @Test
    fun `round-trips the complete day through disk`() = runTest {
        val written = record()

        store.write(written)

        val read = store.read()
        assertEquals(written, read)
        assertEquals(5, read?.prayers?.size)
        assertEquals(3, read?.solarEvents?.size)
        assertEquals(3, read?.boundaries?.prohibited?.size)
        assertEquals(4, listOfNotNull(
            read?.providerTimings?.midnight,
            read?.providerTimings?.imsak,
            read?.providerTimings?.firstThirdStartsAt,
            read?.providerTimings?.lastThirdStartsAt,
        ).size)
    }

    @Test
    fun `a new store instance reads the record after a restart`() = runTest {
        store.write(record())

        val restarted = DataStorePrayerScheduleStore(dataStore = dataStore, logger = RecordingLogger())

        assertEquals(record(), restarted.read())
    }

    @Test
    fun `observe emits the stored schedule`() = runTest {
        store.write(record())

        assertEquals(record(), store.observe().first())
    }

    @Test
    fun `clearing removes the cached schedule`() = runTest {
        store.write(record())

        store.clear()

        assertNull(store.read())
        assertNull(store.observe().first())
    }

    @Test
    fun `a record written under another schema is ignored`() = runTest {
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("prayer_schedule_cache_v1")] = "schema=99\ndate=$date\n"
        }

        assertNull(store.read())
    }

    @Test
    fun `an unreadable record is ignored rather than partially interpreted`() = runTest {
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("prayer_schedule_cache_v1")] = "this is not a record"
        }

        assertNull(store.read())
    }

    @Test
    fun `stores the daily attempt and success metadata separately from the schedule`() = runTest {
        val state = DailySyncState(
            lastAttemptDate = date,
            lastAttemptConfigurationId = CONFIGURATION_ID,
            lastAttemptAt = fetchedAt,
            lastSuccessDate = date,
            lastSuccessConfigurationId = CONFIGURATION_ID,
            lastSuccessAt = fetchedAt.plusSeconds(1),
            outcome = DailySyncOutcome.ADOPTED,
            detail = null,
        )

        store.writeState(state)

        assertEquals(state, store.readState())
        // Writing the state never touches the cached schedule.
        assertNull(store.read())
    }

    @Test
    fun `an unknown sync outcome falls back to never rather than rejecting the record`() = runTest {
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("prayer_schedule_sync_state_v1")] =
                "schema=1\nlastAttemptDate=$date\noutcome=FROM_A_FUTURE_BUILD\n"
        }

        val state = store.readState()

        assertEquals(date, state?.lastAttemptDate)
        assertEquals(DailySyncOutcome.NEVER, state?.outcome)
        assertTrue(store.observe().first() == null)
    }

    private class RecordingLogger : DiagnosticsLogger {
        override fun info(event: String, details: Map<String, Any?>) = Unit

        override fun warn(event: String, details: Map<String, Any?>) = Unit

        override fun error(event: String, throwable: Throwable?, details: Map<String, Any?>) = Unit
    }

    private companion object {
        const val CONFIGURATION_ID =
            "23.810300,90.412500@Asia/Dhaka|KARACHI|HANAFI|AUTOMATIC|FAJR:2"
    }
}
