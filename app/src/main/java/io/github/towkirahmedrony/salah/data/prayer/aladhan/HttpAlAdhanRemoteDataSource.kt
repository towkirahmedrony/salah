package io.github.towkirahmedrony.salah.data.prayer.aladhan

import io.github.towkirahmedrony.salah.core.domain.dataset.remote.NetworkFailureKind
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanEndpoint
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanFetch
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanParseResult
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanRemoteDataSource
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanResponseParser
import io.github.towkirahmedrony.salah.data.dataset.remote.HttpTransport
import io.github.towkirahmedrony.salah.data.dataset.remote.HttpTransportResult

/**
 * Fetches AlAdhan's daily timings through Salah's existing, minimal HTTP transport.
 *
 * No second networking client is introduced: the app already owns one small GET surface with
 * explicit timeouts, a body-size ceiling, no redirects and no response cache, and that is exactly
 * what one JSON request needs. The endpoint itself is built by [AlAdhanEndpoint] from the user's
 * configured coordinates, method and school, and the body is validated by
 * [AlAdhanResponseParser] before it leaves this class.
 *
 * **A body that cannot be validated is not a response.** HTTP status outside 2xx, a body past the
 * ceiling, malformed JSON, a wrong date, a missing prayer or an unparsable clock time all become
 * [AlAdhanFetch.Failed] or [AlAdhanFetch.Rejected] values. Nothing throws for an expected failure,
 * so a background synchronisation can always report what happened.
 *
 * The headers carry no credential, because AlAdhan requires none, and no account identifier: the
 * request describes a place and a convention, never a user.
 */
class HttpAlAdhanRemoteDataSource(
    private val transport: HttpTransport,
    private val parser: AlAdhanResponseParser = AlAdhanResponseParser(),
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : AlAdhanRemoteDataSource {

    override val providerId: String = PROVIDER_ID

    override suspend fun fetch(request: PrayerScheduleRequest): AlAdhanFetch {
        val url = AlAdhanEndpoint.timingUrl(request)

        return when (
            val response = transport.get(
                url = url,
                headers = HEADERS,
                timeoutMillis = timeoutMillis,
                maxBytes = maxBytes,
            )
        ) {
            is HttpTransportResult.Response -> {
                if (response.status !in SUCCESS_RANGE) {
                    AlAdhanFetch.Failed(
                        kind = NetworkFailureKind.UNKNOWN,
                        detail = "The provider answered HTTP ${response.status}.",
                    )
                } else {
                    when (
                        val parsed = parser.parse(
                            body = String(response.body, Charsets.UTF_8),
                            expectedDate = request.date,
                            expectedZone = request.location.zoneId,
                        )
                    ) {
                        is AlAdhanParseResult.Success -> AlAdhanFetch.Success(parsed.timings)
                        is AlAdhanParseResult.Rejected -> AlAdhanFetch.Rejected(
                            reason = parsed.reason,
                            detail = parsed.detail,
                        )
                    }
                }
            }

            is HttpTransportResult.Failure -> AlAdhanFetch.Failed(
                kind = response.kind,
                detail = "The request did not complete (${response.kind}).",
            )

            is HttpTransportResult.TooLarge -> AlAdhanFetch.Failed(
                kind = NetworkFailureKind.UNKNOWN,
                detail = "The response exceeded ${response.limitBytes} bytes.",
            )
        }
    }

    private companion object {
        /** The one provider Salah synchronises prayer times with. */
        const val PROVIDER_ID = "aladhan"

        /** Ten seconds, matching the other remote reads. */
        const val DEFAULT_TIMEOUT_MILLIS = 10_000L

        /**
         * A daily timings document is a few kilobytes. The ceiling is generous but bounded, so a
         * misbehaving endpoint cannot make the app read an unbounded body.
         */
        const val DEFAULT_MAX_BYTES = 256L * 1024L

        val SUCCESS_RANGE = 200..299

        /** No credential and no account identifier — AlAdhan needs neither. */
        val HEADERS = mapOf(
            "Accept" to "application/json",
            "User-Agent" to "Salah-Android",
        )
    }
}
