# Quick Search - Complete Feature Documentation

Everything Quick Search can do, grouped by what you want to do. Tips for features that are easy to miss are marked **Tip**.

Quick Search is open source. If something isn't covered here, the source code is at [github.com/teja2495/quick-search](https://github.com/teja2495/quick-search).

**Version**: 5.8 (Updated January 1, 2027)

### Search

- **App Search** - Find and launch apps instantly. Apps also match typos, initials (e.g. `yt` for YouTube), and nicknames you add. Your app folders, from Home and from All Apps, appear in the results too when you search their name.
- **App Shortcuts Search** - Find and launch app shortcuts instantly.
- **Contact Search** - Find contacts by name or phone number and act on them right away: call, SMS, Google Meet (voice/video call), or WhatsApp, Telegram, and Signal (chat, voice/video call).
    - **Tip:** Long-press the call or message button on a contact card to replace it with any action.
    - **Tip:** Open a contact and long-press any action (e.g. WhatsApp call) to add it to your home screen or give it a trigger.
    - **Tip:** Tap the contact photo to edit the contact in your contacts app.
- **File Search** - Search files and folders on your device. Search a file extension (e.g. `.pdf`) to see all files of that type.
- **Calendar Events Search** - Search your calendar events.
- **Reminders** - Create and search reminders directly from the search bar, e.g. `Laundry in 2 hrs`. Reminders can repeat: type a phrase like `every Friday`, `daily`, or `every 2 weeks`, or use the repeat button in the reminder form. Turn on **Play Ringtone** in the form to get a full-screen alert that plays your ringtone when the reminder is due, with **Snooze** and **Dismiss** buttons. Marking a repeating reminder done moves it to its next occurrence.
- **Notes** - Write notes and search them from the search bar. Quick Note is also available in the Widgets Panel. Search `Create Notification Note` to write a note that stays in your notification panel.
- **Notification History** - Search notifications you've received, or open the full Notification History screen, where you can filter by app, hide an app's notifications, or clear them all. Only notifications received after you grant notification access are saved.
- **Bookmarks** - Save any website or link as a bookmark and find it from search. You can also import your Chrome desktop bookmarks from an exported HTML file.
- **Device Settings Search** - Jump straight to specific device settings, even with small spelling mistakes.
- **App Settings Search** - Find any Quick Search setting by searching for it.
- **Screen Time** - Search `screen time` to see today's phone usage. Long-press an app to see its screen time.
- **Open URLs** - Paste or type a URL to open it in the browser of your choice.
- **Send Text to Quick Search** - Choose Quick Search from the text-selection menu or share sheet to search the selected text.
- **Smart Ranking** - Results are ranked by how well they match, and items you open recently rank higher (switch to most opened in Search Results settings). Turn **Fuzzy Search** on or off to control whether typos still find results.
- **Top Matches** - Show the best results of every type, including apps, in one list. Choose how many appear (up to 20), which categories are included, and their priority.
- **Search History** - Save your recent queries, opened items, and AI answers. Choose how many appear before the list expands (up to 15). Swipe the expanded list to switch between **recent queries** and **recently opened results**. **Tip:** Long-press a history item to remove it.

---

### Internet & AI Search

- **Search Engines** - Type a query, then tap any search engine card to search there. Turn engines on or off, reorder them, and choose a style:
    - **Inline**: Search engines scroll with the results.
    - **Compact**: Search engines stay in one or two rows above the keyboard.
- **Supported Search Engines** (32): Quick Answer, Google, ChatGPT, Gemini, Perplexity, Grok, Google Maps, Waze, Google Drive, Google Photos, Google Play, Google Translate, Kagi, Kagi Assistant, Muse, YouTube, YouTube Music, Spotify, Reddit, Amazon, X (Twitter), Facebook Marketplace, Bing, DuckDuckGo, Brave, Startpage, You.com, AI Mode, Claude, Wikipedia, F-Droid, Truecaller. Waze, Kagi Assistant, and Muse require their apps.
- **Browsers as Search Engines** - Installed browsers automatically appear as search engines.
- **Custom Search Engines** - Add any site using a URL with a `{{query}}` placeholder. The name and icon are filled in automatically, and you can choose which browser opens it.
- **Amazon Region** - Choose your Amazon domain. Once set, Amazon searches open in the Amazon app.
- **Open in App or Browser** - Results open in the search engine's app when you have it, otherwise in the **In-App Browser** or your **Default Browser**. Change both in Search Engine settings. **Tip:** Long-press a search engine to open a search the other way just once.
- **In-App Browser** - Open links inside Quick Search. From its menu, open the page in another browser, copy or share the link, turn on **Block Ads**, or switch to **Desktop Mode**. When a website asks for your location, you can choose to allow it (not available in the Google Play build).
- **In-App Browser Style** - Open web pages in a **Drawer** or in **Full Screen**. Change it in More Options. **Block Ads** and **Desktop Mode** from the menu above are for the drawer.
- **YouTube Alternatives** - YouTube searches open YouTube links, so they open in LibreTube, NewPipe, or another client set to open YouTube links in Android's App Info.
- **Web Search Suggestions** - Suggestions appear as you type. Turn them off or choose how many (1–5) appear.
- **Quick Answer** (previously AI Search) - Get answers directly in Quick Search. Choose the **Source** under Quick Answer in Search Engine settings:
    - **Wikipedia**: Free article summaries, with no API key needed.
    - **AI Provider**: AI answers with your own API key, including follow-up questions.
    - Use the buttons below an answer to read it aloud, copy it, or share it.
    - **Tip:** With an AI provider set up, long-press the Quick Answer button and choose **Search with Multiple Models** to compare answers side by side.
    - **Tip:** Tap the "Powered by" text in an AI answer to quickly switch models.
    - **Tip:** Tap emails, phone numbers, or links in an answer to email, call, or open them.
- **AI Providers** - Add API keys for Gemini, OpenAI, Claude, Groq, Meta AI, OpenCode, OpenRouter, or Perplexity, and switch models anytime. Tap **Get Free API Key** for a step-by-step Gemini guide.
- **Custom AI Providers** - Connect any OpenAI-compatible API, including self-hosted ones, with its base URL, API key, and model. Advanced users can supply a custom JSON payload.
- **Grounding & Web Search** - Let Gemini use Google Search for up-to-date answers, or add a Tavily or Keenable API key to give other models web access. Choose whether to search only when needed or every time.
- **Personal Context** - Add details about yourself so answers are more relevant. Stored only on your device.
- **Send Current Location** - Share your location with the AI when you ask a question, so answers can be local. Turn it on in AI settings (not available in the Google Play build).
- **Ask for Help** - Type `@help` followed by a question to get answers about Quick Search features and settings.

---

### Tools

Type into the search bar to use these. Turn any tool on or off in Tools & Extensions settings.

- **Calculator** - Type a math expression to see the result instantly.
- **Unit Converter** - Convert units, e.g. `5 lbs in kgs`. Covers length, mass, temperature, area, volume, time, speed, data, energy, power, pressure, angle, and frequency.
- **Date & Time Calculator** - Calculate dates and times in plain language, e.g. `in 3 months`, `March 5 to March 20`, `3 hours after 5pm`, or `9am to 5pm`. Tap the row in Tools & Extensions settings for more examples.
- **Currency Converter** - Convert at the current exchange rate, e.g. `100 USD to EUR`.
- **Weather** - Search `Weather in New York City` for current conditions, highs and lows, chance of rain, an hourly outlook, weather alerts, and the next few days. In the Weather tool's settings, use your **Current Location** (not available in the Google Play build) or set a place.
- **World Clock** - Search a city name to see its current time.
- **Internet Speed Test** - Search `speed test` and tap **Check Internet Speed** to measure your download speed, upload speed, and latency. The test is run by Measurement Lab (M-Lab), which publishes your IP address and results as open data, so you're asked to agree before the first test. It can use several hundred MB of data.
- **Place Finder** - Type the alias `plc` and a place's name to get its address, rating, today's hours, and phone number with AI, with buttons to call it, get directions, or open its website. Needs an AI provider API key and a model that can search the web.
- **Notification Summary** - Search `summarize notifications`, or type the alias `nsm` and a space, to get an AI summary of your current notifications. Choose which apps to include in the tool's settings. Your notifications are sent to your AI provider, so it needs an API key, along with notification access.
- **Dictionary** - Search `define serendipity` or `serendipity meaning`.
- **Color Visualizer** - Preview a color from its hex code (`#FF0000`) or RGB value (`rgb(255, 0, 0)`).
- **Alarms, Timers & Reminders** - Type a time or duration, e.g. `2:45pm` or `15 min`, and buttons above the keyboard let you set an alarm, start a timer, or create a reminder. Durations also work with full words in your language, e.g. `10 minutos`. With TickTick installed, you can also add it as a TickTick task.
- **Call a Number** - Type a phone number and tap the call button above the keyboard.
- **Save a Number** - Type a phone number and tap **New Contact** above the keyboard to add it in your contacts app with the number already filled in.
- **WhatsApp Any Number** - Type a phone number and tap the **WhatsApp** button above the keyboard to open a chat without saving the number. Numbers without a country code are treated as local. Requires WhatsApp.
- **Custom AI Tools** - Create your own AI tools with a custom system prompt. Add `{time}` to include the current time.
- **Extensions** - Search online catalogs from the search bar. Each one is off by default: turn it on in Tools & Extensions settings and give it an alias, then type the alias and what you're looking for.
    - **Books**: Cover, rating, and description from Open Library.
    - **Movies & TV**: Poster, IMDb rating, and description.
    - **Games**: Cover, rating, and description of PC games on Steam.
    - **GitHub**: A repository's stars and description.
- **Automation Actions** (previously Tasker Integration) - Trigger Tasker or MacroDroid from Quick Search with aliases; your query is sent along as an extra. You can also add Tasker tasks from the App Shortcuts page.
- **Copy Results** - Long-press a Quick Answer, calculator, or other tool result to copy it.

No API key is needed for the weather, world clock, currency, and dictionary tools, for extensions, or for Quick Answer with Wikipedia. AI answers, Place Finder, Notification Summary, Custom AI Tools, Custom Info, and `@help` need an AI provider.

---

### Work Faster

- **Section Aliases** - Type an alias to search only one section, such as apps, contacts, files, or device settings (contacts and files also get a deeper search). Type just the alias to see recent items, or upcoming events for calendar.
- **Search Engine Aliases** - Type an engine's alias to search it, e.g. `ggl` for Google.
- **Tool Aliases** - Switch the search bar into a tool's mode, e.g. `wtr` for weather.
- **Aliases After Your Query** - Aliases also work at the end of a query, so you can switch without retyping. Turn this off, or choose whether a space is needed, in Search Engine settings.
- **Multiple Aliases** - Give the same section, search engine, or tool more than one alias. File types can have their own aliases too.
- **Triggers** - Add trigger phrases to a result from its long-press menu. Type a trigger and press space to open that result instantly.
- **Nicknames** - Give apps, app shortcuts, contacts, files, and device settings custom names to search by. Manage all nicknames and triggers in Search Results settings.
- **Search Filter** - Tap the search icon in the search bar to limit your search to one type of result.
- **Open Top Result** - Enter opens the top result; turn this off to make Enter search your default engine. Hide the top result marker if you don't need it.
- **Automatically Open Top Result** - Open the top result shortly after you stop typing. Set the delay from 0.5 to 3 seconds (1 second by default). Limit it to voice searches or app results, or turn on **Search in default search engine** to search there when nothing is found.
- **Number Pad** - When you type numbers, tap **Number Keyboard** to use the built-in number pad with calculator buttons. Tap **ABC** to go back.
- **Physical Keyboard Shortcuts** - Navigate results, open items, and perform actions with a physical keyboard.
- **Voice Search** - Tap the mic to speak your search right in the search bar. Optionally use English for voice search when the app is in another language.
- **Voice Typing** - Turn on **Use TinyASR for Voice Typing** in More Options to turn speech into text with TinyASR, Telegram's lightweight model that runs on your device. Choose your languages to download their models. Turn on **Show system-wide floating icon** to get a mic that appears whenever you type in any app (Android 13 or later, requires accessibility access). Not available in the F-Droid build.

---

### Long-Press Actions

Long-press most results for quick actions.

- **Pin to Home** - Pin apps, app shortcuts, contacts, files, and device settings.
- **Pin to Notification Panel** - Pin a result to the notification panel, grouped with other items or in its own notification.
- **Add to Home Screen** - Add apps, app shortcuts, contacts, files, and device settings to your home screen as shortcuts.
- **Exclude** - Hide contacts, app shortcuts, files, and device settings from results. Bring them back from **Hidden Items** in Search Results settings.
- **App Actions** - Open App Info, uninstall, hide, open in Google Play, open in split screen, or change the app's icon (with an icon pack).
- **App Shortcut Icons** - Set a custom icon for an app shortcut from your icon packs or an image file.
- **File Actions** - Share a file, open its folder, exclude all files with that extension, or view its details.
- **Convert Files** - Long-press a file and tap **Convert** to save a copy in another format to your downloads. Images convert to PDF, JPG, PNG, or WEBP; PDFs to JPG or PNG; text, Markdown, HTML, and Word (`.docx`) files to PDF; videos to MP4 or M4A; and audio to M4A or WAV. Everything happens on your device, and it can continue in the background.
- **Reduce File Size** - Long-press an image, PDF, video, audio file, or Office document with pictures and tap **Reduce Size** to save a smaller copy. Pages of a reduced PDF become images, so their text can't be selected.
- **Copy Note** - Copy a note's text.

---

### Home & App Drawer

- **App Suggestions** - When the search bar is empty, suggested apps appear. Swipe the row to switch between **New & Updated**, **Pinned**, and **Most Used**, or choose which tabs show. With **App Suggestions Source** in More Options, rank Recents and Most Used by all the apps you use on your phone (**System**, requires usage access) or only those opened from Quick Search.
- **Pinned Items** - Drag pinned items to reorder them, or long-press and tap **Move Up** / **Move Down**. Tap a section header to collapse it. Reorder the sections, or turn on **Combine Pinned Sections** to show everything in one list.
- **Compact Pinned Contacts** - Show pinned contacts in a grid, like pinned apps, with optional labels.
- **Folders** - Drag one pinned app onto another to create a folder. Tap a folder to open it, rename it, change its color, or reorder its apps. Move a folder between Home and the Widgets Panel from its long-press menu.
- **All Apps** - Turn on **All Apps** in More Options to show a button below app suggestions. Sort by **Name**, **Category**, **APK Size**, **Install Date**, **Last Update**, **API Level**, or (with usage access) **Most Used** or **Least Used**, reverse the order, and search your apps.
- **All Apps Folders** - While sorted by **Name**, drag one app onto another to group them into a folder.
- **Uninstall Multiple Apps** - In All Apps, tap the delete button to select several apps and uninstall them together.
- **At a Glance** - An optional Home section that shows information when it matters:
    - Today's calendar events, upcoming reminders, and your next alarm (hide alarms from specific apps)
    - Running timers and stopwatches, and media controls
    - Ongoing calls, missed calls, and contact birthdays or anniversaries
    - OTP codes, ready to copy
    - Ongoing notifications such as rides, deliveries, downloads, and turn-by-turn navigation
    - Live workouts from Google Health and Samsung Health
    - Weather conditions and alerts from your weather app
    - Low battery, charging status, and low storage
    - Do Not Disturb, airplane mode, hotspot, flashlight, and Wi-Fi sign-in
    - **App Notifications**: notifications from apps or keywords you choose stay until you dismiss them
    - **Custom Info**: AI answers to your own prompts at times you choose
- **Calendar on Home** - All-day events stay all day; timed events appear shortly before they start. Tap **More Events** to see all of today's events.

---

### Gestures

- **Swipe Left/Right** - By default, swipe right opens the Widgets Panel and swipe left opens Settings. Assign any action, search engine, or tool instead, or turn it off.
- **Swipe Up/Down** - Assign an action, search engine, or tool. Swipe down can also open notifications or Quick Settings. When Quick Search is your launcher, swipe up opens All Apps and swipe down opens notifications by default.
- **Two-Finger Swipe Up/Down** - Run an action, search engine, or tool.
- **Double Tap** - Run an action, search engine, or tool, or lock your screen.
- **Notch Gestures** - Single tap, double tap, or long press the notch or camera cutout to open anything you choose.
- **App Icon & Folder Swipes** - Swipe up or down on an app icon or folder to open any item you choose.
- **Keyboard Gestures** - Choose which swipes open and close the keyboard.
- **Home Long-Press Menu** - When Quick Search is your launcher, long-press an empty area on Home to change your wallpaper, add a widget, or open Gesture settings or Settings.

---

### Widgets

- **Widgets Panel** - A side panel for your home-screen widgets and Quick Note. Works without setting Quick Search as your launcher. Lock the layout to avoid moving widgets by accident. **Tip:** Drag the Quick Note header to reorder it.
- **Widgets Panel Pages** - Spread widgets across pages and swipe up or down between them. Drag a widget to the top or bottom edge to move it to another page, or drop it on **New Page**. Reorder pages from the more options button.
- **Widget Stacks** - Long-press a widget in the panel and tap **+** to stack widgets in the same spot.
- **Widgets on Home** - Long-press a panel widget to pin it to Home, or long-press an empty area on Home and choose **Widgets**. Long-press a Home widget to move, resize, or remove it.
- **Search Widget** - Tap to open Quick Search, with a mic button and up to 2 custom buttons. The mic can open another assistant, such as Gemini, Perplexity, or Bixby. Customize the color and transparency of the **Outer Layer** around the search bar.
- **Custom Buttons Widget** - Buttons for apps, app shortcuts, contacts, files, device settings, notes, folders, and media controls.
- **Calendar Widget** - A month calendar with your events. Move between months, add a new event, and choose which calendar app it opens.
- **Reminders Widget** - Your upcoming reminders, with an adjustable date range and a button to add a new one.
- **Note Widget** - Show one note, or pick several to show them as a scrolling list. Tap a note to open it.
- **Countdown Widget** - Count down to, or up from, any date in days, weeks, months, years, a detailed format, or a progress bar.
- **World Clock Widget** - The current time in multiple cities, with custom names and a tap action.
- **Weather Widget** - Current conditions and an hourly forecast for a place you set, or your current location (not available in the Google Play build), in Celsius or Fahrenheit.
- **Media Controls Widget** - The current track and album art, with playback controls. Requires notification access.
- **Screen Time Widget** - Today's total screen time and your most used apps. Requires usage access.
- **At a Glance Widget** - At a Glance on any launcher.
- **Widget Styling** - Customize layouts, theme, background, text, icon, and border colors, corner radius, padding, icon size, folder icon color, and custom button icons.

---

### Ways to Open Quick Search

- **Set as Launcher** - Make Quick Search your home screen. This also adds App Lock, Android Private Space support, and more app shortcuts from the system.
- **Default Assistant** - Replace Google Assistant or Gemini with Quick Search. Turn on **Assistant Voice Mode** to start with voice typing.
- **Overlay Mode** - Show the search bar over the app you're using, with the app blurred behind it. Adjust its transparency, border color, and thickness in Appearance settings.
- **Home Screen Widget** - Add the search widget from settings.
- **Quick Settings Tile** - Add a Quick Search tile to Quick Settings.
- **Edge Swipe** - Open Quick Search from any app with a handle on the screen edge. Choose **Tap**, **Double Tap**, or **Slide** in Gestures settings.
- **Floating Button** - Tap a floating button anywhere.
- **App Icon Shortcuts** - Long-press the Quick Search icon to start **Voice Search** or open **Manage Apps**, **Widgets**, or **Notification History**.

---

### Appearance

- **Theme** - Light, Dark, or System, with the Default or Colorful theme. Colorful has palettes such as Rose, Sunset, Amber, Forest, Teal, Aurora, Indigo, Lavender, Mocha, and Slate, with adjustable intensity.
- **AMOLED / True Black** - A true-black background in dark mode.
- **Material You & Accent Color** - Use your device's colors, pick a custom accent, take it from your wallpaper, or turn accents off.
- **Background** - Use your wallpaper or any image, with adjustable transparency and blur.
- **Compact Layout** - A card-less design that fits more on screen, with optional section titles.
- **One-Handed Mode** - Show the most relevant items at the bottom, within easy reach.
- **Bottom Search Bar** - Move the search bar to the bottom.
- **Search Bar Style** - Customize border, background color, transparency, blur, and corner radius. Choose which buttons (mic, settings) show, and turn rotating hints on or off. **Tip:** Long-press the settings icon to open device settings.
- **Font** - Choose small, medium, or big text, and optionally your device's system font.
- **Home Text Colors** - Customize app label and section title colors.
- **Result Cards** - Customize card borders, including the overlay card.
- **App Icons** - Choose apps per row (separately for the All Apps drawer), icon size, corner radius (up to circular), labels, full app names, and themed icons. Apply an icon pack, or change a single app's icon.
- **Notification Dots** - Show dots or counts on app icons.
- **Pinned App Shortcuts in App Grid** - Show pinned shortcuts alongside apps.
- **Launcher Icon** - Choose a different icon for Quick Search.
- **Show Status Bar** - Show or hide Android's status bar.

---

### Privacy & Focus

- **App Lock** - Lock apps with biometrics from their long-press menu when Quick Search is your launcher. If biometrics fail, long-press the unlock button for 4 seconds for other options, such as PIN. Turn on **Extend App Lock** to also lock apps opened outside Quick Search.
- **SpeedBump** - Add a short delay before an app opens to break habitual opening, including from other launchers. Pause it for 10 minutes at a time, up to 3 times per day for each app.
- **Hide Apps** - Hide apps from suggestions and results.
- **Private Space** - Supports Android Private Space.
- **No Tracking** - No ads, analytics, or tracking. Your data stays on your device unless you use online features such as Quick Answer, web suggestions, or weather.

---

### Search Result Settings

- **Search Sections** - Turn sections on or off, set their aliases, and tap one to open its own settings.
- **Apps** - See all installed apps, with details such as package name, version, and SDK levels, and show non-launchable apps.
- **App Shortcuts** - Browse shortcuts grouped by app, turn individual ones off, and add new ones: shortcuts apps provide (e.g. Google Drive files), saved searches or URLs for any engine or browser, deep links to a screen inside an app, or an app's activities.
- **Calls & Texts** - Tap a number to call it directly, choose the two contact card buttons, and choose default calling and messaging apps (Google Meet, WhatsApp, WhatsApp Business, Telegram, Signal).
- **Files & Folders** - Choose searchable file types, include or exclude folders, show system and hidden files, show folders, manage excluded extensions, and preview PDFs and images.
- **Calendar** - Create custom events (they don't sync to your device calendar), choose which app opens events, and hide past events.
- **Reminders & Notes** - Hide past reminders, or turn off Quick Note.
- **App Result Rows** - Show one or two rows of apps in results.
- **Refresh Data** - Refresh apps, contacts, and files manually.

---

### Other Settings

- **Open Keyboard** - Turn off automatic keyboard opening, useful if you mainly use pinned items. When the keyboard is closed, tap **Open Keyboard** to reopen it, or hide that button.
- **Recent Apps Before Typing** - See your recent apps when the keyboard opens, before you start typing. To change this in More Options, set Quick Search as your launcher and turn off **Open Keyboard**.
- **Clear Query** - Your last query clears when you reopen the app; turn this off to keep it.
- **Auto-Close** - Close Quick Search after you open something.
- **Show in Recents** - Show Quick Search in recent apps.
- **Language** - Use Quick Search in Arabic, Bengali, Chinese (Simplified), Dutch, English, French, German, Greek, Hindi, Indonesian, Italian, Japanese, Korean, Polish, Portuguese (Brazil), Russian, Spanish, Tamil, Telugu, Thai, Turkish, Ukrainian, Urdu, or Vietnamese, separately from your device language.
- **Permissions** - See the status of every permission and grant it in one place. If you skip one, only the features that need it are turned off. Allow background usage so Quick Search starts faster.
- **Backup & Restore** - Export or import your settings, e.g. when switching phones. Settings are also backed up through Android's backup system.
- **Auto-Backup** - In **Export Data**, tap **Schedule Auto-Backup** to back up to a folder daily, every 3 days, or weekly, keeping the latest 1, 3, or 5 backups.
- **Beta Features** - Tap the version number 5 times to unlock beta features. They aren't fully tested. Tap it 5 times again to turn them off.
- **Send Feedback** - Send feedback, bug reports, and feature requests to [tejakarlapudi.apps@gmail.com](mailto:tejakarlapudi.apps@gmail.com). **Tip:** Long-press the version number to send feedback with the crash log attached.
- **About** - Rate the app, view the [source code on GitHub](https://github.com/teja2495/quick-search), read release notes and this feature list, view open source licenses, see more apps from the developer, or tap the developer's name to get in touch.

### Google Play vs Other Builds (GitHub & F-Droid)

- **APK files** - Tapping an APK in file results opens the install prompt in non-Google Play builds. In the Google Play build, it opens the folder the APK is in.
- **Ringing reminders** - In non-Google Play builds, a reminder with **Play Ringtone** on can show a full-screen alert. In the Google Play build, it rings with a notification only.
- **Location** - In non-Google Play builds, weather can follow your **Current Location**, AI questions can include your location, and websites in the In-App Browser can ask for it. The Google Play build doesn't use your location, so you set a place for weather yourself.
- **Internet Speed Test** - Only available in non-Google Play builds.
- **Voice Typing with TinyASR** - Available in the Google Play and GitHub builds, but not on F-Droid.
- **Reducing video size** - Non-Google Play builds can reduce the size of videos. The Google Play build can reduce images, PDFs, audio files, and Office documents, but not videos.
- **Background file processing** - In non-Google Play builds, converting a file or reducing its size can continue in the background. In the Google Play build, keep Quick Search open until it finishes.
- **Accessibility permission** - The Google Play build shows an extra explanation before you turn on the accessibility service.

**Tip:** Each build is signed differently, so you can't update from one to another. To switch, export your settings, uninstall Quick Search, install the other build, and import your settings.

---

### Note from the Developer

Hello! Thank you for using Quick Search. I've been an Android enthusiast my whole life, and it's been awesome working on this app. It's completely free and has no ads. Quick Search needs a ton of permissions to unlock its full potential. That's why I kept it open source, so you can trust it. Your feedback shapes every update, so please keep it coming. And if you like the app, share it with the people around you and leave a 5-star review on the Play Store. That means a lot to me.

[Teja Karlapudi](https://teja2495.github.io/teja-karlapudi-links/)
