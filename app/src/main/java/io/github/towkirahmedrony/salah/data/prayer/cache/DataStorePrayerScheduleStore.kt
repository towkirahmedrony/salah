package io.github.towkirahmedrony.salah.data.prayer.cache

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.SalahDiagnosticEvents
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.DailySyncStateStore
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleCache
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.DailySyncState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The persistent cache of the complete daily schedule, in the app's single DataStore.
 *
 * Two keys only: the validated API schedule and the daily attempt record. They are separate on
 * purpose, so recording an attempt cannot overwrite a valid schedule and clearing a stale schedule
 * cannot forget that today's request already ran.
 *
 * **Why DataStore and not a file or Room.** Preferences already own the location and the calculation
 * profile that this record is keyed by, and both must be readable before any screen renders. One
 * store means one transaction boundary and one corruption story. The record is a few hundred bytes —
 * no entity, no migration, no second database.
 *
 * **Survives restarts.** DataStore writes to disk and is restored by the platform on the next process
 * start, so a device restart does not cause a new request: the attempt record and the schedule are
 * still there.
 *
 * **Corruption is contained.** An unreadable or older-schema record decodes to `null`; the
 * repository then falls back to local calculation. The record is never partially interpreted.
 */
class DataStorePrayerScheduleStore(
    private val dataStore: DataStore<Preferences>,
    private val logger: DiagnosticsLogger,
) : PrayerScheduleCache, DailySyncStateStore {

    override fun observe(): Flow<CachedDailySchedule?> = dataStore.data
        .map { preferences -> decodeSchedule(preferences[CACHE_KEY]) }
        .distinctUntilChanged()

    override suspend fun read(): CachedDailySchedule? = decodeSchedule(
        dataStore.data.first()[CACHE_KEY],
    )

    override suspend fun write(record: CachedDailySchedule) {
        dataStore.edit { preferences ->
            preferences[CACHE_KEY] = StoredScheduleCodec.encodeSchedule(record)
        }
    }

    override suspend fun clear() {
        dataStore.edit { preferences -> preferences.remove(CACHE_KEY) }
    }

    override suspend fun readState(): DailySyncState? = decodeState(
        dataStore.data.first()[SYNC_KEY],
    )

    override suspend fun writeState(state: DailySyncState) {
        dataStore.edit { preferences ->
            preferences[SYNC_KEY] = StoredScheduleCodec.encodeSyncState(state)
        }
    }

    private fun decodeSchedule(raw: String?): CachedDailySchedule? {
        if (raw == null) return null
        val decoded = StoredScheduleCodec.decodeSchedule(raw)
        if (decoded == null) {
            logger.warn(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_CACHE_UNAVAILABLE,
                mapOf("reason" to "unreadable_record"),
            )
        }
        return decoded
    }

    private fun decodeState(raw: String?): DailySyncState? {
        if (raw == null) return null
        val decoded = StoredScheduleCodec.decodeSyncState(raw)
        if (decoded == null) {
            logger.warn(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_FAILED,
                mapOf("stage" to "state_read", "reason" to "unreadable_record"),
            )
        }
        return decoded
    }

    private companion object {
        /**
         * Versioned keys, so a future schema can be written beside this one and read back only by a
         * build that understands it. `_v1` matches [StoredScheduleCodec]'s schema.
         */
        val CACHE_KEY = stringPreferencesKey("prayer_schedule_cache_v1")
        val SYNC_KEY = stringPreferencesKey("prayer_schedule_sync_state_v1")
    }
}
