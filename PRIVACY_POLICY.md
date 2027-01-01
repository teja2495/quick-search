# Quick Search – Privacy Policy

Last updated December 31, 2026 · Quick Search 5.7

Quick Search is an Android app and optional home screen launcher that lets you search apps, contacts, calendar events, device files, notes, bookmarks, settings, notifications, and the web from a single screen, and to see an optional At a Glance summary, reminders, and widgets on your Home screen. This policy explains what data the app accesses, how it is used, and your choices.

**Quick Search matches local results on your device.** The app has no ads, analytics, tracking, accounts, or developer-operated backend. Online features send data directly to their providers. For example, Google receives text as you type when Web Suggestions is on, and an AI provider receives prompts when you request or schedule an answer. Each service handles these requests under its own privacy policy.

## Data the app accesses
This section applies to all distributions of version 5.7. The GitHub and F-Droid versions have a few extra features, listed under “GitHub and F-Droid versions only” below.

- Search input: Text you type is processed on-device to show local results. Text that isn't used for a search is not stored.
- Search history (on by default): Your latest searches and recently opened results (up to 15), including saved AI answers, are stored only on your device and excluded from device backups. You can remove items, clear the list, or turn search history off in settings.
- Voice typing (optional): When you tap the mic button and have granted microphone access, Quick Search listens in the search bar using Android's speech recognition service (such as Google's), which processes your speech under that service's privacy policy. Quick Search only uses the microphone while voice typing is listening, receives the recognized text, and does not record, store, or share audio. Without microphone access, the mic button opens your device's own voice input screen instead. In the Google Play and GitHub versions, you can choose TinyASR as the speech to text model in settings. Your speech is then processed on your device and never leaves it. Choosing it downloads speech models for the languages you pick, and with several languages a small model that detects which one you speak, from Hugging Face (huggingface.co), which receives your IP address as with any download. In the search bar, the system's speech recognition service is still used whenever none of those models is ready. On Android 13 and later, you can also turn on a floating voice typing icon, which appears when you select a text field in any app. When you tap it, TinyASR turns what you say into text on your device, and Quick Search types it into that field. If the field is no longer selected, the text is copied to your clipboard instead.
- Web suggestions (optional): When Web Suggestions is on, Quick Search sends text as you type to Google (suggestqueries.google.com) to get suggestions. This can happen before you submit a query, even when looking for a local result. In the Google Play version, starting in 5.7, this is off until you turn it on, including after upgrading from 5.6, where it was on by default. Restoring a Quick Search backup restores the on or off choice saved in it. In the GitHub and F-Droid versions, this is on by default. You can turn it off in Settings.
- Apps: App names, package IDs, and install details to list and search your apps. Quick Search records when you open apps from Quick Search itself to rank and suggest them; detailed launch times are kept for about 14 days, plus the latest launch of each app. This stays on your device and doesn't need Usage Access.
- App usage (optional): If you grant Usage Access, Quick Search reads Android's app usage data to show screen time and per-app usage in Quick Search and the Screen Time widget, and to help sort apps by usage. It stays on your device.
- Private Space: If you use Android Private Space, Quick Search lists the apps in it so you can find and open them; this information stays on your device.
- Contacts (optional): Contact names, phone numbers, birthdays (for At a Glance birthday reminders), and your chosen “preferred number” when you enable contact search.
- Calendar (optional): Event titles, start and end times, all-day status, and recurrence rules from your device calendars, to search and show events in search, At a Glance, and the Calendar widget. Quick Search only reads your device calendars; it does not create, change, or delete events in them. The Calendar widget's new event button opens your calendar app, and custom events you create in Quick Search are stored only in Quick Search. When you check off one of today's events in At a Glance, that choice is stored only in Quick Search on your device.
- Files (optional): File names, types, URIs, and basic metadata to show matching files. File contents are not searched or indexed. Quick Search opens files locally to show thumbnails, APK icons, and image and PDF previews.
- File conversion (optional) — When you choose to convert or compress a file, Quick Search reads it on your device, uses temporary storage, and saves the result in Downloads. It does not upload the file. On Google Play, keep Quick Search open until the job finishes. On GitHub and F-Droid, a foreground service lets the job continue while you use other apps, and you can stop it from the progress notification. Files saved to Downloads remain there until you delete them.
- Automations (optional) — When you run an action you set up for Tasker or MacroDroid, Quick Search sends the action, your query and a Quick Search source label to the selected app on your device. That app handles the query according to your automation and its own privacy policy.
- Notes, bookmarks, reminders, and countdowns: Notes, bookmarks (including any you import from a Chrome bookmarks HTML file), reminders, countdown widgets, and scheduled Custom Info items you create in Quick Search are stored locally on your device.
- Notification access (optional): If you grant notification access, Quick Search uses Android's NotificationListenerService to read the notifications on your device, including the app, title, and text. This is used to:
  - Show notification dots on app icons.
  - Keep a searchable notification history. The title and text of recent notifications (up to the latest 500) are stored in a local database on your device. You can hide apps from history or clear it at any time in settings, and it is excluded from device backups.
  - Show At a Glance items drawn from notifications, such as app notifications you choose (including their action buttons, such as Reply or Mark as read), one-time passcodes (OTPs), missed and ongoing calls, timers and stopwatches, progress updates, weather, and workouts. OTP codes are only kept in memory while shown.
  - Show and control currently playing media (title, artist, artwork, and playback state) in At a Glance and the Media Controls widget.
  If you add the At a Glance widget, these items can also appear in that widget on your Home screen, in whatever launcher you use.
  When you tap a notification's action button or send a reply from At a Glance, Quick Search passes that action, and any reply text you type, to the app that posted the notification, which handles it under its own policy.
  - Summarize notifications with AI. This is available once you add an AI provider API key, and runs only when you ask for a summary. Quick Search then sends up to 80 of your current notifications (app name, time, title, and text) to the AI provider you chose, which can include messages from other people and codes shown in notifications. All apps are included unless you choose specific ones, and you can turn the feature off, in Tools settings. The summary is not saved in your search history, and notification content is left out of Quick Search's logs.
  Apart from summaries you ask for, notification data stays on your device. It is never sent to the developer.
- Accessibility service (optional): If you turn it on, Quick Search uses Android's AccessibilityService API only for these features, when you enable them:
  - Lock the screen when you double-tap Home.
  - Show the edge swipe handle, floating button, and notch tap area over other apps, and run the action you chose for them, such as locking the screen or opening notifications or quick settings.
  - Show the floating voice typing icon when a text field is selected, and type what you say into that field. For this, Quick Search detects that a text field is selected and where the cursor is, but does not read the text in it. This access is on only while the icon is turned on.
  - Show SpeedBump or ask you to unlock when an app with SpeedBump or App Lock is opened outside Quick Search. For this, it checks which app and app screen has opened. This check runs only while one of these features needs it, and the result is not stored or shared.
  Through this service, Quick Search does not read, collect, store, or share screen content or other personal data.
- App lock (optional): If you lock apps, Quick Search uses Android's system biometric or screen-lock prompt to confirm it is you. The prompt is handled by Android; Quick Search only receives whether authentication succeeded and never accesses your fingerprint, face, or PIN data.
- Preferences: Hidden/pinned apps, contacts, files, nicknames, section order, layout choices, aliases, custom search engines, custom tools, pinned notification shortcuts, At a Glance options, Home widget panel layout, and widget settings stored locally. Sensitive items such as AI provider API keys are encrypted with a key held in Android Keystore.
- AI features (optional): If you add an API key for an AI provider (Google Gemini, Perplexity, OpenAI, Anthropic, Groq, Meta, OpenCode, OpenRouter, or a custom OpenAI-compatible endpoint you configure) and use AI answers, `@help` questions, Place Finder, notification summaries, or custom AI tools, your query and any personal context you provide are sent to that provider to generate a response. When you search with multiple models at once, the query is sent to each provider whose model you picked. OpenRouter (openrouter.ai) forwards requests to the underlying model provider according to your OpenRouter account settings; Quick Search identifies itself to OpenRouter only by app name and project URL. Scheduled Custom Info items in At a Glance send their saved prompt to the provider you chose at the times you schedule, in the background. In the Google Play version, starting in 5.7, custom AI endpoints require HTTPS, including on local networks. If you used HTTP in 5.6, configure an HTTPS endpoint before using that provider again. The GitHub and F-Droid versions also accept HTTP endpoints, such as a server on your local network. HTTP is not encrypted, so others on the network could read your API key, questions and answers. Request details may be logged to your device's logcat for troubleshooting, with API keys redacted, and are not sent to the developer.
- Dictionary (optional): When the dictionary tool is enabled and you search for a definition (for example "define serendipity"), the word you look up is sent to the Free Dictionary API (api.dictionaryapi.dev) to fetch its definition. No API key or other personal data is included.
- Extensions (optional): Books, Movies & TV, Games, and GitHub are off until you turn them on. When you search with an extension's alias, the text you type after it is sent, when you pause typing or submit, to Open Library (openlibrary.org) for books, Cinemeta (v3-cinemeta.strem.io) for movies and TV, Steam (store.steampowered.com) for games, or GitHub (api.github.com) for repositories. Details and images of the results are loaded from these services and the image hosts they use. No API key or other personal data is included, but like any web request, they receive your IP address.
- Weather (optional): When you look up the weather, the location name you type or save is sent to Open-Meteo (geocoding-api.open-meteo.com and api.open-meteo.com) to find the place and fetch its forecast. If you add a Weather widget, Quick Search also fetches the forecast for its location about every hour in the background, and when you open the app. The Google Play version never uses your device's location for this. No API key or other personal data is included.
- World clock: City times are calculated on your device; no network request is made.
- Quick Answer with Wikipedia: Wikipedia is the Quick Answer source unless you set up an AI provider, and you can choose between them in settings. When you ask for a Quick Answer from Wikipedia, your query is sent to Wikipedia (wikipedia.org), in your device's language and then in English if nothing is found, to fetch an article summary. No API key is needed. The request identifies Quick Search only by app name, version, and project URL, and like any web request, Wikipedia receives your IP address.
- Quick Answer web search (optional): If you add a Tavily or Keenable API key, your Quick Answer or Place Finder query may be sent to the provider you use, Tavily (api.tavily.com) or Keenable (api.keenable.ai), to fetch web results for the answer. Only one provider is used per search. Keenable logs search requests (query, results, IP address, user agent) under its default policy.
- Device status (At a Glance): Battery charging state, free storage, Do Not Disturb, airplane mode, hotspot, flashlight, and whether your Wi-Fi network needs a sign-in page. This is read on-device only to show At a Glance items and is not stored or shared.
- Home widgets: If you add other apps' widgets to the Home widget panel, those widgets are provided and run by their own apps under their policies.
- Settings export and auto-backup (optional): When you export a backup, Quick Search writes the items you select (such as settings, pinned items, notes, bookmarks, reminders, and optionally API keys and AI personal context) to a file in your Downloads folder. If you schedule auto-backups, the items you choose are written on that schedule to a folder you pick, and older auto-backup files there are deleted to keep the number you set. If that folder is synced by a cloud storage app, its files are handled under that app's policy. Backup files are not encrypted, so keep them private.
- Network calls: Other web searches you launch (Google, Maps, Play, Reddit, YouTube, Amazon, ChatGPT/Perplexity/Grok links, custom search engines, etc.) are opened in the matching app, the in-app browser, or your default browser, as you choose in settings, and handled under those providers' policies.
- In-app browser (optional): The in-app browser shows pages in a drawer or full screen using Android System WebView. Pages load directly from the websites you visit, which handle your visit under their own policies. Like a regular browser, it keeps cookies, sign-ins, site storage, and a page cache on your device so sites keep you signed in. Quick Search does not keep a history of the pages you visit, and none of this is sent to the developer. Ad blocking checks each request against a list of ad and tracker domains that ships with the app, entirely on your device; the sites where you allow ads are saved locally. Downloads are handed to your default browser. If the in-app browser can't be shown, links open in Android Custom Tabs, provided by your browser app under its own policy.

## GitHub and F-Droid versions only
The features and permissions in this section are not in the Google Play version, which does not request Android location permissions. Everything else in this policy also applies to these versions.

- Internet speed test (optional): When you run a speed test, Quick Search connects to Measurement Lab (M-Lab, measurementlab.net) to find a nearby test server, then exchanges random test data with that server to measure your download speed, upload speed, and latency. M-Lab publishes your IP address, results and [approximate location inferred from your IP address](https://www.measurementlab.net/kb/mlab-annotations-explained/) as open data under its [privacy policy](https://www.measurementlab.net/privacy/). Quick Search asks you to agree before the first test, and tests run only when you start them. Your searches and other personal data are not included.
- Location (optional): Used only after you allow it, and only for:
  - Weather: If you choose Current Location, your position is looked up when you check the weather or, with a Weather widget set to Current Location, when you open Quick Search. Coordinates rounded to about 1 km are sent to Open-Meteo to fetch the forecast. Your position is also passed to your device's geocoding service, often provided by Google, to find the name of the town, under that service's privacy policy.
    The Weather widget's background updates send the last known coordinates, rounded the same way, and the latest forecast and its place are kept on your device.
  - AI questions: If you turn on Send Current Location in AI settings (off by default), your coordinates and town name are sent with your AI questions to the AI provider that answers them, or to each provider when you ask multiple models at once. `@help` questions, notification summaries, custom AI tools, and scheduled Custom Info items do not include your location.
  - Place Finder: If you have allowed location access and "Use current location for results" is on under Place Finder in Tools settings (on by default), your coordinates and town name are sent with your Place Finder searches to your AI provider to find the closest match. If Tavily or Keenable is used for the web search, it receives your town name but not your coordinates.
  - Websites: If a website you open in the in-app browser asks for your location, Quick Search asks you first. If you allow it, your location is shared with that website, which handles it under its own policy. The websites you allow are remembered on your device.
  For AI questions and Place Finder, coordinates are as precise as the location access you allow (approximate or precise) and are not rounded to 1 km. The town name comes from your device's geocoding service, as for weather.
  Quick Search does not read your device's location in the background, keep a history of it, or send it to the developer.
  If you choose to share a diagnostic log, it can include location sent with recent AI requests.
  To stop sending your location with AI questions, turn off Send Current Location in AI settings. To stop sending it with Place Finder searches, turn off "Use current location for results" under Place Finder in Tools settings. To stop all location use, revoke location access in Android settings.
- Install apps (optional): Used to open Android's installer when you tap an APK file in search results and, in the GitHub version, to install an update you download. Android always asks you to confirm.
- Full-screen alerts: Used only to show ringing reminders over a locked or idle screen.
- Exact alarms: On Android 13 and later, these versions can schedule exact reminders without asking you to allow it in Android settings.
- Updates from GitHub (GitHub version only): The app checks GitHub (api.github.com) for a new release every few hours while you use it, and downloads an update from GitHub only when you tap Update. These requests contain no personal details, but like any web request, GitHub receives your IP address. This is on by default; turn off “Check for updates” in settings to stop it.

## How we use data
- Provide search results for apps, contacts, calendar events, files, notes, settings, and shortcuts.
- Show notification dots, notification history, At a Glance items, media controls, and reminders; lock apps; and run the gestures, floating button, and SpeedBump when you enable those features.
- Maintain your preferences (pinned/hidden items, nicknames, filters, widget look, shortcuts).
- Show websites you open in the in-app browser and block ads on them, unless you allow ads for a site.
- Generate AI answers through the provider you choose, summarize your notifications when you ask, and fetch Wikipedia summaries, extension results, weather, dictionary definitions, and currency rates, when you request them.
- On GitHub and F-Droid, measure your internet speed when you run a speed test.
- Launch external search providers you pick; those providers receive the query you submit.

## Data sharing and transfers
- We do not sell data, run ads, or use third-party analytics. No backend operated by the developer receives your data.
- AI requests are sent directly from your device to the AI provider whose API key you added (over HTTPS), and to Tavily or Keenable if you added one of their keys. These requests never pass through a developer server. How the provider, Tavily, or Keenable handles that data is governed by their own privacy policies and terms, which you should review before adding a key.
- Web suggestions, when enabled, send your typed text to Google.
- Notification summaries send your current notifications to the AI provider you chose, only when you ask for one.
- Extension searches send your search text to Open Library, Cinemeta, Steam, or GitHub.
- Weather lookups and Weather widgets send the location name you enter to Open-Meteo, and dictionary lookups send the word to the Free Dictionary API.
- Quick Answers from Wikipedia send your query to Wikipedia.
- On GitHub and F-Droid, speed tests share your IP address and test results with M-Lab, which publishes them along with an estimate of your location based on your IP address.
- Queries you open with other search engines, and pages you open in the in-app browser, are sent to those websites at your direction.
- Notification actions and replies you send from At a Glance go to the app that posted the notification.
- Diagnostic logs (optional): Quick Search never sends logs automatically. If you choose to share a log from the app, for example to report a bug, it is shared through the app you pick, such as your email app. The log includes your device model, Android version, app version, memory details, the time, and Quick Search's own recent log output, which can include details of recent AI requests (with API keys redacted). Review the log before sending if you're concerned about its contents.
- The app also makes these requests, which do not include your name, contacts, or other personal details:
  - Daily currency exchange rates for the currency converter, from the open currency-api dataset (served from cdn.jsdelivr.net, with latest.currency-api.pages.dev as a mirror) and, as a last fallback, the European Central Bank (ecb.europa.eu).
  - Website icons from Google (google.com/s2/favicons) when you add a custom search engine, which sends that site's domain.
  - When you save or import a bookmark without an icon, Quick Search can request the site’s home page and icons over HTTPS. These requests disclose your IP address to the site. They do not send the saved page path, query parameters or fragment. HTTP bookmarks skip automatic icon downloads.
  - Google Play's in-app review and in-app update services in the Google Play version.

## Storage and retention
- Preferences, notes, reminders, notification history, in-app browser cookies and site data, and caches are stored locally on your device. API keys and AI personal context are stored encrypted when the device supports it.
- If you have Android backup enabled, your Quick Search data, such as settings, pinned and hidden items, notes, bookmarks, and reminders, may be included in Android's device backup to your Google account or in a transfer to a new device. Encrypted API keys and personal context, search history, notification history, and app usage and launch history are excluded.
- App, contact, calendar, and file data are refreshed from the device as needed. Clearing the app's data or uninstalling removes locally stored preferences, notes, reminders, notification history, in-app browser data, and caches. You can also reload search data with Refresh Data in settings.

## Permissions
- Usage Access (optional): Used to show your screen time and app usage, and to help sort apps by usage. App search and suggestions work without it.
- QUERY_ALL_PACKAGES: Declared to show installed apps in search results and the launcher grid.
- Access hidden profiles: Used to show apps in Android Private Space, when you use it.
- Contacts (optional): Needed to search and act on your contacts.
- Microphone (optional): Used only for voice typing in the search bar and with the floating voice typing icon, as described above. Without it, voice typing in the search bar opens your device's voice input screen instead.
- Phone calls (optional): Lets Quick Search place a call directly when you tap call on a contact. Without it, calls open in your dialer instead.
- Answer phone calls (optional): Used only to end an ongoing call when you tap hang up in At a Glance. Without it, the call screen opens instead.
- Calendar (optional): Needed to search and show your calendar events. Read-only.
- Storage/Media and All files access (optional): Needed to search file names across your device storage, show thumbnails and previews, and read files you choose to convert. File contents are not searched or indexed. On older Android versions, storage write access is used to save converted files, exported backups and the feature list to Downloads. Scheduled auto-backups only write to the folder you pick through Android's folder picker.
- Notification access (optional): Used for notification dots, notification history, At a Glance, media controls, and notification summaries, as described above. You grant it in Android settings and can revoke it at any time.
- Accessibility service (optional): Used only for the double-tap lock gesture, edge swipe, floating button, floating voice typing icon, notch gestures, and SpeedBump and App Lock outside Quick Search, as described above. In the Google Play version, you must explicitly agree before Quick Search opens Android's Accessibility settings. The GitHub and F-Droid versions can open those settings directly. You can disable the service at any time in Android settings.
- Notifications (optional): Used to show reminders, pinned shortcuts and notes, and file conversion results. GitHub and F-Droid also show conversion progress in a notification.
- Alarms and reminders: Exact alarm scheduling and starting at boot are used only to deliver reminders and scheduled Custom Info on time and to reschedule them after a restart. Set alarm lets the alarm tool hand an alarm or timer to your clock app.
- Expand status bar: Used to open the notification shade when you use the configured gesture.
- Request app uninstall: Used to open Android's uninstall dialog when you choose to uninstall an app. Android always asks you to confirm.
- Biometric: Used through Android's system prompt for app lock, as described above.
- Vibration: Used for haptic feedback.
- Network: Used for web suggestions, AI features, Wikipedia answers, the in-app browser, extensions, weather and dictionary lookups, internet speed tests (GitHub and F-Droid only), currency rates, website icons, and external searches, as described above.
- Local network / Nearby devices (optional, Android 17 and later): Used only to open pages on your local network in the in-app browser and to reach an AI provider you run on a local server. Quick Search asks for it only when you use one of these.
- Network and Wi-Fi state: Used only for At a Glance items that show Wi-Fi sign-in and hotspot status.

## Security
- Quick Search uses HTTPS for built-in online lookups and built-in AI providers, and secure WebSockets for speed-test measurements on GitHub and F-Droid. A website, bookmark or custom search engine you open over HTTP can expose the address and any search terms in it to others on your network. Use HTTPS links whenever possible.
- API keys are encrypted using Android Keystore and excluded from Android device backups. They are included in a Quick Search backup file only if you select them. No backend operated by the developer stores your data.

## Your choices
- Turn off web suggestions in settings to stop sending typed text to Google.
- Do not add an AI provider API key if you do not want queries sent to AI providers; remove keys and personal context in settings to stop further use.
- On GitHub and F-Droid, don't run the internet speed test, or turn it off in Tools settings, if you do not want M-Lab to publish your IP address, inferred location and results.
- Set “Open results in” to your default browser in Search Engine settings to open web results there instead of the in-app browser.
- Clear or turn off search history in settings.
- Don't grant, or revoke, Usage Access to keep app usage data inaccessible.
- Turn off or decline Contacts, Phone, Microphone, Calendar, and Storage permissions to keep those data types inaccessible.
- Don't grant, or revoke, Quick Search's notification access in Android settings to stop notification dots, notification history, and notification-based At a Glance items. You can also hide apps from notification history or clear it in settings.
- Turn off notification summaries, or choose which apps they include, in Tools settings.
- Turn off extensions in Tools settings to stop sending searches to their services.
- Turn off At a Glance items, Custom Info, reminders, or scheduled auto-backups you don't want.
- Choose “Not now” when asked about Accessibility access, or turn off “Quick Search” in Android's Accessibility settings, to keep the features that depend on it inactive.
- Clear app data or uninstall to remove local preferences, notes, and caches; use in-app options to edit pinned/hidden items.

## Children
Quick Search is not directed to children under 13 and should not be used by them.

## Changes
We may update this policy. Material changes will be reflected by updating the “Last updated” date above.

## Contact
Questions? Contact us at tejakarlapudi.apps@gmail.com.
