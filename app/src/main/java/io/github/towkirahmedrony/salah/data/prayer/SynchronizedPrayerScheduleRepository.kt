package io.github.towkirahmedrony.salah.data.prayer

import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.SalahDiagnosticEvents
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleState
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleCache
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.matches
import io.github.towkirahmedrony.salah.core.domain.repository.PrayerScheduleRepository
import io.github.towkirahmedrony.salah.core.model.CachedDailySchedule
import io.github.towkirahmedrony.salah.core.model.DataSourceInfo
import io.github.towkirahmedrony.salah.core.model.PrayerTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.coroutines.cancellation.CancellationException

/**
 * The one schedule source every feature reads.
 *
 * It answers with the validated API schedule when a cache record matches the request exactly — same
 * date, coordinates, zone and calculation profile — and otherwise delegates to the local Adhan
 * calculation. There is no third path and no screen decides this for itself: Home, the timetable,
 * Ramadan, the home-screen widget and the reminder planner all consume this repository, so they
 * cannot show one schedule while another feature uses an older one.
 *
 * **Reactive by construction.** The cache is observed, not read once. A synchronisation that stores
 * a new schedule re-emits here immediately, so every dependent flow recomputes from the API times
 * without a refresh action or a poll.
 *
 * **Offline first.** A cache read that fails is treated as "no cache" and the local engine answers;
 * the local engine never depends on the network, so a device with no connection and no cache still
 * gets a complete schedule, all prohibited windows and all nafl periods.
 *
 * **A record is never shown for the wrong day or place.** [matches] compares the full configuration
 * fingerprint and the date, so a cached schedule cannot appear current after a location, method,
 * madhab, time-zone or manual-correction change, or after midnight.
 */
class SynchronizedPrayerScheduleRepository(
    private val local: PrayerScheduleRepository,
    private val cache: PrayerScheduleCache,
    private val logger: DiagnosticsLogger,
) : PrayerScheduleRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun ensureSchedule(request: PrayerScheduleRequest?): Flow<PrayerScheduleState> {
        if (request == null) return local.ensureSchedule(null)

        return cache.observe()
            .catch { error ->
                // An unreadable store is not a schedule: fall through to local calculation.
                logger.warn(
                    SalahDiagnosticEvents.PRAYER_SCHEDULE_CACHE_UNAVAILABLE,
                    mapOf("reason" to (error.message ?: "unreadable")),
                )
                emit(null)
            }
            .map { record -> record?.takeIf { it.matches(request) } }
            .distinctUntilChanged()
            .flatMapLatest { record ->
                if (record == null) {
                    local.ensureSchedule(request)
                } else {
                    flowOf(available(record, request))
                }
            }
    }

    override suspend fun refresh(request: PrayerScheduleRequest?): PrayerScheduleState {
        if (request == null) return local.refresh(null)

        val cached = try {
            cache.read()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        }?.takeIf { it.matches(request) }

        return if (cached == null) local.refresh(request) else available(cached, request)
    }

    private fun available(
        record: CachedDailySchedule,
        request: PrayerScheduleRequest,
    ): PrayerScheduleState.Available = PrayerScheduleState.Available(
        schedule = record.toPrayerSchedule(request.location),
        origin = DataSourceInfo(
            source = PrayerTimeSource.REMOTE_API,
            providerId = ALADHAN_PROVIDER_ID,
            observedAt = record.fetchedAt,
            // The *cached* schedule is readable with no connection; that is what this flag states.
            isAvailableOffline = true,
        ),
    )

    private companion object {
        /**
         * The provider named to the user when a cached AlAdhan schedule is active.
         *
         * Kept here rather than read from the data source so this repository has no dependency on
         * the remote path and can be tested with a fake cache alone.
         */
        const val ALADHAN_PROVIDER_ID = "aladhan"
    }
}
