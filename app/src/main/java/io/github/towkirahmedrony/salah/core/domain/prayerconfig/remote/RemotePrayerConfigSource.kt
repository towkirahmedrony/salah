package io.github.towkirahmedrony.salah.core.domain.prayerconfig.remote

import io.github.towkirahmedrony.salah.core.domain.dataset.remote.RemoteFetch

/**
 * The remote prayer-configuration publication source, as a port.
 *
 * Two operations, both "fetch a small text response from the configured publication": read the
 * current-publication manifest for the configuration slot, and read one revision's payload. Nothing above
 * this port knows about HTTP verbs, headers or JSON — which is what lets the synchroniser be tested
 * against a fake that returns a manifest and a payload without a server.
 *
 * It reuses [io.github.towkirahmedrony.salah.core.domain.dataset.remote.RemoteFetch] rather than defining a
 * second result type, so the dataset path and the prayer-configuration path report network outcomes in the
 * same vocabulary.
 */
interface RemotePrayerConfigSource {

    /**
     * Fetches the current-publication manifest for the configured configuration slot.
     *
     * The body is returned as raw text; parsing belongs to
     * [io.github.towkirahmedrony.salah.core.domain.prayerconfig.PrayerConfigurationParser] so the parser and
     * its tests do not depend on any transport.
     */
    suspend fun fetchManifest(): RemoteFetch<String>

    /**
     * Fetches the payload text for the revision named [revisionId].
     *
     * Fetched only when the manifest names a revision other than the one already accepted, so an unchanged
     * publication costs one small manifest request and no payload.
     */
    suspend fun fetchContent(revisionId: String): RemoteFetch<String>
}

/**
 * The non-secret prayer-configuration remote configuration.
 *
 * [baseUrl] and [anonKey] were the remote publication endpoint and its public client key. The app now runs
 * on bundled data only, so both defaults are blank and [isConfigured] is false: every code path treats it as
 * "do nothing, keep working offline". **No privileged key ever belongs here.** [configurationId] names the
 * publication slot.
 */
data class PrayerConfigRemoteConfig(
    val baseUrl: String = "",
    val anonKey: String = "",
    val configurationId: String = DEFAULT_CONFIGURATION_ID,
    val requestTimeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {

    /** True when enough is configured to attempt a fetch. */
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() &&
            anonKey.isNotBlank() &&
            configurationId.isNotBlank()

    companion object {
        /** The single slot this phase publishes. */
        const val DEFAULT_CONFIGURATION_ID: String = "bd_prayer"

        /** Ten seconds, applied to both connect and read, matching the dataset source. */
        const val DEFAULT_TIMEOUT_MILLIS: Long = 10_000
    }
}
