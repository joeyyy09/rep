# Rep for iPhone

The iPhone version of Rep, in Swift and SwiftUI. It follows the Android app in `../app` and adds Apple Health. No third-party packages.

**Status:** builds with Xcode 27.3 and has been tested in the iPhone 18 Pro simulator, with made-up Apple Health data. Not yet run on a real iPhone or with data from a watch.

## Run it

You need Xcode 16 or later and an iPhone on iOS 17 or later.

1. Install Xcode from the App Store and open it once so it can finish installing.
2. Open `ios/Rep.xcodeproj`. Keep the whole repo: the project uses `../data` and the fonts in `../app`.
3. In Xcode › Settings › Accounts, add your Apple Account.
4. Select the **Rep** project. Under Signing & Capabilities, choose your team for both targets, **Rep** and **RepWidgets**.
5. If Xcode says the bundle identifier isn't available, change `REP_BUNDLE_ID` in the project's Build Settings to something of your own. Both targets use it.
6. Connect the iPhone, turn on Developer Mode (Settings › Privacy & Security), choose it at the top of Xcode and press Run.
7. The first time, trust yourself on the phone: Settings › General › VPN & Device Management.

With a free Apple Account the app stops opening after 7 days; press Run again to renew it. Your data stays as long as you don't delete the app. If signing complains about HealthKit, remove the HealthKit capability from the Rep target: everything except Apple Health still works.

## Why iOS 17

The +15 s and Skip buttons on the lock screen need it.

## Layout

| Folder | What |
|---|---|
| `RepCore` | Rules, schedule, storage, meal plans and health maths. No UI; runs on a Mac too |
| `Rep` | The app: screens, rest timer, Apple Health, video |
| `RepWidgets` | The rest countdown on the lock screen and in the Dynamic Island |
| `Shared` | What the app and the widget both need |
| `Config` | Info.plists and entitlements |

The exercise library, warm-ups and fonts are the Android app's own files. The weekly program is a copy of `Seed.kt`, and a check fails if they stop matching.

## Check it

```
ios/scripts/check.sh
```

This runs the RepCore checks, type-checks the app and the widget as iOS code, and lints the project. It works without Xcode, using the Command Line Tools and a macOS 26 SDK. It does not build an iPhone app.

If `swift build` fails with a `PackageDescription` link error, the Command Line Tools have old files left over from an update. The script works around it; reinstalling the tools fixes it.

## Privacy

Everything is stored on the phone. Health values are read when a screen needs them and are never saved or logged. Videos come from YouTube, which is the only thing Rep uses the network for.
