package io.github.towkirahmedrony.salah.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import io.github.towkirahmedrony.salah.BuildConfig
import io.github.towkirahmedrony.salah.core.domain.CurrentPrayerPeriodResolver
import io.github.towkirahmedrony.salah.core.domain.DiagnosticsLogger
import io.github.towkirahmedrony.salah.core.domain.NextPrayerResolver
import io.github.towkirahmedrony.salah.core.domain.calendar.BanglaCalendar
import io.github.towkirahmedrony.salah.core.domain.calendar.CalendarFormatting
import io.github.towkirahmedrony.salah.core.domain.calendar.CalendarMonthResolver
import io.github.towkirahmedrony.salah.core.domain.calendar.FastingCountdownResolver
import io.github.towkirahmedrony.salah.core.domain.calendar.GregorianCalendarGrid
import io.github.towkirahmedrony.salah.core.domain.calendar.HijriCalendar
import io.github.towkirahmedrony.salah.core.domain.calendar.RamadanCalendar
import io.github.towkirahmedrony.salah.core.domain.location.LocationDayZone
import io.github.towkirahmedrony.salah.core.domain.night.NightPeriodCalculator
import io.github.towkirahmedrony.salah.core.domain.solar.SolarDayResolver
import io.github.towkirahmedrony.salah.core.domain.notification.AudioPlaybackEngine
import io.github.towkirahmedrony.salah.core.domain.notification.AzanAudioSource
import io.github.towkirahmedrony.salah.core.domain.notification.AzanPlaybackManager
import io.github.towkirahmedrony.salah.core.domain.notification.NotificationPermissionStatusProvider
import io.github.towkirahmedrony.salah.core.domain.notification.NotificationSoundPreviewer
import io.github.towkirahmedrony.salah.core.domain.notification.PrayerNotificationPlanner
import io.github.towkirahmedrony.salah.core.domain.notification.PrayerNotificationPresenter
import io.github.towkirahmedrony.salah.core.domain.notification.PrayerNotificationScheduler
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerTimesProvider
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanRemoteDataSource
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanResponseParser
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.AlAdhanScheduleFactory
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.DailyScheduleSynchronizer
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.DailySyncStateStore
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleCache
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.PrayerScheduleComparison
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.ScheduleBoundaryCalculator
import io.github.towkirahmedrony.salah.core.domain.prohibited.ConfiguredProhibitedRuleSet
import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedPeriodCalculator
import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedPeriodStatusResolver
import io.github.towkirahmedrony.salah.core.domain.qibla.CompassSensorSource
import io.github.towkirahmedrony.salah.core.domain.qibla.GeomagneticDeclinationProvider
import io.github.towkirahmedrony.salah.core.domain.qibla.LocationPermissionChecker
import io.github.towkirahmedrony.salah.core.domain.qibla.LocationProvider
import io.github.towkirahmedrony.salah.core.domain.qibla.QiblaCalculator
import io.github.towkirahmedrony.salah.core.domain.prohibited.ProhibitedRuleBook
import io.github.towkirahmedrony.salah.core.domain.dataset.ActiveDatasetStore
import io.github.towkirahmedrony.salah.core.domain.dataset.remote.DatasetRemoteConfig
import io.github.towkirahmedrony.salah.core.domain.dataset.remote.RemoteDatasetSource
import io.github.towkirahmedrony.salah.core.domain.dataset.sync.DatasetSyncStateStore
import io.github.towkirahmedrony.salah.core.domain.dataset.sync.DatasetSynchronizer
import io.github.towkirahmedrony.salah.core.domain.dataset.sync.SyncThrottlePolicy
import io.github.towkirahmedrony.salah.core.domain.metalprice.LoadPublishedReferencePrices
import io.github.towkirahmedrony.salah.core.domain.metalprice.MetalPriceCache
import io.github.towkirahmedrony.salah.core.domain.metalprice.MetalPriceFreshnessPolicy
import io.github.towkirahmedrony.salah.core.domain.metalprice.MetalPriceRemoteConfig
import io.github.towkirahmedrony.salah.core.domain.metalprice.MetalPriceRepository
import io.github.towkirahmedrony.salah.core.domain.metalprice.RemoteMetalPriceSource
import io.github.towkirahmedrony.salah.core.domain.mosque.MosqueCache
import io.github.towkirahmedrony.salah.core.domain.mosque.MosqueRepository
import io.github.towkirahmedrony.salah.core.domain.mosque.MosqueSearchConfig
import io.github.towkirahmedrony.salah.core.domain.mosque.MosqueSearchSource
import io.github.towkirahmedrony.salah.core.domain.network.NetworkMonitor
import io.github.towkirahmedrony.salah.core.domain.network.NetworkStatusProvider
import io.github.towkirahmedrony.salah.core.domain.mosque.OfflineMapStore
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.ActivePrayerConfigStore
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.PrayerConfigApplier
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.PrayerConfigResolver
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.remote.PrayerConfigRemoteConfig
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.remote.RemotePrayerConfigSource
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.sync.PrayerConfigSyncStateStore
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.sync.PrayerConfigSynchronizer
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.sync.PrayerConfigThrottlePolicy
import io.github.towkirahmedrony.salah.core.domain.repository.BangladeshAreaCatalog
import io.github.towkirahmedrony.salah.core.domain.repository.CalendarRepository
import io.github.towkirahmedrony.salah.core.domain.repository.LocationRepository
import io.github.towkirahmedrony.salah.core.domain.repository.PrayerNotificationPreferencesRepository
import io.github.towkirahmedrony.salah.core.domain.repository.PrayerScheduleRepository
import io.github.towkirahmedrony.salah.core.domain.repository.ProhibitedPeriodsRepository
import io.github.towkirahmedrony.salah.core.domain.repository.TasbihRepository
import io.github.towkirahmedrony.salah.core.domain.repository.UserPreferencesRepository
import io.github.towkirahmedrony.salah.core.domain.startup.StartupSnapshot
import io.github.towkirahmedrony.salah.data.calendar.DeviceClockCalendarRepository
import io.github.towkirahmedrony.salah.data.dataset.LocalDatasetStore
import io.github.towkirahmedrony.salah.data.dataset.remote.HttpTransport
import io.github.towkirahmedrony.salah.data.dataset.remote.SupabaseRemoteDatasetSource
import io.github.towkirahmedrony.salah.data.dataset.remote.UrlConnectionHttpTransport
import io.github.towkirahmedrony.salah.data.dataset.sync.FileDatasetSyncStateStore
import io.github.towkirahmedrony.salah.data.location.AssetBangladeshAreaCatalog
import io.github.towkirahmedrony.salah.data.metalprice.FileMetalPriceCache
import io.github.towkirahmedrony.salah.data.metalprice.SupabaseMetalPriceRepository
import io.github.towkirahmedrony.salah.data.metalprice.SupabaseRemoteMetalPriceSource
import io.github.towkirahmedrony.salah.data.mosque.DefaultMosqueRepository
import io.github.towkirahmedrony.salah.data.mosque.GeoapifyMosqueSource
import io.github.towkirahmedrony.salah.data.mosque.MosqueDao
import io.github.towkirahmedrony.salah.data.mosque.MosqueDatabase
import io.github.towkirahmedrony.salah.data.mosque.MapLibreOfflineMapStore
import io.github.towkirahmedrony.salah.data.mosque.RoomMosqueCache
import io.github.towkirahmedrony.salah.data.location.DataStoreLocationRepository
import io.github.towkirahmedrony.salah.data.notification.AlarmManagerPrayerNotificationScheduler
import io.github.towkirahmedrony.salah.data.notification.AndroidDiagnosticsLogger
import io.github.towkirahmedrony.salah.data.notification.AndroidNotificationChannels
import io.github.towkirahmedrony.salah.data.notification.AndroidNotificationPermissionStatusProvider
import io.github.towkirahmedrony.salah.data.notification.AndroidNotificationSoundPreviewer
import io.github.towkirahmedrony.salah.data.notification.AndroidPrayerNotificationPresenter
import io.github.towkirahmedrony.salah.data.notification.BundledAzanAudioSource
import io.github.towkirahmedrony.salah.data.notification.DataStorePrayerNotificationPreferencesRepository
import io.github.towkirahmedrony.salah.data.notification.MediaPlayerAudioPlaybackEngine
import io.github.towkirahmedrony.salah.data.network.AndroidNetworkMonitor
import io.github.towkirahmedrony.salah.data.network.AndroidNetworkStatusProvider
import io.github.towkirahmedrony.salah.core.domain.notification.PrayerNotificationCoordinator
import io.github.towkirahmedrony.salah.core.domain.notification.PrayerNotificationDeliverer
import io.github.towkirahmedrony.salah.data.preferences.DataStoreUserPreferencesRepository
import io.github.towkirahmedrony.salah.data.preferences.salahPreferencesDataStore
import io.github.towkirahmedrony.salah.data.prayer.AdhanPrayerTimesProvider
import io.github.towkirahmedrony.salah.data.prayer.ProviderBackedPrayerScheduleRepository
import io.github.towkirahmedrony.salah.data.prayer.SynchronizedPrayerScheduleRepository
import io.github.towkirahmedrony.salah.data.prayer.aladhan.HttpAlAdhanRemoteDataSource
import io.github.towkirahmedrony.salah.data.prayer.cache.DataStorePrayerScheduleStore
import io.github.towkirahmedrony.salah.core.domain.widget.PrayerWidgetStateResolver
import io.github.towkirahmedrony.salah.widget.PrayerWidgetRefreshScheduler
import io.github.towkirahmedrony.salah.widget.PrayerWidgetUpdater
import io.github.towkirahmedrony.salah.data.prayerconfig.FilePrayerConfigStore
import io.github.towkirahmedrony.salah.data.prayerconfig.remote.SupabaseRemotePrayerConfigSource
import io.github.towkirahmedrony.salah.data.prayerconfig.sync.FilePrayerConfigSyncStateStore
import io.github.towkirahmedrony.salah.data.prohibited.RuleBookProhibitedPeriodsRepository
import io.github.towkirahmedrony.salah.data.tasbih.DataStoreTasbihRepository
import io.github.towkirahmedrony.salah.data.qibla.AndroidCompassSensorSource
import io.github.towkirahmedrony.salah.data.qibla.AndroidGeomagneticDeclinationProvider
import io.github.towkirahmedrony.salah.data.qibla.AndroidLocationPermissionChecker
import io.github.towkirahmedrony.salah.data.qibla.AndroidLocationProvider
import io.github.towkirahmedrony.salah.feature.app.AppViewModel
import io.github.towkirahmedrony.salah.feature.calendar.CalendarSettingsViewModel
import io.github.towkirahmedrony.salah.feature.calendar.CalendarUiStateFactory
import io.github.towkirahmedrony.salah.feature.calendar.CalendarViewModel
import io.github.towkirahmedrony.salah.feature.home.HomeUiStateFactory
import io.github.towkirahmedrony.salah.feature.home.HomeViewModel
import io.github.towkirahmedrony.salah.feature.location.LocationViewModel
import io.github.towkirahmedrony.salah.feature.mosque.MosqueFinderViewModel
import io.github.towkirahmedrony.salah.feature.notifications.PrayerNotificationSettingsViewModel
import kotlin.random.Random
import io.github.towkirahmedrony.salah.feature.qibla.QiblaViewModel
import io.github.towkirahmedrony.salah.feature.ramadan.RamadanUiStateFactory
import io.github.towkirahmedrony.salah.feature.ramadan.RamadanViewModel
import io.github.towkirahmedrony.salah.feature.settings.SettingsViewModel
import io.github.towkirahmedrony.salah.feature.tasbih.TasbihUiStateFactory
import io.github.towkirahmedrony.salah.feature.tasbih.TasbihViewModel
import io.github.towkirahmedrony.salah.feature.zakat.ZakatUiStateFactory
import io.github.towkirahmedrony.salah.feature.zakat.ZakatViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module
import java.io.File
import java.time.Clock

/**
 * Where an applied (validated, non-bundled) dataset is kept, under `filesDir`.
 *
 * Namespaced by dataset so a second independently published dataset can be added later without moving
 * the first one. The bundled assets are unaffected by anything here.
 */
private const val APPLIED_DATASET_DIRECTORY = "datasets/bd_locations"

/**
 * Where the remote synchronisation state is kept, beside the applied dataset and outside the backup set.
 * See [io.github.towkirahmedrony.salah.data.dataset.sync.FileDatasetSyncStateStore].
 */
private const val DATASET_SYNC_STATE_FILE = "datasets/bd_locations.sync"

/**
 * Where the accepted prayer configuration is kept, under `filesDir` and outside the backup set.
 *
 * Namespaced by slot so a second independently published configuration can be added later without moving
 * the first one. See [io.github.towkirahmedrony.salah.data.prayerconfig.FilePrayerConfigStore].
 */
private const val APPLIED_PRAYER_CONFIG_DIRECTORY = "prayer_config"

/** Where the prayer-configuration synchronisation state is kept, beside the stored configuration. */
private const val PRAYER_CONFIG_SYNC_STATE_FILE = "prayer_config.sync"

/**
 * Where the last validated published reference prices are kept, under `filesDir`.
 *
 * It holds published market rates only — never a user's holdings or debts — so it is replaceable data kept
 * beside the files it belongs with rather than a preference. See
 * [io.github.towkirahmedrony.salah.data.metalprice.FileMetalPriceCache].
 */
private const val METAL_PRICE_CACHE_DIRECTORY = "metal_prices"

/**
 * A small, bounded jitter added to a synchronisation backoff interval, so two devices that failed at the
 * same instant do not retry at the same instant. Capped at a fifth of the interval, which spreads retries
 * without letting one drift far enough to look like "offline". A non-positive interval yields no jitter.
 */
private fun backoffJitter(baseMillis: Long): Long {
    if (baseMillis <= 0L) return 0L
    val bound = baseMillis / 5
    if (bound <= 0L) return 0L
    return Random.nextLong(-bound, bound + 1)
}

/**
 * Single dependency container for Salah.
 *
 * Bindings are declared against domain interfaces, so swapping the prayer provider, the
 * persistence layer, the alarm backing or the Azan audio source is a change here and nowhere else.
 * That is what lets the notification scheduler be unit-tested with fakes for every one of its
 * collaborators while the app runs against the real platform implementations.
 */
val salahModules = module {

    // UTC rather than the default zone: every consumer converts to the zone it actually needs
    // (the prayer location's zone, or the device's current zone) at the moment it needs it, so a
    // device time-zone change takes effect immediately instead of after a process restart.
    single<Clock> { Clock.systemUTC() }

    /**
     * Application-lifetime scope for work that must outlive a broadcast receiver.
     *
     * A manifest receiver gets a short time budget, so the coordinator runs here under `goAsync()`
     * instead of on the receiver's main thread. One shared scope, so nothing can leak a scope per
     * broadcast.
     */
    single<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    // Diagnostics -------------------------------------------------------------
    // Background behaviour — alarms, receivers, reboot recovery — has no screen, so the log is the
    // only evidence it ran. The port keeps the domain testable with a recording fake.
    single<DiagnosticsLogger> { AndroidDiagnosticsLogger() }

    // Local persistence -------------------------------------------------------
    // One DataStore for every preference in Salah: calculation settings, theme, location and
    // notification settings. A second store could disagree with the first about whether
    // notifications are on.
    single<DataStore<Preferences>> { androidContext().salahPreferencesDataStore }
    single<UserPreferencesRepository> { DataStoreUserPreferencesRepository(get()) }
    single<LocationRepository> { DataStoreLocationRepository(get()) }
    // The Bangladesh geography the app runs on: divisions, districts, upazilas and thanas with their
    // published reference coordinates, plus the national boundary the country policy checks against.
    //
    // Two sources, one port. The bundled assets are parsed by AssetBangladeshAreaCatalog exactly as
    // they always were, and LocalDatasetStore puts a validated, applied dataset in front of them when
    // one exists — falling back to the bundled assets when none does, or when the applied one can no
    // longer be read. Callers still ask a BangladeshAreaCatalog for "the dataset" and get whichever is
    // in force, so nothing above this line has to know the concept exists.
    //
    // The applied dataset lives under filesDir, not in DataStore: it is replaceable data whose
    // consistency with the files on disk is the whole point, so it is kept beside them. See
    // docs/ARCHITECTURE.md section 12 and docs/LOCATION_SYSTEM.md section 5.
    single {
        LocalDatasetStore(
            root = File(androidContext().filesDir, APPLIED_DATASET_DIRECTORY),
            bundled = AssetBangladeshAreaCatalog(androidContext(), get()),
            logger = get(),
            clock = get(),
        )
    }
    single<BangladeshAreaCatalog> { get<LocalDatasetStore>() }
    // The same instance, seen through the port the remote synchroniser applies payloads through. Binding
    // it twice keeps exactly one store — and therefore one activation system — while letting the
    // synchroniser depend on the domain port instead of the filesystem implementation.
    single<ActiveDatasetStore> { get<LocalDatasetStore>() }

    // Remote dataset publication ---------------------------------------------
    // Supabase is the publication source for the remotely managed data; this phase wires the location
    // dataset, the prayer configuration and the published reference prices. All three are built from the
    // *same* two compiled values (see app/build.gradle.kts): there is exactly one endpoint and one
    // publishable key in the app, and no second source of truth for either. They are still blank-safe — a
    // build that supplied neither leaves every gate reporting "not configured" and nothing reaches the
    // network — and they are now shape-checked too, so a malformed endpoint is refused here rather than
    // built into a request. No privileged key is ever placed here.
    single {
        DatasetRemoteConfig(
            baseUrl = BuildConfig.SALAH_SUPABASE_URL,
            anonKey = BuildConfig.SALAH_SUPABASE_ANON_KEY,
        )
    }
    single<HttpTransport> { UrlConnectionHttpTransport() }
    // The cheap "is there obviously no network?" hint the two synchronisers consult before a request. It is
    // a single synchronous lookup, not a registered callback, so no continuous connectivity observer runs.
    single<NetworkStatusProvider> { AndroidNetworkStatusProvider(androidContext()) }
    // Connectivity as a flow, for the mosque finder's recovery. The observer is registered only while
    // the screen collects it, so no process-wide connectivity listener is left running.
    single<NetworkMonitor> { AndroidNetworkMonitor(androidContext()) }
    single<RemoteDatasetSource> { SupabaseRemoteDatasetSource(transport = get(), config = get()) }
    single<DatasetSyncStateStore> {
        FileDatasetSyncStateStore(
            file = File(androidContext().filesDir, DATASET_SYNC_STATE_FILE),
            logger = get(),
        )
    }
    // The one place a remote publication can become the active dataset. It reads the user's saved area
    // only as an input to activation and has no way to write user data, so a failed sync cannot clear it.
    single {
        DatasetSynchronizer(
            config = get(),
            source = get(),
            store = get<ActiveDatasetStore>(),
            storedArea = { get<LocationRepository>().location.first()?.area },
            stateStore = get(),
            logger = get(),
            clock = get(),
            // Deterministic defaults for the intervals; the jitter is the only randomness, so two devices
            // that failed together do not retry together. Bounded to a fifth of the interval.
            throttle = SyncThrottlePolicy(jitter = { base -> backoffJitter(base) }),
            networkStatus = get(),
        )
    }

    // Remote prayer-configuration publication --------------------------------
    // The same non-secret Supabase project and publishable key as the dataset source (the same two
    // BuildConfig fields), the same configuration rule, and the same HttpTransport: this adds a second
    // published slot, not a second networking client and not a second credential. With the values
    // supplied, PrayerConfigRemoteConfig.isConfigured is true and the throttled check runs off the main
    // thread; with them blank or malformed it is false and the synchroniser reports "not configured"
    // without touching the network.
    single {
        PrayerConfigRemoteConfig(
            baseUrl = BuildConfig.SALAH_SUPABASE_URL,
            anonKey = BuildConfig.SALAH_SUPABASE_ANON_KEY,
        )
    }
    single<RemotePrayerConfigSource> { SupabaseRemotePrayerConfigSource(transport = get(), config = get()) }
    single<ActivePrayerConfigStore> {
        FilePrayerConfigStore(
            root = File(androidContext().filesDir, APPLIED_PRAYER_CONFIG_DIRECTORY),
            logger = get(),
        )
    }
    single<PrayerConfigSyncStateStore> {
        FilePrayerConfigSyncStateStore(
            file = File(androidContext().filesDir, PRAYER_CONFIG_SYNC_STATE_FILE),
            logger = get(),
        )
    }
    single { PrayerConfigResolver() }
    // Resolves the effective profile once and writes the non-overridden fields back into the one settings
    // store, so every existing reader of PrayerSettings needs no change. It writes exactly one preference
    // group and never touches the time format, the theme, the calendar settings or the location.
    single {
        PrayerConfigApplier(
            resolver = get(),
            userPreferences = get(),
            store = get<ActivePrayerConfigStore>(),
            locations = get(),
            logger = get(),
        )
    }
    single {
        PrayerConfigSynchronizer(
            config = get(),
            source = get(),
            store = get<ActivePrayerConfigStore>(),
            // The active location dataset, read to validate area references in a publication. It is an
            // input to validation and is never written by this path.
            areaDataset = { get<BangladeshAreaCatalog>().dataset() },
            stateStore = get(),
            logger = get(),
            clock = get(),
            // Same bounded jitter as the dataset synchroniser; separate instance because the two slots
            // keep separate state and may be throttled independently.
            throttle = PrayerConfigThrottlePolicy(jitter = { base -> backoffJitter(base) }),
            // After a validated revision becomes active, the effective settings are reapplied so the
            // recalculation and the reminder reconciliation that follow use the new profile.
            onActivated = { get<PrayerConfigApplier>().apply() },
            networkStatus = get(),
        )
    }

    single<PrayerNotificationPreferencesRepository> {
        DataStorePrayerNotificationPreferencesRepository(get())
    }

    // Tasbih counter ----------------------------------------------------------
    // The counter's session, its history and its haptics preference are stored in the *same* single
    // DataStore as every other preference, under the counter's own keys. No second file is created for
    // them: a session is not large enough or hot enough to justify one, and keeping the app's own data in
    // one place is what makes the backup rules and the corruption story single answers. See
    // DataStoreTasbihRepository for why the settings repository was not simply extended instead.
    //
    // The binding is against the port, so the screen could be driven by a fake while the app runs against
    // the store — and so the counter's storage could be moved without touching the view model.
    single<TasbihRepository> { DataStoreTasbihRepository(dataStore = get(), clock = get()) }
    // The same CalendarFormatting instance every other screen formats through, so the numerals on the
    // counter's history are written by the one rule the dates beside them were.
    single { TasbihUiStateFactory(formatting = get()) }

    // Published reference prices ----------------------------------------------
    // The same non-secret Supabase project and publishable key the app's other remote reads use (the same
    // two BuildConfig fields), the same configuration rule, and the same HttpTransport: this adds one read
    // of already-published records, not a second networking client and not a second credential. No
    // privileged key is placed here, and the app never contacts the upstream market-price provider — an
    // administrator workflow reads the provider, reviews it and publishes the records, which is outside
    // this app.
    //
    // With the values supplied, MetalPriceRemoteConfig.isConfigured is true and the read is a request the
    // Zakat screen survives failing; with them blank or malformed the repository answers "not configured"
    // without touching the network, and manual price entry is unaffected either way. See
    // docs/ZAKAT_METHODOLOGY.md §8.5.
    single {
        MetalPriceRemoteConfig(
            baseUrl = BuildConfig.SALAH_SUPABASE_URL,
            anonKey = BuildConfig.SALAH_SUPABASE_ANON_KEY,
        )
    }
    single<RemoteMetalPriceSource> { SupabaseRemoteMetalPriceSource(transport = get(), config = get()) }
    // The last validated set survives process death and device restart, so the Zakat screen can offer a
    // published rate with no connection. It is one file, replaced atomically, and it contains no user data.
    single<MetalPriceCache> {
        FileMetalPriceCache(root = File(androidContext().filesDir, METAL_PRICE_CACHE_DIRECTORY))
    }
    single { MetalPriceFreshnessPolicy() }
    single<MetalPriceRepository> {
        SupabaseMetalPriceRepository(
            source = get(),
            config = get(),
            cache = get(),
            clock = get(),
            freshnessPolicy = get(),
        )
    }
    single { LoadPublishedReferencePrices(repository = get()) }

    // Mosque finder -----------------------------------------------------------
    // The same optional Geoapify key the build already compiles for reverse geocoding. A blank value
    // is a normal "not configured" state: the config reports it, the source makes no request, and the
    // screen explains it rather than crashing. Nothing here logs or stores the key.
    single { MosqueSearchConfig(apiKey = BuildConfig.GEOAPIFY_API_KEY) }
    single<MosqueSearchSource> { GeoapifyMosqueSource(transport = get(), config = get()) }

    // The persistent cache of previously fetched mosques. Room is scoped to this one table and this
    // one file; it is not a second preference store and contains no user data, only public places.
    // A downgrade cannot be migrated by an older build and must not leave a database this build cannot
    // read, so it is discarded explicitly rather than producing an opaque schema exception.
    single {
        Room.databaseBuilder(
            androidContext(),
            MosqueDatabase::class.java,
            MosqueDatabase.NAME,
        )
            .addMigrations(*MosqueDatabase.MIGRATIONS)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
    }
    single<MosqueDao> { get<MosqueDatabase>().mosqueDao() }
    single<MosqueCache> { RoomMosqueCache(dao = get()) }
    // Genuine offline map areas. MapLibre stores the region's style, fonts, sprites and tiles in its own
    // persistent database; Geoapify's open tile policy permits caching and offline storage of its tiles.
    single<OfflineMapStore> { MapLibreOfflineMapStore(androidContext()) }
    single<MosqueRepository> {
        DefaultMosqueRepository(
            config = get(),
            source = get(),
            cache = get(),
            // The one UTC clock the rest of the app reads. It decides the cache timestamp written on a
            // successful fetch and the age cutoff used to prune, so a test can pin both.
            clock = get(),
            // Skips a doomed request on a plainly offline device so the cache is reached immediately.
            networkStatus = get(),
        )
    }

    // Zakat -------------------------------------------------------------------
    // The calculator itself has no repository and no stored state on purpose. The values a user enters are
    // the most sensitive data the app ever handles, and the strongest privacy posture is not to keep them:
    // nothing is written, so nothing can leak, be backed up or be recovered from the device. The screen
    // says so, and the inputs live in the view model for as long as the screen is open. See
    // docs/ZAKAT_METHODOLOGY.md §8.4.
    //
    // The only thing Zakat retrieves is the *published* reference price for each metal — a read of records
    // an administrator approved, with no user data in the request and no write path at all. The retrieval
    // is a separate object the view model is given, so the calculation stays independent of it: the engine
    // below is a pure object with no dependencies, and nothing to bind for it.
    single { ZakatUiStateFactory(formatting = get()) }

    // Start-up snapshot -------------------------------------------------------
    // The two values the location gate and Home need before they can render anything correct, read
    // once and published hot so the first composition can read them without waiting for a dispatch
    // the first frame would queue behind. Resolved during application start-up; see StartupSnapshot.
    single {
        StartupSnapshot(
            storedLocationSource = get<LocationRepository>().location,
            prayerSettingsSource = get<UserPreferencesRepository>().prayerSettings,
            scope = get(),
        )
    }

    // Location-local day ------------------------------------------------------
    // One authoritative answer to "which zone is a location-dependent civil day decided in": the
    // configured location's own zone, or the device's own when nothing is configured. The calendar
    // repository and the Calendar screen both read this same instance, so the date line above the
    // prayer times and the times themselves cannot land on two different civil days.
    //
    // It projects StartupSnapshot — the same read of the same LocationRepository that the location gate
    // and Home already use — because a screen may need the answer synchronously while it is being
    // constructed (the Calendar screen picks the month to open on before it can collect anything), and
    // that snapshot is exactly the value this application publishes hot for that purpose.
    single { LocationDayZone(storedLocation = get<StartupSnapshot>().storedLocation) }

    // Calendar ----------------------------------------------------------------
    // The four converters are pure, stateless and cheap, so they are singletons: two instances could
    // only ever produce the same answer, and sharing them keeps the repository, the coordinator and the
    // Ramadan screen on exactly the same rules.
    single { BanglaCalendar() }
    single { HijriCalendar() }
    single { RamadanCalendar(hijriCalendar = get()) }
    // Resolves the next fasting event from the calculated schedules; pure, stateless and cheap, so the
    // Ramadan screen can refresh it on a one-second tick without touching the prayer engine.
    single { FastingCountdownResolver() }
    single { GregorianCalendarGrid() }
    single { CalendarFormatting() }
    // The two converters decide which Gregorian days the selected calendar system's month covers.
    single { CalendarMonthResolver(banglaCalendar = get(), hijriCalendar = get()) }
    single<CalendarRepository> {
        DeviceClockCalendarRepository(
            clock = get(),
            // The repository's *inputs* are the stored calendar settings, so moving the Hijri offset or
            // the date language re-emits today and the displayed month instead of waiting for a restart.
            settings = get<UserPreferencesRepository>().calendarSettings,
            // The interface language is the locale "follow the device" now means for today's date
            // lines, so Home's weekday and dates are written in the language the rest of the screen is
            // in. An explicit date-language choice still wins. See docs/LOCALIZATION.md section 6.
            interfaceLanguage = get<UserPreferencesRepository>().appLanguage,
            // The day is a *location-local* one, so the date lines above the prayer times and the times
            // themselves cannot name two different civil days. See docs/CALCULATION_CORRECTNESS_REVIEW.md §3.
            dayZone = get(),
            banglaCalendar = get(),
            hijriCalendar = get(),
            ramadanCalendar = get(),
            grid = get(),
            formatting = get(),
            monthResolver = get(),
        )
    }
    single { CalendarUiStateFactory(formatting = get()) }
    single { RamadanUiStateFactory(formatting = get()) }

    // Prayer data -------------------------------------------------------------
    // The local astronomical engine. Offline, no account, no permission.
    single<PrayerTimesProvider> { AdhanPrayerTimesProvider(clock = get()) }
    // The local, in-memory schedule cache, keyed by the full request. It is wrapped by the unified
    // repository below and remains the permanent offline source.
    single {
        ProviderBackedPrayerScheduleRepository(
            provider = get(),
            clock = get(),
        )
    }

    // AlAdhan daily schedule synchronisation --------------------------------
    // AlAdhan is the only remote prayer-time provider. No key and no account are involved, and the
    // endpoint is built from the user's own coordinates and calculation settings. The response is
    // validated before it can become a schedule, and only a schedule that differs from the local
    // calculation is stored as an override; a matching one leaves local calculation in force.
    // See docs/PRAYER_TIME_SYNC.md.
    single { AlAdhanResponseParser() }
    single<AlAdhanRemoteDataSource> {
        HttpAlAdhanRemoteDataSource(
            // The app's existing minimal HTTP transport: no second networking client.
            transport = get(),
            parser = get(),
        )
    }
    single { AlAdhanScheduleFactory(clock = get()) }
    // Materialises the complete derived day — prohibited windows, night boundaries, Duha/Ishraq,
    // Awwabin and Tahajjud — with the same calculators and rule set the screens use, so a cached
    // schedule and a freshly calculated one can never describe different boundaries.
    single {
        ScheduleBoundaryCalculator(
            ruleSet = get<ProhibitedRuleBook>().activeRuleSet() ?: ConfiguredProhibitedRuleSet.DEFAULT,
        )
    }
    single { PrayerScheduleComparison() }
    // One persistent store, seen through both ports: the cached complete schedule and the daily
    // attempt record live in the app's single DataStore, under two separate keys.
    single { DataStorePrayerScheduleStore(dataStore = get(), logger = get()) }
    single<PrayerScheduleCache> { get<DataStorePrayerScheduleStore>() }
    single<DailySyncStateStore> { get<DataStorePrayerScheduleStore>() }
    single {
        DailyScheduleSynchronizer(
            source = get(),
            cache = get(),
            syncState = get(),
            localProvider = get(),
            scheduleFactory = get(),
            boundaries = get(),
            comparison = get(),
            networkStatus = get(),
            logger = get(),
            clock = get(),
        )
    }
    // The one schedule source every screen, widget and reminder reads: a validated API schedule for
    // the exact request when one exists, otherwise the local engine. It observes the cache, so a
    // synchronisation that stores an override reaches every dependent flow without a refresh.
    single<PrayerScheduleRepository> {
        SynchronizedPrayerScheduleRepository(
            local = get<ProviderBackedPrayerScheduleRepository>(),
            cache = get(),
            logger = get(),
        )
    }
    // Prohibited prayer windows. The rule book carries the application's own documented policy,
    // whose boundaries are explicit parameters and whose verification state is CONFIGURED rather
    // than REVIEWED — the screens disclose that. Swapping in a reviewed rule set is a data change
    // here and does not touch the calculator, the view model or the UI.
    // See docs/FORBIDDEN_PRAYER_TIMES.md.
    single { ConfiguredProhibitedRuleSet.ruleBook() }
    single { ProhibitedPeriodCalculator() }
    single { ProhibitedPeriodStatusResolver() }
    single<ProhibitedPeriodsRepository> {
        RuleBookProhibitedPeriodsRepository(ruleBook = get(), calculator = get())
    }

    // Solar geometry and the night interval -----------------------------------
    // Both are pure functions of the schedule the engine already produced: the solar resolver reads
    // the offset-free solar events, and the night calculator reads the effective Maghrib and the
    // following day's effective Fajr. Neither performs astronomy of its own, so Salah still has
    // exactly one prayer-time engine. See docs/SOLAR_AND_NIGHT_PERIODS.md.
    single { SolarDayResolver() }
    single { NightPeriodCalculator() }

    // Notifications -----------------------------------------------------------
    // The planner is pure: it decides what should be scheduled and nothing else.
    single { PrayerNotificationPlanner() }
    single<NotificationPermissionStatusProvider> { AndroidNotificationPermissionStatusProvider(androidContext()) }
    single { AndroidNotificationChannels(androidContext()) }
    single<PrayerNotificationScheduler> {
        AlarmManagerPrayerNotificationScheduler(
            context = androidContext(),
            permissions = get(),
            logger = get(),
        )
    }
    single<PrayerNotificationPresenter> { AndroidPrayerNotificationPresenter(androidContext()) }
    single<NotificationSoundPreviewer> { AndroidNotificationSoundPreviewer(androidContext()) }

    // Azan audio. The CC0 Adhan recording ships in res/raw/azan.ogg and is played by the Adhan
    // notification channel; the source reports its location and credit to the settings screen.
    // See docs/PRAYER_NOTIFICATIONS.md §6.
    single<AzanAudioSource> { BundledAzanAudioSource(androidContext()) }
    single<AudioPlaybackEngine> { MediaPlayerAudioPlaybackEngine(androidContext()) }
    single { AzanPlaybackManager(audioSource = get(), engine = get(), logger = get()) }

    // The delivery path: one class decides whether a fired alarm becomes a visible reminder.
    single {
        PrayerNotificationDeliverer(
            notificationSettings = get(),
            userPreferences = get(),
            locations = get(),
            permissions = get(),
            presenter = get(),
            logger = get(),
            clock = get(),
        )
    }

    // The single reconciliation entry point every trigger funnels through: app start, settings
    // change, location change, reboot, clock or time-zone change, app update, and delivery.
    single {
        PrayerNotificationCoordinator(
            planner = get(),
            notificationSettings = get(),
            userPreferences = get(),
            locations = get(),
            schedules = get(),
            scheduler = get(),
            permissions = get(),
            logger = get(),
            clock = get(),
            // Which dates are in Ramadan, from the same converter the calendar screens use. Moving the
            // Hijri offset therefore moves the Sehri and Iftar reminders on the next reconciliation.
            ramadanCalendar = get(),
            // The widget is re-rendered from the same signal that re-plans the reminders, so a
            // location or calculation change reaches the home screen without it polling anything.
            onReconciled = { get<PrayerWidgetUpdater>().refreshAll() },
        )
    }

    // Qibla -------------------------------------------------------------------
    // The bearing is pure geography: a calculator plus the coordinates it is given. It needs no
    // permission, no network and no sensor, which is why it is bound independently of the compass.
    single { QiblaCalculator() }

    // The device sensors and the platform location service, behind ports so the screen is testable
    // and so a device without a magnetometer degrades to "bearing only" rather than failing.
    single<CompassSensorSource> { AndroidCompassSensorSource(androidContext(), get()) }
    single<GeomagneticDeclinationProvider> { AndroidGeomagneticDeclinationProvider() }
    single<LocationPermissionChecker> { AndroidLocationPermissionChecker(androidContext()) }
    single<LocationProvider> { AndroidLocationProvider(androidContext(), get(), get()) }

    // Domain ------------------------------------------------------------------
    single { NextPrayerResolver() }
    single { CurrentPrayerPeriodResolver() }
    single {
        HomeUiStateFactory(
            nextPrayerResolver = get(),
            currentPrayerResolver = get(),
            prohibitedStatusResolver = get(),
            solarDayResolver = get(),
            nightPeriodCalculator = get(),
            // The Home Qibla card reads the same bearing calculator the Qibla screen does, so the two
            // can never disagree about the direction to the Kaaba.
            qiblaCalculator = get(),
        )
    }

    // Home-screen widget ------------------------------------------------------
    // The widget is a *reader* of the app's data, not a second copy of its logic: the stored location
    // and prayer settings, the one prayer-time engine behind PrayerScheduleRepository, and the same
    // domain resolver Home uses to identify the open period. Nothing on this path calculates a time,
    // so the home screen and the app cannot disagree about when Fajr is.
    //
    // The palette and the strings are resolved per render from the appearance preferences, so a theme
    // or language change reaches the widget on its next update without a second source of truth.
    single { PrayerWidgetStateResolver(currentPrayerResolver = get()) }
    single { PrayerWidgetRefreshScheduler(context = androidContext()) }
    single {
        PrayerWidgetUpdater(
            context = androidContext(),
            locations = get(),
            preferences = get(),
            schedules = get(),
            resolver = get(),
            scheduler = get(),
            clock = get(),
        )
    }

    // Presentation ------------------------------------------------------------
    viewModel {
        AppViewModel(
            userPreferencesRepository = get(),
            startup = get(),
            areaCatalog = get(),
            permissions = get(),
        )
    }
    // One view model for the first-launch location setup and the location screen: they differ in what
    // they say, not in what they do, so both use the same policy, the same repository write and the
    // same notification reconciliation.
    viewModel {
        LocationViewModel(
            locations = get(),
            catalog = get(),
            locationProvider = get(),
            permissionChecker = get(),
            coordinator = get(),
            logger = get(),
            clock = get(),
        )
    }
    viewModel {
        HomeViewModel(
            startup = get(),
            prayerScheduleRepository = get(),
            calendarRepository = get(),
            prohibitedPeriodsRepository = get(),
            uiStateFactory = get(),
            // The dashboard layout is read and written through the one preference store, so it
            // survives process death and stays independent of the prayer and location settings.
            userPreferencesRepository = get(),
            clock = get(),
        )
    }
    // One view model for the General, Appearance and Prayer times screens: they read and write the same
    // two preferences (the theme and the calculation settings), and the location has moved to
    // LocationViewModel, which is where every write of a location now happens.
    viewModel {
        // The coordinator is injected because a calculation change moves every scheduled time; the
        // reconciliation that follows the write is what keeps the reminders in step with it.
        SettingsViewModel(userPreferencesRepository = get(), coordinator = get(), applier = get())
    }
    viewModel {
        CalendarViewModel(
            calendarRepository = get(),
            userPreferencesRepository = get(),
            uiStateFactory = get(),
            clock = get(),
            // The same zone source the repository reads, so the month this screen opens on contains the
            // day the repository marks as today.
            dayZone = get(),
            // The location and prayer settings, read hot, and the same offline-first schedule repository
            // Home and the reminders use, so the times beside the selected date are the timetable's own.
            startup = get(),
            prayerScheduleRepository = get(),
        )
    }
    // The coordinator is injected for the Hijri offset, which moves the Ramadan window the Sehri and
    // Iftar reminders are planned from.
    viewModel { CalendarSettingsViewModel(userPreferencesRepository = get(), coordinator = get()) }
    viewModel {
        RamadanViewModel(
            calendarRepository = get(),
            userPreferencesRepository = get(),
            locationRepository = get(),
            prayerScheduleRepository = get(),
            notificationPreferences = get(),
            coordinator = get(),
            uiStateFactory = get(),
            countdownResolver = get(),
            clock = get(),
        )
    }
    viewModel {
        QiblaViewModel(
            locations = get(),
            areaCatalog = get(),
            compassSensor = get(),
            locationProvider = get(),
            permissionChecker = get(),
            declinationProvider = get(),
            qiblaCalculator = get(),
            // The screen writes the app's one location, so an adopted fix must reschedule the reminders.
            coordinator = get(),
            logger = get(),
            clock = get(),
        )
    }
    viewModel {
        PrayerNotificationSettingsViewModel(
            notificationPreferences = get(),
            locationRepository = get(),
            permissions = get(),
            coordinator = get(),
            soundPreviewer = get(),
            azanPlayback = get(),
            userPreferences = get(),
        )
    }
    // The Tasbih counter's one view model, and the only holder of its state. The counter is not read by
    // Home, the reminders or anything else, so there is nothing that could end up with a second copy of a
    // session to disagree with this one.
    viewModel {
        TasbihViewModel(
            repository = get(),
            userPreferencesRepository = get(),
            uiStateFactory = get(),
            clock = get(),
        )
    }

    viewModel {
        ZakatViewModel(
            userPreferencesRepository = get(),
            uiStateFactory = get(),
            loadReferencePrices = get(),
            clock = get(),
        )
    }

    // Mosque finder. It reads the saved location and the selected language, asks the shared location
    // port for a one-shot fix only when the user requests one, and delegates all data work to the
    // repository. The screen has no logic beyond rendering this state.
    viewModel {
        MosqueFinderViewModel(
            repository = get(),
            locations = get(),
            userPreferences = get(),
            locationProvider = get(),
            permissionChecker = get(),
            config = get(),
            networkMonitor = get(),
            offlineMapStore = get(),
        )
    }
}
