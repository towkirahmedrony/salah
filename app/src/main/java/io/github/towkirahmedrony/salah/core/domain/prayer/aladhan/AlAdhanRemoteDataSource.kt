package io.github.towkirahmedrony.salah.core.domain.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.dataset.remote.NetworkFailureKind
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest

/**
 * The outcome of one AlAdhan request.
 *
 * The three cases are kept apart because they mean different things to the synchronisation policy:
 * a [Failed] transport is retried on the next eligible day, while a [Rejected] response is a
 * validated refusal of data Salah will never use.
 */
sealed interface AlAdhanFetch {

    data class Success(val timings: AlAdhanDailyTimings) : AlAdhanFetch

    /** The response arrived but was refused by the parser. */
    data class Rejected(val reason: AlAdhanRejection, val detail: String) : AlAdhanFetch

    /** No usable response was produced. */
    data class Failed(val kind: NetworkFailureKind, val detail: String) : AlAdhanFetch
}

/**
 * A replaceable source of AlAdhan daily timings.
 *
 * The synchroniser depends on this port only, so its rules are unit-tested against a fake that never
 * touches a socket, and the HTTP implementation is the single place that knows the endpoint and its
 * timeouts. The provider is AlAdhan exclusively; no alternative prayer-time provider is wired.
 */
interface AlAdhanRemoteDataSource {

    /** Stable identifier reported as the schedule's provenance. */
    val providerId: String

    /** Fetches and validates the daily timings for [request]. Must not throw for expected failures. */
    suspend fun fetch(request: PrayerScheduleRequest): AlAdhanFetch
}
