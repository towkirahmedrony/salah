package io.github.towkirahmedrony.salah.core.domain.metalprice

/**
 * The remote published-price source, as a port.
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
 * A blank or malformed value makes every price read decline to attempt a request rather than letting
 * one of them build a URL that cannot resolve.
 */
interface RemoteMetalPriceSource {

    /**
     * True when enough is configured to attempt a fetch.
     */
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && anonKey.isNotBlank()

    /**
     * Fetches the currently published reference prices, refreshing the local cache when the service answers.
     *
     * Never throws for a remote failure. When the refresh cannot be used, the last validated cached set is
     * returned and [ReferencePrices.refreshFailure] says why it is being shown instead of a fresh one.
     */
    suspend fun publishedReferencePrices(): ReferencePrices

    /**
     * The last validated set stored on this device, without a request.
     *
     * Performs no request, so the screen can show a saved rate immediately — before, and independently of, any
     * refresh. The default is `null` so a repository with no storage (and every test fake) needs no change; it
     * is not a statement that caching is optional in the shipping implementation.
     */
    suspend fun cachedReferencePrices(): ReferencePrices? = null
}
