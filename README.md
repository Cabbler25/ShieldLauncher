# Shield Launcher

A fast home screen for the NVIDIA Shield (Android 11), in Kotlin and Jetpack Compose.

## Internet use

Everything loads in the background, and the last copy is kept so startup never waits for it.

- **Weather** comes from [Open-Meteo](https://open-meteo.com), only after you choose a city or "Use my
  location". It gets the city names you search for and a position: rounded to about 1 km for a city, or
  10 km for your own location. Refreshed every 30 minutes at most while the launcher is showing.
- **Movies and shows** in the slideshow come from [TMDB](https://www.themoviedb.org), with streaming
  information from JustWatch. It gets the titles you open, and for "Pick for me" your mood, length, country and which of
  its known streaming apps you have. The list, and where
  to watch it, is refreshed twice a day, together with the titles you saved. Turn it off with **Movies and
  shows** in settings. This product uses the TMDB API but is not endorsed or certified by TMDB.

- **Plex** is off until you choose **Plex library** in settings and enter the code at plex.tv/link.
  After that the launcher asks your own server whether it has the titles it shows. Titles you have
  start in Plezy, or open in the Plex app if Plezy isn't installed. The sign-in is kept on the Shield,
  outside backups; **Disconnect** forgets it there, and plex.tv > Authorized Devices revokes it.

- **Voice search** uses the speech service Android is set to, on a Shield Google's, which turns the
  words into text. The launcher listens only after you press the microphone or **Speak**, and keeps no
  recordings. What you search for goes to TMDB. The remote's own microphone button still opens Google.

## Good to know

- **Saving:** hold OK on a slide or poster, or press **Save for later** on its page. Saved titles join the
  slideshow, say when there is a new episode or a new place to watch, and are listed in the empty search
  screen. The list stays on the Shield.

### Seasons, holidays and effects

- **Effects** (in settings) is Off, Subtle or Full. The background moves for a minute after the last key
  press, then rests, and an untouched screen draws nothing.
- **Seasons and holidays** has a switch for all of them, your own special days, a way to look at each
  look before its time, and a ten-second trial of the countdown.
- What falls down the screen follows the real weather first, then the holiday, then the season. The sky
  follows the sun, and the moon has its real phase.
- Around Halloween, Christmas, New Year and Valentine's Day the slideshow mixes in movies that fit.
- **New Year's Eve:** the last minute is counted down if the launcher is showing. From 11:45 PM it keeps
  the Shield awake; any button ends the show.

### The TMDB key

`local.properties` holds it as `tmdb.key=...`; without one the slideshow stays hidden. The key is
built into the APK, so don't share an APK built with yours.

## Build

The JDK and Android SDK live in `C:\Android` (see `gradle.properties` and `local.properties`).

    .\gradlew :app:assembleRelease      # app\build\outputs\apk\release\app-release.apk
    .\gradlew :app:testDebugUnitTest    # tests; screenshots land in app\build\screens
    .\gradlew :app:lintRelease

`.\gradlew :app:testDebugUnitTest -Pclip --tests "*Clip*"` saves the frames of three short films instead.

## Install on the Shield

1. Settings > Device Preferences > About: press OK on **Build** seven times.
2. Settings > Device Preferences > Developer options: turn on **Network debugging**.
3. On this PC, with the address the Shield shows:

       C:\Android\sdk\platform-tools\adb.exe connect <address>:5555
       C:\Android\sdk\platform-tools\adb.exe install -r shield-launcher-0.6.1.apk

It installs as a normal app. It only offers itself as the Home app after you turn on
**Offer as Home app** in its settings.

### Home screen

Since December 30, 2026 the stock launcher on the Shield is turned off, not deleted, so Home opens
Shield Launcher. To go back to the stock one:

    C:\Android\sdk\platform-tools\adb.exe -s <address>:5555 shell pm enable com.google.android.tvlauncher

To switch again:

    C:\Android\sdk\platform-tools\adb.exe -s <address>:5555 shell pm disable-user --user 0 com.google.android.tvlauncher
    C:\Android\sdk\platform-tools\adb.exe -s <address>:5555 shell cmd package set-home-activity com.shieldlauncher.tv/.HomeAlias

Turn the stock launcher back on before uninstalling Shield Launcher; otherwise Home has nothing to
open. For the same reason **Offer as Home app** can't be turned off while it is the only one.

Release builds are signed with this PC's debug key (`~\.android\debug.keystore`). Without that
file, a new build can't update an installed one; it has to be uninstalled first.

## License

[MIT](LICENSE)
