package io.github.towkirahmedrony.salah.core.domain.prayerconfig.remote

/**
 * The remote prayer configuration source, as a port.
 *
 * [baseUrl] is the Supabase project URL and [anonKey] is the publishable/anon client key. Neither is a
 * secret in the sense a service-role key is: both are designed to be embedded in a client and are
 * constrained by row-level security. **No privileged key belongs here** — a `service_role` key, secret
 * key or database password in the app would bypass every policy this design relies on. See
 * `docs/DATABASE-SCHEMA.md`.
 *
 * `isConfigured` is the guard the whole feature hangs off: an empty configuration is a normal state (a build
 * that supplies none, or a test constructing this type with its own defaults), and every code path treats it
 * as "do nothing, keep working offline" rather than as an error. The app must open and function with no
 * remote configuration at all, so the class defaults stay blank even though the shipped build supplies the
 * project's own public endpoint and publishable key through `BuildConfig`.
 *
 * A blank or malformed value makes every prayer-config read decline to attempt a request rather than letting
 * one of them build a URL that cannot resolve.
 */
interface RemotePrayerConfigSource {

    /**
     * True when enough is configured to attempt a fetch.
     */
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && anonKey.isNotBlank()

    /**
     * Offers [snapshot] for activation.
     *
     * The store enforces the revision rules itself — a reused revision id with different content, or a
     * revision that is not newer than the accepted one, is refused here as well as in the synchroniser, so
     * the rule holds even if a caller forgets it. The caller is expected to have already verified the
     * downloaded payload against the published checksum; the store independently checksums the snapshot it
     * persists so a corrupted read is detected later.
     */
    suspend fun active(snapshot: PrayerConfigurationSnapshot): PrayerConfigActivationResult
}
