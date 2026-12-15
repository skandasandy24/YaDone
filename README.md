<p align="center">
  <img src="docs/screenshots/icon.png" width="110" alt="YaDone icon">
</p>

<h1 align="center">YaDone</h1>

<p align="center"><b>Your day as a mission list.</b><br>
A reminder app for Android that looks and feels like an open-world game: tasks are missions, places are on a map,
and when it's time, your phone rings like a call.</p>

<p align="center">
  <a href="https://github.com/skandasandy24/YaDone/releases/latest"><b>⬇ Download the latest version</b></a>
</p>

---

## Screenshots

| Your tasks | One character's tasks | A task on the map |
| :---: | :---: | :---: |
| <img src="docs/screenshots/tasks.png" width="230" alt="Task list grouped into Work, Fitness and Errands, with main missions marked by gold diamonds"> | <img src="docs/screenshots/character.png" width="230" alt="Marcus's page showing his tasks with their descriptions"> | <img src="docs/screenshots/map.png" width="230" alt="Client meeting selected on the map, with a pulsing ring on the office"> |
| **Editing a task** | **Picking an icon** | **Settings and backups** |
| <img src="docs/screenshots/editor.png" width="230" alt="Task editor with completion modes, category, icon and main mission switch"> | <img src="docs/screenshots/icon-picker.png" width="230" alt="Icon and colour picker"> | <img src="docs/screenshots/settings.png" width="230" alt="Settings window with update and backup buttons"> |
| **Nearby places** | **Spots** | **Task complete** |
| <img src="docs/screenshots/map-places.png" width="230" alt="Map with small gray icons for restaurants, a cafe, fast food, a mall, a supermarket and a petrol bunk"> | <img src="docs/screenshots/spots.png" width="230" alt="Spots screen listing restaurants, cafes, fast food, petrol bunks, supermarkets, malls and clothing stores"> | <img src="docs/screenshots/task-complete.png" width="230" alt="Green glow around the screen with TASK COMPLETE and the task name"> |

<sub>Screenshots use made-up example tasks, characters and places.</sub>

---

## What it does

**Tasks that feel like missions**
- Every task is a mission with its own icon and colour. Pick one yourself, or let YaDone choose from the task's name.
- Mark the important ones as **Main missions** (gold diamond). Main missions can't be skipped.
- Group tasks by category, and add a description with notes, steps or what to bring.
- Repeating tasks (daily, weekdays, weekly) stay in the list marked **COMPLETED** for the day, then come back.

**Characters who give you tasks**
- Tasks can be your own (**ME**) or come from people in your life: a boss, a friend, family.
- Each person has their own page with their tasks and descriptions.

**Alerts you won't miss**
- At the task's time your phone rings like an incoming call, even on the lock screen.
- Choose from ten ringtones and tap ▶ to listen before you pick one.
- Snooze, mark done, or (for side tasks) skip, right from the alert or the notification.
- Missed it? It can ring again up to five times.

**Places and the map**
- Pin tasks to places: the office, the barber, home.
- Save **your places** with your own names and icons. Paste a Google Maps link, an address, or coordinates to add a place you're not at.
- **Mark as completed** your way:
  - **Just ring**: it rings at its time and you tap Done.
  - **When I get there**: it's marked done by itself when you arrive.
  - **Time or arrival**: whichever comes first.
- **Set destination** draws the route on the in-app map. A pulsing circle shows where you're going.
- Small gray icons show nearby **restaurants, cafés, fast food, petrol bunks, supermarkets, malls and clothing stores** when you zoom in (from OpenStreetMap).
- **Spots** (under TASKS on the map) lists those places near you within 3, 5, 10 or 15 km, closest first, with the distance to each. Tap one to set it as your waypoint; tap × on the waypoint box to clear it.

**Made to stay with you**
- **Updates itself.** New versions download over Wi-Fi and install with one tap (the first time) or quietly after that.
  You can also tap **Check for updates** or **Reinstall update** in the App window (the ⚙ on the left).
- **Your data is safe.** Updates never erase anything. A backup is saved every day to `Downloads/YaDone`,
  Android's Google backup restores it after a reinstall, and you can save or load a backup file any time.

---

## Install

1. On your Android phone (Android 12 or newer), open the
   [latest release](https://github.com/skandasandy24/YaDone/releases/latest) and download **YaDone.apk**.
2. Open the file. If Android asks, allow your browser to install apps.
3. Open YaDone. It asks if you'd like a quick tour of the user guide, then helps you turn on alerts and location.

Used YaDone before? On the welcome screen tap **I HAVE A BACKUP** and pick the file from `Downloads/YaDone`.

---

## For developers

**Built with** Kotlin, Jetpack Compose and Material 3; MapLibre with OpenStreetMap data (OpenFreeMap tiles) and OSRM routing;
Google Play services for location and geofences. Fonts: Barlow Condensed and Nunito.

**Build it yourself**
```bash
./gradlew assembleDebug
```
Without the signing key the build is signed with your own debug key (it can't update a released install).

**How releases work**
Every push to `main` runs [`.github/workflows/release.yml`](.github/workflows/release.yml): it builds a signed APK,
names it 1.1, 1.2, 1.3... and publishes it with the tag `v<build number>`. The app compares that build number with its own
version (`Updater.kt`) and offers the update.

The signing key is never in the repo. The workflow reads it from these repository secrets:
`YADONE_KEYSTORE_B64`, `YADONE_KEYSTORE_PASSWORD`, `YADONE_KEY_ALIAS`, `YADONE_KEY_PASSWORD`.

**Brand art**
`tools/make_brand.py` makes the launcher icon, the splash background, the splash tick and the splash animation outlines
from `branding/logo.png`.

**Project layout**
| Path | What's there |
| --- | --- |
| `app/src/main/java/com/yadone/app/` | All app code (the package name is from the app's first name) |
| `app/src/main/res/raw/` | Ringtones and sound effects |
| `branding/` | Logo |
| `tools/` | Scripts that make the art and audio |
| `docs/screenshots/` | Images for this page |

---

<sub>YaDone is an independent app. Its game-style look is original and not affiliated with any game studio.</sub>
