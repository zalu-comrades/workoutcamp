# Workoutcamp

An Android 10+ offline-first workout tracker, built with Kotlin and Jetpack
Compose. This is an early implementation, not a production release.

## Run

Install Android SDK 35 and JDK 17 or newer, then:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install app/build/outputs/apk/debug/app-debug.apk
```

### GitHub debug builds

- For an on-demand build, open **Actions → Manual debug APK → Run workflow**.
  The completed run's summary links directly to `workoutcamp-debug.apk`.
  Each run also creates a prerelease with an automatic `manual-debug-*` tag;
  no tag needs to be created manually.
- Pushing a tag starts **Tagged debug release**, which creates a GitHub
  release with `workoutcamp-debug.apk` attached. For example:

  ```sh
  git tag v0.1.0
  git push origin v0.1.0
  ```

These are debug builds, not production-signed releases. GitHub-hosted runners
may generate a different debug signing key on each run, so Android may refuse
to install one build over another. Back up your workout data before
uninstalling an older build; uninstalling removes local data. Access to actions
and release downloads depends on GitHub's access policies.

Select **Download Initial Plan** to install the 12-week plan from GitHub.
After downloading, the plan is available offline. The app follows the
device's light or dark display setting. The Train screen shows your weekly
streak and next unfinished workout. During a workout, tap an exercise name
for instructions, enter each set's load and reps, and tap the circle to
complete it. The next set is selected automatically and the rest timer starts;
tap the timer to adjust it or an exercise's rest control to change its duration.
Tap a set number to select a different set, including to add optional RPE.

Select **Install starter demo** to try a small original plan. To use the
previously supplied workout, transfer your saved HTML to the device and choose
**Import saved plan HTML**. The importer reads the 60 workout tables locally,
preserves per-week prescriptions and imports the saved program guidance. It
does not upload the file or execute its scripts. The source page does not
include exercise videos; the app supplies independently written exercise
instructions and placeholders for videos.

Additional plans can be installed from a direct HTTPS URL containing a
Workoutcamp plan JSON object. Alternatively, enter an HTTPS URL to a catalog
manifest and select a plan from it.
Only distribute content for which you have the appropriate rights.

For example, the supported plan format is:

```json
{
  "id": "my-plan",
  "version": 1,
  "name": "My plan",
  "weeks": [[{
    "name": "Full body",
    "exercises": [{
      "name": "Bodyweight Squat",
      "instructions": "Lower with control, then stand.",
      "videoId": null,
      "sets": [
        {"reps": "8–12 reps", "intensity": ""},
        {"reps": "8–12 reps", "intensity": ""}
      ]
    }]
  }]]
}
```

`videoId` may be a valid 11-character YouTube video ID; omit it or use
`null` when no video is available. The outer array contains weeks, and each
inner array contains that week's days. Each element in `sets` represents one
set. Optional exercise `restSeconds` is overridden by the user's exercise
rest setting.

A catalog manifest has this form:

```json
{
  "schema": 1,
  "plans": [{"name": "My plan", "url": "https://example.com/my-plan.json"}]
}
```

Workouts, history and settings are stored on the device. Backups are
unencrypted JSON files; restoring one replaces current local data. Rest
alerts depend on Android notification and alarm permissions and may be
delayed by device battery policies.

## Current limitations

- The saved-page importer supports the supplied 12-week, five-day table
  layout; it is not a general-purpose HTML importer.
- YouTube is loaded on demand, but individual video links must first be added
  to plan data. Playback errors shown inside YouTube's iframe may require the
  user to close and retry the player.
- There is no automatic progression or
  exercise swapping.
- Performance targets, accessibility, backup recovery and notifications
  across Android versions and vendors still need release-grade validation.
