# Nearbikes for Wear OS

Live Capital Bikeshare e-bike and classic bike counts at your favorite stations, on your watch: a tile with the 4 favorites nearest you, a watch face complication for the closest one, and a detail screen with walk time and backup stations. Data comes from the public [GBFS feed](https://gbfs.lyft.com/gbfs/2.3/dca-cabi/en/gbfs.json) and refreshes about every 10 minutes.

## Using it

**Pick favorites.** Open the **Nearbikes** app, then search by name or browse the stations nearest you, and tap a station to star it. Star as many as you like. Favorites are stored only on the watch. Allow location "all the time" so the tile and complication can tell which favorites are nearest.

**Tile.** Swipe left from the watch face, tap **+**, and add **Favorite stations**. It shows ⚡ e-bikes and 🚲 classic bikes at the 4 starred stations closest to you. Tap the title to change favorites, or empty space to refresh.

**Station details.** Tap a station on the tile to see its counts, open docks and an estimated walk (straight-line distance × 1.3 at 80 m/min). **Walk there** hands off to Google Maps. When the station has no e-bikes, the screen lists other stations within 800 m of it that do.

**Complication.** Long-press the watch face, tap **Edit**, pick a slot and choose **E-bikes nearby**. It shows e-bikes · classic bikes at your nearest favorite; the long version adds the name and walk time. Tap it for station details.

## Install

The APK for every push to main is on the [latest release](../../releases/latest).

1. On the watch: Settings › System › About › Versions, tap *Build number* 7 times. Then Settings › Developer options: turn on *ADB debugging* and *Wireless debugging*.
2. Download `nearbikes-watch.apk` and sideload it with `adb connect <ip:port>` then `adb install -r nearbikes-watch.apk`, or from your phone with a sideloading app such as Wear Installer 2. Builds share one signing key, so updates install over the old version and keep your favorites.
