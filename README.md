# Hangar

A personal app launcher for the Meta Quest 3S, built in native Kotlin with Jetpack Compose.
It is a plain 2D panel app, so the system bar, Quick Settings, casting, recording and view
controls behave exactly as they do without it.

## Why Lightning Launcher hid the system bar (research, 2026-12-18)

These findings come from reading its source (github.com/threethan/LightningLauncher, GPL-3.0,
used for reference only; none of its code is in this project).

- **Fact (from the code):** its "shortcut" add-on (`RedirectServices`) is an Android
  Accessibility service. The `navigator` build watches `com.oculus.panelapp.library`, the
  Navigator/Library panel, for `typeWindowStateChanged`. Every time that panel opens, the service
  starts Lightning Launcher on top of it. Other builds watch `com.oculus.systemux` for hover and
  click events on the dock icons for Library, Explore and People.
- **Likely cause of what you saw (not yet reproduced on the headset):** pressing the Meta button
  opens Navigator, so the service fires and covers or replaces it with Lightning Launcher. That
  hides the bar with Quick Settings and casting, and it makes the button feel "overridden." The
  project's own docs warn that "it will be difficult to open the normal Library while the
  shortcut is enabled."
- Its main activity also declares the `HOME` and `VR_HOME` categories, and it requests storage,
  install/delete-packages and usage-stats permissions.
- Since Quest v63 you can simply pin any app to the dock. Lightning Launcher's own docs say so,
  which means the Accessibility service is optional.

## Rules Hangar follows

- No `HOME`/`VR_HOME` category, no Accessibility service, and no immersive or full-screen mode.
- You reach it by pinning it to the Navigator dock.
- "Open on boot" is optional and off by default. To work, it needs a one-time grant over USB,
  because Android blocks background activity starts:
  `adb shell appops set dev.bla1ze.hangar SYSTEM_ALERT_WINDOW allow`
  (the manifest declares SYSTEM_ALERT_WINDOW only so that this grant is accepted; Hangar never draws an overlay).
  It opens Hangar once after boot and does nothing else.

## Features (v0.3.0)

- **Cover art** from [MetaMetadata](https://github.com/threethan/MetaMetadata): wide 16:9
  banners on every tile, and the wide hero image in the "Jump back in" card and the hold menu.
  Each image is downloaded once and kept in the app's files. The links in MetaMetadata expire
  after a few days, so links are never stored. Apps with no entry (most sideloads) get their icon
  on a panel tinted from the icon, and are only asked about again after a week.
- **Jump back in**: the last thing you played, big, with the next three beside it.
- **Hide and rename** from the hold menu. Hidden apps live under a "Hidden" chip so you can get
  them back. Search matches both your name and the original one.
- **Recently played**: Hangar records what it opens. With usage access granted
  (`adb shell appops set dev.bla1ze.hangar GET_USAGE_STATS allow`), games opened from anywhere
  count too.
- **Custom groups**: "New group" chip, tick groups in an app's hold menu, and hold a group chip
  to rename or delete it.
- **Sort**: A–Z (favorites first), Recently played, Recently installed.
- **Storage**: Settings shows free space on the headset (red under 10% free), each app's size
  is in its hold menu, and the **Largest** sort puts the biggest apps first. Sizes include game
  data and OBB files, and use the same usage access grant as Recently played.
- **Small art cache**: cover art is saved as WebP at the most Hangar draws (1280 px wide), about a
  tenth of the downloaded size, and art for uninstalled apps and removed websites is deleted on
  its own. Settings shows what it takes, with a Clear button (images download again as needed).
- **Uninstall** from the hold menu (apps that aren't part of the system). Android asks to confirm,
  and the tile disappears as soon as the app is gone.
- **Website shortcuts**: the "Website" chip pins a page (YouTube, Xbox Cloud Gaming, GeForce NOW
  are one tap) as a tile that opens in the Quest Browser. Only http and https addresses are
  accepted. Each tile shows the site's own icon, fetched once from the site itself (its
  `<link rel="icon">` / `apple-touch-icon` tags or web app manifest; no third-party icon service),
  and falls back to the site's first letter. They can be favorited, grouped, renamed and hidden
  like apps.
- **Window size for 2D apps**: hold an app and pick Phone, Tablet or Wide. Hangar opens a tiny
  sized panel of its own and starts the app inside it, so the app takes that size. Apps that
  insist on their own task ignore it and open at their usual size.
- **Tile options** in Settings: cover art or icons, and small, medium or large.
- **Backup**: Settings > Back up saves favorites, hidden apps, names, groups, websites, window
  sizes and settings to one JSON file; Restore reads it back. A file that doesn't check out is
  refused and nothing changes. The adb grants aren't included.
  A factory reset erases Downloads, so keep a copy off the headset:
  `adb pull /sdcard/Download/hangar-backup-<date>.json`. To restore, `adb push` it back to
  `/sdcard/Download/`, then in the picker open the headset's own storage (not the "Downloads"
  shortcut, which can't read files copied over USB) and pick it from the Download folder.
- **Look**: graphite and blue, Space Grotesk headings (SIL OFL, license in `licenses/`), a
  blurred backdrop taken from the art you're pointing at, and tiles that lift and get a blue
  edge on hover. Icon tiles sit on a dark color taken from the icon. To retint, change `HangarColors.Accent` in `Theme.kt`. Tile size is
  `GridCells.Adaptive(228.dp)` in `LauncherScreen.kt`.

v0.3 checks in the simulator (2026-12-18):
- Uninstall: the system confirmation appears, and the tile disappears. Installs and uninstalls
  done over adb while Hangar stays open update the grid too.
- Window size: the 2D stand-in opened at 1700x720 dp with Wide (its own size is 400x640). This
  was confirmed in `dumpsys activity`. Phone and Tablet use the same path but weren't run.
- Websites: a `javascript:` address is refused; wikipedia.org and the YouTube suggestion get added;
  the tile opens the Quest Browser at the page; Remove shortcut works.
- Icons view and Small tiles work.
- Backup saves to Downloads through the system file picker. Restore brings settings back,
  including from a file copied in over adb (picked through the device storage root). Backups with
  a `javascript:` website, or a website id that collides with an app, are refused with nothing
  changed.
- No crashes.

v0.2 checks, also in Meta Spatial Simulator v210, with the test stand-ins (below):
- Art: downloads and saved copies both work. Offline, saved art still loads, and missing art
  falls back quietly with no crash.
- Hero and Recently played work, with and without usage access.
- Hide and Hidden, rename plus search by either name, and creating a group, an empty group's
  message, and adding an app to a group all work.
- The A–Z sort and the settings dialog work, and a VR launch is handed to Horizon as a VR launch.

Not checked:
- Hover lift and backdrop-follow (adb can't send hover; try the mouse in the simulator window).
- The "every app hidden" message.
- Anything on a real 3S.

Earlier (v0.1): open on boot works after the adb grant (Android blocks the start from the
background, then Horizon's window manager opens it). Android Settings is skipped because its
launch screen isn't exported on Horizon OS.

## Test stand-ins

`teststubs/` builds tiny placeholder APKs that use real game package names (Beat Saber, Pinball
FX VR, Blade & Sorcery: Nomad). Hangar scans, classifies, fetches art for and launches them like
the real games. `panel` is a plain 2D app with no size of its own, for testing window sizes. Simulator only: never install them on a headset that has the real games.

```sh
./gradlew :teststubs:assembleDebug
for f in teststubs/build/outputs/apk/*/debug/*.apk; do adb install -r "$f"; done
```

## Run it in the simulator

```sh
# metavr is Meta's CLI: curl -fsSL https://developers.meta.com/vr/install-cli/ | sh
# then: metavr tools install spatialsim
export ANDROID_HOME=~/Library/Android/sdk   # wherever your Android SDK lives
export PATH="$HOME/.metavr/bin:$ANDROID_HOME/platform-tools:$PATH"
metavr ssim start                      # first boot can take a few minutes
metavr app install app/build/outputs/apk/debug/app-debug.apk
metavr app launch dev.bla1ze.hangar
metavr capture screenshot -o shot.png
```

## Build and install

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME=~/Library/Android/sdk   # needs platform 37.2 and build tools
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open it once from Library > Unknown Sources and pin it to the dock.

Toolchain: AGP 9.5.3, Gradle 9.9.4, Kotlin/Compose plugin 2.5.0, compileSdk 37.2,
targetSdk 34 (Horizon OS is Android 14), minSdk 32.

## Next

- Pick your own image for a tile (for sideloads MetaMetadata doesn't know).
- Check on a real 3S: the system bar stays usable, VR launches, the Store vs. sideload split,
  window sizes on real apps (Phone and Tablet weren't run, nor Wide on an app that's already
  open), and uninstall from a Store app.

## License

MIT, see `LICENSE`. Space Grotesk is under the SIL Open Font License (`licenses/SpaceGrotesk-OFL.txt`). Cover art is fetched at runtime from MetaMetadata and is not part of this repo.
