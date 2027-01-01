# Quick Search

A fast, private Android search app and launcher. Search **apps, app shortcuts, contacts, files, calendar events, notes, bookmarks, reminders, notification history, device settings, and the web**, and use built-in tools like a **calculator, unit and currency converters, alarms and timers, and Quick Answer**, all from a single search bar. Built with Kotlin and Jetpack Compose using Material 3 design.

<a href="https://play.google.com/store/apps/details?id=com.tk.quicksearch"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80"></a>
<a href="https://f-droid.org/en/packages/com.tk.quicksearch/"><img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="80"></a>
<a href="https://github.com/teja2495/quick-search/releases/latest"><img src="https://github.com/user-attachments/assets/5d36bf7f-3386-4b0e-b7e1-892daba01343" alt="Get it on GitHub" height="80"></a>

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

## 📸 Screenshots

| | | |
|---|---|---|
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="280" alt="Screenshot 1"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="280" alt="Screenshot 2"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="280" alt="Screenshot 3"> |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="280" alt="Screenshot 5"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="280" alt="Screenshot 6"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="280" alt="Screenshot 7"> |

## ✨ Key Features

### 🔍 Unified Search
- **Apps**: Smart ranking that tolerates typos and matches acronyms (`yt` → YouTube) and nicknames. Long-press an app for its shortcuts.
- **App Shortcuts**: Launch app shortcuts, custom deep links, and Tasker tasks alongside app results.
- **Contacts**: Call or text, with multi-number support and WhatsApp, Telegram, Signal, and Google Meet actions. Long-press actions to customize them or add them to Home.
- **Files**: Search device files and folders, with app icons shown for APK files. Long-press a file to convert it to another format or reduce its size, all on your device.
- **Calendar Events**: Search your calendar events, and check off today's events in At a Glance.
- **Notes**: Write and search notes, plus a Quick Note in the Widgets Panel.
- **Bookmarks**: Save any website or link and find it from search. Import Chrome desktop bookmarks from an exported HTML file.
- **Reminders**: Create reminders in plain language, e.g. `Laundry in 2 hrs`, and search them later.
- **Notification History**: Search notifications received after access is granted.
- **Device & App Settings**: Jump straight to Android settings or Quick Search settings.
- **Screen Time**: Search `Screen Time` to check daily phone usage.
- **Top Matches**: See the best result across all categories, with configurable categories and priority.
- **App Suggestions**: Swipe between New & Updated, Pinned, and Most Used apps, ranked by all your phone usage or only by apps opened from Quick Search. Drag one pinned app onto another to create a folder. Pinned contacts show in a grid you can drag to reorder.
- **All Apps**: Browse, search, and sort all installed apps by name, category, size, install or update date, API level, or usage; drag apps together into folders; exclude apps; and uninstall several at once.
- **Search History**: Switch between recent queries and recently opened results.
- **Aliases & Triggers**: Type an alias before or after a query to target a section, engine, tool, or file type, with as many aliases as you like. Long-press any result to set trigger words that open it automatically.

### 🌐 Web & AI
- **31 Search Engines**: Google, ChatGPT, Gemini, Perplexity, Claude, Kagi, DuckDuckGo, YouTube, Spotify, Reddit, Wikipedia, and more. Reorder, disable, or assign aliases (`ggl` → Google). Installed browsers and custom engines can be added too. Results open in the matching app, the in-app browser, or your default browser; long-press an engine to open it the other way just once.
- **Web Suggestions**: Suggestions as you type, with a configurable count.
- **In-App Browser**: Open results in a built-in browser, as a drawer or in full screen, with ad blocking (allow ads per site), desktop mode, and quick hand-off to your default browser.
- **Quick Answer**: Free Wikipedia summaries with no API key, or AI answers with follow-up questions and optional personal context. AI answers work with Gemini, Perplexity, OpenAI, Claude, Groq, Meta AI, OpenCode, and OpenRouter, or any OpenAI-compatible provider, including self-hosted servers on your local network. Ask several models at once and compare their answers. Add a Tavily or Keenable key for web results on models without built-in search.
- **Notification Summary**: Search `summarize notifications` for an AI summary of your current notifications (requires an API key).
- **Place Finder**: Get a place's address, rating, hours, and phone number with AI (requires an API key).
- **Custom AI Tools**: Build your own AI-powered tools (requires an API key).

### 🧰 Tools
- **Calculator**: Math expressions, with a built-in number pad of calculator buttons.
- **Unit Converter**: Length, mass, temperature, area, volume, time, speed, data, energy, power, pressure, angle, and frequency.
- **Currency Converter**: Live exchange rates, no API key needed (`100 USD to EUR`).
- **Date & Time**: Natural-language dates, differences, offsets, and time arithmetic.
- **Alarms & Timers**: `2:45pm` sets an alarm; `15 min` starts a timer.
- **Weather**: Current conditions, hourly outlook, alerts, and a multi-day forecast from Open-Meteo, no API key needed.
- **Extensions**: Look up books, movies and TV shows, PC games, and GitHub repositories, no API key needed. Off by default; turn each one on in Tools & Extensions settings.
- **Internet Speed Test**: Measure download speed, upload speed, and latency (not available in the Google Play build).
- **More**: Live world clock, dictionary, hex/RGB color visualizer, and Tasker and MacroDroid integration.

### 🏠 Launcher & Home
- **Set as Launcher**: Use Quick Search as your home screen, with app lock, Android Private Space support, more system app shortcuts, and customizable swipe and double-tap gestures.
- **At a Glance**: Today's events, reminders, alarms and timers, media controls, missed and ongoing calls, OTP codes, weather, battery and device status, app notifications, and AI-powered Custom Info. Act on and reply to app notifications right from Home. Also available as a widget for any launcher.
- **Widgets Panel**: Swipe right to open a side panel for any Android widget, with multiple reorderable pages, widget stacks, and folders, and pin widgets to Home. Works with or without Quick Search as your launcher.
- **Home Screen Widgets**: Search, custom buttons, media controls, calendar, note, countdown, reminders, world clock, weather, screen time, and At a Glance widgets with extensive customization.
- **More Ways to Launch**: Default assistant, Quick Settings tile, overlay mode over other apps, system-wide edge swipe, notch gestures (tap the camera cutout), and a floating button.
- **Voice Typing**: Turn speech into text on your device with TinyASR, Telegram's lightweight model, and use it in any app with a floating mic icon (Android 13 or later). Not available in the F-Droid build.
- **SpeedBump**: Add a short delay before chosen apps open to break habitual opening, even when launched from other launchers.

### 🎨 Customization
- **Themes**: Light and dark modes; 10 color palettes, including Forest, Aurora, Sunset, and Lavender, with adjustable intensity; Material You; custom accent colors; AMOLED black.
- **Backgrounds**: Use your wallpaper or any image, with transparency and blur controls, plus separate transparency for overlay mode.
- **Layout**: Compact card-less layout, bottom search bar, One-Handed Mode, in-app voice search (optionally always in English), font size, system font, adjustable icon corners, icon packs, and themed icons.
- **Backup & Restore**: Import/export settings, scheduled auto-backups to a folder you pick, plus automatic Android backup.
- **Languages**: Available in 24 languages, including Arabic, Bengali, Chinese, German, Hindi, Japanese, Korean, Spanish, Tamil, Telugu, Thai, Ukrainian, Urdu, and Vietnamese.

[View all features](app/src/main/assets/FEATURES.md)

## 🚀 Installation

### Requirements
- Android 7.0 (API 24) or higher

### Download
- **Google Play**: [Google Play Store](https://play.google.com/store/apps/details?id=com.tk.quicksearch) for automatic updates
- **F-Droid**: [F-Droid](https://f-droid.org/en/packages/com.tk.quicksearch/) for repository-based updates
- **APK**: Latest APK from the [Releases](https://github.com/teja2495/quick-search/releases) page

### Verify the APK
APKs on the [Releases](https://github.com/teja2495/quick-search/releases) page are signed with this certificate (SHA-256):

```
21:49:D9:6B:24:B9:F5:14:67:89:3C:9B:BC:85:9D:6C:18:33:60:7E:0A:32:6E:43:1A:F8:E0:23:AE:07:5B:8A
```

Check a downloaded APK with `apksigner verify --print-certs quick-search-v<version>-<versionCode>.apk` (Android SDK build-tools), or with [AppVerifier](https://github.com/soupslurpr/AppVerifier) on your phone. Play Store and F-Droid builds are signed by their stores, so their fingerprints differ.

### Build from Source
```bash
git clone https://github.com/teja2495/quick-search.git
cd quick-search

# GitHub release APK (updates through GitHub releases)
./gradlew assembleGithubRelease

# Google Play app bundle
./gradlew bundleGooglePlayRelease

# F-Droid build (no Google Play libraries bundled)
./gradlew assembleFdroidRelease
```

See [docs/FDROID.md](docs/FDROID.md) for publishing to F-Droid.

## 🛡️ Permissions & Privacy

All permissions are optional and only unlock the features that need them. Search runs locally on your device. See the [Privacy Policy](PRIVACY_POLICY.md) for details.

- No ads or analytics
- Encrypted storage for API keys
- Granular permission controls
- Local-first data processing

## 🏗️ Architecture

- **Language**: Kotlin
- **UI**: Jetpack Compose with Material 3
- **Architecture**: MVVM with `StateFlow` and unidirectional data flow
- **Persistence**: Modular SharedPreferences (encrypted for API keys) and Room for notes, bookmarks, and notification history
- **Widgets**: Jetpack Glance
- **Build**: Gradle Kotlin DSL with version catalogs; `googlePlay`, `github`, and `fdroid` flavors (plus the author's own `personal`); `:benchmark` module for baseline profiles
- **Min SDK**: 24 (Android 7.0) | **Target SDK**: 37

### Project Structure
```
app/src/main/java/com/tk/quicksearch/
├── app/                  # Activities (search, launcher), startup, app-level handlers
├── search/               # Search core, data/preferences, result types, search screen UI
├── searchEngines/        # Web search engines, aliases, secondary search
├── tools/                # Calculator, unit/date tools, alarms, Quick Answer, extensions, notification summary, Place Finder, speed test, Tasker
├── inAppBrowser/         # In-app browser (WebView) and ad blocking
├── settings/             # Settings screens and navigation
├── widgetsPanel/         # Widgets Panel and Home widgets
├── widgets/              # Glance home-screen widgets
├── reminders/            # Reminder parsing and scheduling
├── customInfo/           # Scheduled AI Custom Info for At a Glance
├── appNotifications/     # App notification sources for At a Glance
├── media/                # Media session controls
├── pinnedNotifications/  # Shortcuts and notes pinned to the notification shade
├── overlay/              # Draw-over-other-apps mode
├── edgeGesture/          # System-wide edge swipe launcher
├── notchGesture/         # Notch / camera cutout tap gestures
├── floatingButton/       # Floating launch button and voice typing icon
├── tile/                 # Quick Settings tile
├── onboarding/           # First-launch setup
└── shared/               # Shared UI components, theme, and utilities
```

The native code for TinyASR voice typing is in `native/tinyasr/`.

Contributors and coding agents: see [AGENTS.md](AGENTS.md) for the architecture map and conventions.

## 📄 License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.

## 📞 Contact

- **Email**: tejakarlapudi.apps@gmail.com
- **Issues**: [GitHub Issues](https://github.com/teja2495/quick-search/issues)

---

**Made with ❤️ for Android**
