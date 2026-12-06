# Nouri — Personal Android Meal Journal

[![Android CI](https://github.com/Ru-Rus/Nouri/actions/workflows/ci.yml/badge.svg)](https://github.com/Ru-Rus/Nouri/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-Android-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Android API 26+](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Offline-First](https://img.shields.io/badge/Storage-Room%20%2B%20AES--256--GCM-10B981?style=flat-square)]()
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-blue?style=flat-square)](./LICENSE)
[![Case Study](https://img.shields.io/badge/Portfolio-Case%20Study-4F46E5?style=flat-square&logo=googlechrome&logoColor=white)](https://portfolio-2026-pi-green.vercel.app/projects/nouri-meal-journal)

Nouri runs completely on your phone — **no backend, API token, local AI model, or computer is needed for daily use**. It is a privacy-first personal project (no Play Store release planned) featuring local Room persistence, CameraX + ML Kit barcode scanning, read-only Health Connect integration, optional AES-256-GCM encrypted backups, and EXIF-stripped meal photo handoff to your own AI chat app.

## Architecture Overview

```mermaid
flowchart LR
  subgraph UI["Android App (Kotlin + Jetpack Compose)"]
    Screens["Today Dashboard / Food Log / Health / Profile"]
    Camera["CameraX + Bundled ML Kit Barcode"]
    Share["EXIF-Stripped Photo + Prompt Share Sheet"]
  end

  subgraph Data["On-Device Storage & Integrations"]
    Room[("Room SQLite\n(Meals, Library, Targets)")]
    HC["Health Connect SDK\n(Read-Only Aggregates & FHIR)"]
    Backup["Backup Manager\n(ZIP v3 / Optional AES-256-GCM)"]
  end

  subgraph External["User-Controlled External"]
    AIChat["User's AI Chat App\n(ChatGPT / Gemini / Claude)"]
    OFF["Open Food Facts\n(Barcode Lookup)"]
  end

  Screens --> Room
  Screens --> HC
  Screens --> Backup
  Camera --> OFF
  Share -->|Explicit User Send| AIChat
  AIChat -->|Copy/Paste JSON Reply| Screens
```

## Meal photos with your AI chat

1. Open **Log food → Take or choose a meal photo · AI**.
2. Take a meal photo or choose an existing image.
3. Select the AI chat you use: ChatGPT, Gemini, Claude or another chat. This choice labels the source of your estimate.
4. Tap **Share photo + prompt**. Nouri prepares a resized JPEG without the original EXIF/location metadata, copies the meal-analysis prompt and opens Android's share chooser. Choose your AI app, review the photo/text there and send it yourself.
5. If the receiving app ignores the prompt, paste the copied prompt into the chat. If your AI app isn't in the chooser, use **Open ChatGPT/Gemini/Claude**, attach the photo manually and paste the prompt. You can also use **Copy meal-analysis prompt** with a photo already in your chat.
6. Ask the AI to return the requested JSON, then copy its reply.
7. Return to Nouri and tap **Paste copied reply** (or paste into the text field), then **Review pasted reply**.
8. Review every food and nutrition value. Adjust the amount of individual portions, remove unwanted items, select a meal and confirm to log it.

Nouri does not control chat accounts, send chat messages, read conversations, use an AI API, or install an AI model. You use your own chat account; provider sign-in, photo support and usage limits apply. Switching apps does not require a USB connection. The selected provider and pasted reply survive Android saved-state restoration while this form is open.

The reply must contain `items`, with `name`, `serving`, `calories`, `protein`, `carbs` and `fat` per food. The prompt requests this format automatically. Nutrition fields must be JSON numbers without unit strings. Notes are optional. Standard JSON code fences and surrounding explanation are accepted. Invalid, incomplete or oversized replies stay in the form with a correction message; nothing is silently logged. Replies are limited to 20 foods and 50,000 characters.

Example format (use the AI's actual estimate, not these example values):

```json
{"items":[{"name":"Rice","serving":"1 cup, about 160 g","calories":205,"protein":4,"carbs":45,"fat":0.4,"notes":"Portion estimated"}],"notes":"Check hidden oils and sauces"}
```

All nutrition values refer to the described portion. An item amount of `0.5` scales that food to half; `1` uses its entire described portion. The overall portion multiplier then scales every included item. Changing a description alone does not recalculate nutrition. Photo estimates are rough and need review, especially for portions, oils, sauces and hidden ingredients. Nouri is not medical advice.

## Reuse a logged food

Tap a food in the journal to open its editor:

- **Save to food library** stores its original serving, nutrition and source, so it appears in **Log food** search without another AI chat. Repeated taps do not add an identical library food. The amount eaten in the original entry is not baked into its per-serving values.
- **Copy food to selected date** creates a separate entry using the servings and meal type currently shown. Tap **Choose another date** to open the calendar, pick a day and confirm with OK. Check the displayed destination, then tap **Copy food to selected date**. You can also enter `YYYY-MM-DD` directly or tap **Use today**. The original entry stays unchanged, and the dashboard opens the copy's date after saving.

These actions do not require an API, backend or AI chat. Version 0.4.2 adds calendar selection and updates the existing installation without a database schema change.
## Barcode logging

Open **Log food → Scan a product barcode**. Scan the package or enter its digits, then review the result. Open Food Facts lookup needs internet but no API key or backend. Camera scanning now uses CameraX and the bundled ML Kit model, so it does not need a scanner-module download. Allow camera access when asked; manual entry remains available if scanning is unavailable.

Values are per 100 g (or 100 ml for liquids), not per package. For 30 g, set the amount/multiplier to `0.3`. Check the package label. Products with missing nutrition cannot be imported as zero; create a custom food from the label instead. The [Open Food Facts database](https://world.openfoodfacts.org/data) is community supplied under ODbL; imported meals retain the product URL and attribution.

## Calories, BMI and appearance (v0.5.0)

Today always shows the calories in your recorded Nouri foods, including fractional servings. With targets enabled it also shows remaining/above-target calories. Missing meals are not counted. Health Connect food energy is displayed separately: adding two journals could count the same meal twice. Total energy burned is informational and is not added to the food target.

Go to **Profile → Edit profile, preferences & targets**. Enter your current adult measurements and activity, choose the Female/Male equation or Range, then select maintenance, gradual loss or gradual gain. Tap **Use estimate as my target**, review the values, and **Save profile**. The estimate uses the [Mifflin–St Jeor equation](https://pubmed.ncbi.nlm.nih.gov/2305711/) with activity multipliers (sedentary 1.2, light 1.375, moderate 1.55, active 1.725); optional goal adjustments are ±250 kcal/day. Range uses the midpoint when applied. BMI alone does not determine calorie needs. Targets remain editable; estimates are not for pregnancy, breastfeeding or medical nutrition needs. The app prevents applying a loss estimate for BMI below 18.5 and estimates below 1200 kcal/day; this is not a personalized minimum-intake assessment.

**Profile → Appearance → System / Light / Dark** changes appearance immediately and remembers your choice.

## Health Connect

Open **Health → Connect fitness & reproductive data**, then choose the read permissions on your phone. This includes all 41 fitness/reproductive record types exposed by the integrated SDK, with newer types checked for device support. **Connect medical records** offers all 12 medical categories only when the phone supports Health Connect Personal Health Records. A phone can support fitness access without supporting medical records. Nouri cannot access records that another app has not written to Health Connect. See [Android's Health Connect setup documentation](https://developer.android.com/health-and-fitness/health-connect/get-started).

- Choose a category and date range, then **Read records**. Tap each result for full record details, including source metadata and measurements. **Load next 50 records** continues through every page; results are never silently presented as a complete dataset while another page exists.
- Medical records show all available dates and their full FHIR payloads; they do not use the fitness date filter.
- **Allow older history** requests the optional history permission when supported; otherwise Android normally limits access to 30 days before the initial grant. With permission, **Use all available history** starts the fitness query in 1970. Without it, the default view reads the last 30 days.
- Today reads Health Connect nutrition, steps and total calories burned for the selected date using aggregate APIs. The latest accessible height/weight are dated separately. **Use Health Connect weight & height** in the profile fills the editable fields for review before saving.
- Access is read-only, happens while the app is in use and refreshes on return. No background permission, Health Connect writes, server upload or AI sharing is performed. Browse records remain in memory; the existing Room journal is separate.
- **Manage access in Health Connect** lets you review/revoke grants. The permission rationale screen explains health-data use. Deleting the Nouri journal does not delete Health Connect data.
- Exercise session details are readable, but exercise route coordinates require a separate route-consent flow and are not imported in this release. Future SDK/platform-only record types are not claimed as supported.

## Install or update your personal copy

Requires JDK 17+, Android SDK 36 and a phone running Android 8.0+ (API 26+). Enable USB debugging and authorize the computer. From the project folder:

```powershell
.\gradlew.bat assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.nouri.app/.MainActivity
```

Or run `install-personal.cmd`, which builds, updates and opens the app using the configured Android SDK. It does not uninstall or clear the existing journal. If multiple devices are connected, use the commands above with `adb -s DEVICE_SERIAL`.

APK: `app/build/outputs/apk/debug/app-debug.apk`. Keep the same application ID and signing key to update without uninstalling. This development build uses the Android debug signing key in your user profile. Keep that key if moving to another computer. After installation, unplug USB and use the app normally. No port forwarding is needed.

## Data and privacy

Profile, custom foods and confirmed meal nutrition are stored locally with Room. Calorie/macro targets are optional; the manual journal works offline. Photo handoff is explicit: Android opens a chooser and you decide what to send in the receiving app. Nouri makes no photo-analysis network requests. Shared/captured photo copies remain temporarily in app cache; old copies are cleaned when taking another photo. Delete-all-local-data clears the journal, private media, photo cache, local daily backup ZIPs, the scheduled daily backup and its Google Drive grant, encrypted AI keys, the widget snapshot and cached map tiles. Your original gallery photos are never deleted.

ZIP v3 backups, daily local backups and Google Drive sync support **optional AES-256-GCM passphrase encryption** (PBKDF2-HMAC-SHA256, 310,000 iterations, passphrase stored in Android Keystore); plain ZIP/JSON exports remain unencrypted unless you enable a backup passphrase. The Food Map uses a private offline cartographic grid by default and only downloads OpenStreetMap tiles over HTTPS if you explicitly opt in.

External chat services receive anything you choose to send to them under their own privacy settings. Deleting local Nouri data does not delete those chats, photos or their clipboard copies. Nouri only reads the clipboard when you tap Paste. It writes the prompt when you tap Copy or Share. Android manages clipboard retention.

Barcode lookup sends only the product code to Open Food Facts. The app requests internet for lookup and camera access for its bundled ML Kit scanner. It has no ads, analytics or crash-reporting SDK. Cleartext HTTP is disabled. Android backup/transfer exclusions are configured. Existing Room schema 1 → 2 migration preserves earlier meals and their source attribution.

The previous API backend and its connection UI have been removed. Existing meal data, including earlier AI source labels, remains compatible. No local AI software has been installed.

## Checks

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest
```

With a connected phone, install the app and test APK, then run instrumentation directly to preserve the installed journal (these tests use their own databases and isolated UI):

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.nouri.app.test/androidx.test.runner.AndroidJUnitRunner
```

Tests cover numeric validation, portions, barcode values, reply parsing, invalid replies, saved-state restoration, photo metadata removal, sharing permissions, onboarding, Room persistence and migration. Real third-party chat sending/response quality is a manual check: tests never send your photos or messages to a chat service.

## Security

See [SECURITY.md](SECURITY.md) to report vulnerabilities privately.

## License

Licensed under the [Apache License 2.0](LICENSE).
