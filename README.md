# Calorie Log

**Log calories from your Android home screen.** Tap a preset, reuse a recent amount, or save a meal by name and log it with one tap. Your entries stay on your phone.

[Download the APK](https://github.com/Rohan-droid7341/calorie-log/releases/latest) · Android 8.0 and later

<img src="docs/dashboard.png" width="360" alt="Calorie Log Dashboard with a calorie total, saved meals, quick-add buttons, recent amounts, and Undo">

*Dashboard rendered on Android with sample entries.*

## What you can do

| Widget | What it does |
| --- | --- |
| **Calorie Dashboard** | See your total and optional goal, log either of your first two saved meals, reuse recent custom amounts, and undo the last entry. |
| **Quick Log** | Add 200, 500, or 1,000 kcal in one tap, or enter a custom amount. Presets are editable. |
| **Daily Total** | See your calorie total at a glance and open the log. |
| **Favorite Meal** | Give a meal its own one-tap tile. |

Open **Saved meals** to create entries such as **Milk · 250 kcal** and **Milk + oats · 400 kcal**. Tap a meal to log it. Editing a saved meal updates future entries and preserves its past log entries.

The calorie day starts at **4:00 a.m.** by default, so a 2:15 a.m. snack counts toward the previous day. Change the cutoff, daily goal, or widget theme in Settings. Themes include **Sand**, **Olive**, and **Stone**.

## Install

Download `calorie-log.apk` from [Releases](https://github.com/Rohan-droid7341/calorie-log/releases/latest) and open it on your Android phone. If Android asks, enable installation for the app you opened the APK with. If you already use ADB, you can install the release over USB or paired wireless debugging.

```sh
adb install -r calorie-log.apk
```

Open Calorie Log, then touch and hold an empty spot on your home screen and select **Widgets → Calorie Log**. Choose the Dashboard for totals and logging on one panel, or a smaller widget if your home screen is crowded.

## Build from source

Calorie Log uses native Java, Android `RemoteViews`, and SQLite. It works offline and uses the platform UI and database libraries.

On Windows, install **JDK 17 or later**, **Android SDK Platform 35**, and **Build Tools 35.0.0**. Put the JDK on `PATH`, set `ANDROID_HOME` to your SDK directory, then run PowerShell from the repo root.

```powershell
.\build.ps1
# Or pass an explicit SDK path
.\build.ps1 -SdkPath 'C:\Android\Sdk'
```

The APK is written to `build/calorie-log.apk`. The script creates a local signing key on first build. Keep that key to install later builds over the first. An APK built with your own key cannot update an installed release signed with a different key.

### Run the Android smoke checks

Use a fresh emulator with no personal log data. The tests create sample entries and cover database migration, the custom day cutoff, dashboard fit, widget taps, Undo, themes, and saved meals.

```powershell
.\build.ps1 -WithTests
adb -e install -r .\build\calorie-log.apk
adb -e install -r .\build\calorie-log-test.apk
adb -e shell appwidget grantbind --package local.calorielog
adb -e shell am instrument -w local.calorielog.test/local.calorielog.SmokeChecks
```
