package io.github.towkirahmedrony.salah

import android.content.Intent
import android.os.Bundle
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import io.github.towkirahmedrony.salah.core.domain.dataset.sync.DatasetSyncTrigger
import io.github.towkirahmedrony.salah.core.domain.dataset.sync.DatasetSynchronizer
import io.github.towkirahmedrony.salah.core.domain.location.LocationSetupState
import io.github.towkirahmedrony.salah.core.domain.notification.PrayerNotificationCoordinator
import io.github.towkirahmedrony.salah.core.domain.notification.ReconcileReason
import io.github.towkirahmedrony.salah.core.domain.prayer.PrayerScheduleRequest
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.DailyScheduleSynchronizer
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.DailySyncResult
import io.github.towkirahmedrony.salah.core.domain.prayer.aladhan.DailySyncTrigger
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.sync.PrayerConfigSyncTrigger
import io.github.towkirahmedrony.salah.core.domain.prayerconfig.sync.PrayerConfigSynchronizer
import io.github.towkirahmedrony.salah.core.domain.repository.LocationRepository
import io.github.towkirahmedrony.salah.core.domain.repository.UserPreferencesRepository
import io.github.towkirahmedrony.salah.feature.app.AppViewModel
import io.github.towkirahmedrony.salah.navigation.SalahApp
import io.github.towkirahmedrony.salah.navigation.SalahDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.context.GlobalContext
import java.time.Clock
import java.time.ZonedDateTime

/** Single-activity host for the Compose UI. */
class MainActivity : ComponentActivity() {

    private val appViewModel: AppViewModel by viewModel()

    /**
     * The destination a home-screen widget asked Salah to open, or `null` for an ordinary launch.
     *
     * Held as state rather than read from the intent inside composition so that a tap arriving while
     * Salah is already open — delivered through [onNewIntent] — moves the screen too, and not only a
     * cold start.
     */
    private val widgetDestination = mutableStateOf<String?>(null)

    /**
     * How many widget navigations have been requested, `onCreate` included.
     *
     * The route alone is not enough to act on a second tap: [mutableStateOf] only notifies its
     * readers when the value *changes*, so tapping the widget again while Salah is already open on
     * the timetable would otherwise be a no-op, and tapping it from another screen would leave the
     * user there. The counter makes every tap a distinct request, whichever screen is showing.
     */
    private val widgetNavigationCount = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyWidgetIntent(intent)
        StartupTrace.mark("activity_onCreate")
        enableEdgeToEdge()
        setContent {
            SalahApp(
                requestedDestination = widgetDestination.value,
                requestedDestinationCount = widgetNavigationCount.intValue,
            )
        }
        StartupTrace.mark("setContent_called")

        // The first frame the framework is about to run after setContent — the closest thing to an
        // "opened" signal available without adding a tracing dependency.
        //
        // It is NOT proof that Compose content has been drawn. It marks the start of the first
        // frame's traversal, and the first frame here is the skeleton, not the Home screen; nothing in
        // this trace separates "the skeleton was drawn" from "the Home content was drawn". Read it as
        // "the UI was ready to draw its first frame", nothing stronger.
        Choreographer.getInstance().postFrameCallback {
            StartupTrace.mark("first_frame_callback")
        }

        // A foreground trigger for the remote dataset check. Entirely non-blocking and off the main
        // thread: the synchroniser's own throttle suppresses it if a check ran recently, and everything
        // it can do is optional — the app is fully usable while it runs and if it fails. It is started
        // here rather than awaited anywhere because nothing on the screen depends on it.
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                GlobalContext.get().get<DatasetSynchronizer>().synchronize(DatasetSyncTrigger.FOREGROUND)
            }
        }

        // The same foreground trigger for the remote prayer configuration. It is the counterpart of the
        // dataset check above and of the trigger model the synchronisers document
        // (`docs/DATA_RELIABILITY.md` §5): the published calculation configuration is re-checked when the
        // app comes to the foreground, not only at the next cold start, so a revision that became current
        // while the app was backgrounded is adopted on the next foreground. Shaped exactly like the dataset
        // trigger — off the main thread, `runCatching`, not awaited anywhere — because the
        // prayer-configuration synchroniser owns its own throttle, consults the same network gate before any
        // request, and can only leave the active configuration unchanged when anything fails. Nothing on
        // screen depends on it, so the first frame and the location gate never wait on it.
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                GlobalContext.get()
                    .get<PrayerConfigSynchronizer>()
                    .synchronize(PrayerConfigSyncTrigger.FOREGROUND)
            }
        }

        // Temporary: record when the location gate stops being undecided. It is written to Logcat
        // (`adb logcat -s SalahStartup`) with every other mark, not to a dialog.
        lifecycleScope.launch {
            val setup = appViewModel.locationSetup.first { it !is LocationSetupState.Checking }
            StartupTrace.mark("gate_open")
            // `gate_open` is true for every state that is not `Checking`, which includes the two that
            // send the user to location setup. Only `Complete` reaches the Home screen, so which one
            // it was is recorded separately rather than being read into `gate_open`.
            StartupTrace.mark(
                if (setup is LocationSetupState.Complete) "gate_complete" else "gate_requires_setup",
            )
        }
    }

    /**
     * The foreground trigger for the daily AlAdhan synchronisation.
     *
     * `onStart` covers both a cold start and a return from the background, which are the two moments
     * the policy names. The synchroniser's own attempt record makes a second call on the same day and
     * configuration a no-op — the app-start path may already have run — so this cannot cause a second
     * request. Everything is off the main thread and non-blocking; the screen never waits for it.
     *
     * When a validated API schedule is adopted, the times the reminders and the widget were planned
     * from have changed, so the one reconciliation entry point is invoked with the schedule they now
     * belong to. That also re-renders the home-screen widget.
     */
    override fun onStart() {
        super.onStart()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val koin = GlobalContext.get()
                val location = koin.get<LocationRepository>().location.first()
                    ?: return@runCatching
                val settings = koin.get<UserPreferencesRepository>().prayerSettings.first()
                val clock = koin.get<Clock>()
                val request = PrayerScheduleRequest(
                    date = ZonedDateTime.ofInstant(clock.instant(), location.zoneId).toLocalDate(),
                    location = location,
                    profile = settings.toProfile(),
                )

                val result = koin.get<DailyScheduleSynchronizer>()
                    .synchronize(DailySyncTrigger.FOREGROUND, request)

                if (result is DailySyncResult.Adopted) {
                    koin.get<PrayerNotificationCoordinator>()
                        .reconcile(ReconcileReason.EXPLICIT)
                }
            }
        }
    }

    /**
     * A second launch while Salah is already open.
     *
     * The widget's `PendingIntent` reuses this app's existing task, so a tap on the home screen while
     * the app is in the background is delivered here rather than starting a second copy of the app.
     * Without this the destination carried by the new intent would be dropped.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyWidgetIntent(intent)
    }

    /**
     * Records the destination [intent] asks for, if any.
     *
     * An ordinary launch has no extra and leaves both values untouched, so the shell keeps showing
     * whatever screen it was on rather than being sent back to Home.
     */
    private fun applyWidgetIntent(intent: Intent) {
        val destination = intent.widgetDestination() ?: return
        widgetDestination.value = destination
        widgetNavigationCount.intValue++
    }

    /**
     * The app destination a home-screen widget asked for, or `null`.
     *
     * Read through [SalahDestination.fromRoute] rather than used as a raw string. The extra is only
     * ever set by Salah's own widget, but validating it against the declared destinations means a
     * spoofed intent cannot navigate the app somewhere the graph does not declare.
     */
    private fun Intent.widgetDestination(): String? =
        SalahDestination.fromRoute(getStringExtra(EXTRA_DESTINATION))?.route

    companion object {
        /**
         * The extra a home-screen widget sets to open one of Salah's own destinations.
         *
         * The value is a route from [SalahDestination], never free text.
         */
        const val EXTRA_DESTINATION = "io.github.towkirahmedrony.salah.extra.DESTINATION"
    }
}
