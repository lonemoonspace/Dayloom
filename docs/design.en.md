# Dayloom (织日) Design Document

> Status: **v1.0, approved** (2026-10-09). Later changes must update both documents and record the decision in §19.
> Chinese version: [`design.md`](design.md). The two must stay identical in content; update both in the same change.

---

## 1. Goals and non-goals

**Goals**

1. A ready-to-use Android daily dashboard that anyone can configure: weather, public transport, traffic, to-dos, expiry reminders, calendar, football and news.
2. **Extensible**: adding a module = a new feature package + one line in the registry. The home screen, settings, navigation, refresh, notifications and background work need no changes.
3. **Trimmable**: users can turn off any module. A disabled module makes no requests and does not appear on the home screen, in navigation or in settings.
4. **Bilingual (English / Chinese)**: all UI text, notifications and error messages come from resources; the language can be switched inside the app.
5. No self-hosted backend, no bundled API keys, no data collection.

**Non-goals (not in the first version)**

- Public transport outside Norway (the interface exists, there is no second implementation).
- iOS, desktop, home-screen widgets.
- Accounts, cloud sync, automatic import of settings from PersonalAssistant.
- Multiple Gradle modules (see §3.3; split later if needed).

---

## 2. Decisions made

| Topic | Decision |
|---|---|
| Name | English **Dayloom**, Chinese **织日** |
| Repository | `lonemoonspace/dayloom`, fresh initial commit without old history; public since M1 (see §19) |
| License | Apache-2.0 |
| applicationId / package | `io.github.lonemoonspace.dayloom` |
| Project structure | Single Gradle module `:app`, layered by package, boundaries guarded by an **architecture test** |
| Module scope (first version) | Weather, public transport, traffic, to-dos, expiry reminders, calendar, football, news — all generalized |
| Public transport | Generic trip planning via Entur Journey Planner, Norway only; pluggable through a `TransitProvider` interface |
| Weather | MET Norway, works worldwide |
| Time zone | Follows the device by default; can be overridden in settings |
| UI language | English (default resources) + Chinese; follow the system or switch in the app |
| Code comments / commit messages / CHANGELOG | Bilingual, English first, Chinese below |
| README | `README.md` (English) + `README.zh-CN.md` (Chinese), linking to each other |
| CI / release | Gate and workflows from PersonalAssistant, renamed and adapted; the gate also compiles the release sources (§19) |
| minSdk | **33** (Android 13); targetSdk follows Google Play's requirement for the year |
| Lunar calendar | `cn.6tail:lunar` (lunar-java, MIT) |
| Freeze rules | Anything may change before v1.0.0; storage formats etc. are frozen from v1.0.0 (§15) |

---

## 3. Overall architecture

### 3.1 Layers

```
┌──────────────────────────────────────────────────────────┐
│ app        Assembly: DayloomApp, MainActivity, AppGraph,   │
│            ModuleRegistry, navigation shell, home/settings │
│            shells, onboarding                              │
├──────────────────────────────────────────────────────────┤
│ feature/*  Modules: weather, transit, traffic, reminders,  │
│            calendar, football, news (each data/domain/ui)  │
├──────────────────────────────────────────────────────────┤
│ core/*     Infrastructure: module (interfaces), refresh,   │
│            notify, storage, secret, network, time,         │
│            location, routine, i18n, error, json, work, ui  │
└──────────────────────────────────────────────────────────┘
Dependencies point downwards only: app → feature → core; features never depend on each other.
```

### 3.2 Package layout

```
io.github.lonemoonspace.dayloom
├── DayloomApp.kt                // Application
├── MainActivity.kt
├── app/
│   ├── AppGraph.kt              // Hand-written DI: shared OkHttp, clock, storage, coordinator
│   ├── ModuleRegistry.kt        // The only place that lists all modules
│   ├── nav/                     // Bottom navigation and routes (generated from the registry)
│   ├── home/                    // Home shell: renders module cards in order
│   ├── settings/                // Settings shell: general settings + one section per module
│   ├── work/                    // One background round, and the record of when the rounds ran
│   └── onboarding/              // First-run onboarding
├── core/
│   ├── module/                  // FeatureModule, ModuleContext, HomeCard, ModuleTab…
│   ├── refresh/                 // CachedSource, RefreshCoordinator, refresh cadence
│   ├── notify/                  // NotificationRule, NotificationEngine, channels, morning brief
│   ├── storage/                 // DataStore, snapshots, module settings storage
│   ├── secret/                  // SecretStore, SecretBox
│   ├── network/                 // OkHttp, connectivity, credential redirect guard
│   ├── time/                    // AppClock, time zone, Norwegian public holidays
│   ├── location/                // Place, place search (Google / Entur / OpenStreetMap / coordinates)
│   ├── routine/                 // The day's rhythm: to work before noon, home from noon, day and night
│   ├── i18n/                    // UiText, language switching
│   ├── error/  json/  work/  ui/
└── feature/
    ├── weather/   transit/   traffic/   reminders/
    ├── calendar/  football/  news/
    └── <inside each module>: data/ (APIs and sources) domain/ (models and policies) ui/ (cards, screens, settings section)
```

### 3.3 Why a single module plus an architecture test

- At roughly two hundred files the build-speed benefit of multiple Gradle modules does not show, while convention plugins and per-module lint/test setup add maintenance cost.
- Boundaries are enforced by a set of JVM unit tests (`ArchitectureTest`); **a violation turns CI red**. It scans the `import`s of every file under `src/main/java`, with no third-party library:
  1. `core/**` must not import `feature/**` or `app/**`;
  2. `feature/X/**` must not import `feature/Y/**` (X ≠ Y) or `app/**`;
  3. files named `*Policy` must not import `android.*` / `androidx.*` (so they stay testable on the plain JVM);
  4. only `app/ModuleRegistry.kt` may reference a module's `XxxModule` entry class.
- If we split into Gradle modules later, the boundaries are already clean; it is mostly moving directories and adding build configuration.

---

## 4. Module system (the core)

### 4.1 Interface sketch

```kotlin
/** Static description of a feature module; no instance (and no cost) while disabled. */
interface FeatureModule {
    val id: String                      // e.g. "weather"; frozen from v1.0
    @get:StringRes val title: Int
    @get:DrawableRes val icon: Int
    val defaultEnabled: Boolean
    fun create(ctx: ModuleContext): ModuleInstance
}

/** An enabled module: declares everything it contributes. Every item may be empty. */
interface ModuleInstance {
    val sources: List<CachedSource<*, *>>          // Data sources, registered with RefreshCoordinator
    val homeCards: List<HomeCard>                  // Home screen cards
    val tab: ModuleTab?                            // Own tab (football, news)
    val settings: SettingsSection?                 // The module's settings page in Settings
    val settingsStatus: Flow<UiText?>              // One line under its row in the settings list
    val notificationChannels: List<ChannelSpec>
    val notificationRules: List<NotificationRule<*>>
    val brief: BriefContributor?                   // One line in the morning brief
    val configured: Flow<ConfigState>              // Whether it is set up; if not, cards show a setup prompt
}
```

**ModuleContext** (what core provides to a module; modules get dependencies only through it):

| Capability | Description |
|---|---|
| `http` | Shared OkHttpClient |
| `clock` / `zone` | Injected clock and current time zone (Flow) |
| `settings<T>(serializer, default)` | This module's settings store (§6.2); a module can only read and write its own |
| `snapshots<T>(sourceName, serializer)` | This module's snapshot store; file names get the module prefix automatically |
| `secret(name)` | This module's credentials; ids get the module prefix automatically |
| `notifyState(name)` | State store for this module's notification rules; keys get the module prefix automatically |
| `places` | Shared saved places (§8) |
| `connectivity` | Network status |
| `appScope` | Process-wide coroutine scope |
| `save { }` | A write the user asked for: runs in `appScope`, so leaving the screen does not cancel it; one at a time in the order asked (a switch flipped twice keeps the last flip); if it fails, the shell says "Not saved" at the bottom and the app keeps running. It only writes to the phone: a request to a server goes after the save, or every save in the app would wait while the server does not answer |

**Namespacing**: every storage key, snapshot file name, secret id and notification state key a module receives is prefixed with `<moduleId>.` by core, so modules cannot collide.

### 4.2 Registry

```kotlin
// app/ModuleRegistry.kt — adding a module only changes this file
val allModules: List<FeatureModule> = listOf(
    CalendarModule, WeatherModule, TrainModule, BusModule, DeparturesModule, TrafficModule,
    RemindersModule, FootballModule, NewsModule,
)
```

The registry has its own unit tests: module ids unique, notification id ranges non-overlapping (§7.2), notification channel ids unique, background work names unique.

### 4.3 Home cards and tabs

- `HomeCard`: `key`, default order, `placement: Flow<CardPlacement>` (e.g. an expiry reminder moves to the top when it is about to expire), `@Composable Content()`.
- The home shell renders the cards of all enabled modules in "user-defined order, then default order".
- **Ordering**: in the home screen's edit mode, long-press a card and drag it. Each card also offers "move up / move down" accessibility actions so TalkBack users can reorder too. The order is stored in `app_settings`.
- `ModuleTab`: route, icon, label, `@Composable Content()`, optional deep link. Bottom navigation = Home + tabs of enabled modules + Settings.
- A tab's ViewModel is created only when the user first opens it (as in the original project: a cold start does not call the football or news APIs).
- A card or tab that is not set up yet says what is missing in a `SetupHint`, with a "Set up" button straight to the module's own settings, or to Places when the missing thing is a saved place. The shell provides the links (`LocalSetupLinks`); a module knows no routes. From Home the button goes through the Settings tab, because a page put on Home's own back stack would come back on every tap on Home; from a module's tab it opens on that tab's stack, like the gear.

### 4.4 Full steps to add a module (acceptance criterion)

1. Create `feature/<id>/` implementing `FeatureModule` and `ModuleInstance`;
2. add the module's strings to `values/` and `values-zh/`;
3. add one line to `ModuleRegistry`;
4. write unit tests for the module's policies.

**No changes needed** to the home screen, settings shell, navigation, refresh coordinator, notification engine, background worker or any other module. If that does not hold, it is an architecture defect.

---

## 5. Refresh

Port the core semantics of `CachedSource` and `RefreshCoordinator` from PersonalAssistant (parallel refresh, per-source single-flight, skip when offline, silent triggers, keep the old snapshot on failure) together with all their unit tests, with these changes:

| Original project | New project |
|---|---|
| `enum class SourceId` | `SourceId(value: String)`, e.g. `"weather.forecast"`, made of module id + source name |
| `paramsKey(settings: UserSettings)` | `CachedSource<P, T>`: `P` is the source's own parameter type, derived by the module from its own settings; core only sees generics |
| `commuteSources()` hard-codes weather/train/traffic/bus | Each source declares a `RefreshCadence` (foreground interval, whether to refresh in background, whether to poll more often only in the daytime); the coordinator picks sources by cadence |
| Two traffic sources (outbound/return) plus an `activeTraffic` special case | The traffic module picks the direction from the time of day (12:00) internally; core sees one source |
| `Trigger.LIVE_POLL` exists just for football | Kept as a generic "silent high-frequency polling" trigger any module can use |

Snapshot files: `snapshot_<sourceId>` (dots replaced by underscores). Snapshots carry a `schemaVersion`; incompatible snapshots are discarded and refetched.

A source runs one fetch at a time, and calls with the same inputs share its result. When the inputs change while it runs (another place, a corrected key, a feed added), the source fetches once more after it, rather than pass off a result that knows nothing of the change.

The coordinator remembers when the screen last asked for each source, and one that failed is tried again only after its interval. Fetches in the background do not count: when one has just failed while the phone was in a pocket, opening Home fetches again at once.

Sources that belong to no module are registered by the app shell (`AppGraph`) with ids starting with `app.` (no module is called `app`). The only one so far is the update check `app.update`: the latest release on GitHub, once a day and never in the background; it refreshes with Home's due check while Home is visible and automatic checks are on, and at once when the user taps "Check for updates" under About (`Trigger.USER`). Every request that actually goes out is recorded in `AppSettings.updateRequestedAt`, and Home asks again only a day after it: the snapshot records successes only and the coordinator's last attempt lives in memory, so without it every app restart after a failed check would ask once more. A pull on Home refreshes the modules only and does not force an update check, which would break the once-a-day promise; About has the button for checking now.

The update check is the app's own feature, not a module, so Home and Settings know it directly: the new-version card under Home's first card (on top of the empty Home when no module is on), the new version in the settings list's About row, and the update part of the About card. This is a deliberate exception to "the shells know no feature"; if another app-level feature comes along, turn these places into a small extension point instead of copying them.

---

## 6. Settings and storage

### 6.1 Storage files

| File | Type | Contents |
|---|---|---|
| `app_settings` | DataStore (JSON) | Global settings: language, time zone override, enabled modules, card order, onboarding done, morning brief switch, automatic update check switch, the version whose Home card was closed and the time of the last update request |
| `module_settings` | DataStore Preferences | One key per module (= module id); the value is that module's settings as JSON |
| `shared_data` | DataStore (JSON) | Saved places (home / work / custom) |
| `secrets` | DataStore Preferences | All credentials, encrypted with `SecretBox`; key = `<moduleId>.<name>` |
| `notify_state` | DataStore Preferences | Notification rule state; key = `<moduleId>.<rule>` |
| `snapshot_*` | DataStore (JSON) | Data source snapshots |
| `background_runs` | DataStore (JSON) | When each background round of the last 24 hours ran, to explain alerts that come late (§12); it is about this phone, so it is not moved to a new one |
| `dayloom.db` | Room | Used only by the news module; schema exported to `app/schemas/` from v1 |
| `unreadable/` | Folder | Copies of data that could not be read (up to 3 per item) and "whole file started over" markers; no cloud backup, not moved to a new phone |

### 6.2 Module settings

- Each module has one `@Serializable` settings class; **every field has a default value**; it carries a `version: Int` field reserved for migrations after v1.0.
- Decoding failure (the same for `app_settings`, `shared_data` and each module's entry): what cannot be read stays as it is, and a copy goes to `unreadable/` first (identical content is not copied twice). That part runs on defaults (the stand-in for `app_settings` counts the onboarding as done, so nobody is sent back to it), and every save to it is refused (`AppError.Unreadable`; the message at the bottom names the part) until the user taps Start over in the notice at the top of Settings, so a fixed version can still read the original back. Start over always copies before it replaces (it is refused, with a storage message, when the copy fails), so the dialog's "it stays on the phone" is always true. While a split-out module still reads its former module's entry (`Former`), that entry being unreadable counts as this module's: the notice uses this module's name, and starting over writes its defaults and leaves the former entry alone. The notice is at the top of Settings, on the module's own settings page and on Home, and the module's row says "Settings can't be read". A module that is off does not read its settings, so it is not noticed until it is turned on or Settings lists every module; meanwhile it does not run and nothing writes to its entry. A whole Preferences file damaged beyond reading cannot be kept as it is: the file is copied aside and started over empty (it starts over even when the copy fails, since otherwise the app could not open; the notice then says no copy was kept); for `module_settings` and `secrets` Settings says so until the user taps Got it, `notify_state` is only logged. From v1.0, format changes still need a migration with tests.
- There is no longer one `UserSettings` holding every feature's settings.

### 6.3 Credentials

Keep `SecretStore` / `SecretBox` (`v1:` ciphertext format, Android Keystore) with the same rules: requests use only `usable(id)`, input fields only show `display`, ciphertext is never sent or displayed as a credential.
First-version credentials: `core.google_maps` (one Google Maps Platform key shared by place search and traffic, entered under Places; modules reach it through `ModuleContext.googleMapsKey`), `football.football_data`, `news.miniflux_token`, `news.llm_api_key`.

---

## 7. Notifications

### 7.1 Rules

- `NotificationRule<S>` moves into each module. A rule can only read its own module's snapshots and settings (through a reader in `RuleInput` scoped to that module); the global `SnapshotsView` is gone.
- Notification text is resolved from resources in the **current app language** at send time (the worker uses a localized `Context`, see §10.4). Rules return a structured `NotificationContent`, never pre-built strings.
- A notification arrives in one of three ways (`Delivery`): `RING` is news and rings; `QUIET` belongs in the shade but makes no sound; `UPDATE` only rewrites the one still shown, without a sound, and one that was swiped away stays away. Only what changes the user's plans rings; everything else just corrects the text that is already there. The system's `setOnlyAlertOnce` cannot do this: it takes a notification that was swiped away for gone, so the next update about the same thing would ring again. A text equal to the one shown is not posted again, which would move it up the shade (`DeliveryPolicy`).
- A notification can carry the time it stops being true, `until` (the train has left, the warning is over, the day of the anniversary has ended): the system takes it down then, even if no background round runs. An id that has used it must give one every time, because older Android versions let the timer of the notification before it run on. Football does without it for that reason: the kick-off reminder and the final score share an id, and a score never stops being true.
- Turning off a notification switch or its module removes what it has shown at once (`NotificationEngine.watch`; every notification carries the rule it came from, because the rules of one module share its id range). The state of the rule stays, so turning it on again does not repeat what was told before. One turned off while a background refresh is running sends nothing after that refresh either.

### 7.2 Channels and ids

- Channel ids: `<moduleId>.<name>`, declared by the module and created centrally by `NotificationChannels`.
- Notification ids: each module declares an id range at registration (e.g. weather 1000–1999, transit 2000–2999…); a registry test ensures the ranges do not overlap.
- 1–999 are kept for the shell itself (morning brief: id 1, channel `core.brief`, state key `core.morning_brief`); module ranges must stay out of it, also checked with the registry.

### 7.3 Morning brief

- Implemented in core; it is the only cross-module notification. Each enabled module with a `BriefContributor` supplies one structured line (e.g. "Rain today, take an umbrella", "First departure on time", "Traffic is light, 22 min"), combined in module order into one notification.
- A new module appears in the brief automatically just by implementing `BriefContributor`.
- When it goes out: on the first background round at or after the time the user chose (07:00 by default, Settings → Notifications), once a day; three hours late it is no longer morning news and the day is skipped. When no module has anything to say (data too old, or nothing to report) the day is not used up, so a later round can still send it. A module that fails only loses its own line.

### 7.4 Notifications by module

| Module | Notification | Rings | Default |
|---|---|---|---|
| Weather | MET Norway's land warnings | A new warning or a raised level (§11.1) | Off |
| Public transport | Commute trip cancelled / heavily delayed | First heavily delayed or cancelled, then only when it changes enough to change plans (§11.2) | Off |
| Expiry reminders | About to expire / expired | Once each when the warning days start, on the last day and on expiring | Off |
| Calendar | Birthday or anniversary ahead / on the day | Once ahead and once on the day | Off |
| Football | Kick-off reminder, final score | Once before kick-off and once at the end | Off |
| News | None (background sync sends no notifications) | — | — |
| core | Morning brief | Once a day | Off |

All notifications are off by default (opt-in), for the same reason as in the original project: do not make interruptive choices on the user's behalf.

---

## 8. Shared concepts: places and the day's rhythm

Weather, public transport, traffic and the morning brief all need "where is home, where is work, when do I leave". To avoid every module asking separately, these live in core:

- **Saved places (`core/location`)**: `Place(id, label, name, lat, lon, countryCode?)`. Two preset slots, "Home" and "Work", plus custom places.
  - Search: **Google Places API (New) Text Search** with the user's own key (street addresses and named places); without a key, **Entur Geocoder** first (Norwegian street addresses, places, points of interest and stops; free, no key, addresses from Kartverket), and **Nominatim** (OpenStreetMap, worldwide) when it finds nothing or fails; Nominatim's policy asks for an identifying User-Agent, at most about one request a second and no search-as-you-type, so it is only called when Search is pressed. Google is optional: nobody should need a key just to enter an address (decided after the rc.4 test). Coordinates typed by hand ("59.9139, 10.7522") are always accepted as they are.
  - No device location: the app asks for no location permission at all (decided after the rc.1 test, §19).
- **The day's rhythm (`core/routine`)**: before 12:00 the cards look to work (home → work), from 12:00 homewards; 06:00–22:00 is daytime, when quickly changing sources refresh more often. The same for everyone and every day, with no settings (replaced user-set commute windows after the rc.6 test); only the commute disruption alerts have hours of their own (§11.2). The commute cards (train, bus, traffic) have a flip button in the title row: a tap looks the other way until the clock next turns the direction itself (noon or midnight).

Module settings refer to these shared items — weather defaults to "Home", traffic to "Home → Work" — and can point elsewhere.

---

## 9. Time and time zone

- `AppClock` provides `now()` and `zone: Flow<ZoneId>`; `zone` = the override from settings, otherwise the device zone (listening for system time zone changes).
- Every policy takes `now: ZonedDateTime` as a parameter; tests pass a fixed time and fixed zone.
- New code must not call `ZonedDateTime.now()` / `ZoneId.systemDefault()` directly; checked by the architecture test or a lint rule.
- External data (Entur, football-data.org) arrives with offsets and is converted to the current zone for display.

---

## 10. Internationalization (English / Chinese)

### 10.1 Resources

- `values/strings.xml` = English (default), `values-zh/strings.xml` = Chinese.
- Strings are grouped by module prefix — `weather_*`, `transit_*`… — for findability and future splitting.
- Use `plurals` for plurals; always positional arguments `%1$s` for parameters.

### 10.2 Rules

1. **Policy / domain code returns structured results only** (enums, sealed types, numbers, times), never user-facing text.
2. When a ViewModel needs to hand text to the UI it uses `UiText` (`Res(id, args)` / `Plural(id, n, args)` / `Raw(string)`); the UI layer resolves it.
3. Error text lives in `core/ui/ErrorText`, mapped from `AppError` types to resources.
4. Holiday names, weather descriptions, weekday names and lunar month/day names all come from resources.
5. Never store rendered text in snapshots or settings.

### 10.3 Language switching

- Settings offer "Follow system / English / 中文", implemented directly with the system per-app language API (`LocaleManager`, available from Android 13); no AppCompat needed. A declared `locales_config.xml` also lets users pick Dayloom's language in system settings.
- Dates, times and weekdays are written in the **language of the texts on screen** (`Resources.textLocale()`, from the resource `ui_language`), with the phone's region: a Norwegian phone shows the English texts, so its dates are English too. Only place search and the order of the suggested feeds go by the phone's first language.

### 10.4 Background work and notifications

- The per-app language is applied by the system to the whole process, so strings resolved by workers and notifications should match the UI. Verify this in M0; if they differ, fall back to `context.createConfigurationContext(a Configuration with the app language)`.

### 10.5 Checks

- Unit test: parse both `strings.xml` files; **the key sets must be identical**, and placeholder counts and types must match.
- Lint: `MissingTranslation` and `ExtraTranslation` set to error.

---

## 11. Module designs

> For each module: features, data source, settings, sources, notifications, and what is ported from the original project.

### 11.1 Weather `weather`

- **Features**: the weather at Home now (feels-like, wind and gusts), then the day: until 18:00 today, from 18:00 tomorrow (`DayOutlookPolicy`, daytime hours 06:00–22:00): low/high and feels-like, an hourly temperature curve (high and low marked) with bars for rain and snow underneath (wet spells shaded and labelled with amount and chance, the hour marked every three hours), the wet spells (rain, snow or both, going by MET's symbols; a snowflake when only snow falls, else an umbrella), tips (umbrella, heavy rain, heavy snow, thunder, snow or sleet, icy roads, strong wind, heat, sunscreen, layers; one hour of anything but plain snow is enough for the umbrella); a daylight row (sunrise, sunset, day length and the change since yesterday; in polar night or midnight sun, when the sun returns or first sets; worked out on the phone by `SunPolicy` with NOAA's equations, no network); then a four-day strip. For places in Norway, MET Norway's land warnings show at the top of the card (the two most severe, the rest behind a line "N more warnings" that a tap opens; in MET's yellow/orange/red, with type and time; tap one for MET's English text; `WarningPolicy`), and lead the morning brief.
- **Data source**: MET Norway Locationforecast 2.0 `complete` (worldwide; `complete` for feels-like, gusts, UV and rain probability); MET Norway MetAlerts 2.0 `current.json?lat&lon&lang=en` (Norway only; land warnings only, test alerts skipped).
- **Settings**: the place, picked from the saved places, Home by default; the card names the place when it is not Home. A warning notification switch (off by default); when the place is abroad, a note under it says warnings cover Norway only.
- **Sources**: `weather.forecast`; `weather.warnings` (not queried for places abroad).
- **Notifications**: channel `weather.warnings`, id 1000, a single one that lists every warning in force, the new ones first. It rings for a new warning, and for one whose level rises above the highest told; a lowered level, a moved period or one of several ending only rewrites the text, without a sound; when none is left it is taken down, and it comes back without a sound when MET gives the same one again or extends it (`WarningPolicy.toNotify`). MET gives an updated warning a new id and often moves its start by an hour, so neither tells whether it is the same one: the same event counts as the same warning when its period is no more than 6 hours away from the one told.
- **Ported**: `MetApi`, `WeatherPointPicker`, `DailyForecastBuilder`, weather icons (the original project's own `ic_wx_*` vector drawables).
- **Note**: MET requires contact information in the User-Agent; it becomes `Dayloom/<version> (+https://github.com/lonemoonspace/dayloom)`. The UI must credit the data source (CC BY 4.0).

### 11.2 Public transport: `train`, `bus`, `departures` (the largest piece of the first version)

Three modules in one package (`feature/transit`), each with its own switch. They were one `transit` module up to 0.2.0-rc.2; each declares `splitFrom = "transit"`, so until its switch is flipped it follows the old switch, and its settings and card positions start from the old ones.

- **Features**
  1. **Commute trips**, a **train** commute and a **bus** commute kept apart, each with its own stops, card, settings and disruption switch: origin stop → destination stop (any line of that kind; the Entur `trip` query is limited to `rail` plus rail replacement buses (the `railReplacementBus` submode of `bus`, the only service during track work; they keep the train's line code and only the submode identifies them, so the card adds a bus icon and "Replacement bus"), or to `bus` and `coach`). Shows the outbound trips before 12:00 and the return trips from 12:00. Lists the next N options: departure/arrival times, number of transfers and transfer stops, real-time status of each leg (on time / N min late / cancelled).
  2. **Favourite stop departure boards**: real-time departures from any stop, filterable by line, destination and direction (e.g. at one stop, show only a given bus line heading to a given terminus — this reproduces the original project's "full-route buses only" behaviour). A stop Entur sends nothing for (retired, or failing on its own) says so instead of claiming there are no departures.
- **Data source**: Entur Journey Planner v3 (GraphQL) `trip` and `stopPlace.estimatedCalls`; stop search via the Entur Geocoder. Request header `ET-Client-Name: lonemoonspace-dayloom`.
- **Pluggable**: `TransitProvider` interface (`searchStops`, `planTrips`, `departures`); the first version has only `EnturProvider`. If the saved place is outside Norway, settings say the region is not supported yet.
- **Settings**: train and bus (origin stop, destination stop, number of options shown, disruption alerts and their hours) and departures (favourite stops + filters), each its own module card.
- **Crossing delay note** (train only, opt-in, off by default): the closest relative of the unported `UpcomingL1Policy`, made generic. While it is on, the train source also fetches the first stop's rail departures, and `OpposingPolicy` names a late train of the same line with a different sign and a different platform, timetabled within 5 minutes, under the row ("Opposing L1 6 min late") in two cases: the first train is already late and leaves within a minute or two of it (the cause), or the first train still shows on time and the opposing train is due 2 to 15 minutes after it (it may have to wait). The second case is a prediction because Bane NOR sometimes adds the crossing wait to the expected time only minutes before departure; it can be wrong when the crossing is moved, and a first train that is late but leaves well before the opposing one gets nothing for that reason. Entur has no track data or rail directions, so it stays quiet without both platforms or live data.
- **Sources**: `train.commute`, `bus.commute`, `departures.boards`.
- **Notifications**: alert when the next option leaves within 45 minutes and is cancelled or heavily delayed, only in two stretches of the day set by the user: the way to work, 06:00–09:00 by default, and the way home, 15:00–18:00 by default, plus a "weekdays only" switch (on by default) that leaves out Saturdays, Sundays and Norwegian public holidays. A stretch that does not end after it starts gives no alerts. The hours only decide whether an alert may ring; it is always about the way the card looks at that moment (§8). The background round runs every 15 minutes and commute data refreshes only every 30 minutes at night (22:00–06:00), so in hours set at night an alert can come up to about half an hour late.
  - **When it rings** (`DisruptionPolicy`): real-time delays go up and down a little in every round, so only a change that changes the user's plans rings: a trip that is at least 5 minutes late for the first time; any leg that is cancelled; at least 10 minutes later than the last ring said; leaving at least 5 minutes earlier than told, back on time and not cancelled after all included, because the user may be on the way there at the later time (a connection that is on time again is no good news while the train before it is late). Another trip that is only late rings no sooner than an hour after the last ring: when a line has trouble, its trains are often all late. Every other change only rewrites the text of the notification.
  - **Followed until it leaves**: a trip the user was told about is followed until it leaves, also when it is back on time or the hours are over, because a notification that simply vanished would leave open which. While real-time data is missing, what was last known holds, never "on time". The system takes it down 5 minutes after the departure it names: a late train often slips by a few minutes more, and an alert that is gone could not be corrected by the next round.
- **Ported**: the request/parsing foundation of `EnturApi`, the generic parts of `StationMatcher` / `TransferMatcher`, the status-label rules (on time / late / cancelled / no real-time data).
- **Not ported**: `L1Stations`, the L1/R14-specific transfer comparison, `UpcomingL1Policy`, `Bus280*`.
- **API validation (2026-10-09, before implementation)**: `trip` returns every leg with line, from/to stop, aimed and expected times and its own `realtime` flag; walking between rides is a separate `foot` leg, so transfer stops are known. Delays showed live (a 12-minute late regional train). Cancellations: `cancellation` per call, `includeRealtimeCancellations` (trip) and `includeCancelledTrips` (boards) are accepted; there was no live cancellation to observe. Many departures have no real-time data at all (88 of 300 at a busy city stop), so "no real-time data" is a status of its own and never shown as on time. The board line filter `whiteListed: {lines}` works server-side again, but filters stay on the client because the settings use public line codes and destination text. Stop search uses Geocoder v3 (`q`, `limit`, `layers=stopPlace`). Cancelled options are shown, flagged, rather than hidden; heavy delay means a known delay of at least 5 minutes on any leg of the next option.

### 11.3 Traffic `traffic`

- **Features**: estimated travel time, free-flow time, distance and congestion level from origin to destination; outbound before 12:00, return from 12:00.
- **Data source**: Google Routes API with **the user's own key** (settings clearly state it must be enabled in Google Cloud and may incur charges).
- **Settings**: origin, destination (default "Home → Work"), the shared Google key (`core.google_maps`, with the Routes API enabled).
- **Sources**: `traffic.route`.
- **Off by default**: users without a key never see an error card.

### 11.4 Expiry reminders `reminders`

- **Features**: a user-defined list of items, each with a name, an expiry time and how many days ahead to remind; items about to expire or expired move the card to the top. N days ahead means about to expire from the day N days before the last day (N = 1 is the day before and the last day), counted as anniversaries are. The expiry time is 23:59 unless set otherwise; then the card, the settings and the notification show only the date.
- **Settings**: add, edit and delete items.
- **Sources**: none (local data only).
- **Notifications**: rings once each when the warning days start, on the last day and on expiring, only 08:00–21:00; the number of days on a notification still shown is corrected every day without a sound. When an item is deleted or gets another date, its notification is withdrawn at once.
- **Ported**: the decision logic of `TicketPolicy`, generalized to any item.

### 11.5 Calendar `calendar`

- **Features**: the date header at the top of the home screen: time, date, ISO week number; optional Chinese lunar calendar (stem-branch year, zodiac, solar terms); holidays of the selected countries with countdowns.
- **Lunar data source**: `cn.6tail:lunar` (lunar-java, MIT), wrapped behind a `LunarProvider` interface so the calendar module depends only on the interface and the implementation can be swapped later. The Hong Kong Observatory table bundled in the original project is not reused (its terms do not allow it, see §19).
- **Local verification**: `scripts/verify_lunar.py` runs only on a developer machine; it temporarily downloads the Observatory's 1901–2100 tables and compares them day by day with lunar-java (lunar date, leap month, solar terms). The Observatory data is never committed or shipped in the APK. Result on 2026-10-09: 42 of 73,029 days differ, none in 1980–2056 — six solar terms a day apart (1912–1979) and the 9th month of 2057, whose new moon falls minutes from midnight China Standard Time; these are listed as known differences in `LunarReferenceTest`.
- **Holidays**: the pure `HolidayPolicy`, with countries told apart by `enum HolidayCountry`; the first version ships **China** (statutory holidays + traditional lunar festivals) and **Norway** (including Easter-based movable holidays). Multiple countries can be selected; same-name, same-day holidays are merged (same rule as the original project), and several holidays on one day are all shown. Norway's public holidays are worked out in `core/time/NorwayHolidays`, because the commute alerts need them too (§11.2). More countries can be added later, or open data such as Nager.Date.
- **Birthdays and anniversaries**: the user's own days, each kept by its Gregorian or its lunar date (`Anniversary`, stored in the calendar settings). Up to two within 14 days get a line each under the date in the header card: the name, the age or number of years (only when a first year is given), the date and a countdown; on the day the line is red and says "Today". The pure `AnniversaryPolicy` decides where each falls: a leap-month birthday is kept in the leap month when the year has one and in the ordinary month of that number otherwise; an ordinary-month birthday never moves to a leap month; a lunar 30th falls on the 29th in a 29-day month; 29 February falls on 28 February in a common year; ages and years are counted in the entry's own calendar. The rule `AnniversaryRule` (channel `calendar.anniversaries`, notification ids 5000–5999) offers on the day only / 1, 3 or 7 days ahead / never per entry, rings once ahead and once on the day, only 08:00–21:00, corrects the number of days on a notification still shown every day without a sound, takes it down when the day is over, and adds a line to the morning brief. Saving an entry with a first year converts it to the other calendar (`AnniversaryPolicy.convert`; a Gregorian date before the Spring Festival belongs to the previous lunar year) and asks whether to keep the Gregorian date, the lunar date, or both (two entries); a rename alone does not ask again.
- **Settings**: show lunar calendar (toggle), holiday countries (multi-select); the list of birthdays and anniversaries (edited in a bottom sheet) and their reminder switch (off by default).
- **Sources**: none (all computed locally).
- **Ported**: the decision parts of `Holidays`, `NorwayHolidays` and `CountdownText`; all names moved to resources. **Not ported**: `LunarData` and `scripts/generate_lunar_data.py` (data licensing).

### 11.6 Football `football`

- **Features**: its own tab with the followed team's recent results, upcoming fixtures and league table; silent polling of the score while a match is live.
- **Data source**: football-data.org v4 with **the user's own key** (the free tier is enough).
- **Settings**: followed team (pick a competition first, then a team from that competition, because the free tier has no global team search), key.
- **Sources**: `football.matches`, `football.standings`, `football.scorers`. Tables and scorers cover every free competition the team plays in this season (`runningCompetitions` of `/teams/{id}` intersected with the twelve free ones, the competition it was picked from first); chips in the tab switch between them, and a UEFA league phase marks places 1–8 and 9–24 with a coloured edge.
- **Notifications**: kick-off reminder, final score.
- **Ported**: `FootballDataOrgApi`, `FootballStatusBuilder`, score / penalty shoot-out logic, live polling policy; `isRealMadrid` becomes `isFollowedTeam`.
- **Not ported**: the Real Madrid crest image (trademark); crests are loaded from the URLs the API returns.
- **Implementation (M5)**: the original code was not available at implementation time, so it was rewritten from the API documentation and tested against a mock server. `football.matches` fetches four weeks back to five weeks ahead, with a cadence that follows the schedule (`FootballPolicy.cadence`: every minute while live, every 15 minutes around a match, every three hours otherwise), so scores on the home card and in the tab are live; `football.standings` refreshes every six hours, overall tables only. Extra time and the shoot-out (`EXTRA_TIME`, `PENALTY_SHOOTOUT`) count as play. v4 counts a shoot-out into `fullTime`, so the score of play is regular plus extra time (or full time minus the shoot-out). The home card appears only around match time (live, kick-off within 24 hours, finished within 12 hours) and moves to the top while live. Two rules, `kickoff` (within an hour before kick-off) and `result` (only from a snapshot refreshed in this round, up to 11 hours after kick-off), share one notification id per match (`FootballPolicy.notificationSlot`): the final score replaces the kick-off reminder of its match and always rings, also when that reminder was swiped away. Crests: Android cannot draw SVG and the same host serves a PNG next to each SVG, so the PNG is used, with the three-letter code as fallback. The twelve free competitions have bilingual names in resources.

### 11.7 News `news`

- **Features**: its own tab with the article list, article detail, read/starred state, and AI summaries via an OpenAI-compatible API.
- **Data source**: one of two, chosen in settings: feeds (RSS 2.0, RSS 1.0/RDF, Atom) read straight from the phone, the default, so friends without a server can use it; or the user's own Miniflux server. Plus the user's LLM endpoint.
- **Settings**: article source; for feeds the feed list (add by address with page autodiscovery, suggested feeds per language shown once with nothing ticked, OPML import, at most 50); for Miniflux the URL and token; LLM URL, model and key.
- **Feeds (added after M6)**: `FeedSync` fetches up to four feeds at a time with If-None-Match / If-Modified-Since, parses the bytes with the platform DOM parser (declared encoding honoured, no external entities) and merges through `FeedPolicy`. Article ids are 24 bits of FNV-1a of the feed URL plus 39 bits of the item's guid/id/link, so dropping a feed finds its articles without a schema change; the unstarred ones go right after the feed is removed (`FeedSync.tidy`), because there is no sync once the last feed is gone. A feed may list its whole archive oldest first, so items are sorted by time before the list is cut. Each feed keeps its newest 30 items; items older than 14 days are not added, and unread ones go after 14 days even while still listed (and are not added back); read ones go `KEEP_READ` after reading once the feed no longer lists them (deleting a listed one would bring it back unread); starred ones stay. Feeds are fetched and merged four at a time, each trimmed to its newest 30 items right after parsing, so fifty feeds never sit in memory at once. Read and starred are local only. Per-feed validators and errors live in the `news.sync` snapshot (key `rss`), and the sync fails only when every feed failed for lack of network. Only what the feed carries is shown; no full-text fetching. Switching source clears the stored articles on the next sync, like switching Miniflux servers.
- **Storage**: Room `dayloom.db` (schema exported from v1). At most 500,000 characters of an article's text are kept; a longer one loses its pictures first and is then cut (`NewsSyncPolicy.storable`), because Android reads at most about 2 MB per database row and throws every time on a longer one. A longer text already on the phone reads as no text, and the next sync puts it back.
- **Article layout**: one text per paragraph with space between them (`ArticleText`). Pictures are not shown and leave no placeholder.
- **Background work**: `news.sync` is an ordinary source that runs in the shared refresh round (see §12).
- **Implementation (M6)**: the original code was not available at implementation time, so it was rewritten against the Miniflux API v1 and the OpenAI-compatible chat API and tested against a mock server. A sync first downloads the unread and starred entries (up to 200 each, newest first), then pushes local changes (read/unread in one request; the bookmark call toggles, so a star is only sent when the server's state differs from the wanted one), then merges into Room. A local change stays pending, and wins, until a push succeeds, so reading offline is not undone; an article that left a complete unread list without a local change was read elsewhere; a list cut off at 200 proves nothing; a star is only toggled when the server's state is known, one by one so that none holds up another, and one whose article is gone from the server is let go; read, unstarred articles are deleted 14 days after they were read. Network calls run outside the lock and the merge only clears a pending change whose value was the one sent, so a tap during a sync survives it. Opening an unread article marks it read and then pushes read states right away, outside the save (see §4.1); the home card counts come straight from Room, so reading updates them at once. AI summaries are made only when the user taps the button (they may cost money), from the text without markup cut to 12,000 characters, with a prompt in the app language, and kept in Room (at most 20,000 characters). Addresses must be https, because the token must not travel in clear text; an address typed without a scheme gets https, and http:// is refused with that reason. Server and token are saved with one "Save and connect" button that syncs once through the coordinator and shows the unread count or the error. Room comes through `ModuleContext.database()`; only one module may own `dayloom.db`. A small home card shows the unread count and the three newest headlines. Entry ids are per server, so the settings record which server the stored articles came from; the first sync with another server empties Room first, and old pending changes are never sent to the new one. A refused push is shown on the card and in the tab.
- **Summary language**: follows the app language (prompts in both languages).
- **Ported**: almost entirely (it is already generic); the main work is bilingual text and plugging into the module interface.

---

### 11.8 To-do `todo`

- **Function**: a simple to-do list on a home card: tick the circle to finish an item (undo for a few seconds), tap the title to edit or delete, add from a bottom sheet; the due day is optional (none, today, tomorrow, any day). Overdue or due-today items move the card to the top. The card lists the five most urgent; "All" groups everything by overdue, today, later and no date, and done items are purged after seven days.
- **Settings**: the same full list.
- **Source**: none (local data only).
- **Notifications**: none; moving to the top stands in for a reminder.

### 11.9 Temperature blanket `blanket`

- **Function**: the year at Home woven like a cloth: 12 rows (months) × up to 31 short floats (days), crossing over and under like the app's plain-weave background; each float is dyed by that day's mean temperature in 5 °C bands, 9 in all (dark blue below −10 °C to dark red at 25 °C and above), and days not woven yet show a faint warp. The home card appears only from 20 December to 10 January (`CardPlacement.HIDDEN` otherwise), placed under the date card by default; 1–10 January show the year just finished. Tapping it opens a bottom sheet: the whole year with month and day labels, a tap or a slide along a row to see a day's date and temperature, then the colour key, the average, the coldest and warmest days, the days below zero, and the Open-Meteo attribution. A share image is the next step.
- **Settings**: an explanation and an "Open the blanket" button, so it can be seen any time of year.
- **Source** `blanket.year`: Open-Meteo, no key, data under CC BY 4.0. The historical archive (ERA5, about five days behind) gives 1 January to six days ago, and the forecast service's `past_days` fills the days after it; coordinates go out with two decimals, and `timezone=auto` cuts days at local midnight. The snapshot records how many days the archive has given (`archivedDays`), so later refreshes ask the archive for the new days only, and the forecast values are replaced once the archive has them. The input is only `Ready` in the card's weeks or once the blanket has been opened in this run of the app; otherwise nothing goes out. Every 6 hours, never in the background.
- **Notifications**: none.

## 12. Background work

- One generic periodic refresh worker (unique work name `dayloom.refresh`): picks the sources due according to their `RefreshCadence` → refreshes them → hands the result to `NotificationEngine` to evaluate the rules of all enabled modules.
- No network constraint: rules that only depend on the clock (expiry reminders) must run offline too, and offline sources are skipped without a request. WorkManager is asked to retry only when every source actually attempted failed, and at most twice (after 30 seconds and a minute later); then the round counts as done and the next one comes on the 15-minute schedule. Retrying on would double the wait every time, up to five hours, and stop the rules that only depend on the clock as well.
- While the home screen is visible it checks every minute with the same cadences and refreshes the due sources; a source that failed waits an interval before the next try, so a broken service is not hit every minute; failures in the background do not count (§5). The football tab does the same for its sources while it is open; both stop when the app goes to the background.
- Modules get no WorkManager work of their own: work like the news sync is a `CachedSource` too (`news.sync`), run in the same round on its own `RefreshCadence`, with the same offline skip, error display and failure throttling; a disabled module is simply no longer refreshed. That leaves one worker to freeze.
- Every round notes when it starts (`BackgroundRuns`, stored in `background_runs`), and from that the card "Running in the background" under Settings › Notifications says how often the app ran in the last 24 hours and how long the longest gap was. Some phones stop apps to save power without a word, and an alert that never came is all the user would notice. There is no "last run": opening the app makes WorkManager catch up at once, so it would always say "just now". A gap of more than 6½ hours counts as stopped (Android itself makes a phone that lies unused wait 1, 2, 4 and then 6 hours at a time, with up to 10 minutes of work in between, so a little over 6 hours is normal): the card says in red from when to when and has a button to the app's page in the system settings, one tap away from the battery settings (makers name that item differently, so the text describes it and gives one name as an example); the same hint is under every module's notification switch that is on. Time the phone was off does not count, a retry within 5 minutes is not another round, and a clock that was set back starts the record over (`BackgroundRunsPolicy`).
- Worker class names and unique work names are frozen from v1.0 (WorkManager instantiates scheduled work by class name).

---

## 13. First-run onboarding

1. Welcome + language choice;
2. set "Home" (search or coordinates), skippable;
3. choose which modules to enable (defaults: calendar, weather, to-dos, expiry reminders; modules that need a key or only work in Norway are unchecked, with the reason shown);
4. go to the home screen. Cards of modules that are not fully set up show a "Set up" prompt.

---

## 14. Security, privacy and data sources

- The APK contains no API keys; credentials stay on the phone, encrypted with the Keystore.
- No analytics, no crash reporting, no ads; network requests only go to the services of modules the user enabled, plus GitHub for the update check.
- Update check: while Home is open, at most one request a day to `api.github.com/repos/lonemoonspace/dayloom/releases/latest`, a failed one included, with no key and nothing about the user: only the shared User-Agent (app name, version, repository) and the headers GitHub's API asks for; it can be turned off under Settings › About. A new version is downloaded by the browser, so the app asks for no permission to install packages.
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS` (runtime permission, requested only when the user turns on a notification switch). No location permission.
- The About page also lists every third-party library and its license (MIT and similar licenses require the copyright notice to ship with the software).
- Credentials are only sent to the service they belong to; `CredentialRedirectGuard` is kept to prevent leaks through redirects.
- Settings gain an "About / Data sources" section (M7: dialogs for data sources, privacy and open-source licenses; the privacy statement is also in `PRIVACY.md`):

| Data | Source | License / requirements |
|---|---|---|
| Weather | MET Norway | CC BY 4.0, attribution required; User-Agent with contact information |
| Public transport | Entur | NLOD, attribution required; `ET-Client-Name` header |
| Place search | Google Places API (New) with the user's key; Entur Geocoder and Nominatim without | Google Maps attribution shown with the results; Entur under NLOD; OpenStreetMap under ODbL, "© OpenStreetMap contributors" required |
| Traffic | Google Routes | User's own key, subject to Google's terms |
| Football | football-data.org | User's own key, subject to its terms |
| Lunar calendar | lunar-java (`cn.6tail:lunar`) | MIT, copyright notice required; not the Hong Kong Observatory table |
| Temperature blanket | Open-Meteo (historical archive and forecast) | CC BY 4.0, attribution required; free for non-commercial use, no key |
| Update check | GitHub REST API (this repository's latest release) | No key; 60 requests an hour per address without authentication |

---

## 15. Freeze rules

**Before v1.0.0**: everything below may change freely, without migrations.

**Frozen from v1.0.0** (changing it loses user data or causes duplicate notifications; a change requires a migration with tests):

- applicationId `io.github.lonemoonspace.dayloom`;
- module ids, source ids, secret ids, notification channel ids, notification id ranges, notification state keys;
- storage file names (§6.1) and the JSON format of `@Serializable` types (polymorphic subclasses must have `@SerialName`);
- the Room database name and schema;
- WorkManager unique work names and Worker fully qualified class names;
- fully qualified class names of `MainActivity` / `DayloomApp`; deep-link scheme `dayloom://`;
- the `SecretBox` ciphertext format and Keystore alias.

---

## 16. Milestones

Each milestone is one PR (or a few); `verify` must be green before merging into `main`.

| Milestone | Contents | Done when |
|---|---|---|
| **M0 Skeleton** | Gradle project, package layout, port and generalize core (time/json/error/network/storage/secret/refresh/notify); module interfaces and registry; navigation/home/settings shells; i18n infrastructure and language switching; `ArchitectureTest`, string-parity test; CI and release workflows; LICENSE, README, CLAUDE.md | The empty app runs and switches language; a test-only "sample module" proves the §4.4 steps hold; `verify` is green |
| **M1 Places + weather + calendar** | `core/location`, `core/routine`; weather module; calendar module | Both modules work, bilingual |
| **M2 Expiry reminders + traffic** | Both modules | Same as above |
| **M3 Public transport** | Step one: validate the Entur API (cancellations, delays, transfer details); then commute trips, favourite stops, disruption notifications | With your own configuration it can replace the original project's train and bus cards |
| **M4 Background work and notifications** | Background refresh worker, notification engine wiring, morning brief, onboarding | First test build (`0.1.0-rc.1`) |
| **M5 Football** | Football module | Works, bilingual |
| **M6 News** | News module (including Room v1) | Works, bilingual |
| **M7 Polish** | "About / Data sources" page, README screenshots, license review, privacy statement | **First usable version** |
| v1.0.0 | Released after a period of stability | Freeze rules take effect |

After M3 you can start using it on your phone alongside the original app; after M6 it reaches parity and the original app can be retired.

---

## 17. Testing strategy

- **Plain JVM tests for policies**: all decision logic (weather point picking, trip status, expiry, holidays, lunar calendar, scores…) with `now` as a parameter.
- **Port the existing tests too**: `RefreshCoordinatorTest`, `SecretBox` / `SecretStore`, existing policy tests, rewritten against the new interfaces.
- **Architecture test**: the four rules in §3.3; also no system clock outside `core/time`, and no Material text field outside `core/ui/Fields.kt`.
- **Registry test**: unique ids, non-overlapping notification ranges.
- **String-parity test**: §10.5.
- **Contrast tests**: every small text has at least 4.5:1 on everything it stands on, in every theme (`StatusColorsContrastTest`, `FeatureContrastTest`).
- **Robolectric**: only for DataStore / Room migration tests, for card screenshots (`CardScreenshotTest`, pictures in `app/src/test/screenshots/`), and for the check that no text is cut at 1.3× and 2× font size (cards in `CardScreenshotTest`, pages and dialogs in `LargeTextTest`).

---

## 18. Porting list from PersonalAssistant

| Category | Contents |
|---|---|
| **Ported mostly as is** | `SecretBox`, `SecretStore`, `AppError`, `AppJson`, `HttpCalls`, `SharedHttpClient`, `CredentialRedirectGuard`, `ConnectivityMonitor`, `AppClock`, UI components (`InfoCard`, `Glass`, `Skeleton`, `StatusWidgets`, theme) |
| **Ported after generalizing** | `CachedSource`, `RefreshCoordinator`, `RefreshCadencePolicy`, `BackgroundRefreshPolicy`, `NotificationEngine`, `NotificationRule`, all of weather, calendar (holiday parts), all of football, all of news, `TicketPolicy` |
| **Rewritten** | Home, settings, navigation (now registry-driven); public transport (now generic trip planning) |
| **Not ported** | `L1Stations`, the L1/R14 transfer comparison, `Bus280*`, the Real Madrid crest, `LunarData` and its generator script, `LegacySecretsMigration`, all of the original project's data migration code, personal defaults and addresses in preview data |

Check every file before porting: remove personal information from defaults, test data, preview data and comments.

---

## 19. Decision log and open questions

### Decided

| Question | Decision |
|---|---|
| Card ordering | Drag to reorder, plus accessible move up / move down (§4.3) |
| English design document | Add `docs/design.en.md`, kept identical to the Chinese version |
| Device location | None. First one-shot only; removed after the rc.1 test in favour of Google search and typed coordinates (§8) |
| Lunar data | Use lunar-java (MIT), accepting the slight risk that its upstream (sxwnl) license is not explicit; verify locally against the Observatory data (§11.5) |
| minSdk | 33 (Android 13). The intended users all have recent phones; in return, blur and dynamic color work on every device, notification permission has a single flow, and per-app language uses the native system implementation |
| Repository visibility | Public from M1 (2026-10-09) instead of M7: GitHub Actions minutes are free for public repositories. Code ported from PersonalAssistant (weather, holidays, icons) is published with the owner's consent; personal data is removed when porting (§18) |
| Release compile in the gate | `verify` and CI also run `compileReleaseKotlin`: in M1 the release source set turned out to be missing a file that only debug had, which a debug-only gate cannot see. About a minute per CI run; R8 stays in the release workflows |
| Expiry reminders | Reminded once per item and expiry time when the warning period starts, on the last day, and on expiring — the last only within a day of expiry, so an old date typed in stays quiet. The rule exists from M2; the opt-in switch arrives in M4 with the notification wiring and permission flow, so no switch exists that does nothing |
| Public transport | Entur only for now; validated before implementation (§11.2). The commute card switches direction at 12:00; favourite-stop boards filter by line code and destination on the client. The disruption rule exists from M3; its opt-in switch arrives with the notification wiring in M4 |
| The day's rhythm | The working-day selection and commute switch went after the rc.1 test; after the rc.6 test the commute windows went too, replaced by a direction switch at 12:00 (§8). The cards only need to know which way to look, and two time pickers asked more than that was worth. The two other jobs the windows did have their own replacements: the morning brief has its own time, and disruption alerts are limited to trips leaving within 45 minutes and are quiet 22:00–06:00. Since 0.3.7 the alerts have two stretches the user sets, to work and home (§11.2): ringing at any time but the night, they were mostly about trains nobody was going to take; which way the cards look still needs no setting |
| Notification switches | No master switch: each kind of notification has its own switch, off by default, and "turn everything off" is left to the system settings. The notification permission is requested only when the user turns a switch on; when the permission or the channel is off the switch says so and links to the system settings |
| Background refresh | WorkManager every 15 minutes without a network constraint, each source throttled by its own `RefreshCadence`; only sources something uses while the app is closed are refreshed (the module has a notification rule switched on, or the morning brief needs its data within 45 minutes); the visible home screen checks every minute, and so does the open football tab for its sources; both stop in the background (§12) |
| Morning brief | Sent on the first background round at or after the chosen time (07:00 by default), every day, with a line each from weather, public transport, traffic and expiry reminders; modules whose data is too old are left out (§7.3) |
| rc.1 test feedback (2026-10-09) | Calendar header: solar term on the clock row, stem-branch year and lunar date on one line beside the date. Weather: always Home, no settings; the commute windows on the card are replaced by the day's outlook with clothing advice and tips, tomorrow's from 18:00. Public transport: train and bus commutes apart (sources, cards, settings, rules). Places: no device location; Google search with a shared key, typed coordinates, Open-Meteo as the keyless fallback. Daily windows apply every day. Settings may now have several cards per module (`ModuleInstance.settingsSections`). The overall look is being discussed separately |
| Visual design (2026-10-09) | Direction B of three mockups: Material 3 Expressive with colours from the wallpaper (Material You), 20 dp cards, one weather card in the scheme's primary colour that does not change with the weather, cards with a line icon, title, route and "updated" time in one row, one dense row per trip option (departure, lines, arrival, duration, transfers, platform, status pill), three options per commute window by default |
| News sync (M6) | No separate `news.sync` WorkManager work; it runs as a source in the shared refresh round (§12). Room comes through `ModuleContext.database()`, and only one module may own `dayloom.db` |
| Football and news implementation (M5, M6) | The PersonalAssistant code was not available at implementation time; both were rewritten from the public API documentation and tested against a mock server. They need one real test with real keys |
| Weather card colours (2026-12-15) | The weather card filled with the theme colour stood out too much on the home screen (a saturated primary in light mode, far brighter than the other cards in dark mode). Of four mockups, "sky" was picked: the card is translucent like the others, with 20 dp corners and the same text colour, and its top is tinted by the sky right now, pale in light mode and deep in dark mode, fading into the normal card: a clear or fair day light blue, night lavender, overcast grey, rain grey-blue, snow icy blue (`WeatherSymbolPolicy.sky`); the temperature curve uses the theme's primary colour and the rain bars a fixed blue. Replaces October's "does not change with the weather" |
| Clothing advice and the Today summary (2026-12-15) | Both removed. The clothing level was only a rule on the day's lowest feels-like temperature and added little; the "Today" lines on Home repeated the cards below them. The morning brief notification stays, its weather line without clothing |
| Temperature blanket (2026-12-15) | Of three layouts, the "month grid" was picked: one row per month and one cell per day, so cold and warm days are easy to find and the whole year fits one card; "the whole year as one cloth" gives each day only 1.5 dp and was not picked. It is on the home screen only around the turn of the year, taking no room otherwise; the data comes from Open-Meteo because MET has no historical daily means (§11.9) |
| Update check (2026-12-19) | Of three approaches, "check once a day" was picked: while Home is open the app asks GitHub for the latest release at most once a day; when a newer version is out, a card under the first card opens the notes (the reader's half of the release text) and downloads the APK in the browser; the card can be closed, and a closed version is not offered on Home again. Settings › About shows the last result, a button to check now and the automatic-check switch (on by default: people who install the APK by hand get no other word of updates). No notification; no in-app download and install, which would need the permission to install packages. Test builds (`-rc.N`) are offered the release of the same number or later |
| Unreadable settings (2026-12-20) | Of two approaches, "keep it as it is, no changes for now" was picked: settings that cannot be read most likely come from the app changing its own format, and kept as they are, a fixed version reads them back with nothing to do; the price is that this part cannot be changed meanwhile, until Start over. The other approach, "back it up and carry on", suits a file that is really damaged, but a fixed version would not read it back by itself. Both keep a copy and neither sends anyone back to the onboarding |
| When a notification rings (2026-12-24) | Every step a real-time delay crossed (5, 10, 20 minutes and so on) used to count as news, and with the next trains late too the phone could ring four times in one morning. Now only a change that changes the user's plans rings; everything else rewrites the notification that is already there (§7.1, §11.2). A delay that shrinks by 5 minutes or more rings too, because someone on the way there at the later time would miss the train; trains after it that are only late ring at most once an hour. "Weekdays only" counts Norwegian public holidays as days off: hardly anyone commutes on them, and the timetables are those of a Sunday |
| Whether the background runs (2026-12-24) | When the phone stops the app, alerts come late or not at all, and nothing in the app used to show it. Settings › Notifications gets the card "Running in the background", with the longest gap instead of a "last run"; only when the app was stopped does it turn red and offer the way to the system settings (§12). The modules' notification switches say so too, because that is where someone turns an alert on and needs to know |
| Large text and the quietest colour (2027-01-01) | At the usual font size the cards stay as compact as they were and may shorten what does not fit. With a larger system font nothing is shortened: what does not fit goes to the next line, decided by measuring and not by a list of font sizes, and icons grow with the text (`core/ui/LargeText.kt`). The price is taller cards, but whoever picks a large font does so to read. `outline`, the colour of sources, "1 min ago" and struck-out times, has at least 4.5:1 on everything it stands on in every theme; under wallpaper colours it moves a little towards `onSurfaceVariant` in light mode. The flip button looks as it did, but can be tapped on 48 dp, and a screen reader hears the direction |

### Rationale (archived)

**1. Lunar calendar data source (decided: option A)**

Findings: the original project's `LunarData.kt` is generated by a script from the Hong Kong Observatory website's 1901–2100 conversion tables (`hko.gov.hk/.../T{year}e.txt`).

- The Observatory website's conditions allow **non-commercial use only**, require its IP notice and conditions to be reproduced with any copy, absolutely prohibit sale or exchange for any benefit, and reserve the right to withdraw permission at any time. Apache-2.0 lets anyone use the work commercially, so the two conflict: **this data cannot go into the open-source repository or the APK**.
- On DATA.GOV.HK the same dataset is offered under terms that allow commercial use and redistribution (with attribution), but the CSV files there **only cover 2023–2028**; there is also an online per-date lookup API, which needs a network connection and does not suit an offline calendar.

Options:

| Option | Description | Assessment |
|---|---|---|
| **A. Use `cn.6tail:lunar` (lunar-java, MIT)** (recommended) | Dependency-free Java library; solar terms and new moons use the Shouxing astronomical calendar (sxwnl) algorithms with high precision; supports lunar dates, stem-branch, zodiac, solar terms | License compatible with Apache-2.0; no data table to maintain. Concern: it is ported from sxwnl, whose original project has no explicit license (it only says "all source code is open for enthusiasts to study"), a slight upstream licensing ambiguity; it does far more than we need, so size relies on R8 shrinking |
| B. The same author's Kotlin library `tyme4kt` (MIT) | Newer API, Kotlin-native | Newer, with less ecosystem and documentation than lunar-java; same upstream concern as A |
| C. Implement a high-precision algorithm ourselves | Write our own from published astronomical algorithms (solar longitude + new moons) | A lot of work; the original project showed low-precision algorithms are off by a day near midnight, and matching the Observatory's precision is not easy |
| D. Ask the Hong Kong Observatory for written permission | Email mailbox@hko.gov.hk | Unknown turnaround, and permission can be withdrawn at any time; unsuitable for an open-source project |

Whichever option is chosen, the Observatory data can still be used for **local verification**: a script that runs only on the developer machine downloads the tables temporarily and compares every day; the data itself is never committed or shipped in the APK.

**2. minSdk (decided: 33)**

Options that were compared:

| minSdk | Android version | Benefit | Cost |
|---|---|---|---|
| 24 | Android 7.0 | Covers a few more old devices | `java.time` needs core library desugaring; notification channels and adaptive icons need compatibility branches |
| 26 | Android 8.0 | Same as the original project; `java.time`, notification channels and adaptive icons are all native | No notable cost |
| 28 / 29 | Android 9 / 10 | Almost no compatibility code to remove | Loses some devices for nothing |
| 31 | Android 12 | Dynamic color (Material You) needs no version check | Notable cost; dynamic color can be enabled after a runtime version check anyway |
| **33** (chosen) | Android 13 | Native per-app language and notification permission need no version check; includes every benefit of 31 | Covers the fewest devices (about 58% per Android Studio data, December 2025); not a problem for the intended users |

targetSdk follows Google Play's requirement for the year; to be checked at implementation time.
