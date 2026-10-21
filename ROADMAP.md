# Nouri — personal Android roadmap

Personal phone use only. No Play Store release, AI API tokens, backend service or installed local AI model.

**Maintenance rule:** Update this roadmap after every change. Check off completed work, record current build/test results, and keep unverified device behavior and future features unchecked. Completed items belong in the implemented section, not in the future backlog.

## Current workflows

- **Photo:** take/choose a photo → share photo + prompt to your AI chat → send there → copy its reply → paste into Nouri → review/edit → confirm and log.
- **Barcode:** scan/type barcode → Open Food Facts lookup → check label and portion → confirm and log. Lookup needs internet but no token.
- **Reuse:** tap a logged food → save to food library, or choose another date from the calendar → confirm a copy. The original stays on its original date.

AI chat is a separate app/website using your own account and its limits. Nouri does not automate or scrape chat access. Your computer is only needed to build/install updates.

## Implemented checklist

### Foundation and journal

- [x] Native Kotlin/Jetpack Compose app with original Nouri identity
- [x] Adult onboarding and editable profile/preferences
- [x] Optional calorie/macro targets and meal-only tracking
- [x] Room persistence for profile, food library and journal
- [x] Manual custom-food creation and local library search
- [x] Meal types, fractional servings, edit/delete and date navigation
- [x] Dashboard and actual seven-day trends
- [x] Empty/loading/error states and local data deletion
- [x] Schema 1 → 2 migration preserving existing meals

### AI chat handoff

- [x] System camera capture and photo selection
- [x] Resized/re-encoded share copy without original EXIF/location metadata
- [x] Android share chooser with photo and nutrition-estimation prompt
- [x] Copy-prompt fallback and links to open the chosen chat
- [x] Manual reply paste/import with no backend or AI credentials
- [x] JSON validation, code-fence handling, size limits and actionable errors
- [x] AI source attribution, editable foods/nutrients, per-food portion adjustment and removal
- [x] Explicit confirmation before logging; reviewed foods saved together
- [x] Provider and pasted reply survive Android saved-state restoration
- [x] Backend/API connection UI and server code removed

### Barcode and food reuse

- [x] Camera barcode scanner with manual-entry fallback
- [x] Open Food Facts attribution and product source retained in journal
- [x] Explicit 100 g/100 ml basis; missing nutrition rejected rather than counted as zero
- [x] Save logged foods to the library with original per-serving nutrition/source
- [x] Prevent identical library-food duplicates
- [x] Copy a logged food to a chosen date without changing the original
- [x] Choose the destination on a calendar, with a visible date summary
- [x] Keep direct YYYY-MM-DD entry and a Use today shortcut
- [x] Validate destination dates and use the edited servings/meal type for the copy

### Personal deployment and privacy

- [x] Direct APK install/update script and README instructions
- [x] Preserve existing journal when updating; no schema change for v0.4.1/v0.4.2
- [x] No computer connection needed for everyday use
- [x] No local AI installation or API token required
- [x] Explicit sharing and clipboard actions; no automatic chat messages
- [x] Cleartext HTTP disabled; backup/transfer exclusions and photo-cache cleanup
- [x] No ads, analytics or crash-reporting SDK

## Verification checklist

- [x] JVM tests: numeric validation, portions, barcode values and AI-reply validation
- [x] JVM tests: copying preserves the original and library values do not double-count servings
- [x] Device tests: onboarding, persistence and schema migration
- [x] Device tests: paste/review flow, draft restoration, photo metadata removal and read-only sharing
- [x] Device tests: saving/copying food, invalid dates, original preservation and duplicate prevention
- [x] User-confirmed real AI chat reply import into the journal
- [ ] Manually verify installed AI app accepts photo sharing and prompt-copy fallback
- [ ] Compare actual AI estimates against weighed portions/package labels
- [ ] Manually verify camera/gallery, scanner availability and app switching
- [ ] Large-text/TalkBack and broader rotation/connectivity checks
- [x] Run calendar UI test on the phone, including another-day selection and explicit copy confirmation
- [x] Build/install v0.4.2 without clearing the journal; all 15 JVM tests and 10 device tests passed

## Latest release status

- **v0.4.0:** AI chat handoff; 13 JVM tests and 6 device tests passed.
- **v0.4.1:** save to library and copy to a typed date; 15 JVM tests and 9 device tests passed; installed on XT2527-3 / Android 15.
- **v0.4.2:** calendar-based destination selection and clearer copy-date summary; 15 JVM tests and 10 device tests passed. Installed on XT2527-3 / Android 15 without clearing the journal.

Latest v0.4.2 lint result: zero errors (16 warnings). Warnings about dependency/target versions and launcher resources remain.

## Future checklist

- [ ] Export/restore the personal journal
- [ ] Persist drafts after deliberately closing the capture form
- [ ] Receive AI replies through Android text sharing as an alternative to paste
- [ ] Save multiple foods as a reusable meal; recipe builder
- [ ] Gentle reminders and water/weight/movement logs
- [ ] Optional Health Connect integration
- [ ] Broader licensed food search

## GitHub readiness

- [x] Review current source/configuration for credential patterns; none found
- [x] Confirm generated APKs and build/test output are excluded
- [x] Exclude local environment files, signing keys, journal databases, logs and private backup folders
- [x] Keep Gradle wrapper files and Room schema definitions available for version control
- [ ] Check staged files and existing commit history when a Git repository is initialized

## Guardrails

- Keep the app original, private and practical for personal use.
- No model installation, AI API credentials or always-running computer service.
- Review all estimates; no automatic logging or medical claims.
- Preserve source attribution and keep calorie goals optional.
- Respect third-party account limits and privacy settings.
- Local deletion cannot erase conversations or photos sent to other apps.

## How to use the latest change

Tap a logged food → **Choose another date** → pick a calendar day and tap OK → check the destination summary → **Copy food to selected date**. The dashboard opens the destination after the copy is saved. See README.md for full setup and usage.

