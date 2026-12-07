# BOX BOX BOX

An unofficial Formula 1 companion app for Android: race weekend schedules, live timing,
results, championship standings, news, videos, podcasts and social content.

[Download the latest APK](https://github.com/boxcreate/boxboxbox/releases/latest/download/boxboxbox.apk)

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
![Platform](https://img.shields.io/badge/Platform-Android-3DDC84.svg)
![Language](https://img.shields.io/badge/Language-Kotlin-7F52FF.svg)

## Features

| Area | Description |
|---|---|
| Home | Countdown to the next session, the current race weekend schedule, results of completed sessions, the last race podium and championship summaries. |
| Schedule | Full season calendar with session times in the device time zone, circuit details and results for completed rounds. |
| Live | Live timing leaderboard during sessions. |
| Standings | Drivers' and constructors' championship standings for the current and previous seasons. |
| Feed | News, YouTube videos, podcasts with an in-app audio player, and Instagram posts and reels. |
| Games | Hotlap, a time-trial mini game on real circuit layouts. |
| Notifications | Session reminders and news alerts through Firebase Cloud Messaging. |

## Screenshots

| Home | Schedule | Live timing | Standings |
|---|---|---|---|
| <img src="screenshots/home.png" width="200" alt="Home"> | <img src="screenshots/schedule.png" width="200" alt="Schedule"> | <img src="screenshots/live_race_view.jpg" width="200" alt="Live timing"> | <img src="screenshots/driver_standings.png" width="200" alt="Driver standings"> |

| Race details | Feed | Videos | Podcasts |
|---|---|---|---|
| <img src="screenshots/race_details.png" width="200" alt="Race details"> | <img src="screenshots/latest_feed.png" width="200" alt="Feed"> | <img src="screenshots/videos_feed.png" width="200" alt="Videos"> | <img src="screenshots/podcasts_player.png" width="200" alt="Podcast player"> |

## Technology

| Component | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 |
| Architecture | MVVM, Kotlin coroutines and Flow |
| Dependency injection | Hilt |
| Networking | Retrofit, OkHttp, Gson, Simple XML |
| Live timing | Microsoft SignalR client |
| Images | Coil |
| Media playback | AndroidX Media3 (ExoPlayer) |
| Messaging and analytics | Firebase Cloud Messaging, Firebase Analytics, Firebase Realtime Database |
| Build | Gradle (Kotlin DSL) |

## Data sources

| Source | Used for |
|---|---|
| [Jolpica F1 API](https://github.com/jolpica/jolpica-f1) (Ergast-compatible) | Schedules, results and standings |
| PlanetF1 live leaderboard | Live timing |
| ESPN | Session identifiers and supplementary race data |
| Open-Meteo | Circuit weather |
| YouTube RSS | Videos |
| Instagram Graph API | Instagram posts and reels |
| RSS feeds | News and podcasts |

The `data/` directory holds JSON feeds that GitHub Actions workflows in `.github/workflows`
refresh on a schedule. The app reads them from GitHub Pages.

## Building from source

Requirements: Android Studio Hedgehog or later, JDK 17, Android SDK 34. The app supports
Android 8.0 (API 26) and later.

```bash
git clone https://github.com/boxcreate/boxboxbox.git
cd boxboxbox
./gradlew assembleDebug
```

Release builds are signed with a keystore that is not part of the repository. To build a
signed release, place the keystore at the repository root and add the following entries
to `local.properties`:

```properties
RELEASE_STORE_FILE=../boxboxbox-release.keystore
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

Then run `./gradlew assembleRelease`.

Firebase features require an `app/google-services.json` file, which is not included.

## Contributing

Bug reports and feature requests can be filed through
[GitHub Issues](https://github.com/boxcreate/boxboxbox/issues). Pull requests are welcome.

## License

Licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE).

## Disclaimer

BOX BOX BOX is an unofficial application and is not affiliated with, endorsed by or
connected to Formula 1, Formula One Management, Formula One Licensing B.V., the FIA, or any
Formula 1 team, driver or sponsor. F1, FORMULA ONE, FORMULA 1, FIA FORMULA ONE WORLD
CHAMPIONSHIP and GRAND PRIX are trademarks of Formula One Licensing B.V.

All third-party content displayed in the app, including images, videos, articles and social
media posts, remains the property of its respective owners. The app is free, contains no
advertising and generates no revenue.
