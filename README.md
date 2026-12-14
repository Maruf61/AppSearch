# App Search

A small, fast app launcher for Android: a popup with a search box. Type a few letters, press
Enter, the app opens.

It is built for phones where every app sits on the home screen (MIUI / HyperOS), so it can
also show you **where** an app's icon is.

## Features

**Search**
- Matches app names and package names, with word-start, initials (`gm` → Google Maps) and typo tolerance.
- Accent- and case-insensitive, including Turkish `ı / İ`.
- Your own aliases for any app (`bank` → your banking app).
- Among equally good matches, the apps you open most come first.
- Enter opens the first result.

**Home-screen position**
- Long-press a result to show its icon on the home screen: the launcher switches to the
  right page, opens the folder and highlights the icon. MIUI / HyperOS launcher, no root.
- Optional line under each result such as `Folder "Google" · page 4`. This usually needs root, see below.

**Organising**
- Pin apps to the top, hide apps from search.
- The hidden-apps list can be protected by fingerprint / screen lock or a password, and its
  settings can be concealed entirely.
- Recent launches, and a small launch count on each result (resettable).
- Work-profile apps are listed too.

**Quick access**
- Quick Settings tile, home-screen widget, optional notification shortcut, assistant gesture.

**Appearance**
- Light, dark, black (AMOLED) or follow the system. List or grid, icon and text sizes, icon packs.

**Data**
- Backup and restore to a JSON file you choose.

## Privacy

The app has no internet permission. Nothing leaves the phone. Settings, pins, aliases and
counters are stored in the app's private storage.

## Root

Root is optional and used for one thing only: the position line under each result.

When you turn that setting on, the app first tries to read the launcher's layout as a normal
app (it requests `com.android.launcher.permission.READ_SETTINGS`). The MIUI / HyperOS
launcher reserves that permission for system apps, so on most phones the read is refused.
Only then does the app explain what root would be used for and ask before using it. With
root it runs these read-only commands when it opens:

```
content query --uri content://com.miui.home.launcher.settings/favorites
content query --uri content://com.miui.home.launcher.settings/screens
```

Nothing is written. The setting is off by default. If root is not granted in your root
manager, the setting stays on but shows nothing, and starts working once root is allowed.

## Compatibility

- Android 8.0 (API 26) or newer.
- "Show on home screen" and the position line work with the MIUI / HyperOS system launcher
  (`com.miui.home`). They rely on undocumented behaviour of that launcher and may stop
  working after a launcher update. Everything else works with any launcher.
- Fingerprint / screen-lock protection needs Android 11 or newer; the password option works everywhere.

## Building

Requires JDK 17 or newer and the Android SDK (platform 35).

```
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # search engine tests
```

For a signed release build, create `keystore.properties` in the project root (it is
git-ignored):

```
storeFile=/path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

then run `./gradlew assembleRelease`. Without that file the release build is signed with
the debug key.

GitHub Actions does the same on its own: every push to `main` builds a signed release APK
(kept as a workflow artifact), and pushing a tag such as `v2.1.0` publishes it as a release.
The signing key lives in the repository's encrypted Actions secrets (`KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), never in the repository itself.

## Project layout

```
app/src/main/java/maruf61/appsearch/
  search/     text normalising and match scoring (pure Kotlin, unit tested)
  data/       app list, icon cache, icon packs, settings, usage data
  launcher/   home-screen position and "show on home screen"
  ui/         search popup, settings, hidden apps, lock
  access/     tile, widget, notification
```

No third-party libraries apart from AndroidX core and RecyclerView.

## License

MIT, see [LICENSE](LICENSE).
