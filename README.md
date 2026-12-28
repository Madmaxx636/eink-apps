# E-ink Apps

Small Android apps for e-ink screens, black and white or colour, that work just as well on normal screens. They are
built to be comfortable from 3.5 inch up. No ads, no accounts, no tracking.

| App | What it does |
| --- | --- |
| **Ink Pad** | Word processor: headings, bold, italic, underline, strike, sizes, fonts, lists, checklists, tables, alignment, undo, find and replace. Folders, search across documents, backup. Opens and saves .docx and .odt, exports PDF, HTML and text. Can be locked with a PIN or password, or fingerprint or face. |
| **Weather** | Where you are or your saved cities: current conditions, warnings (US), hourly table and graph, daily rows that open a full day with every hour, rain radar and satellite pictures, air quality and pollen, a home screen widget and optional severe weather notifications. |
| **Clock** | Live clock (digital or analog), alarms that ring with snooze and can get louder gradually, bedtime reminder, several named timers with presets, stopwatch, world clock. |
| **Calculator** | Basic and scientific calculator with an editable sum, memory and history; tip, loan, discount and date tools; currency and unit converters. |
| **Calendar** | Month, week and agenda views over the calendars on the phone. Add, edit and search events. Home screen widget. |
| **Files** | File manager: Files, Recents and Storage tabs, favorites, sorting per folder, trash, batch rename, zip, search, text and picture viewer, SD cards, SMB, WebDAV and FTP shares, optional PIN or fingerprint lock. |

Each app is its own APK. Install the ones you want. Every one comes in two versions:

- **`Name-version-auto.apk`** looks at this repository's releases once a day when you open it, downloads a newer
  version, checks it against the release's SHA-256 list and installs it. Android asks you to allow it the first time;
  on Android 12 and later, later updates go in quietly after you leave the app. It can be switched off in Settings.
- **`Name-version.apk`** never updates itself and has no code or permissions for it.

Both are signed with the same key, so you can swap one for the other without losing anything.

Looking for an e-ink home screen? See [Minimal Launcher Proper](https://github.com/Madmaxx636/minimal-launcher-proper),
made for the same screens.

## E-ink and normal screens

Each app works out whether it is on an e-ink panel and asks you the first time it opens, so it never depends on a guess.
Settings can change it at any time.

Themes on normal screens: White, Black, follow the system, and **Natural**, where each app looks like the real object: a
legal pad, a wall calendar, a desk calculator, a wooden clock, a newspaper weather page, a manila folder.

On e-ink you get plain black and white, no animation, lists that turn pages (swipe up and down, or Prev and Next, or the
volume keys) instead of scrolling, and a screen flash every few pages to clear ghosting. On a normal screen you get the
same layout with themes and ordinary scrolling. Colour e-ink panels use the normal colours.

Every app has the same Settings: theme, text size, button style (round, box, underline or none), button
position (top or bottom), icons on buttons, compact or comfortable sizing, and how the page turner behaves. Each app can
also move its own controls, such as Clock's tabs.

## Privacy

In the plain versions, Ink Pad, Clock and Calendar have no network access at all. The auto-updating versions also contact
github.com to look for and download releases; nothing about you or your files is sent.

- **Weather** sends the coordinates of the cities you pick to open-meteo.com (forecast, air quality, pollen) and, for US
  cities, to api.weather.gov (warnings). The rain radar screen downloads a picture from radar.weather.gov in the US;
  elsewhere it downloads radar tiles from api.rainviewer.com and map tiles from tile.openstreetmap.org around the city,
  so those services can tell roughly where you are looking. Its satellite screen downloads one still picture from NOAA
  (cdn.star.nesdis.noaa.gov); the region is chosen on the phone, so no location is sent for that.
- **Your location** is optional. Weather asks for it only if you tap Use my location, reads it only while the app is
  open, rounds it to about a kilometre, and then sends it to the same forecast services as a saved city. To name the
  place it asks Android's geocoder, or OpenStreetMap (nominatim.openstreetmap.org) if the phone has none; that lookup
  can be switched off in Settings. Your location is not read in the background; the widget and notifications use the
  place last shown in the app.
- **Weather in the background**: only if you add the widget or turn on severe weather notifications, Weather checks
  the shown place about once an hour.
- **Other weather sources**: if you choose one, or open Compare sources, the same coordinates also go to
  api.met.no (MET Norway) or api.weather.gov, or to open-meteo.com for a particular model.
- **Calculator** contacts api.frankfurter.dev for European Central Bank exchange rates, only when the currency converter
  opens with no saved rates or when you tap Update rates. Nothing you type is sent.
- **Files** connects only to the network shares you add, and only when you open one. Their passwords are stored
  encrypted with a key held by Android. FTP, and WebDAV without HTTPS, send the password unencrypted.
- **Ink Pad** and **Files** can be locked. Only a salted, slow hash of the PIN or password is stored.

Permissions: Clock (notifications and full-screen alarms), Calendar (read and change calendars), Files (all-files
access, asked on first use, and internet for network shares), Ink Pad and Files (biometrics, only if you use
fingerprint or face unlock), Weather and Calculator (internet), Weather (location, only if you use it; notifications,
only if you turn them on; network state and running after restart, for the hourly check).

## Building

Needs JDK 21 and the Android SDK (platform 34, build-tools 34.0.0 or later).

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
JAVA_HOME=/path/to/jdk-21 ./gradlew assembleDebug
```

`assembleRelease` builds both versions of every app; `./release.sh` also names them and writes `SHA256SUMS` the way the
updater expects.

Tests: `./gradlew test`, and `./gradlew :notes:connectedManualDebugAndroidTest` with a device or emulator.

For one app, use `./gradlew :notes:assembleDebug` (or `:weather`, `:clock`, `:calc`, `:calendar`, `:files`).

A release build is signed with a key read from the properties file named by the `MINIMAL_KEYSTORE_PROPERTIES`
environment variable, or `~/.minimal-launcher-keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`). That file is not part of this repository. Without it a release build is unsigned.

## Code layout

`:updater` is only in the auto-updating builds.
`:core` has the shared screen type detection, themes, e-ink page turner, UI kit, app lock and settings screen. Each app
is its own module (`:notes` is Ink Pad, `:calc` is Calculator) and extends `InkActivity`. Built with Android's plain
View system. The only third-party libraries are in Files, for network shares: see [THIRD-PARTY.txt](THIRD-PARTY.txt).

## Licence

MIT. See [LICENSE](LICENSE).

## Status

Built and tested on a phone and on an e-ink device by their author, not yet on a wide range of devices. Bug reports with a
screenshot are welcome.
