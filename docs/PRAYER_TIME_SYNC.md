# AlAdhan daily schedule synchronisation

Salah calculates every prayer time on the device. This document describes the **optional** daily
synchronisation that compares that complete schedule with AlAdhan's published timings and, **only
when they differ**, serves the validated API schedule instead. The local engine remains the
permanent offline floor: no screen, notification or widget ever needs a response to work.

Provider: **AlAdhan** — <https://aladhan.com/> · API documentation
<https://aladhan.com/prayer-times-api>. No API key and no registration. No other prayer-time
provider is contacted.

## 1. Why the sync covers more than five times

The API returns one object of clock times per day. Salah's features, however, are built from a
*schedule* plus deterministic Islamic derivations of it. A "five prayer times" integration would
leave the prohibited windows, Duha, Tahajjud and the night boundaries reading a different source
from the timetable beside them — exactly the inconsistency this feature exists to prevent.

Salah therefore synchronises the **input** to the whole day: the five prayers and the three solar
events. Every other time is derived from those by the same calculators the screens already use, so
adopting the API's times moves the whole day with it.

### Times covered

| Category | Value | Source |
|---|---|---|
| Obligatory | Fajr, Dhuhr, Asr, Maghrib, Isha | API (`timings`), plus the user's manual corrections |
| Astronomical | Sunrise, Sunset | API (`timings.Sunrise` / `Sunset`) |
| Astronomical | Solar noon / transit | **Local engine** — AlAdhan does not publish it |
| Astronomical | Solar midnight | Derived: transit + 12 h (`SolarDayResolver`) |
| Astronomical | Islamic midnight | Derived: midpoint of effective Maghrib → following Fajr (`NightPeriodCalculator`) |
| Astronomical | Last third of the night | Derived: following Fajr − one third (`NightPeriodCalculator`) |
| Prohibited | Sunrise-ascent window (start, end) | Derived: sunrise + the configured ascent minutes |
| Prohibited | Zawal / zenith window (start, end) | Derived: transit − configured minutes → Dhuhr (or the configured end) |
| Prohibited | Sunset-setting window (start, end) | Derived: sunset − configured minutes → sunset |
| Sunnah / Nafl | Ishraq | The opening of Duha (see §5) |
| Sunnah / Nafl | Duha | End of the sunrise window → zenith window (or Dhuhr) |
| Sunnah / Nafl | Awwabin | Displayed Maghrib → displayed Isha |
| Sunnah / Nafl | Tahajjud | Displayed Isha → following Fajr |
| Features | Next-prayer countdown, current-period status, Ramadan Sehri/Iftar and Imsak, Home cards, widgets, prayer reminders | Every one reads the same unified schedule |

Nothing in this list is fetched as a separate field. Direct values, provider-recorded extras and
locally derived boundaries are kept in three distinct groups, and the repository combines them into
one schedule.

## 2. Endpoint and parameters

```
GET https://api.aladhan.com/v1/timings/{DD-MM-YYYY}
    ?latitude=<latitude>
    &longitude=<longitude>
    &method=<AlAdhan method number>
    &school=<0 standard | 1 Hanafi>
```

Built by `AlAdhanEndpoint` from the **user's own** configured location and calculation settings —
never from the example coordinates in the task description. Coordinates are written with six decimal
places and `Locale.ROOT`, so the request names the same point the local engine used.

Method mapping (exhaustive over `PrayerCalculationMethod`):

| Salah method | AlAdhan `method` |
|---|---|
| Karachi | 1 |
| North America (ISNA) | 2 |
| Muslim World League | 3 |
| Umm al-Qura | 4 |
| Egyptian | 5 |
| Kuwait | 9 |
| Qatar | 10 |
| Singapore | 11 |
| Turkey (Diyanet) | 13 |
| Moonsighting Committee | 15 |
| Dubai | 16 |

`school` is `0` for the standard Asr and `1` for the Hanafi Asr.

## 3. API fields mapped

`AlAdhanResponseParser` reads the complete `data.timings` object:

| AlAdhan field | Use |
|---|---|
| `Fajr`, `Sunrise`, `Dhuhr`, `Asr`, `Maghrib`, `Isha` | The schedule's five prayers and sunrise |
| `Sunset` | The sunset prohibition and the sunset solar event |
| `Midnight` | Recorded as the **provider's** midnight; not used as Salah's Islamic midnight |
| `Firstthird`, `Lastthird` | Recorded as the provider's boundaries; not used as Salah's |
| `Imsak` | Recorded with the day |
| `data.date.gregorian.date` | Validated against the requested local date |
| `meta.timezone` | Validated against the configured IANA zone |

`AlAdhanTimings` keeps both forms: local clock times (`HH:mm`) as parsed, and — once mapped — instants
in the configured zone. The zone suffix AlAdhan appends in parentheses (`05:12 (BST)`) is accepted and
ignored: every conversion uses the configured IANA zone, so a three-letter abbreviation never becomes
a second source of truth.

**Rejected responses.** Invalid JSON, a provider `code` other than 200, missing `data`/`timings`, a
missing required field, a malformed or out-of-range clock time, a date other than the requested one,
and a declared zone different from the configured zone are all refusals. A refused response never
becomes a schedule.

### The one value derived from the local engine

AlAdhan's `Dhuhr` is the prayer time, including the method's zawal correction. Salah's
`SOLAR_NOON` is the geometric transit, which anchors the zenith prohibition and the solar midnight.
The response has no transit field, so the local engine's offset-free transit for the same
coordinates, date and zone is used. This is stated here rather than hidden: the API schedule and the
local schedule share their transit by construction, so the two can never disagree about the zenith
window for a reason unrelated to the times under comparison.

## 4. Derived locally

`ScheduleBoundaryCalculator` calls the existing domain calculators — it contains no arithmetic of its
own:

- `ProhibitedPeriodCalculator` with the configured `ProhibitedRuleSet` (sunrise +20 min, zenith
  ±5 min closing at Dhuhr, sunset −20 min). These boundaries are the app's documented policy, not a
  reviewed ruling; see `docs/FORBIDDEN_PRAYER_TIMES.md`.
- `NightPeriodCalculator` for Islamic midnight and the last third, using the **effective** Maghrib
  and the **following day's** effective Fajr.
- `NaflPrayerCalculator` for Duha, Awwabin and Tahajjud, so they open and close exactly where the
  displayed timetable and prohibited windows say.
- `SolarDayResolver` for solar midnight, day length and night length.

Manual per-prayer corrections are applied to the API times exactly as to the local ones, and each
entry records the correction it received. Adopting an API schedule therefore never silently drops a
correction the user configured.

## 5. Ishraq

Salah has no second, overlapping Ishraq period. Its established convention treats the **opening of
Duha** — the instant the post-sunrise prohibition ends — as the Ishraq time, and
`docs/NAFL_PRAYERS.md` records that choice. The complete schedule names that instant explicitly as
`ScheduleBoundaries.ishraqStartsAt`, which is always Duha's start, so it is synchronised with the
same boundaries as everything else without inventing a new window or changing what the screen shows.

## 6. Synchronisation policy

`DailyScheduleSynchronizer` is the only writer of the cache. It runs:

- at application start, after the effective calculation profile is applied and before the reminder
  reconciliation, so reminders are planned from the times that will be displayed;
- when the app returns to the foreground (`MainActivity.onStart`).

It requests **at most once per local day per configuration**:

1. Read the stored attempt record.
2. If today's attempt is already recorded for this configuration fingerprint, stop.
3. If the device is clearly offline, stop **without recording an attempt** — the first foreground
   with a connection still runs today's check.
4. Produce the local schedule (the comparison basis, the transit and tomorrow's Fajr).
5. Remove a cache record for another date or another configuration.
6. **Record the attempt before sending the request.** If the attempt cannot be recorded, no request is
   sent.
7. Fetch, and validate the response.
8. Build the API schedule and derive both complete boundary sets.
9. Compare minute for minute.
10. Equal → keep local calculation and write **no** override. Different → store the validated API
    schedule as the active override.
11. After adoption, the caller reconciles notifications (which also re-renders the widget), so
    reminders and the widget move to the new times.

Calls are serialised: app start and a foreground trip can arrive together, and the attempt check is
repeated under the lock.

### Configuration fingerprint

`PrayerScheduleConfiguration.id` covers latitude, longitude, IANA zone, method, Asr convention,
high-latitude rule and every non-zero manual correction. Any change produces a different id, which is
what makes both "once per day per configuration" and invalidation one comparison rather than a list of
rules that can be forgotten. The fingerprint contains the user's position and is **never logged**.

## 7. Complete schedule source priority

```
PrayerScheduleRepository (the one every feature reads)
        │
        ├── cached AlAdhan schedule matching the request exactly?  ── yes ──► API schedule
        │                                                             no
        └───────────────────────────────────────────────────────────────► Local Adhan engine
```

`SynchronizedPrayerScheduleRepository` implements this and **observes** the cache. When a
synchronisation stores an override, every dependent flow re-emits: Home, the prayer timetable,
Ramadan/Sehri/Iftar, the widget and the reminder planner. No screen chooses a source for itself and no
screen can show a different source from another.

A cached schedule is served only when its date, configuration id, profile, coordinates and zone all
equal the request's. A record for yesterday, another city or changed settings is never shown.

## 8. DataStore cache

One record, in the app's single preferences DataStore, under `prayer_schedule_cache_v1`; the daily
attempt record lives under `prayer_schedule_sync_state_v1` so a failed attempt cannot overwrite a
valid schedule. The format is versioned `key=value` lines (the app already has a JSON reader but no
writer, and this is a flat record; adding a serializer for it would be a dependency with no other
consumer).

The cached day contains:

- **Metadata** — schema version, date, configuration id, location label, latitude, longitude, zone,
  method, Asr convention, high-latitude rule, manual corrections, provider, fetch timestamp.
- **Direct times** — Fajr, Sunrise, Dhuhr, Asr, Maghrib, Sunset, Isha and the solar transit.
- **Provider extras** — Midnight, Imsak, Firstthird, Lastthird.
- **Derived astronomical bounds** — solar midnight, Islamic midnight, last third.
- **Derived Islamic periods** — the three prohibited windows, Ishraq, Duha, Awwabin, Tahajjud.
- **Sync metadata** — last attempt date, last success date, configuration id, outcome, detail.

A record with any other schema version, or a malformed field, decodes to `null`; the repository then
uses the local engine. The cache survives process death and device restart because DataStore writes to
disk.

## 9. Failure handling

| Scenario | Behaviour |
|---|---|
| Offline | Local completion schedule; no request, no attempt recorded |
| API timeout / server error | Local schedule continues; failure recorded; retried next eligible day |
| Invalid JSON / wrong date / missing field / bad time / foreign zone | Response refused; the previous schedule is untouched |
| API and local times match | Local calculation stays active; no override written |
| API and local times differ | Validated API schedule becomes the active override |
| Application restart | The stored record is restored; the attempt record prevents a second request |
| Location / method / madhab / offset / zone change | Different fingerprint → old record ignored and removed, new check allowed |
| New day | Different date → old record ignored and removed; new day's schedule |
| A failure after a valid cache exists | The cache is left untouched |

No request ever deletes valid cached data. No malformed response can break the schedule.

## 10. Timezone and Islamic accuracy

All times are produced in the **configured location's IANA zone**, never the device's. The response's
declared zone is checked against it. The requested date is the local date at that location, and the
response's date is checked against it, so a UTC/local mismatch cannot shift a day. Daylight-saving
transitions are handled by `java.time` when a clock time is attached to the date and zone.

The Islamic conventions are unchanged from the rest of the app: effective Maghrib → following Fajr
for the night interval, the configured prohibited-window parameters, and the existing nafl rules. The
sync changes *which timetable* those rules are applied to, never the rules themselves.

## 11. What is deliberately not done

- **No request for tomorrow.** The policy allows one request per day. Tomorrow's Fajr — needed to
  close tonight's interval — is the local engine's, so the last third can shift by the difference
  between the two engines' Fajr at the day boundary. The next day's own schedule replaces it.
- **No permanent rewrite of the user's calculation settings.** The API schedule is data the
  repository reads, not a changed preference. Clearing the cache returns the app to local
  calculation with the same settings.
- **No second provider.** AlAdhan is the only remote prayer-time source; the app's existing Supabase
  publication checks are unrelated optional features.
- **No claim of authority.** A match with AlAdhan is not a verification against any local authority's
  timetable.

## 12. Tests

- `AlAdhanEndpointTest` — URL, date formatting, coordinate precision/sign, every method number, school.
- `AlAdhanResponseParserTest` — complete field extraction, zone suffix, wrong date, missing field,
  invalid time, provider error, invalid JSON, zone mismatch.
- `AlAdhanScheduleFactoryTest` — prayer/solar mapping, corrections applied once, transit, cache
  rehydration.
- `PrayerScheduleComparisonTest` — minute-level comparison of all 24 values, missing boundary.
- `DailyScheduleSynchronizerTest` — adoption, matching, daily restriction, attempt ordering, config
  change, failure fallback, rejected response, offline, invalidation, local calculation unavailable.
- `DataStorePrayerScheduleStoreTest` — complete round-trip, restart, observation, clearing, schema and
  corruption handling, separate sync state.
- `SynchronizedPrayerScheduleRepositoryTest` — API override, local fallback, stale date/profile,
  refresh and reactive re-emission.

No test performs a network call; the remote source is always faked.
