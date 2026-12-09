package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.SalahDiagnosticEvents
import io.github.towkirahmedrony.salah.core.domain.dataset.remote.NetworkFailureKind
import io.github.towkirahmedrony.salah.core.domain.network.AlwaysOnlineNetworkStatusProvider
import io.github.towkirahmedrony.salah.core.domain.network.NetworkStatusProvider
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerTimesProvider
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerTimesProviderResult
import io.github.towkirahmedrony.salah.core.model.DailySyncOutcome
import io.github.towkirahmedrony.salah.core.model.DailySyncState
import io.github.towkirahmedrony.salah.core.model.PrayerName
import io.github.towkirahmedrony.salah.core.model.PrayerSchedule
import io.github.towkirahmedrony.salah.core.model.SolarEvent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

/** When a synchronisation was requested. Recorded in diagnostics only. */
enum class DailySyncTrigger {
    /** The application process started. */
    APP_START,

    /** The application returned to the foreground. */
    FOREGROUND,
}

/** Why no request was made. Both are normal, expected outcomes. */
enum class DailySyncSkipReason {
    /** Today's attempt was already recorded for this configuration. */
    ALREADY_ATTEMPTED,

    /** The device reported no network, so no request was sent and no attempt was recorded. */
    OFFLINE,
}

/** Why a synchronisation could not produce an API schedule. */
enum class DailySyncFailureReason {
    /** The local engine could not produce the day's schedule, so there is nothing to compare with. */
    LOCAL_SCHEDULE_UNAVAILABLE,

    /** The local schedule has no solar transit, so the zenith boundary could not be anchored. */
    SOLAR_NOON_UNAVAILABLE,

    /** The HTTP request failed (timeout, connection, server error). */
    REQUEST_FAILED,

    /** The response arrived but was refused by validation. */
    INVALID_RESPONSE,
}

/** The outcome of one synchronisation attempt. */
sealed interface DailySyncResult {

    /** The API schedule differed and became the active override. */
    data class Adopted(
        val differences: List<ScheduleDifference>,
        val comparedFields: Int,
    ) : DailySyncResult

    /** The API schedule matched the local one minute for minute, so local calculation stays active. */
    data class LocalScheduleKept(val comparedFields: Int) : DailySyncResult

    /** Nothing was requested. */
    data class Skipped(val reason: DailySyncSkipReason) : DailySyncResult

    /** A request or a prerequisite failed; the previously active schedule is unchanged. */
    data class Failed(val reason: DailySyncFailureReason, val detail: String) : DailySyncResult
}

/**
 * Synchronises one day's complete prayer schedule with AlAdhan, at most once per day and
 * configuration.
 *
 * ## The policy
 *
 *  1. Two triggers call this: app start and return to foreground. Either may arrive first, so calls
 *     are serialised; the attempt check is repeated under the lock.
 *  2. If today's attempt is already recorded **for this configuration**, nothing is requested. The
 *     configuration fingerprint covers coordinates, zone, method, Asr convention, high-latitude rule
 *     and manual corrections, so changing any of them is a new configuration and is checked once for
 *     that day.
 *  3. A clearly offline device is skipped without recording an attempt, so the first foreground with
 *     a connection still runs today's check.
 *  4. A cached schedule for another date or another configuration is removed before the request.
 *  5. The attempt is recorded **before** the request is sent: a timeout, a server error or a process
 *     death cannot turn every later foreground trip into a fresh request. A failure is retried on the
 *     next eligible day.
 *  6. The local engine produces the same day's schedule first. It is also the only source of the one
 *     value AlAdhan does not publish — the solar transit — and of the following day's Fajr, which
 *     closes the night interval. If the local engine cannot produce the day, nothing is adopted.
 *  7. The response is validated (date, fields, time format, zone) before a schedule is built.
 *  8. Both schedules are reduced to the same complete set of boundaries and compared minute for
 *     minute. Equal means local calculation stays active and **no override is written**; different
 *     means the validated API schedule is stored as the active override.
 *
 * ## What it never does
 *
 * It never deletes a valid cached schedule because a request failed, never stores a partial
 * schedule, never blocks a screen (all callers run it off the main thread), and never changes the
 * user's calculation settings — the override is data read by the repository, not a rewritten
 * preference.
 *
 * A missing cached schedule or a failed sync leaves the local engine as the source, which is the
 * permanent offline floor.
 */
class DailyScheduleSynchronizer(
    private val source: AlAdhanRemoteDataSource,
    private val cache: PrayerScheduleCache,
    private val syncState: DailySyncStateStore,
    private val localProvider: PrayerTimesProvider,
    private val scheduleFactory: AlAdhanScheduleFactory,
    private val boundaries: ScheduleBoundaryCalculator,
    private val comparison: PrayerScheduleComparison,
    private val networkStatus: NetworkStatusProvider = AlwaysOnlineNetworkStatusProvider,
    private val logger: DiagnosticsLogger,
    private val clock: Clock,
) {

    /** Serialises attempts. See the class documentation. */
    private val mutex = Mutex()

    suspend fun synchronize(
        trigger: DailySyncTrigger,
        request: PrayerScheduleRequest,
    ): DailySyncResult = mutex.withLock { synchronizeLocked(trigger, request) }

    private suspend fun synchronizeLocked(
        trigger: DailySyncTrigger,
        request: PrayerScheduleRequest,
    ): DailySyncResult {
        val configurationId = PrayerScheduleConfiguration.id(request)
        val today = request.date

        val state = readState()
        if (state.lastAttemptDate == today && state.lastAttemptConfigurationId == configurationId) {
            logger.info(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_ALREADY_ATTEMPTED,
                mapOf("trigger" to trigger.name, "date" to today.toString()),
            )
            return DailySyncResult.Skipped(DailySyncSkipReason.ALREADY_ATTEMPTED)
        }

        if (!networkStatus.isOnline()) {
            logger.info(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_OFFLINE,
                mapOf("trigger" to trigger.name, "date" to today.toString()),
            )
            // No attempt is recorded: a device that was offline has not used today's check.
            recordOutcome(DailySyncOutcome.OFFLINE, OFFLINE_DETAIL)
            return DailySyncResult.Skipped(DailySyncSkipReason.OFFLINE)
        }

        // The local schedule is the comparison basis and supplies the transit and tomorrow's Fajr.
        // It is produced before the attempt is recorded, because no request is sent without it.
        val local = localSchedule(request)
        if (local == null) {
            return fail(
                request = request,
                reason = DailySyncFailureReason.LOCAL_SCHEDULE_UNAVAILABLE,
                detail = LOCAL_UNAVAILABLE_DETAIL,
            )
        }
        val solarNoon = local.timeOf(SolarEvent.SOLAR_NOON)
        if (solarNoon == null) {
            return fail(
                request = request,
                reason = DailySyncFailureReason.SOLAR_NOON_UNAVAILABLE,
                detail = SOLAR_NOON_UNAVAILABLE_DETAIL,
            )
        }
        val followingFajr = localSchedule(
            request.copy(date = request.date.plusDays(1)),
        )?.timeOf(PrayerName.FAJR)

        removeIncompatibleCache(configurationId, today)

        // Recorded before the request, by design. See the class documentation. If the attempt
        // cannot be recorded, no request is sent: an unrecordable attempt could become a request on
        // every foreground trip, which is precisely what the policy forbids.
        try {
            syncState.writeState(
                state.copy(
                    lastAttemptDate = today,
                    lastAttemptConfigurationId = configurationId,
                    lastAttemptAt = clock.instant(),
                    outcome = DailySyncOutcome.IN_PROGRESS,
                    detail = null,
                ),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logger.warn(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_FAILED,
                mapOf("date" to today.toString(), "reason" to "attempt_unrecordable"),
            )
            return DailySyncResult.Failed(
                reason = DailySyncFailureReason.REQUEST_FAILED,
                detail = ATTEMPT_WRITE_DETAIL,
            )
        }
        logger.info(
            SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_STARTED,
            mapOf("trigger" to trigger.name, "date" to today.toString()),
        )

        val timings = when (val fetched = fetch(request)) {
            is AlAdhanFetch.Success -> fetched.timings
            is AlAdhanFetch.Failed -> {
                val detail = "${fetched.kind}: ${fetched.detail}"
                recordOutcome(DailySyncOutcome.FAILED, detail)
                logger.warn(
                    SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_FAILED,
                    mapOf("date" to today.toString(), "reason" to fetched.kind.name),
                )
                return DailySyncResult.Failed(DailySyncFailureReason.REQUEST_FAILED, detail)
            }

            is AlAdhanFetch.Rejected -> {
                val detail = "${fetched.reason}: ${fetched.detail}"
                recordOutcome(DailySyncOutcome.REJECTED, detail)
                logger.warn(
                    SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_REJECTED,
                    mapOf("date" to today.toString(), "reason" to fetched.reason.name),
                )
                return DailySyncResult.Failed(DailySyncFailureReason.INVALID_RESPONSE, detail)
            }
        }

        val remote = scheduleFactory.build(request, timings, solarNoon)
        val localBoundaries = boundaries.calculate(local, followingFajr)
        val remoteBoundaries = boundaries.calculate(remote, followingFajr)
        val result = comparison.compare(local, localBoundaries, remote, remoteBoundaries)

        if (result.matches) {
            // A match is a successful synchronisation too: the API was checked and agreed, so the
            // last-success date moves even though no override is stored.
            markSuccess(request, configurationId, DailySyncOutcome.LOCAL_MATCHED)
            logger.info(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_LOCAL_MATCHED,
                mapOf("date" to today.toString(), "compared" to result.comparedFields),
            )
            return DailySyncResult.LocalScheduleKept(comparedFields = result.comparedFields)
        }

        cache.write(
            boundaries.cachedSchedule(
                schedule = remote,
                providerTimings = boundaries.providerTimings(
                    timings = timings,
                    date = request.date,
                    zone = request.location.zoneId,
                ),
                boundaries = remoteBoundaries,
                configurationId = configurationId,
                fetchedAt = clock.instant(),
                schemaVersion = PrayerScheduleConfiguration.SCHEMA_VERSION,
            ),
        )
        markSuccess(request, configurationId, DailySyncOutcome.ADOPTED)
        logger.info(
            SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_ADOPTED,
            mapOf(
                "date" to today.toString(),
                "differences" to result.differences.size,
                "compared" to result.comparedFields,
            ),
        )
        return DailySyncResult.Adopted(
            differences = result.differences,
            comparedFields = result.comparedFields,
        )
    }

    /** The local engine's schedule for [request], or `null` when it cannot be produced. */
    private suspend fun localSchedule(request: PrayerScheduleRequest): PrayerSchedule? {
        val result = try {
            localProvider.schedule(request)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logger.warn(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_FAILED,
                mapOf("stage" to "local_calculation", "reason" to "threw"),
            )
            return null
        }
        val schedule = (result as? PrayerTimesProviderResult.Success)?.schedule ?: return null
        // A schedule for another day or place must never be used as this request's comparison basis.
        return schedule.takeIf { it.date == request.date && it.location == request.location }
    }

    /** One request, with every expected failure converted to a value. */
    private suspend fun fetch(request: PrayerScheduleRequest): AlAdhanFetch = try {
        source.fetch(request)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        AlAdhanFetch.Failed(
            kind = NetworkFailureKind.UNKNOWN,
            detail = error.message ?: error::class.simpleName.orEmpty(),
        )
    }

    /** Removes a cached schedule that cannot describe this configuration or this date. */
    private suspend fun removeIncompatibleCache(configurationId: String, date: LocalDate) {
        val stored = try {
            cache.read()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            null
        } ?: return

        if (stored.configurationId != configurationId || stored.date != date) {
            cache.clear()
            logger.info(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_CACHE_INVALIDATED,
                mapOf("reason" to "configuration_or_date_changed"),
            )
        }
    }

    private suspend fun readState(): DailySyncState = try {
        syncState.readState() ?: DailySyncState()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        DailySyncState()
    }

    /**
     * Records an outcome without claiming a success.
     *
     * The attempt fields are read fresh, so a write here cannot erase the attempt recorded for today
     * or the last successful date.
     */
    private suspend fun recordOutcome(
        outcome: DailySyncOutcome,
        detail: String?,
    ) {
        val current = readState()
        val next = current.copy(outcome = outcome, detail = detail)
        writeQuietly(next)
    }

    /** Records the last successful synchronisation, preserving the attempt fields. */
    private suspend fun markSuccess(
        request: PrayerScheduleRequest,
        configurationId: String,
        outcome: DailySyncOutcome,
    ) {
        val current = readState()
        writeQuietly(
            current.copy(
                lastSuccessDate = request.date,
                lastSuccessConfigurationId = configurationId,
                lastSuccessAt = clock.instant(),
                outcome = outcome,
                detail = null,
            ),
        )
    }

    /**
     * A state write is diagnostic bookkeeping, not the schedule: failing to record it must not turn
     * a completed synchronisation into a failure or delete a valid cached schedule.
     */
    private suspend fun writeQuietly(state: DailySyncState) {
        try {
            syncState.writeState(state)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            logger.warn(
                SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_FAILED,
                mapOf("stage" to "state_write", "reason" to "unwritable"),
            )
        }
    }

    private suspend fun fail(
        request: PrayerScheduleRequest,
        reason: DailySyncFailureReason,
        detail: String,
    ): DailySyncResult {
        recordOutcome(DailySyncOutcome.FAILED, detail)
        logger.warn(
            SalahDiagnosticEvents.PRAYER_SCHEDULE_SYNC_FAILED,
            mapOf("date" to request.date.toString(), "reason" to reason.name),
        )
        return DailySyncResult.Failed(reason = reason, detail = detail)
    }

    private companion object {
        const val OFFLINE_DETAIL =
            "The device reported no network, so no request was attempted."

        const val LOCAL_UNAVAILABLE_DETAIL =
            "The local engine could not produce the day's schedule, so there was nothing to compare."

        const val SOLAR_NOON_UNAVAILABLE_DETAIL =
            "The local schedule has no solar transit, so the zenith boundary could not be anchored."

        const val ATTEMPT_WRITE_DETAIL =
            "Today's attempt could not be recorded, so no request was sent."
    }
}
