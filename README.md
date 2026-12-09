# Salah — Your Complete Islamic Companion

Salah is an **offline-first Islamic companion for Android**: prayer times, calendars, Ramadan
tooling and Islamic utilities designed to keep working without an internet connection and
without an account.

> **Current status:** the project foundation, the **local prayer-time calculation engine**,
> **AlAdhan daily schedule synchronisation**, **prayer notifications**, the **Qibla compass**, the
> **calendar system** (Gregorian, Bangladesh Bangla, Hijri, and a Ramadan calendar with
> Sehri/Iftar times and reminders) and the **remote publication path** — an optional, revisioned
> Supabase dataset and prayer-configuration sync — are implemented and covered by tests. The remote path is deliberately optional: it is unit-tested
> against fakes and is **not** yet verified against a live Supabase project, and every feature keeps
> working offline without it. Several long-term features described below are *planned*. This README
> states exactly which is which, and the app itself labels unimplemented sections as “Not implemented
> yet” instead of showing placeholder data.

---

## What works today

| Area | Status |
|---|---|
| Project foundation (Gradle 9.8.1, AGP 9.3.3, Kotlin 2.4.21, Material 3, Koin) | Implemented |
| Design system: emerald/ivory light + dark themes, typography, custom glyphs | Implemented |
| **Prayer calculation** — local Adhan engine: five prayers plus true sunrise, solar noon and sunset; calculation method, Asr method, high-latitude rule and per-prayer minute adjustments | **Implemented, offline, without permissions** |
| **AlAdhan daily schedule synchronisation** — the complete day (five prayers, sunrise/sunset, prohibited windows, Islamic midnight, last third, Ishraq/Duha, Awwabin, Tahajjud) compared with AlAdhan's published timings and, when they differ, served from a validated DataStore cache; one request per day per configuration, with the local engine as the permanent offline floor. See [`docs/PRAYER_TIME_SYNC.md`](docs/PRAYER_TIME_SYNC.md) | **Implemented, unit-tested; not yet verified against the live API on a device** |
| Prayer settings screen (method, Asr, high-latitude rule, time format, manual adjustments) | Implemented, persisted locally |
| Manual location (validated coordinates + IANA zone), stored on device | Implemented |
| Next prayer + countdown resolved from the real schedule | Implemented |
| Home screen: branding, Gregorian/Bangla/Hijri date header, location, calculation indicator, timetable, solar events, next-prayer card, prohibited-times section, shortcuts, data-source status | Implemented |
| **Prayer notifications** — reminders at the calculated prayer times, scheduled with `AlarmManager` from the same offline schedule the Home screen shows | **Implemented, offline** |
| **Qibla bearing** — initial great-circle direction to the Kaaba, in degrees from true north, plus the great-circle distance | **Implemented, offline** |
| **Qibla compass** — real sensor-driven dial with heading, signed turn and alignment, built on the fused rotation vector with two documented fallbacks | **Implemented** |
| Magnetic declination from the platform's World Magnetic Model, applied to the heading exactly once | Implemented |
| Location from the device on request (approximate or precise) with timeouts, permission and service states | Implemented |
| Manual coordinates that need no permission and no network, stored in the existing location repository | Implemented |
| **Bundled Bangladesh administrative dataset** — 8 divisions, 64 districts and 507 upazilas/thanas with published reference coordinates, plus the simplified national boundary | **Implemented, offline** |
| **Remote location-dataset publication** (Supabase) — an immutable, checksummed dataset revision is checked for, downloaded, validated and activated atomically, with the bundled data as the permanent fallback | **Implemented, unit-tested; read surface verified live, no publication published yet** |
| **Remote prayer configuration** (Supabase) — published, immutable calculation-profile revisions that supply the engine's *inputs* (method, Asr convention, high-latitude rule, per-prayer corrections). Resolved for the user's Bangladesh division, district or upazila, with an explicit user choice always winning and the bundled default as the floor | **Implemented, unit-tested; read surface verified live, no revision published yet** |
| **Named locality layer** — 1 216 urban neighbourhoods from OpenStreetMap, each joined to the district that contains it, so a device fix in a city reads *Mirpur, Dhaka* rather than a whole city corporation | **Implemented, offline** |
| **One location display-name policy** — the locality, the upazila/thana or the district, de-duplicated, composed once and shown the same way on Home, Prayer, Qibla and Location | **Implemented** |
| **Division → district → upazila picker** for choosing a location by area, with a search over the same bundled dataset above it — Bangla or English, matched and ranked in the interface language — and with no permission and no network | **Implemented** |
| **Bangladesh-only location policy** with an explicit boundary tolerance, and a location the policy cannot place reported as unsupported rather than converted | **Implemented** |
| Location provenance and freshness, so a saved position is never presented as a current one | Implemented |
| Compass calibration guidance from the platform's own accuracy signal, with a warm-up gate; no invented accuracy score | Implemented |
| Qibla screen states for permission denied, services off, timeout, no sensor, tilted device and undefined direction | Implemented |
| Per-prayer notification settings: enable, sound (device default / bundled Salah chime / silent), vibration, optional advance reminder | Implemented, persisted locally |
| Global master switch, separate sunrise (solar event) reminder, sound preview, schedule status | Implemented |
| Reboot, clock, time-zone, date and app-update recovery; duplicate-alarm prevention; exact-alarm fallback | Implemented |
| Prayer notification settings screen, reached from Settings | Implemented |
| **Gregorian calendar** — device date, navigable month grid, today distinguished from the selection, selected-day details, locale week order | **Implemented, offline** |
| **Bangladesh Bangla calendar** — conversion under the 2019 rules, with the verified range stated and refused outside it | **Implemented, offline** |
| **Hijri calendar** — Umm al-Qura conversion from the platform's own `java.time` table, a user day offset, and observances derived from the lunar date | **Implemented, offline, always labelled as an estimate** |
| **Ramadan calendar** — estimated window, daily table with Ramadan day number, Gregorian, Bangla and Hijri dates, Sehri end, Fajr, optional precautionary Imsak, Iftar and Maghrib, a next-fasting-event countdown, and the provenance of the times | **Implemented, offline** |
| **Sehri, Iftar and optional Imsak reminders** — scheduled from the same calculated Fajr and Maghrib (and, for Imsak, a separately configured interval before Fajr) through the existing notification subsystem, only on the days the calendar places inside Ramadan | **Implemented, offline** |
| **Zakat calculator** — cash and eligible bank balances, foreign currency at a rate the user supplies, gold and silver by weight and price, business stock, collectible receivables, doubtful receivables (excluded), and deductible liabilities; gold- and silver-based nisab with both published weight pairs; a transparent breakdown showing which rule produced each figure; no prices are fetched. Nothing entered is saved. See `docs/ZAKAT_METHODOLOGY.md` | **Implemented, offline** |
| **Tasbih counter** — a count with increment, undo, confirmed reset and a confirmed new session; a configurable target with a progress reading and a completion notice; the session preserved across app restarts; optional haptic feedback; and a local history of finished sessions with a documented 30-session retention limit and a confirmed clear. No dhikr text, no religious content and no network — see `docs/TASBIH_COUNTER.md` | **Implemented, offline** |
| Calendar settings: default view, Hijri adjustment, date language (Bangla or Latin script and numerals) | Implemented, persisted locally |
| Navigation: Home, Calendar, Tools and Settings in the bottom bar, with the Prayer timetable, Qibla, Ramadan and the Tasbih counter reached from Tools (the first two also from Home), and Notifications, Location and Calendar settings reached from Settings | Implemented (every destination is a real screen, and every screen is one of the destinations `SalahDestination` declares; nothing renders `PlannedFeatureScreen`) |
| Loading, empty, error and offline states | Implemented |
| Unit tests for engine, domain, data, location, calendar, Ramadan, the Tasbih counter, the Zakat calculator (engine, reference cases and screen state), the notification subsystem, Home mapping, the first-launch location gate, the Qibla feature, the dataset publication path, the prayer-configuration path, the bottom navigation, the Settings structure, and the offline-sync reliability hardening (backoff, offline gating, freshness, state-file migration) | Implemented (over 1 200 `@Test` methods in `app/src/test`) |
| GitHub Actions release APK build (tests + lint + signed artifact + GitHub Release on version tags) | Implemented |
| **Adhan notification sound** (bundled CC0 recording, offline, per prayer) | **Implemented** — `res/raw/azan.ogg` is selectable as a prayer's sound and played by the dedicated `salah_prayer_azan_*` notification channel; device playback is not yet verified on hardware |
| Prohibited prayer-time intervals | Implemented, with a documented policy: sunrise-ascent, solar-noon (zawal) and sunset-setting intervals, each with start, end, anchor event, status and countdown. The minute boundaries are this app's configured policy, not a reviewed ruling — see `docs/FORBIDDEN_PRAYER_TIMES.md` |
| A moon-sighting or authority-confirmed Hijri date, and an integrated authority Sehri/Iftar timetable | **Not implemented** — so no date or time is ever labelled as confirmed |
| Zakat on agricultural produce, livestock, minerals, shares, provident funds or property held for resale; the Maliki and Hanbali zakat treatments | Deliberately out of scope — each has its own rate or trigger, recorded in `docs/ZAKAT_METHODOLOGY.md` §4.6 and §9 |
| Quran, widgets, Room | Not implemented |
| Any network use beyond the daily AlAdhan check and the two optional publication checks | **Not implemented** — no analytics, account or content request exists |

## Why it looks the way it does

Salah only shows values it actually has:

- The **Gregorian date** comes from the device clock — a real value.
- The **Bangla date** is converted on device from the Bangladesh civil rules revised in 2019, and is
  offered only for the years those rules are verified for. Where a date is outside that range the
  screen says so instead of approximating.
- The **Hijri date is an estimate and says so.** It comes from the Umm al-Qura table built into the
  platform, is labelled as an estimate wherever it appears, and is never presented as confirmed by
  any authority — because Salah has no moon-sighting source integrated. A day offset lets the user
  align it with their community; the result is still reported as an estimate.
- **Ramadan is derived, never hard-coded.** The estimated window comes from that same Hijri
  calculation, and when no reliable window can be derived the screen shows none rather than a
  guessed date.
- **Sehri and Iftar are the existing prayer times.** Sehri ends at the calculated Fajr and Iftar is
  the calculated Maghrib, read from the same schedule the Home screen and the reminders use. Salah
  adds no buffer to either and does not claim to reproduce any authority's timetable. See
  [`docs/CALENDAR_SYSTEM.md`](docs/CALENDAR_SYSTEM.md).
- **Imsak is a separate precaution, never the end of Sehri.** Salah has no Imsak rule of its own: the
  user configures an interval (minutes before the calculated Fajr) or there is no Imsak time at all.
  When configured, it is shown and scheduled separately from the Sehri deadline and never presented as
  it.
- **Prayer times** are calculated on the device by a local astronomical engine from the configured
  coordinates, the date and the selected method. They appear only when a **complete** schedule
  exists for **today at the configured location**; otherwise the screen explains why (no location,
  polar twilight, or a provider failure) and shows no invented values.
- **Sunrise, solar noon and sunset** are modelled and rendered as **solar events**, never as
  prayers, and are read from an unadjusted engine call so a method's offsets cannot move them.
- **Prohibited prayer times** follow an explicit, documented policy. The card names the convention in
  that no reviewed rules have been configured.
- **Timings are shown with the settings behind them** — the calculation method and Asr method are
  disclosed, and any manual minute adjustment is labelled next to the time it moved.
- **Reminders come from those same calculated times.** The scheduler reads the identical
  `PrayerScheduleRepository` the Home screen reads, so a reminder can never announce a time the
  timetable does not show, and a missing timetable produces **no** reminder rather than a guessed
  one.
- **Azan audio is not bundled and is not pretended.** No recording ships, so the settings screen
  states that playback is unavailable and why, rather than showing a switch that could never be
  turned on.
- **Android's limits are stated, not glossed over.** If exact alarms are not permitted, if
  notification permission is denied, or if a channel has been silenced by the user, the app says
  what that means instead of implying a guarantee Android does not offer.
- **A location is a place Salah can name, not only a coordinate.** The bundled dataset supplies the
  divisions, districts and upazilas, and a device fix is attributed to the nearest published centre
  within a stated threshold or honestly left unresolved. The country policy and its 5 km boundary
  tolerance are documented, and a tolerance-accepted position is never described as confirmed inside
  Bangladesh. See [`docs/LOCATION_SYSTEM.md`](docs/LOCATION_SYSTEM.md).
- **The Qibla bearing is geography, so it needs nothing.** It is calculated from the stored
  coordinates in closed form, so a device with no magnetometer, or a user who has declined location
  access, still gets an exact direction; only the live dial is withheld, and with a stated reason.
- **The dial never claims more than it measures.** A heading is only compared with the Qibla when
  it is on the same north reference, and the flat-convention reading is withheld rather than shown
  when the device is tilted past the point where the projection means anything.
- **Magnetic declination is applied exactly once, and the types make a second application
  impossible** rather than relying on a reviewer to notice.

The calculated times are **not** claimed to match any authority's published timetable: that
requires an actual comparison for the same location and date, which has not been done. See
[`docs/PRAYER_CALCULATION.md`](docs/PRAYER_CALCULATION.md).

---

## Technology stack

| Component | Version / choice |
|---|---|
| Language | Kotlin `2.4.21` |
| UI | Jetpack Compose, Material 3 (Compose BOM `2026.09.00`) |
| Architecture | MVVM with Clean Architecture boundaries, unidirectional data flow |
| Async | Kotlin Coroutines + Flow |
| Persistence | DataStore (prayer settings, theme, manual location, calendar preferences, notification preferences) |
| Calendar | `java.time` only — `LocalDate`/`YearMonth` arithmetic for Gregorian and the Bangladesh Bangla calendar, and `java.time.chrono.HijrahChronology` (the platform's Umm al-Qura table) for Hijri. No calendar dependency was added |
| Bangla date language | Explicit setting selecting Bangla script and numerals (০–৯) or Latin script, independent of the device locale |
| Prayer engine | Adhan Kotlin `com.batoulapps.adhan:adhan2:0.0.5` (pinned; local, offline) |
| Dependency injection | Koin `4.2.2` |
| Navigation | Navigation Compose `2.10.2` |
| Build | Gradle `9.8.1` (Kotlin DSL, version catalog), AGP `9.3.3`, JDK `17` |
| SDK | `compileSdk` `37` (minor `0`, i.e. `android-37.0`), `targetSdk` `36`, `minSdk` `26` |
| Notifications | `AlarmManager` (exact where permitted, windowed fallback) + `NotificationManagerCompat`; 7 notification channels |
| Sensors | `SensorManager` — rotation vector, geomagnetic rotation vector, or accelerometer + magnetometer; 10 Hz sampling; no foreground service |
| Location | `LocationManagerCompat.getCurrentLocation` — one-shot and cancellable, no Play Services dependency |
| Declination | `GeomagneticField` — the platform's World Magnetic Model, on device |
| Permissions | `INTERNET` (the daily AlAdhan timings check and the two optional publication checks), `ACCESS_NETWORK_STATE` (a one-shot "clearly offline?" check before a sync attempt — no continuous observer), `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `VIBRATE`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` — no background location |
| Tests | JUnit 4 + kotlinx-coroutines-test |

Full version list, official references and compatibility decisions: [`docs/TECH_STACK.md`](docs/TECH_STACK.md).
The calculation engine and its pinned version are explained in
[`docs/PRAYER_CALCULATION.md`](docs/PRAYER_CALCULATION.md).

## Offline-first design

1. Local state is the primary source the UI observes — repositories expose `Flow`, the screen
   never waits on the network.
2. Prayer times are computed on the device. An optional published prayer configuration and an
   optional published location dataset are *inputs* that are validated and cached locally; neither is
   ever on the path to calculating or showing a time, and a missing URL, key, connection or valid
   response simply leaves the bundled configuration in force. A validated AlAdhan schedule for the
   exact date, place and settings is the one stored *output* that may be preferred over local
   calculation; without it, and whenever a request fails, the device's own calculation answers.
3. Provider failures become visible states with a retry action; they never crash the app.
4. A cached schedule is served only for the exact date, location and calculation profile it was
   produced with, so it can never appear current after the user changes location or settings.
5. Cached data carries provenance (`source`, `providerId`, `observedAt`, `available offline`), so
   the user can see where a value came from.
6. Preferences, the manual location and the notification settings live on the device; no account
   is required.
7. Notifications are scheduled, delivered and recovered after a reboot **without any network
   access**. The app opens a connection for exactly three optional reads — the daily AlAdhan timings
   check and the two publication checks — and for nothing else; the reminder subsystem itself reads
   only the stored schedule (API-validated or calculated) and local preferences.
8. The Qibla bearing is computed locally from a locally stored position, and magnetic declination
   is evaluated on device from the platform's own geomagnetic model. Automatic location uses the
   device's own provider, and manual coordinates work with neither network nor permission.
9. The whole calendar system is computed locally: the Gregorian date from the device clock, the
   Bangla date from published civil rules, the Hijri date from the table inside the platform's
   `java.time`, and the Ramadan window from that Hijri calculation. The one thing Salah cannot do
   offline is show a confirmed date or an authority timetable — so it never claims to, and says so
   where a user would look for it.

## Repository structure

```text
.
├── .github/workflows/release-apk.yml    CI build (tests, lint, signed release APK, artifact, GitHub Release on tags)
├── app/
│   └── src/main/java/io/github/towkirahmedrony/salah/
│       ├── core/{model,domain,designsystem}   pure logic, ports, calculator, theme
│       │   ├── domain/calendar/               Gregorian grid, Bangladesh Bangla, Hijri, Ramadan, formatting
│       │   ├── domain/notification/           planner, coordinator, deliverer, Azan lifecycle
│       │   ├── domain/qibla/                  bearing, heading maths, frames, state reducer
│       │   ├── domain/dataset/                publication parser/validation, payload archive, synchroniser
│       │   ├── domain/prayerconfig/           published calculation-profile model, validation, resolution, sync
│       │   └── domain/location/               dataset parser, area resolution/selection, country policy, freshness
│       ├── data/{preferences,location,calendar,prayer,prohibited,dataset,prayerconfig}
│       │   ├── location/                      DataStore location + bundled-asset area catalog
│       │   ├── notification/                  AlarmManager, channels, receiver, presenter, Azan IO
│       │   └── qibla/                         SensorManager, GeomagneticField, LocationManagerCompat
│       ├── feature/{app,home,location,calendar,ramadan,settings,notifications,qibla,common}
│       ├── navigation/                        destinations, nav host, app shell
│       └── di/                                Koin container
│   ├── src/main/assets/location/              generated bd_areas.tsv, bd_boundary.tsv, bd_localities.tsv
│   ├── src/main/res/raw/salah_chime.wav       bundled reminder tone (see the note below)
│   └── src/test/…                             unit tests
├── docs/BOTTOM_NAVIGATION.md                  the four bottom-bar destinations, the Tools screen, back-stack rules
├── docs/HOME_DASHBOARD.md                     the configurable Home cards, their ids, persistence and recovery
├── docs/CALENDAR_SYSTEM.md                    Gregorian, Bangladesh Bangla, Hijri, Ramadan, Sehri/Iftar
├── docs/LOCATION_SYSTEM.md                    setup flow, GPS/manual selection, country policy, dataset, limits
├── docs/PRAYER_CALCULATION.md                 engine, methods, zones, limits, prohibited windows
├── docs/PRAYER_TIME_SYNC.md                   AlAdhan daily schedule sync: endpoint, mapping, cache, policy, limits
├── docs/PRAYER_CONFIGURATION.md               remote calculation settings: schema, revision rules, precedence, offline fallback
├── docs/PRAYER_NOTIFICATIONS.md               scheduler, permissions, channels, Azan, limitations
├── docs/DATABASE-SCHEMA.md                    the Supabase tables, views and policies (dataset + prayer config)
├── docs/SUPABASE_SETUP.md                     how to configure the project and publish a revision, and what still needs a live test
├── docs/PRAYER_NOTIFICATIONS_TESTING.md       automated coverage + the manual device checklist
├── docs/DATA_RELIABILITY.md                   offline guarantees, sync lifecycle, retry/backoff, freshness, recovery
├── docs/TASBIH_COUNTER.md                     counting and session rules, storage format, history retention, haptics, localisation
├── docs/ZAKAT_METHODOLOGY.md                  Zakat rules, source register, scholarly disagreements, independent reference cases
├── docs/QIBLA_COMPASS.md                      bearing formula, sensors, declination, limits
├── docs/QIBLA_COMPASS_TESTING.md              automated coverage + the manual device checklist
├── docs/TECH_STACK.md                         real versions + compatibility decisions
├── docs/ARCHITECTURE.md                       structure, rules, extension points
├── gradle/libs.versions.toml                  version catalog
├── tools/generate_bd_location_dataset.py      dataset generator (documents the sources and the join)
├── tools/generate_bd_locality_dataset.py      locality-layer generator (OpenStreetMap, joined to COD-AB districts)
├── build.gradle.kts  settings.gradle.kts  gradle.properties
└── gradlew  gradle/wrapper/
```

The project uses a **single `:app` module with package boundaries** at this stage; the packages
mirror the intended future modules. The reasoning is documented in `docs/ARCHITECTURE.md`.

**On the bundled audio:** `res/raw/salah_chime.wav` is a short reminder tone **synthesised for this
project** and carries no third-party rights. `res/raw/azan.ogg` is a complete Adhan recording
released under **CC0 1.0** (public domain), so it may be redistributed with the source; its origin,
checksum and credit are recorded in
[`docs/PRAYER_NOTIFICATIONS.md`](docs/PRAYER_NOTIFICATIONS.md) §6.2 and shown in the app.

## Building the APK (GitHub Actions)

The APK is **not** built locally. `.github/workflows/release-apk.yml` runs on:

- manual runs (`workflow_dispatch`)
- version tags (`v*` push) — e.g. `v0.1.0`

Each run: checkout → Temurin JDK 17 → Gradle setup with caching → Android SDK packages
(`platforms;android-37.0`, `build-tools;37.0.0`) → wrapper validation → version detection →
`testDebugUnitTest` → `lintDebug` → keystore decode → `assembleRelease` → `apksigner verify`
+ package check + rename to `Salah-<version>-release.apk` → artifact upload → GitHub Release on
version tags.

**Where to find the APK:** open the repository on GitHub → *Actions* → the
*“Salah Release APK”* run → the run summary shows the version and the artifact
**`Salah-<version>-release`** (retained for 90 days). On a `v*` tag push the same APK (+ its
`.sha256`) is also attached to the GitHub Release named `Salah v<version>` (e.g. `Salah v0.1.0`
for tag `v0.1.0`). A manual run from a branch produces only the artifact; a manual run from a
tag also creates/updates the Release.

**Release signing:** the workflow needs four repository secrets — `KEYSTORE_BASE64` (base64 of the
release `.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` — and decodes the keystore
only under `$RUNNER_TEMP`, deleting it afterwards. No keystore or credential value is committed
(`.gitignore` covers `*.jks`, `*.keystore`, `*.key`, `*.p12`, `*.p8`, `*.pem`, `*.pepk` and
`keystore.properties`). `app/build.gradle.kts` reads the same four values as environment
variables (`KEYSTORE_FILE` + the three secrets) and signs `assembleRelease` with them; there is
no debug-key fallback for release builds. The app version (`versionCode`/`versionName` in
`app/build.gradle.kts`) is preserved at `1` / `0.1.0` — bump it there, then tag `v<versionName>`
so the Release, filename and `versionName` agree. See `docs/TECH_STACK.md` §3.11 and §4.

## Current limitations

- Prayer times are calculated locally but have **not** been compared against any published
  authority timetable; no such comparison is claimed.
- **The AlAdhan path is unit-tested, not device-verified.** The endpoint, parser, cache and policy are
  covered by tests against fakes; no live request has been compared with a device's calculated
  schedule in this repository. One request per day is allowed, so tomorrow's schedule stays local.
- **The Hijri date and the Ramadan window are estimates.** Umm al-Qura is not the calendar
  Bangladesh's religious authorities announce Ramadan and the Eids with, so Salah labels both as
  estimates everywhere and never as confirmed. Local moon sighting may move an observance by a day;
  the Hijri adjustment exists so the user can align Salah with their own community.
- **Sehri and Iftar are calculated references**, not an authority's timetable, and Salah adds no
  buffer to either. A user who follows a published timetable should follow it.
- **The Bangladesh Bangla calendar is implemented only from 14 April 2019 onwards**, and only for
  Bangladesh's rules — not for West Bengal's, which differ in month lengths and in the New Year date.
- **Hijri conversion is limited to the platform's table** (roughly AH 1300–1600), and the Bangla
  calendar to 14 April 2019 – 31 December 2399. Outside those ranges the screens state the limit
  rather than converting anyway.
- **The calendar screens have not been verified on a physical device.** The converters, the state
  mapping, the persistence and the reminder planning are covered by the automated tests documented in
  [`docs/CALENDAR_SYSTEM.md`](docs/CALENDAR_SYSTEM.md) §13; the visual layout, both themes, large font
  scales and a real device time-zone change are not.
- Prohibited-time boundaries are this application's **configured policy**, disclosed as such on the
  screen that shows them; no source for the minute values has been verified in this repository.
- **The remote publication path is only partly live-verified.** The build supplies a Supabase project URL
  and publishable key; on 2026-10-18 both publication views and the published-price table answered the
  publishable key with the columns the app reads. Neither revisioned slot has a published row, so no payload
  has been downloaded or adopted on a device, and whether the repository's migrations created the live
  objects is unknown. See `docs/SUPABASE_CONTRACT_MATRIX.md` §5.
- **A published revision carries no authenticity claim.** Its checksum detects accidental corruption,
  not a malicious publisher: there is no signature and no key management.
- **Prayer-configuration resolution is by administrative area only.** It uses the stable area ids of
  the verified dataset; a device with no saved area resolves to the global default, and coordinates
  are never the key. International locations are out of scope for this phase.

## Roadmap

1. **Prohibited periods** — the shipped policy is applied and disclosed; add a reviewed `ProhibitedRuleSet` with its sources to replace it.
2. **A verified authority source** — if a published, redistributable Sehri/Iftar timetable or a
   moon-sighting announcement feed is ever integrated, it must be linked to its source, labelled as
   such, and must leave the local calculation working when it cannot be reached.
3. **Long-form Adhan playback** — the bundled Adhan is delivered as its notification channel's
   sound; decide deliberately whether unattended playback beyond the notification warrants a
   foreground service.
4. **On-device verification** — work through the notification and Qibla checklists on real hardware
   and record the results, including device-specific Doze, battery and magnetometer behaviour.
5. **Remote providers and caching** — the optional Supabase publication path (location dataset and
   prayer configuration) ships in Phases 2–3, and the daily AlAdhan schedule check is implemented
   behind the existing provider seam ([`docs/PRAYER_TIME_SYNC.md`](docs/PRAYER_TIME_SYNC.md)); still
   open is a live-verified Supabase deployment and a device-verified comparison with AlAdhan.
6. **Quran and content modules.**

## Contributing

Changes should preserve the dependency rules in `docs/ARCHITECTURE.md`. Contributions that
affect prayer calculations, prohibited periods or religious content must include references and
tests; passing automated tests alone does not establish religious correctness.

## License

A `LICENSE` file has not been established for this repository yet; until one is added, do not
assume the source is available under a particular open-source licence.
