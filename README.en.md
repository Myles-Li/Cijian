# 词间 · Cijian

[简体中文](README.md) | **English** | [日本語](README.ja.md)

**Study Japanese without leaving the app you’re using.** Cijian is a lightweight Android app with Chinese definitions. Tap **Start floating study** to flip through words, listen, read examples and save favorites over another app. Open Cijian to continue full screen. [▶ Watch the floating card in action](https://myles-li.github.io/Cijian/)

**Cijian 2.0.0 · Build 19 · Requires Android 8.0+ · Native Java UI · Actively maintained**

**What’s new in 2.0.0**

- **Floating card** — Drag the slider under **Settings → Floating window → Window opacity** to see changes immediately. Even when the card is translucent, taps on it go to Cijian. Move it aside or collapse it into a bubble to tap the app underneath.
- **Japanese and Chinese voices** — Choose a different installed text-to-speech engine for each language under **Settings → Speech & audio → Advanced speech settings**. Google TTS is optional. Tap **Install or manage voices** to open the engine’s voice manager. If unavailable, Cijian tries to open Android’s speech settings.
- **Study home** — Change your study range and switch between **Browse first** for progress and **Daily study** for the number of words due. Review intervals are unchanged from 1.11.0. Cijian rechecks pending cards when your favorites or daily new-word limit change.

The interface is available in Simplified Chinese, English and Japanese. Definitions and example translations stay in Chinese in all three languages.

The public release is for Android. An [experimental iOS prototype](https://github.com/Myles-Li/Cijian/tree/ios/feasibility/ios-proof) lives on a separate branch.

## Download

> [!IMPORTANT]
> The author has been busy recently and has had little time to test 2.0.0 on a physical phone. **Before upgrading, export your study records as JSON and keep a copy off your phone.** [Automated tests and emulator checks](docs/验证与测试.md) cannot cover every device. The test notes are in Chinese.

**[Download the 2.0.0 APK](https://github.com/Myles-Li/Cijian/releases/download/v2.0.0/cijian-2.0.0.apk)** · [SHA-256 checksum](https://github.com/Myles-Li/Cijian/releases/download/v2.0.0/cijian-2.0.0.apk.sha256) · [Latest release](https://github.com/Myles-Li/Cijian/releases/latest) · [Changelog in Chinese](CHANGELOG.md)

You can install 2.0.0 over the official 1.10.1, 1.10.5 or 1.11.0 release. For 1.10.0 or earlier, export a JSON backup, restore it in the new app and check your records before uninstalling the old app. [Migration guide in Chinese](docs/从旧版迁移.md)

## Features

| Study rhythm | Inside the app | Floating window |
|---|---|---|
| Browse first | Browse continuously, set a daily goal for new words and track progress in your selection | Flip manually or automatically, collapse to a bubble and optionally keep listening with the screen off |
| Daily study | Review due words first, recall the answer, then reveal it and rate yourself | Continue the same batch with your place, revealed answers and ratings preserved |

- 11,055 vocabulary cards from egg rolls, retaining Japanese, Chinese meanings, parts of speech, original pitch marks, simplified/traditional meanings and the first example.
- **Dictionary changes** — [egg rolls v4](https://github.com/5mdld/anki-jlpt-decks/releases/tag/26.12.22_5) adds 622 entries. Another 221 are under **Library → Archived words**, with their original stars and records. Changes to levels and frequency can affect the totals shown on the home screen.
- **Offline updates** — If GitHub is unavailable, choose **Settings → About Cijian → Dictionary updates → Update from a file**. Select a newer ZIP signed by Cijian, leave it zipped and confirm the version. Restore JSON backups separately under **Backup & help**.
- JLPT level and source frequency filters, shuffled cycles, favourites, manual familiarity, fixed-size groups and custom selections.
- Active recall, free practice, easily forgotten words and separate four-choice recognition practice, with explicit boundaries for which records each mode updates.
- Hear a word or example in Japanese followed by its Chinese translation. Adjust repetitions, speed and pauses.
- Local records and JSON backups that can be shared or saved; restore preview, conflict handling and undo of the most recent import.
- Light, dark and system themes; preset and custom colours; three UI languages; tutorials and a kana chart.

Study, search and records work offline. Updates are manual by default. Under Settings → About Cijian → Dictionary updates, choose reminders or automatic downloads on unmetered connections. Cijian contacts GitHub for dictionary updates only. Study history stays on the device. External TTS engines may use a network. No accounts or ads. [Update details in Chinese](docs/词库更新.md)

## Demo

https://github.com/user-attachments/assets/e9e7be6e-f439-42d5-903c-da2e0f90169e

Unmute the player to hear the Japanese and Chinese readings.

**[▶ Watch the 2.0.0 floating window demo](https://myles-li.github.io/Cijian/)** · [Download MP4](https://raw.githubusercontent.com/Myles-Li/Cijian/main/docs/videos/floating-study.mp4?v=2.0.0) · [Demo notes](docs/demo.md)

Open the floating card and listen to an example with だが. Mark はず as familiar, undo the change, then continue with the same word in the app.

The demo uses screens and floating cards captured from Cijian 2.0.0 on an Android emulator with sample data. Taps and drags were recreated from the original actions. Japanese and Chinese readings were synced from the author’s earlier phone recording of the same words and example. Voices vary by device and speech engine.

## Screens and structure

These screenshots show Cijian 2.0.0 running on an Android emulator with sample study records.

<img src="docs/screenshots/home.png" alt="Study home" width="280"> <img src="docs/screenshots/browse.png" alt="In-app browsing" width="280">

<img src="docs/screenshots/floating.png" alt="Floating study" width="280"> <img src="docs/screenshots/floating-details.png" alt="Expanded floating card" width="280">

<img src="docs/screenshots/review.png" alt="Active recall" width="280">

<img src="docs/screenshots/settings.png" alt="Settings" width="280"> <img src="docs/screenshots/palette.png" alt="Theme palette" width="280">

[Offline interactive structure map](docs/词间-完整结构图.html) · [Architecture and statistics](docs/结构审阅.md) · [How review works](docs/复习怎样运作.md)

Detailed guides and the map are currently in Chinese. Download the HTML and open it in a browser for offline expansion, search, rule demonstrations and feedback drafts. Drafts stay in the local browser; exporting a file does not automatically send it.

## Version milestones

| Version | Main changes |
|---|---|
| 2.0.0 | Redesigned home screen, floating card and practice screens, live opacity adjustment, separate Japanese and Chinese speech engines and a shortcut to manage voices |
| 1.11.0 | Optional dictionary updates, consistent review scheduling, clearer navigation and study cards |
| 1.10.5 | Full-screen browsing swipes, spaced actions, brief voice status and settings return, readable notes and updated screenshots |
| 1.10.1 | New Cijian application ID, source and backup names; legacy JSON imports and independent old/new installations |
| 1.10.0 | Independent in-app study text sizes, swipe navigation, header position lock, compact example action and adjustable detail height |
| 1.9.5 | Detail drag/scroll handling, settings organisation and spacing, default-colour grid, equal study entry points, smoother mode changes and refresh recovery across key changes |
| 1.9.0 | Cijian English display name, first-run language selection, default monochrome theme, custom batch size 1–50 and detailed review help |
| 1.8.0 | Three UI languages, layered study/review navigation, sequential undo, rapid-operation and notification fixes |
| 1.7.5 | Both study rhythms on both surfaces, shared batches and queues, four-choice recognition practice |
| 1.7 | Per-range positions, durable review continuation, quiet boot recovery, position lock and restore undo |
| 1.6 | Independent speech on manual navigation, search normalisation, three text sizes, forgotten-word practice, themed selectors and tutorials |
| 1.5.5 | Japanese/English experiment followed by a complete Chinese-learning edition; long-word and narrow-window large-text fixes |
| 1.5.0 | Consistent statistics snapshots, browsing progress, ten-item due review and validated restore preview |
| 1.4.0 | Shareable backups, two study rhythms, a review tab, mark undo and speech sequencing |
| 1.3.0 | Daily first-exposure goals, backup v2, simple recall scheduling and custom theme colours |
| 1.2.0 | Groups and custom selections, study sources, settings categories and kana help |
| 1.1.0 | Improved dragging, frequency filters, shuffled cycles, example speech, background listening and theme modes |
| 1.0.0 | Initial floating card, dictionary search, basic marks, TTS and JSON record backup |

The [full changelog](CHANGELOG.md) also distinguishes the two historical 1.5.5 editions. These notes describe earlier behaviour; the current app does not include the old English-learning data.

## Read and build the source

The [source-reading guide, in Chinese](docs/源码阅读指南.md) starts with opening the root folder in VS Code. Suggested entry points: ReviewPlan.java, then MainActivity.java, FloatService.java and ReviewFlow.java. Android Studio is recommended for running and debugging.

Build requirements: JDK 17, Android SDK 35, Build Tools 35.0.0 and Gradle 8.11.1. Initial setup downloads build tools and dependencies.

```text
Windows:       gradlew.bat :app:assembleDebug
macOS / Linux: sh ./gradlew :app:assembleDebug
Logic checks:  python tools/test_logic.py
```

Local builds use a debug signature. The official release signing key stays private. Use a dedicated emulator for development to avoid conflicts with the official APK. [Build and test notes in Chinese](docs/验证与测试.md)

The original pinned TSV, provenance and conversion script are included. `python tools/prepare_deck.py` rebuilds the repository vocabulary asset; it rebuilds its word table and does not operate on phone learning records.

## Name, code rights and data sources

**词间 · Cijian** has used `com.myles.cijian` as its Java package and Android application ID since 1.10.1. Version 2.0.0 keeps this ID and can still import v1 and v2 JSON backups. [Naming and migration notes in Chinese](docs/命名与兼容.md)

**Application code is publicly viewable, with no open-source licence or additional code-reuse permission granted at present.** Viewing and forking on GitHub follow GitHub's terms; contact the author for other code-use, modification or distribution permissions. See [code rights, Chinese](COPYRIGHT.md). This does not prevent personal noncommercial Japanese study with the official APK.

Dictionary author: **egg rolls / 5mdld**, from [anki-jlpt-decks](https://github.com/5mdld/anki-jlpt-decks), independently under **CC BY-NC 4.0**. Retain attribution, observe the noncommercial restriction and keep the original licence. Gradle Wrapper is independently under Apache License 2.0. [Third-party notices and conversion details](THIRD_PARTY_NOTICES.md) · [Original dictionary licence](data/upstream/LICENSE)

The repository contains the complete current app, build files, native tests, logic tests, conversion data and public documentation. Private signing material, machine caches, private feedback, older APKs and personal learning records remain local. Issues and suggestions are welcome; development is ongoing.
