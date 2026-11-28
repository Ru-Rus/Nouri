# Nouri User Manual (v1.0.0)

Welcome to **Nouri** — your 100% private, offline-first visual food memory journal for Android.  
Every feature in Nouri is unlocked with **zero subscriptions, zero ads, zero telemetry, and zero watermarks**.

---

## 1. Installing & Updating on Your Android Phone

Nouri keeps all your tables, dish cutouts, stamps, notes, and preferences on your phone. Updating never wipes existing data (Room migrations `1 → 2 → 3 → 4` run automatically).

### First-Time Install or In-Place Update (Windows USB)
1. Enable **Developer Options → USB Debugging** on your Android phone and connect via USB.
2. Pull the latest `main` branch locally.
3. Double-click **`install-personal.cmd`** (or run `.\install-personal.cmd` in PowerShell).
   - It builds the debug APK, installs it over your existing Nouri (`adb install -r`), and launches the app.
   - To run the full local test + lint verification before installing, run `.\verify-local.ps1`.

---

## 2. The 3-Second Capture Loop (Offline Camera & Cut-Outs)

Tap the circular **Camera button** in the bottom-right corner from anywhere in the app.

### Taking Photos
- **Whole Table** *(default)*: Snap one overhead shot of your table — Nouri detects every plate, bowl, and drink on-device in ~1 second (works in airplane mode).
- **Dish by Dish**: Take multiple close-up shots and stack them into a single table Moment.
- **Gallery Multi-Import (Up to 10 Photos)**: Tap the gallery button to pick up to 10 photos. On first import, Nouri asks once whether to read photo location metadata (EXIF GPS + timestamp) so older photos land on the right date and place automatically.
- **Home-Cooked / Barcode / Food Library Shortcuts**: Switch straight to logging a packaged barcode or picking a saved item from your Food Library without leaving the capture flow.

### Reviewing & Refining Cut-Outs
- **Remove non-food**: Tap any napkin, phone, or hand cutout to exclude it before saving.
- **Manual tools**:
  - **Tap to cut out** — tap any missed bowl or drink.
  - **Lasso draw** — trace around a dish with your finger.
  - **Shape crop** — drop a clean circle, oval, or rounded-rectangle cutout.
- **Save with zero friction**: Tap **Keep N saves** immediately — dish names, stars, prices, and notes are always optional.
- **7 Landing Animations**: Pick *Classic Snap*, *Lazy Susan*, *Hop Home*, *Tablecloth Pull*, *Sheet Peel*, *Pancake Flip*, *Confetti Pop*, or *Surprise Me* right before keeping.
- **Auto-Grouping & Smart Ordering Memory**: Photos snapped at the same place within ~90 minutes gather into one Moment automatically. On return visits, Nouri shows *"Last time here"* along with what you **Loved (4–5★)**, what to **Skip (≤2★)**, and your past dining note.

---

## 3. Navigation: The 5-View Board, Custom Tabs & Kitchen Order Rail

### Customizable Bottom Bar
- **Board** stays pinned on the left.
- **Long-press any of the other 3 tabs** to swap in the tools you use most (*Stamps, Map, Prices, Jars, Wheel, Play, Studio, Served, Look, Ask, Widgets, You, Calories, Health, Profile*).
- Tap the **Receipt icon** in the top-right (or your **Tools** tab) to open the **Kitchen Order Rail**.

### Kitchen Order Rail
- Every tool hangs like a paper ticket on a brushed-steel pass rail.
- **Tilt your phone** to swing the tickets gently via the accelerometer.
- Tap **Reorder** to shift tickets left/right in any order you like.
- Moments snapped without GPS appear in the **"Moments without a place"** inbox right below the rail.

### The 5-View Board (Swipe Left/Right)
Use the top strip to filter **All · Eating out · Home-cooked** so home meals stay separate whenever you prefer.
1. **Moment**: Your visual tabletop feed with spatial dish cutouts, stamp badge, companion avatars, *"Last time here"* banner, and one-tap **Read**, **Receipt**, and **Split** chips.
2. **Month**: Visual food calendar where each day wears its hero dish cutout — tap any day to jump to its tables.
3. **List**: Every dish chronologically or by repeat count (`5×`, `3×`), stars, and place.
4. **Places**: Every restaurant, café, or stall with visit counts, your usual order, full menu ordered there, Smart Ordering Memory, and a dedicated **Unplaced Inbox**.
5. **Companions**: Round-table view of everyone you eat with — tap a person to see *where it started*, *your usual together*, *favorite spots*, *every shared table*, and **Companion Taste Match** (shared cuisines + untried Wishlist spots you'd both like).

### Editing Any Dish Save
Tap any cutout to edit its optional name (with one-tap chips from names you've used before), category (**Food / Drink / Other**), 1–5 star rating, favorite heart, cuisine, `#tags`, price + currency, notes, or rough calories (when Calories mode is on).

---

## 4. Stamps Book & Food Map + Wishlist Radar

### Stamps ("Who Fed You")
Places track *physical branches/locations*; **Stamps** track *the restaurant, café, or stall brand* across all visits and branches.
- Open **Stamps** from the Kitchen Order Rail to browse your collectible Stamp Book.
- Create stamps using **4 tactile designs** (*Postmark*, *Ticket*, *Seal*, *Vintage Badge*) with custom ink color and a monogram, logo, storefront photo, or dish cutout.
- **Stamp a whole place at once**: Tap the bulk stamp wizard to group unstamped visits by place, exclude any visit you want, stamp dozens of tables in one tap, and **Undo** if needed.
- Tap any stamp to view **your usual there**, **every branch**, and export a free **Stamp Story PNG card**.

### Food Map & "Want to Try" Wishlist Radar
- Open **Map** to explore every visited spot (pinch to zoom, drag to pan; tiles cache offline and fall back to a clean paper grid in airplane mode).
- Filter by **All · Food · Drinks · Other · Favorites · 4★+ · Stamps · Wishlist · Bang-for-Buck** (high-rated budget champions).
- **Drop a Wishlist pin**: Tap **Drop Wishlist** and tap the map to save a *Want to Try* spot with a *"must-order dish"* note. When you later snap a table there, Nouri automatically promotes it from Wishlist into a stamped **Visited Place**!
- Tap any pin for a preview sheet + **Open in Maps** for turn-by-turn directions.

---

## 5. Prices, Offline Receipt Scan & Live Tabletop Split-Bill

### Multi-Currency Prices & Monthly Bill Receipt
- Record prices in their exact original currency (`USD`, `IDR`, `JPY`, `GBP`, `EUR`, etc.) with zero forced conversion.
- Open **Prices** to view a thermal **Monthly Bill Receipt** per month showing totals per currency, **your priciest dishes**, **the ones worth it** (best rating vs. price), and **top places by spend**.

### On-Device Receipt Scanning (100% Offline)
- Tap **Receipt** on any Moment card to scan a paper receipt using bundled ML Kit OCR.
- Nouri extracts line items, currency, and subtotal, matches lines to your dishes on the table, and **deletes the temporary receipt photo immediately after reading**.

### Live Tabletop Split-Bill (Nouri's Edge)
- Tap **Split** on any Moment card (or straight after scanning a receipt).
- Tap companion chips under each dish to assign who ate what (shared dishes split evenly or by custom share weights).
- Set **Service %, Tax %, and Tip %** in your exact regional calculation order (*Service → Tax → Tip*, *Tax → Service → Tip*, or *Parallel on Subtotal*).
- Tap **Share Slip** to send a clean **"Who Owes What"** itemized breakdown directly to WhatsApp, Messages, or Telegram.

---

## 6. Pantry Jars, Craving Wheel (+ Group Veto), Play Mode & You

### Pantry Jar Collections & Smart Collections
- Open **Jars** to see your collections lined up **3 glass jars per wooden shelf** — jars physically grow taller and fill with tiny cutouts as saves accumulate.
- Create **Manual albums** or **Smart sentence jars** parsed completely offline — e.g.:
  - `"5 stars with Ana"`
  - `"ramen under $15"`
  - `"high protein home cooked"`
  - `"September drinks"`
- New matching saves auto-join automatically.

### Craving Wheel & Group Veto Round
- Open **Wheel** once you have at least 2 food/drink saves (`Other` items are automatically excluded).
- Filter by **All · Food · Drinks · 4★+**, or create up to **12 Custom Named Wheels** (*"Noodles"*, *"Rainy day"*, *"Payday dinners"*).
- **Group Veto Round**: Toggle **Group Veto** when dining with friends so each person can cross off 1 option before the covered cloche plates shuffle, spin, and lift the lid on tonight's pick.

### Play Mode (4 Physics Modes + 6 Mini-Games)
- Open **Play** to fling your own dish cutouts across a 60fps physics tabletop powered by touch + device tilt:
  - **4 Free Play modes**: *Tumble*, *Float*, *Water*, *Magnet*.
  - **6 Mini-Games**: *Claw*, *Launch*, *Catch*, *Tap*, *Burst*, and *Slice*.

### The "You" Page
- Playful pile of your newest saves, **"A memory from a year ago"** (anniversaries first), eating-out day/meal rhythm, top dishes, top spots, *"where it all started"*, and your saved Share Studio gallery.

---

## 7. Look & Feel Studio, Share Studio & Served Stories

### Look & Feel Studio
- Open **Look** from the Kitchen Order Rail to customize:
  - **20 Curated Editorial Looks** & **14 Pigment Palettes** (warm archival paper & obsidian dark modes — all text calibrated for effortless readability).
  - **20 Type Themes** (*Editorial Sans*, *Editorial Serif*, *Thermal Receipt*, *Handwritten Diary*, *Tokyo Minimal*, etc.).
  - **Custom 12-Character Wordmark** displayed above your Board.
  - **6 App Icon Styles**.
- Switch **System / Light / Dark** appearance anytime in **Profile**.

### Share Studio (Collage Maker, 6-Second MP4 & 20 Share Cards)
- Open **Studio** to create zero-watermark exports:
  - **12 Layout Templates** + **Shuffle** & **Surprise**, **10 Cutout Outlines** (+ None), **8 Paper Keepsake Cards** (+ one-tap **"Tell the story"** auto-set), free caption text (8 styles × 13 editorial colors), 3 doodle brush sizes, and 4 aspect ratios.
  - Export as a high-res **PNG** or an **on-device 6-second looping MP4 video** with animated bobbing cutouts.
  - Switch to **20 Share Cards** for ready-to-share Story & Feed recaps (including *Split-Bill Slip*, *Bang-for-Buck Top 5*, and *Home-Cooked vs. Dining Out*).

### Served (Month & Year in Review)
- Open **Served** for a full-screen 6-page tap-through story of any month or full year: *Cover*, *Dish of the Period*, *Regular & New Places*, *Across the Table*, *Table Personality*, and *A Letter from the Period* (with optional offline-cached AI Letter).

---

## 8. Privacy-First AI Kitchen & Opt-In Calories / Health Connect

### Privacy-First AI Kitchen (**Ask** on the Kitchen Order Rail)
- **Strict Per-Feature Consent**: Every AI feature (*Read the Table*, *Ask Diary*, *Here Again*, *Served AI Letter*, *Smart Collection Fallback*) starts **OFF by default**, discloses its exact minimal payload once before running, and can be revoked anytime. **Nouri never sends full table photos, faces, or GPS coordinates.**
- **3-Way AI Backend** (choose in **Ask → AI Kitchen & Privacy**):
  1. **On-Device Offline** *(default, \$0)* — local food lexicon, Q&A, place summaries, and rule refinement with zero internet.
  2. **BYOK Direct API** — paste your own **Gemini**, **OpenAI**, or **Anthropic** key (encrypted on-device with Android Keystore AES-256-GCM).
  3. **Zero-API Chat Handoff** *(\$0)* — copy a minimal pre-filtered prompt into ChatGPT, Gemini, or Claude and paste back the JSON reply.
- **Read the Table & Fix a Read**: Tap **Read** on any Moment card for async dish names, cuisine, 3 tags, and optional `~kcal`. It **never overwrites** a name you typed (AI suggestions appear as a tappable chip inside the Dish Save sheet alongside **Fix a Read**).
- **Ask Diary**: Ask plain-English questions (*"Where did I last have sate?"*, *"Where do I usually go with Ana?"*, *"What were my priciest dinners?"*) and tap the returned Place, Dish, or Moment cards.
- **Here Again**: Tap **Here Again** on any Place page to distill a one-line reminder from your own past notes there.

### Opt-In "Calories, on a Plate" & Read-Only Health Connect
- **Strictly OFF by default** so Nouri stays a calm food journal with zero number pressure.
- Open **Calories** (or toggle in **Profile**) when you want numbers:
  - **Today's Plate**: Your saved dish cutouts arranged around a calm `~kcal` ceramic plate; the rim only fills toward a target if you set one, and previous days are one swipe away.
  - **Macros & Log (Nouri's Edge)**: Switch the top chip to expand into full **Protein / Carbs / Fat**, **ML Kit Barcode + Open Food Facts**, **Mifflin–St Jeor TDEE calculator**, **Copy Meal**, **Trends & CSV export**, and **Read-Only Android Health Connect** (steps, energy burned, workouts & medical records — Nouri never writes back to Health Connect).

---

## 9. Home Screen Widgets, Backups (ZIP v3 + Google Drive) & 14 Languages

### 5 Android Home Screen Widgets
Open **Widgets** from the Kitchen Order Rail and tap **Add to Home Screen** on any of the 5 widgets:
1. **Quick Snap** — 1 tap straight into Nouri's offline table camera.
2. **Table Window** — displays your latest table or any chosen Pantry Jar Collection.
3. **Memory Lane** — surfaces past food saves, prioritizing 1-year and 6-month anniversaries.
4. **Craving Shuffle** — deals a favorite dish on your Home Screen with a live **Shuffle again** button.
5. **Save Wall** — decorative cutout grid of your recent saves.

### Open ZIP Backup v3 & Copy to Google Drive (No Google Sign-In)
Open **Profile → Backup & Google Drive**:
- **Export full ZIP v3 archive**: Creates an open, human-readable `.zip` containing `journal.json`, all WebP dish cutouts/tables/stamps, `analytics/meals.csv`, and `analytics/dining_diary.csv`.
- **Daily Automatic Local Backup**: Toggle on to schedule a 24-hour `WorkManager` local backup (rotates the latest 3 copies).
- **Copy to Google Drive (Zero Sign-In)**: Tap **Choose Drive file**, navigate to **Google Drive** in Android's file picker sidebar, and save `Nouri-Backup.zip`. Nouri stores a persistent SAF permission and overwrites that file automatically on **Sync now** or daily backups — with zero Google Sign-In SDK. *(If you accidentally pick a local phone folder, Nouri displays a warning banner.)*
- **Restore**: Tap **Restore from ZIP v3 or JSON backup** — handles both full ZIP v3 archives (including photos) and older v1/v2 JSON backups.

### 14 Languages
Open **Profile → Language** to switch between **System default** and any of the 14 supported languages (*English, Bahasa Indonesia, Bahasa Melayu, ไทย, Tiếng Việt, 日本語, 한국어, 繁體中文 (台灣), 繁體中文 (香港), Español, Português (Brasil), Français, Italiano, Deutsch*).

---

## 10. Storage Hygiene & Privacy Quick Reference
- **Optimize storage**: Tap **Optimize media vault & clear bitmap cache** in **Profile** anytime (Nouri also prunes unreferenced photos automatically when you delete a dish or moment).
- **Zero lock-in**: Your ZIP v3 archive unzips anywhere into plain JSON, standard WebP images, and Excel/Sheets-ready CSV files.
- **Health Connect is strictly read-only**: Nouri never writes calories or entries back to Health Connect.
