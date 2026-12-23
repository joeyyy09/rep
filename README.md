<div align="center">

<img src="docs/icon.png" width="96" alt="Rep icon" />

# Rep

**A gym app that tells you exactly what to lift tonight, and shows you how.**

Rep runs your session on the gym floor: the weight for every set, form videos looping inside the app, a rest timer on your lock screen, and next session's weight worked out from how this one went.

[![Build APK](https://github.com/joeyyy09/rep/actions/workflows/build.yml/badge.svg)](https://github.com/joeyyy09/rep/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/joeyyy09/rep?label=download&color=ff6b2c)](https://github.com/joeyyy09/rep/releases/latest)
![Android 12+](https://img.shields.io/badge/Android-12%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white)

<br/>

<img src="docs/screenshots/today.png" width="24%" alt="Today screen" />
<img src="docs/screenshots/exercise.png" width="24%" alt="An exercise with its form video" />
<img src="docs/screenshots/rest.png" width="24%" alt="Rest timer" />
<img src="docs/screenshots/summary.png" width="24%" alt="Session summary" />

</div>

---

## Why Rep?

Most gym apps are logbooks: they wait for you to decide what to do, then write it down. Rep decides for you:

- **It knows tonight's session.** Open it and Today shows the day, every exercise, the weight to use, and when you'll be done.
- **It shows you how.** Each exercise has a form video that loops in the app, plus setup, steps, what you should feel, and common mistakes.
- **It moves the weight for you.** Hit the top of the rep range on every set and the weight goes up next time. Struggle twice in a row and it backs off. Say something hurts and it stops adding weight.

Machines and cables only, built for short evening sessions.

## Download

1. On your phone, open **[github.com/joeyyy09/rep/releases/latest](https://github.com/joeyyy09/rep/releases/latest)**.
2. Tap **`rep.apk`** under *Assets*, then open the file to install it. Android asks you to allow installs from your browser the first time.
3. Open Rep. Setup takes one screen: when you train, which machines your gym has, and the permissions for the rest timer.

Every push to `main` builds a new APK and publishes it as the latest release automatically. All releases are signed with the same key, so a new APK installs over the old one and keeps your history.

## Features

### 🏋️ Train (ready)
- **Today**: the day's session, its exercises and weights, the week strip, and the time you'll finish.
- **Warm-up**: a cardio timer, mobility moves to tick off, and two warm-up sets on the first machine.
- **Exercise pages**: swipe between exercises. Log weight and reps for each set, tap ✓, and rate how many reps you had left (4+, 2–3, 0–1).
- **Form videos** play inside the app, muted, on a loop. Set your own loop range or replace the video with your own link.
- **Machine taken / Hurts**: swap to another exercise for the same muscle, just for tonight or for good.
- **Cool-down**: timed stretches, with left and right sides.
- **Summary**: time, working sets, total kg, records, and what to do next time for every exercise.

### ⏱️ Rest timer
- Starts when you tick a set: 2 min, 90 s or 60 s depending on the exercise.
- Shows on the lock screen with **+15 s** and **Skip** buttons.
- At 0:00 it buzzes twice and shows **Go**. If headphones are connected it plays a short sound and lowers your music for a moment.
- Uses one exact alarm, so it fires on time even with the screen off.

### 📈 Progression
- **Weeks 1–2** are a ramp-in with 2 working sets per exercise; full sets from week 3.
- **Every 8th week** Rep offers a deload at 60% of your weights.
- **Missed days** shift the schedule instead of skipping a muscle group.
- **Back after a break?** It offers to restart at 90%.

### 🗓️ Plan
- Edit any day: reorder exercises, change sets, reps and rest, swap from the library, or add and remove exercises.
- Mark the machines your gym doesn't have and Rep swaps them out.

### 🍳 Eat (ready)
- **Your own meal plan**, loaded from a JSON file (see below). It lives only on your phone.
- **Today's meals** as a checklist. Tick a meal and the calorie and protein rings fill up. Switch between days of the week.
- **Recipes** with ingredients, per-line macros and steps, including induction power levels.
- **Quick add** for anything off-plan: presets from your plan, or type the calories and protein.
- **Eating out?** A meal can be "log later": Rep tells you how much it needs to cover so you still hit your targets.
- **Shopping list** for the week with tickboxes, plus a water counter.

### ❤️ Health Connect (optional)
- Tap **Connect** and Today shows your steps, last night's sleep and resting heart rate.
- **After a session**: average and peak heart rate, once your watch has synced (not live).
- Each type is its own permission, and Rep works the same without any of them. Rep never uploads or logs your health data.
- If Health Connect has a newer bodyweight, Rep offers it and changes nothing until you tap.
- **Send finished workouts** is off by default. Turned on, it adds each session's name, start and end time.
- Built into Android 14 and later; on Android 12 and 13 it's a separate app from the Play Store.

### 📊 Progress (health trends ready)
- 7 days of steps, sleep and resting heart rate, and 30 days of bodyweight against your goal.
- Still to come: strength charts and training history.

## Your meal plan

Meal plans are personal, so none ships with the app. Write a `meal-plan.json`, save it to your phone, and pick it on the Eat tab (or **Settings → Meal plan → Replace**). A file with a mistake is rejected with the reason, and your current plan stays.

```json
{
  "format": "rep-meal-plan",
  "version": 1,
  "name": "My plan",
  "targets": { "kcal": 2800, "protein": 120 },
  "days": [
    { "weekday": 1, "note": "Shown under the meals",
      "meals": [
        { "slot": "Breakfast", "time": "8:30 AM", "name": "Oats, milk and banana", "kcal": 520, "protein": 18 },
        { "slot": "Dinner", "time": "8:00 PM", "tag": "eggs", "name": "Rice, dal + 4-egg bhurji", "kcal": 860, "protein": 41, "recipe": "egg-bhurji" },
        { "slot": "Lunch", "name": "Eating out", "kcal": 0, "protein": 0, "logLater": true }
      ] }
  ],
  "recipes": [
    { "id": "egg-bhurji", "name": "Egg bhurji", "when": "Fresh", "serving": "4 eggs", "kcal": 355, "protein": 25, "minutes": 8,
      "ingredients": [ { "what": "4 large eggs", "kcal": 288, "protein": 24 }, { "what": "1 onion, chopped" } ],
      "steps": [ "Oil in the pan · 1200 W · 1 min.", "Onion · 3 min.", "Eggs in, stir until just set." ] }
  ],
  "quickAdd": [ { "name": "Egg, 1 large", "kcal": 72, "protein": 6 } ],
  "shopping": [ { "item": "Eggs, 15", "why": "bhurji + boiled" } ]
}
```

`weekday` runs from 1 (Monday) to 7 (Sunday). `recipe` must match a recipe's `id`. `tag`, `time`, `note`, `recipe`, `logLater`, `quickAdd` and `shopping` are optional.

## Screens

<p align="center">
<img src="docs/screenshots/today.png" width="30%" alt="Today" />
<img src="docs/screenshots/exercise.png" width="30%" alt="Exercise page" />
<img src="docs/screenshots/rest.png" width="30%" alt="Rest timer" />
</p>
<p align="center">
<img src="docs/screenshots/summary.png" width="30%" alt="Session summary" />
<img src="docs/screenshots/plan.png" width="30%" alt="Editing a day in Plan" />
</p>

## Build it yourself

You need JDK 17 or newer and the Android SDK (Android Studio installs both).

```bash
git clone https://github.com/joeyyy09/rep.git
cd rep
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It's signed with the debug key, so you can install it directly.

Run the rules tests (time model, schedule, progression) with `./gradlew testDebugUnitTest`.

**Fork it and get your own builds:** the workflow in `.github/workflows/build.yml` runs the tests and builds the APK on every push to `main`, then publishes it as a GitHub Release. Enable Actions on your fork and your builds show up under *Releases*.

### Make it your own

| Want to change... | Look at |
|---|---|
| Exercises, start weights, videos, form notes | `data/exercises.json` |
| Warm-up and cool-down moves | `data/warmup-cooldown.json` |
| The weekly program (days, sets, reps, rest) | `data/Seed.kt` |
| Progression, ramp-in, deload, time estimates | `domain/Rules.kt` |
| Meal plan format and loading | `data/MealPlan.kt` |
| Colors and fonts | `ui/theme/Theme.kt` |

If you publish your own version, change the `applicationId` in `app/build.gradle.kts` so it can be installed alongside Rep.

## How it works

```
 tick a set
     │
     ▼
 SessionVM ──► Room (set log) ──► RestController ──► SessionService
                                                    ├─ lock-screen countdown
                                                    └─ ONE exact alarm → buzz + "Go"
 finish session
     │
     ▼
 Progression.next() per exercise ──► next session's weight and the "Next time" lines
```

| Path | What's there |
|---|---|
| `data/` | Room database (exercises, plan, sessions, sets, progression state), seed data, settings |
| `domain/Rules.kt` | Pure Kotlin: time model, weeks and deloads, missed-day schedule, progression |
| `domain/Repo.kt` | Today, targets, starting and finishing sessions, swaps, the summary |
| `session/` | The rest timer service, its alarm, and the full-screen Go |
| `ui/session/` | Warm-up, exercise pager, video player, rest screen, sheets, cool-down |
| `health/`, `ui/health/` | Health Connect: reading, day and sleep rules, permissions, settings |
| `ui/eat/` | Eat tab, recipes, Quick add, shopping list |
| `ui/` | Today, Progress, Plan, Settings, Onboarding, Summary |

Built with Kotlin, Jetpack Compose, Room, [android-youtube-player](https://github.com/PierfrancescoSoffritti/android-youtube-player) and Media3. The Room schema is exported to `app/schemas/` and every change ships with a migration, so updates never wipe your history.

## Credits

Fonts: [Inter](https://rsms.me/inter/) and [Space Grotesk](https://floriankarsten.github.io/space-grotesk/), both under the SIL Open Font License (see `licenses/`). Form videos belong to their YouTube creators and play through YouTube's embedded player.
