# Walkly

[Italiano](LEGGIMI.md) · English

[Download](../../releases/latest) | [Donate with PayPal](https://www.paypal.me/SimonePola92) | [Ko-fi](https://ko-fi.com/simonepola)

Walkly is an Android app that talks **directly to a Redmi Watch 6** over Bluetooth, without Mi Fitness running. It shows your steps, sleep, heart rate, stress, blood oxygen and workouts, and sends notifications, weather and alarms to the watch. No account, no ads, no analytics.

> **Unofficial.** Walkly is an independent project, not made, endorsed or supported by Xiaomi. Xiaomi, Redmi and Mi Fitness are trademarks of their owners. It is not a medical device. It comes with no warranty: you use it at your own risk.

<p>
  <img src="docs/img/steps.png" width="19%" alt="Steps page: activity rings and today's values" />
  <img src="docs/img/cards.png" width="19%" alt="Steps page with the cards being moved" />
  <img src="docs/img/workout.png" width="19%" alt="Workout page with the route on a map" />
  <img src="docs/img/alarms.png" width="19%" alt="Alarms page" />
  <img src="docs/img/watch.png" width="19%" alt="Watch page with battery chart" />
</p>

<sub>Screenshots with sample data.</sub>

## What it does

- **Today:** rings for calories, steps and activity; sleep, heart rate, distance, blood oxygen, stress, resting heart rate; charts for the day and the last 7 days.
- **Sleep analysis:** a score for the night, minutes per stage, awakenings, heart rate and blood oxygen in sleep, regularity. The watch detects the stages; Walkly works out the score, which can differ from the one in Mi Fitness. If the watch misses a long sleep, for example during the day, Walkly estimates its length and times.
- **History:** every day with all its values, and charts over 15 or 30 days. Walkly keeps the daily totals until you uninstall it.
- **Phone steps:** when the watch is not on your wrist, the steps counted by the phone fill in. The same walk is never counted twice. Distance, calories and activity for those steps are worked out from your own step length, weight and height, and marked as estimates.
- **Your layout:** touch and hold a card to move it, change its width or hide it.
- **Workouts:** the list from the watch, with heart rate zones and the route on a map. You can try starting one from the phone.
- **Alarms:** see, add, change and delete the ones on the watch, smart ones too.
- **Monitoring:** choose how often the watch measures heart rate, stress, sleep and blood oxygen.
- **Watch faces:** switch between those on the watch, uninstall the ones you added, or install new ones: 97 in the built-in gallery, or a `.face` file. Before installing you can change colors and, on many, use your own photo as background. Files not made for the screen of the Redmi Watch 6 are refused, but a faulty face could still lock up the watch: that risk is yours.
- **On the watch:** notifications from the apps you choose, calls, weather.
- **Updates inside the app:** a new version is announced, downloaded, checked and passed to Android to install.
- **In the background:** you choose how often the watch is read and the widget updated: always, or every 5, 15 or 30 minutes.
- **Home screen widget**, light, dark and Dynamic (wallpaper colors) themes, Italian and English.

## What it needs

- A **Redmi Watch 6** already paired with your phone through Mi Fitness. Tested on one watch only, with firmware 3.200.087. Other Xiaomi watches are untested.
- **Android 10 or later.** Tested on one Samsung phone with a recent Android. Phone steps need Android 14.
- The **key of your watch** (see below).

Not possible with Walkly: updating the watch firmware. For that you still need Mi Fitness, so keep it installed, just not running.

## Install

1. Download `Walkly.apk` from [Releases](../../releases/latest) and open it. Android asks you to allow installs from your browser.
2. Get the key of your watch.
3. **Force stop** Mi Fitness (Android settings, Apps, Mi Fitness). The watch talks to one app at a time.
4. In Walkly open **Watch**, paste the key, save it and tap **Connect**.
5. So that Android does not stop the link, set Walkly's battery use to **Unrestricted**.
6. If the switch for notification access is greyed out, open Walkly's app info, tap the three dots and choose **Allow restricted settings**.

To update, install the new version over the old one. Uninstalling erases the key, your settings and the saved workouts.

### The key of your watch

The watch only accepts apps that know its key, which Xiaomi's servers created when you paired it. There are two ways to get it, both explained step by step in **Details → How to connect the watch**.

**Automatic:** press **Find the key**, sign in to Xiaomi in the browser, and Walkly finds the key and saves it. Only Xiaomi sees your password; Walkly gets a temporary permission, uses it only to look for the watch and forgets it right after. This is not an official Xiaomi feature and may stop working.

**By hand:** you can read it with [Xiaomi Cloud Tokens Extractor](https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor), an independent open source tool: sign in with the account you use in Mi Fitness and copy the 32 characters of **TOKEN** (not *BLE KEY*) under your watch.

It runs on a computer, or on the phone with [Termux](https://github.com/termux/termux-app). The second and third lines fetch one checked version and run it only if the file is exactly that one:

```
pkg upgrade -y && pkg install -y python python-pillow python-pycryptodomex && pip install requests==2.32.5 colorama==0.4.6
curl -fLo extractor.py https://raw.githubusercontent.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor/c4db715dace9806e905153c2977608873e8ab7c9/token_extractor.py &&
echo "e4eb8220df0f68c945c21cde5dbc5a0a276e7a035857b568d9423788ef192a30  extractor.py" | sha256sum -c && python extractor.py
```

- **Never share the key**, in an issue or anywhere else. Whoever has it could talk to your watch.
- **Do not unpair or reset the watch:** the key would change and you would have to read it again.
- Walkly keeps the key encrypted on the phone and never sends it anywhere.

## Privacy

Your health data stays on the phone. Walkly uses the Internet only for:

- **weather**, off until you turn it on: [Open-Meteo](https://open-meteo.com) receives the city you choose or your location. The worldwide list of airport weather stations comes from [aviationweather.gov](https://aviationweather.gov), which does not receive your location;
- **the map of a workout**, when you open one that has a route: [OpenStreetMap](https://www.openstreetmap.org) receives the area shown, not the route;
- **the watch face gallery**, when you open it: GitHub receives the request for the previews and files you open;
- **updates**: about every hour GitHub is asked which version is the latest, with nothing about you or your phone; the APK is downloaded only when you ask. The automatic check can be turned off in Details;
- **finding the watch key**, only if you choose the automatic way: you sign in on Xiaomi's site, in the browser.

Like any site, they also see your IP address. Walkly only copies the history from the watch and never deletes it there.

## Something does not work?

Open an issue with your watch model, its firmware and your phone. In **Details → About** you can copy a log: it holds no key, address, health value or notification text. Check it before you post it anyway.

## Build it

JDK 17 and the Android SDK, then `./gradlew assembleDebug`. An APK you build yourself has a different signature and cannot be installed over the one from Releases.

## Support the project

Walkly is free, with no ads and no tracking. If you find it useful, you can support development with a small donation: [PayPal](https://www.paypal.me/SimonePola92) or [Ko-fi](https://ko-fi.com/simonepola). Donations are voluntary and unlock nothing.

## Licence and credits

Copyright (C) 2026 gipasipoca-source and, for the parts derived from it, the Gadgetbridge contributors.

Walkly is free software under the **GNU Affero General Public License, version 3 or later**: see [LICENSE](LICENSE). If you share a changed version, you must share its source under the same licence.

- The watch protocol and file formats come from [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) (AGPL-3.0), by José Rebelo, Andreas Shimokawa, Yoran Vulker, Dany Mestas and the other contributors. The files in `app/src/main/java/it/valori/walkly/watch` are derived from it. If you want to support many devices, use Gadgetbridge.
- Weather data by [Open-Meteo](https://open-meteo.com), CC BY 4.0; air quality from CAMS ENSEMBLE, Copernicus. The free service is for non-commercial use. Station observations (METAR) from [aviationweather.gov](https://aviationweather.gov), US National Weather Service, not affiliated with Walkly.
- Map © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright).
- Place names: [GeoNames](https://www.geonames.org), CC BY 4.0, inside the app.
- Gallery: [watch faces by Hassan Shakil](https://github.com/hassan-xsf/watchfaces), MIT, downloaded from the project's own releases.
- Walkly watch faces: sources in [`tools/watchfaces`](tools/watchfaces). Text drawn with [Inter](https://github.com/rsms/inter), [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) and [Liberation Serif](https://github.com/liberationfonts/liberation-fonts) (SIL Open Font License 1.1), some icons from [Material Icons](https://github.com/google/material-design-icons) (Apache 2.0); the way they read data follows the watch faces by Hassan Shakil (MIT).
- Finding the key: derived from [Xiaomi Cloud Tokens Extractor](https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor) by Piotr Machowski, MIT.
