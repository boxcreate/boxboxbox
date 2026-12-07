<p align="center">
  <img src="screenshots/banner.png" alt="BOX BOX BOX: Home during a race, a race page, the champion, final standings and a finished session" width="100%">
</p>

<p align="center">
  An unofficial Formula 1 companion app for Android. It follows each race weekend as it happens,
  with live timing, results, championship standings, news, videos and podcasts.
</p>

<p align="center">
  <a href="https://github.com/boxcreate/boxboxbox/releases/latest/download/boxboxbox.apk"><img src="https://img.shields.io/github/v/release/boxcreate/boxboxbox?style=for-the-badge&label=Download%20APK&color=FF0080&logo=android&logoColor=white" alt="Download the latest APK"></a>
</p>

<p align="center">
  <a href="https://www.gnu.org/licenses/gpl-3.0"><img src="https://img.shields.io/badge/License-GPLv3-262626?style=flat-square" alt="License: GPL v3"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-262626?style=flat-square&logo=android&logoColor=white" alt="Android 8.0 or later">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-262626?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose">
</p>

## Screens

<table>
  <tr>
    <th width="25%">Home, race day</th>
    <th width="25%">Home, season end</th>
    <th width="25%">Calendar</th>
    <th width="25%">Race</th>
  </tr>
  <tr>
    <td width="25%"><img src="screenshots/home-live.jpg" width="100%" alt="Home during a race: the leader, lap count and top three"></td>
    <td width="25%"><img src="screenshots/home.jpg" width="100%" alt="Home after the final race: the world champion and the final top three"></td>
    <td width="25%"><img src="screenshots/calendar.jpg" width="100%" alt="Calendar with the podium of each finished round"></td>
    <td width="25%"><img src="screenshots/race.jpg" width="100%" alt="Race page with the winner, circuit facts and podium"></td>
  </tr>
  <tr>
    <th width="25%">Classification</th>
    <th width="25%">Standings</th>
    <th width="25%">Live</th>
    <th width="25%">Feed</th>
  </tr>
  <tr>
    <td width="25%"><img src="screenshots/race-results.jpg" width="100%" alt="Race classification with gaps and places gained"></td>
    <td width="25%"><img src="screenshots/standings.jpg" width="100%" alt="Drivers' championship standings"></td>
    <td width="25%"><img src="screenshots/live.jpg" width="100%" alt="Live page after the chequered flag"></td>
    <td width="25%"><img src="screenshots/feed.jpg" width="100%" alt="Feed of videos, news and social posts"></td>
  </tr>
</table>

## Features

| Area | Description |
|---|---|
| Home | Follows the race weekend: a countdown before each session, the leader and top three while it runs, the result at the flag, and the champion when the season ends. Also shows the weekend's sessions, the championship, the latest news, team radio and F1 Fantasy prices and points. |
| Calendar | The full season with session times in the device time zone, the podium of every finished round, and pages for each round, its circuit and its key sessions. |
| Live | Live timing from the official Formula 1 feed: timing tower, track map, race control messages, tyres, race analysis and the championship as it stands. Each driver opens a sheet with sectors, speed traps, position by lap and team radio. |
| Standings | Drivers' standings for every season since 1950 and constructors' standings since 1958. |
| Feed | News, YouTube videos, Instagram posts and reels, podcasts with an in-app player, and Hotlap, a time-trial game on real circuit layouts. |
| Notifications | Session reminders and news alerts through Firebase Cloud Messaging. |
| Updates | The app checks GitHub Releases for a newer version and offers to download and install it. |

## Design

The app is built from a small set of large cards led by photographs: driver portraits on team
colours with race number art, car renders for teams, and the host country's flag with the circuit
outline for races without photographs. The rules are written down in
[docs/design-language.md](docs/design-language.md), and every screen uses the shared components
in `app/src/main/java/com/f1tracker/ui/design/paddock`.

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
| Formula 1 live timing | Live timing, race control messages and team radio |
| [OpenF1](https://openf1.org) | Session data where Jolpica has none |
| [MultiViewer](https://multiviewer.app) | Circuit outlines and corner positions |
| Formula 1 media | Driver portraits, race number art and car renders |
| F1 Fantasy | Driver and constructor prices and points |
| ESPN | Session identifiers and supplementary race data |
| Open-Meteo | Circuit weather |
| flagcdn | Country flags |
| YouTube Data API | Videos |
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

Then run `./gradlew assembleRelease`. The same values can be supplied as environment variables.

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
