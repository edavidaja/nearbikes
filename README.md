# Nearbikes for Wear OS

A Wear OS tile that shows live Capital Bikeshare e-bike (⚡) and classic bike (🚲) counts at up to 5 favorite stations. Data comes from the public [GBFS feed](https://gbfs.lyft.com/gbfs/2.3/dca-cabi/en/gbfs.json). It refreshes about every 10 minutes; tap the tile to refresh now.

Favorites are picked on the watch and stored only there: open the **Nearbikes** app, then search by name or browse the stations nearest you, and tap stations to star them. Star as many as you like: the tile shows the 4 closest to you (allow location "all the time" for that), or the first 4 you starred when it has no location. Tap **Favorites ›** on the tile to change them.

## Build

Every push to main builds a debug APK with GitHub Actions and publishes it as the [latest release](../../releases/latest). Locally: `gradle :app:assembleDebug` with the Android SDK installed.

## Install on a watch

1. On the watch: Settings › System › About › Versions, tap *Build number* 7 times. Then Settings › Developer options: turn on *ADB debugging* and *Wireless debugging*.
2. Download `nearbikes-watch.apk` from the latest release and sideload it with `adb connect <ip:port>` then `adb install nearbikes-watch.apk`, or from your phone with a sideloading app such as Wear Installer 2.
3. Long-press the watch face's tiles area (swipe left from the face, then press and hold a tile) and add **Favorite stations**.

## Station details and complication

Tap a station on the tile to see its counts, open docks and an estimated walk (straight-line distance × 1.3 at 80 m/min). **Walk there** hands off to Google Maps. When the station has no e-bikes, the screen lists other stations within 800 m of it that do.

The **E-bikes nearby** complication shows e-bikes and classic bikes at your nearest favorite station (long version adds the name and walk time). Add it from your watch face's edit screen.
