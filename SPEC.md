# Workoutcamp implementation specification

**Status:** Proposed; implementation requires approval.

## 1. Product goal

Build a free, fast Android workout companion centered on following a prebuilt
plan and logging sets. After the user installs a plan, every workout function
works offline. Internet access is used only for explicitly downloading or
updating plans and opening exercise videos.

The initial reference is the user's supplied saved page for a 12-week,
five-day-per-week intermediate bodybuilding program. The HTML contains
week/day prescriptions, set counts, rep targets and ranges, RPE targets, and
progression and deload guidance. It does not appear to include exercise
videos. The saved tables must be reviewed individually: do not infer missing
entries or assume every deload week or exercise follows an identical pattern.

### Content and permissions

Renaming a program or removing the coach's name does not grant rights to
redistribute its text, media or other protected content. Use the supplied
file as a reference for documenting functional requirements and identifying
training parameters. Do not copy its instructional prose, branding, videos or
images. Before distributing a derived plan, establish the applicable reuse
rights or obtain permission; otherwise create an independently authored plan
and original or licensed guidance. Record content provenance and applicable
licenses, including rights for linked videos. Do not misrepresent authorship.
Personal import and public redistribution must be considered separately.

## 2. Scope

### First release

- Install a versioned prebuilt plan, select the current week and day, and
  follow its prescribed exercise order and sets offline.
- Log weight, reps and optional RPE; show prescribed targets and previous
  performance. Autofill weight and reps from the most recent performance of
  the same exercise. Autofill is editable and never overwrites a user's edit.
- Complete a set, start its rest timer, and focus the next incomplete set or
  exercise. Do not automatically complete any other set or workout.
- Display a rest countdown and notify when it ends, including in the
  background where Android permits. Let the user pause, resume, adjust, skip
  and restart it. The default is three minutes, with a chime and vibration;
  duration and alert options are configurable.
- Read original or licensed exercise instructions offline. Provide a
  reusable YouTube iframe video container; exercise video links can be added
  later. Load a video only when the user requests it.
- Persist an in-progress session; recover it after process death or restart.
- Display completed workouts, exercise history and a weekly training streak.
- Export and restore local data; support kg and lb.
- Provide basic accessibility and a responsive, low-overhead interface.

### Explicitly deferred

Exercise swapping, automatic weight progression, automatic personalized
coaching, social features, accounts,
ads, analytics services, cloud sync, wearables, complex charts, plate
calculators, arbitrary plan building and an iOS app are out of scope. Design
the data model so later extensions do not require changing historical logs,
but do not implement them speculatively.

## 3. Main user flows and acceptance

1. **Install:** open the app, see installed plans and choose to download an
   available plan. The download includes every required week, day, exercise,
   target and offline instruction. A network failure leaves existing plans
   untouched and displays an actionable error. Existing plans remain usable
   when offline. First download requires connectivity.
2. **Start:** select a plan's week and day, review its ordered exercises and
   start a workout. Persist a snapshot of the prescription so later catalog
   updates cannot change the active or completed workout.
3. **Log:** see planned targets and last completed performance per exercise.
   Enter or accept editable suggested weight and reps, optionally add RPE,
   then complete a set. Validate inputs and persist before treating the set as
   completed. Move focus to the next incomplete set or exercise.
4. **Rest:** starting a set's timer replaces any currently active rest timer.
   The countdown remains accurate when the app is backgrounded; expiry is
   signaled by a notification if permitted. See platform limitations below.
5. **Resume:** after interruption, return to the same session with saved
   completed sets and the correct remaining timer state.
6. **Finish:** explicitly finish the workout. Its completed sets become
   visible in history and count toward the streak; an unfinished session does
   not. Allow editing an in-progress set and clearly handle undoing completion.
7. **Learn:** open an exercise's offline instructions. If a YouTube video is
   configured, offer to play it in the reusable embedded player. If no video
   is configured, show a clear placeholder. Playback requires connectivity;
   show an error and retry option if it cannot be opened.
8. **Protect:** export a backup to a user-selected location and restore it
   after confirmation, including plans, active session and history.

## 4. Workout and progression rules

### Plan representation

- Represent a plan as ordered weeks, each with ordered training days; days
  contain exercises, and exercises contain ordered prescribed set groups.
- Each set group can specify number of sets, fixed reps or a rep range,
  optional RPE, optional notes, and optional rest duration. Preserve
  first-set targets that differ from subsequent sets.
- Support explicit per-week variations, including fewer sets or different
  reps on a deload. A week/day table is authoritative; never invent or
  normalize a prescription merely because another week looks similar.
- Stable IDs identify plans, exercises and prescribed sets. Store a plan
  version and the prescription snapshot with each started session.
- Record weighted bodyweight movements without treating extra weight as total
  body weight. Define weight entry as external load; label it clearly.

### Suggestions

- Display the prescribed rep target or range independently from the previous
  completed session. Autofill weight and reps from the latest completed
  performance of the same exercise, not from a different exercise. The exact
  rule for choosing a previous set when its values vary remains to be agreed.
  With no history, leave weight empty; show the plan target and never invent a
  starting load.
- Keep suggestions distinct from recorded values until confirmed. The user can
  change them per set. Do not replace edited fields during navigation,
  persistence, plan updates or recovery.
- The reference includes wave loading, rep-range progression and conditional
  deload guidance. Do not silently apply an assumed formula: the first release
  shows plan targets and history without automatically calculating a new
  weight. Any future calculated suggestion must identify the rule and allow
  override.
- Record the user's actual performance separately from targets; never alter
  historical sets when a plan or suggestion changes.

### Streak definition

A training week runs Monday through Sunday in the device's local time zone.
One completed workout in a week counts as a training week. Show the current
consecutive-week streak if the current or immediately preceding week contains
a completed workout; otherwise show zero. Use the local completion date saved
at completion so later time-zone changes do not silently move a workout to
another week. Test year boundaries and daylight-saving transitions.

## 5. Timer behavior and Android limits

- One active timer per device session; the default is three minutes. The user
  can configure duration and whether expiry uses a chime and/or vibration.
  Plan/set overrides and their precedence require confirmation. Persist
  start/deadline, duration, pause state and notification identity.
- Derive remaining time from a clock/deadline, not accumulated screen ticks.
  Use Android's monotonic clock while the device remains booted; persist
  sufficient wall-clock and boot information to reconcile after a reboot.
  Handle clock changes and expired timers explicitly.
- Schedule notifications using supported Android APIs, request notification
  permission where required, and explain denied permissions. Select the
  appropriate alarm mechanism during the Android spike; exact-alarm access is
  restricted and must not be assumed.
- Android battery restrictions, Doze, notification settings and device vendor
  behavior can delay or suppress alerts. The UI must not promise an exact
  alert when the platform cannot provide one. Test real background, reboot
  and permission-denied scenarios.
- Completing another set replaces the current timer without creating duplicate
  notifications. A completed workout, skipped timer or restored backup must
  not leave stale notifications.

## 6. Technical design

### Stack

- Kotlin, Jetpack Compose, Android lifecycle components, Room/SQLite and
  coroutines. Use current stable compatible versions at implementation time.
- Native Android notification and scheduling APIs. Use a lightweight HTTP
  client for the catalog and an Android WebView for the YouTube iframe;
  neither is needed for offline workout logging.
- Android only; iOS support is not planned. Recommend Android 10 (API 29) as
  the minimum, subject to confirmation of target devices and dependencies.
  Use a release build for performance measurements.

### Boundaries

- **UI:** plan selection, workout, timer controls, exercise details, history,
  backup/settings. UI observes persisted state and does not calculate timer
  time by counting recompositions.
- **Domain:** explicit plan/set prescriptions, session state transitions,
  suggestion policy, streak calculation and validation. Pure rules should be
  testable without Android.
- **Data:** Room for local plans and sessions, versioned plan parser,
  transaction boundaries, backup serialization and user-visible errors.
- **Platform:** download client, Android timer/notification scheduling and
  file picker for import/export.

### Minimum data model

`Plan(id, version, title, source/license metadata)` contains ordered `Week`,
`Day`, `ExercisePrescription` and `SetPrescription` records.
`Exercise(id, name, instructions, video URL, provenance)` is reusable across
plans. `Session(id, plan/version, day snapshot, status, timestamps)` owns
`LoggedSet(prescription snapshot, load, unit, reps, optional RPE, completed,
timestamps)`. `RestTimer` stores persisted timing state. Settings include
units, default rest duration and permission status.

Use explicit numeric representations and unit conversions that avoid
floating-point drift; retain enough precision to display user-entered loads.
Migrations must preserve existing history. On validation failure, do not
silently replace values or discard records.

### Exercise video container

- Implement one reusable Compose video container backed by an Android WebView
  hosting a YouTube iframe player. Keep playback out of the workout logging
  screen and initialize it only after the user chooses to play.
- Exercise video references are optional. The first release needs no
  preselected links: show a useful placeholder when one is absent. Later,
  video references can be added through a validated plan-catalog update.
- Accept only validated YouTube video IDs or recognized YouTube video URLs;
  construct the embed URL ourselves rather than rendering arbitrary iframe
  HTML supplied by a plan. Do not copy or download videos into the app.
- Handle offline, unavailable, embedding-disabled and player-error states
  visibly, with retry where appropriate. Public YouTube videos do not
  necessarily allow embedding; verify each selected video and applicable
  rights and platform terms before publishing its link.
- Stop and release playback when leaving the exercise screen. Explain that
  playing a video connects to YouTube and is subject to its privacy practices;
  no YouTube player or network request should load before the user opts in.

### Catalog and trust

Host a small versioned manifest and versioned plan packages on a static HTTPS
host such as GitHub. The intended catalog contains many plans from different
sources, with appropriate reuse rights and any required attribution. A package
includes metadata, complete offline
prescriptions, exercise guidance and optional video URLs. Validate schema,
version, sizes, required fields and links before installing atomically.
Unknown schema versions or invalid downloads fail visibly; retain the
previous plan. Plan data is data only: never execute downloaded HTML or code.
Do not silently update a plan in use. No server, account, telemetry or
background network request is required for workout use.

### Backup and privacy

Use Android's document picker for a versioned backup file. Export locally;
do not upload it automatically. Include installed plans, session snapshots,
history, settings and active session state. Validate before restore; explain
whether restore replaces current data and require confirmation. On failure,
leave current data intact. Avoid putting private workout logs in diagnostics.
Local backups are not assumed to be encrypted; warn users that the selected
storage location may be readable by others.

## 7. Performance and reliability targets

These are release criteria to measure on the user's actual device and an
agreed lower-end Android phone, not guaranteed results:

- Cold start to an interactive locally installed-plan screen: target p95
  below 2 seconds across at least 20 cold starts per device.
- Completing a set: immediate visible feedback, with persistence off the UI
  thread; target p95 below 150 ms from tap to visible confirmation in a
  release build across at least 100 representative actions.
- Exercise-list scrolling: target at least 95% of rendered frames within the
  device refresh-rate budget on a representative workout; capture traces
  and investigate longer stalls.
- No lost committed sets in the interruption tests below. Surface database,
  download and backup failures; do not report success when persistence fails.
- Profile memory, startup, long sessions and timer behavior with Android
  tools. No ads, large media assets or video playback are loaded in the
  workout screen by default.

## 8. Testing and release criteria

- Unit tests: fixed and ranged reps, set-group expansion, weekly differences,
  input validation, suggestions versus manual edits, unit conversion, streak
  boundaries, timer deadline calculation and snapshot immutability.
- Data tests: plan validation and atomic installation; schema migration;
  export/restore round-trip; malformed and newer-format files; failed restore
  leaves current data intact.
- Android tests: start and complete a set, focus advances correctly, timer
  starts/replaces/cancels, permission denial is explained, offline workout,
  process death, background expiry and reboot recovery. Test the video
  placeholder, opt-in player loading, offline/error states and playback
  cleanup. Test notification behavior on supported Android versions and
  actual devices.
- End-to-end: install a verified 12-week/five-day fixture, inspect each
  week/day and prescribed set against its authorized source, log a session
  offline, kill/restart, finish it, export, restore and verify history.
- Content review: confirm that every distributed plan, text and media item
  has suitable rights and attribution. Do not ship reference material with
  unresolved rights.
- Release only after the performance targets are measured, important failures
  are addressed or explicitly accepted, and the user approves the result.

## 9. Phases and parallel work

Time estimates are rough, assume one experienced developer and exclude
unbounded content licensing or store-review time. Parallel work can shorten
elapsed time but requires agreed interfaces and integration.

| Phase | Deliverable | Dependencies / parallelizable work |
| --- | --- | --- |
| 0. Decisions and reference audit (2–4 days) | Confirm device, minimum Android version, timer defaults and plan-content rights; inventory every week/day, identify table anomalies and define plan fixture and acceptance cases. | Content audit, Android timer spike and UX sketches can run independently. No production content ships until rights are cleared. |
| 1. Foundation and contracts (2–4 days) | Android project; navigation shell; plan/session schema and migrations; agreed data and timer interfaces; test infrastructure. | Schema/design and initial UI prototypes can run in parallel after interfaces are agreed. |
| 2. Core vertical slice (1–2 weeks) | Install a verified test plan; start a day; log and persist sets; navigate; recover; finish offline. | Plan parser/catalog, persistence/domain, and workout UI can run as separate branches against Phase 1 contracts. Integrate and test the full flow before proceeding. |
| 3. Timer and guidance (3–5 days) | Automatic rest timer and controls, notifications, offline exercise detail and reusable YouTube iframe player with an empty-video placeholder. | Timer/platform and exercise-content UI can proceed in parallel with Phase 2 once contracts exist; both integrate with the workout screen. |
| 4. History and data safety (3–5 days) | Local history, streaks, backup/export and restore. | History/streak and backup can proceed in parallel after the database contract stabilizes. |
| 5. Hardening and release (1–2 weeks) | Device testing, performance profiling, accessibility, content review and signed release candidate. | Performance, accessibility, timer device testing and content review can run in parallel; release depends on all blocking findings being resolved. |

### Integration rules

- Assign each parallel task a bounded deliverable, branch and owner. Agree on
  schema/API contracts and fixture format before independently editing shared
  code. Use one integration owner for migrations, navigation and merge order.
- Every phase includes focused tests and a working build. Merge a thin
  end-to-end slice early; do not postpone integration until all features are
  complete.
- No worker may publish plan material or change repository/org permissions
  without explicit authorization. Do not treat generated descriptions or
  copied video links as rights-cleared content.

## 10. Decisions to confirm before implementation

1. The target Android phone(s) and whether the proposed Android 10 minimum is
   suitable. iOS is out of scope.
2. The rights and intended distribution of the reference plan and exercise
   instructions/videos; whether the initial plan will instead be independently
   authored or personally imported.
3. Whether rest time varies by exercise and the acceptable behavior when
   Android cannot deliver an exact alert. The default is three minutes, with
   configurable chime and vibration.
4. Which prior set supplies weight and reps when the most recent performance
   of an exercise has different values across its sets. No automatic weight
   progression will be included in the first release.
5. Whether the proposed Monday–Sunday streak and replace-on-restore backup
   behavior match expectations.

No application implementation has started under this specification.
