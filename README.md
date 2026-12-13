<!--
 ~ SPDX-FileCopyrightText: 2026 aravitz90
 ~ SPDX-License-Identifier: AGPL-3.0-or-later
-->
# NCTV: an Android TV app for Nextcloud servers

NCTV puts your own Nextcloud on the big screen. It is a fork of the
[Nextcloud Android app](https://github.com/nextcloud/android) with screens added for
**Android TV and Google TV**, made to be used with a remote.

> **NCTV is unofficial.** It is not made, endorsed or supported by Nextcloud GmbH.
> "Nextcloud" and the Nextcloud logo are trademarks of Nextcloud GmbH. This project
> uses the name only to say which servers the app works with. It does not use the logo.
> See [Trademarks](#trademarks).

![NCTV's first screen on a TV](doc/nctv/tv-setup.png)

**Status: early, community-driven.** The first version builds and opens on an Android TV
emulator. It has **not been tested end to end against a real server yet**. This is a
starting point that others are welcome to pick up and finish. See [What's left to do](#whats-left-to-do).

---

## What it does

On a TV (any Android TV / Google TV device), NCTV opens its own TV layout:

- **Home**: rows of your newest photos, videos, music and documents, plus favourites.
  These come from the server's own search.
- **Files**: browse every folder.
- **Photos**: full screen, Left and Right to move, OK for a slideshow.
- **Videos and music**: streamed straight from the server with Android's player (Media3).
  **VLC** takes over automatically for formats the TV can't decode, such as old codecs or DTS sound.
  Videos resume where you left off.
- **PDFs and text files** in a TV viewer. Anything else is offered to another app on the TV.
- **Several accounts**, on one server or several. Add, switch and sign out from Settings.
- **Help** written for the remote.

On a phone or tablet the same APK works like the normal Nextcloud Android app. It is
the same code, just rebranded.

### Signing in, without typing a password with a remote

1. The TV asks for your **server address** once (it remembers it).
2. **QR code (default):** the TV starts Nextcloud's standard
   [Login Flow v2](https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow/index.html)
   and shows the sign-in link as a QR code and as text. Scan it with your phone, sign in
   there and choose **Grant access**. Two-step sign-in and single sign-on (SAML/OIDC) work
   as usual, because it is your server's own page. The TV then receives its **own app
   password**.
3. **Sign in with the remote:** type your username, password and, if asked, a two-step
   code (authenticator app, email code or backup code) on the TV. Behind the scenes this
   drives the same Login Flow v2 pages in a hidden WebView that can only visit your server.
   It doesn't work for servers that sign in only through another site (SSO). Use the QR code for those.

Either way the TV keeps only an app password. Your real password is never stored, and you can
revoke the TV at any time under **Settings → Security** on your Nextcloud.

---

## Install

NCTV doesn't publish APKs. Everyone builds their own (below) and sideloads it onto the TV
with `adb install`, or with a file manager on the TV.

## Build it yourself

Requirements:

- **JDK 21** (for example Eclipse Temurin 21)
- **Android SDK** with platform **37** and build-tools (Android Studio installs these)
- About 10 GB of free disk space, and an internet connection the first time (Gradle downloads dependencies)

```sh
git clone https://github.com/aravitz90/nctv.git
cd nctv
git checkout tv                    # the NCTV branch
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew assembleGenericDebug     # Windows: gradlew.bat assembleGenericDebug
```

The APK ends up in `app/build/outputs/apk/generic/debug/app-generic-debug.apk`.

- Build only the **`generic`** flavour. It has no Google services, the same as F-Droid.
  The `gplay`, `huawei`, `qa` and `versionDev` flavours are inherited from upstream and
  have not been looked at for NCTV.
- The debug APK is large (about 320 MB) because it carries every processor type plus VLC.
  A release build split per processor type (ABI) is much smaller (see the to-do list).
- Gradle **dependency verification** is on (`gradle/verification-metadata.xml`). When you
  add or update a dependency, regenerate it with
  `./gradlew --write-verification-metadata pgp,sha256 assembleGenericDebug` and check the diff.

### Try it on an emulator

In Android Studio's Device Manager, create a **Television** device (for example "Television
1080p", image "Google TV", API 36). Then:

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/generic/debug/app-generic-debug.apk
adb -s emulator-5554 shell monkey -p io.github.aravitz90.nctv -c android.intent.category.LEANBACK_LAUNCHER 1
```

You need a Nextcloud server to sign in to. A throwaway one is easy with Docker:
`docker run -d -p 8080:80 nextcloud` (then open http://localhost:8080 once to create an admin).
From the emulator, your computer is `http://10.0.2.2:8080`.

---

## Where things are

Everything NCTV adds sits in its own places, so merging new upstream releases stays easy.

| Path | What |
|---|---|
| `app/src/main/java/com/nextcloud/client/tv/` | **All TV code** (Kotlin, Jetpack Compose for TV) |
| `.../tv/TvStartActivity.kt` | Entry point from the TV launcher; picks setup or the TV home |
| `.../tv/TvSetupActivity.kt` | Server address → QR code sign-in |
| `.../tv/TvLoginFlow.kt` | Login Flow v2 client (start, poll, host checks) |
| `.../tv/TvSignInActivity.kt`, `TvWebSignIn.kt` | Sign-in with the remote (username, password, 2FA) |
| `.../tv/TvSignIn.kt` | Hands the finished sign-in to the app's normal account creation |
| `.../tv/TvActivity.kt` | The TV home: menu, Home rows, Files, Photos, Videos, Music, Settings |
| `.../tv/TvLibrary.kt` | Server search and folder listings for the rows and grids |
| `.../tv/TvPlayerActivity.kt`, `TvStreamRelay.kt` | Media3 player, VLC fallback, local relay so VLC can stream with the app's sign-in |
| `.../tv/TvViewerActivity.kt` | Photos, slideshow, PDF and text viewer |
| `.../tv/TvFocus.kt`, `TvComponents.kt`, `TvTheme.kt`, `TvTextField.kt` | Remote-friendly buttons, cards, text boxes, colours |
| `app/src/main/res/values/tv.xml` | All TV strings and the TV theme |
| `app/src/main/res/values/setup.xml` | Name, app ID-based authorities, account type, colours, links |

Small hooks in upstream files (search for "TV:"):

- `AndroidManifest.xml`: TV activities, `LEANBACK_LAUNCHER`, banner, leanback not required
- `authentication/AuthenticatorActivity.java`: accepts the TV's sign-in via an extra
  (`EXTRA_TV_SIGN_IN`), so the app password never appears in the system log, and opens the
  TV home after signing in on a TV
- `nmc/android/ui/LauncherActivity.kt`: on a TV, start the TV layout
- `client/di/ComponentsModule.java`: dependency injection for the TV activities
- `app/build.gradle.kts`, `gradle/libs.versions.toml`: `androidx.tv:tv-material`, ZXing (QR),
  `libvlc-all`, and packaging VLC's C++ runtime

## Keeping up with upstream

```sh
git remote add upstream https://github.com/nextcloud/android.git
git fetch upstream --tags
git checkout tv
git merge stable-35.0.3            # the next upstream stable tag
```

Conflicts are usually limited to the hooks listed above, plus `setup.xml` and the launcher icons.

---

## What's left to do

Pull requests are welcome. Roughly in order:

1. **Test end to end on a real server**: QR sign-in, sign-in with the remote (with and
   without 2FA), browsing, playback, the VLC fallback, multiple accounts, sign-out.
2. **Smaller builds**: ABI splits (`arm64-v8a`, `armeabi-v7a`, `x86_64`) so a self-built
   release APK is a sensible size, and NCTV's own version numbers (it still says 35.0.2 from upstream).
3. **GitHub Actions** (optional): a build check on every push. Upstream's own workflows came
   along with the fork and are written for Nextcloud's infrastructure. Review or delete them
   before enabling Actions. NCTV doesn't publish APKs, so no release pipeline is planned.
4. **F-Droid** (optional): the store text is in `fastlane/metadata/android/en-US/`. F-Droid
   builds from source itself, so anyone who wants NCTV there can submit it to
   [fdroiddata](https://gitlab.com/fdroid/fdroiddata).
5. **Branding leftovers**: some phone screens and texts still say "Nextcloud". Where they
   mean the server that's fine. Where they mean this app, they should use `@string/app_name`.
6. **Office documents** on the TV: Nextcloud Office or Collabora editing with a remote.
7. **Translations**: TV strings are English only (`res/values/tv.xml`).
8. Phone-to-TV hand-off using the phone app (scan the TV's code in NCTV on a phone and grant
   in one tap). Vanilla Nextcloud has no relay for this, so it needs a design that adds
   no server-side pieces.

## Licence

NCTV is free software under the **GNU Affero General Public License v3.0 or later**
([LICENSES/AGPL-3.0-or-later.txt](LICENSES/AGPL-3.0-or-later.txt)), the same as the
Nextcloud Android app it is built on. Some inherited upstream files are
"AGPL-3.0-or-later OR GPL-2.0-only" or carry other licences. Every file states its own
licence in an SPDX header, or in [REUSE.toml](REUSE.toml) for files that can't carry one.
The project follows the [REUSE](https://reuse.software) specification.

If you distribute a modified version, the AGPL requires you to offer its source code.

### Credits

- **Nextcloud Android app**: © Nextcloud GmbH and Nextcloud contributors, and before them
  ownCloud Inc. All of the phone app, sync, accounts, networking and the player's data source
  are theirs. See [README-upstream.md](README-upstream.md) and the upstream
  [repository](https://github.com/nextcloud/android).
- **Nextcloud Android library**: © Nextcloud GmbH and contributors (MIT).
- **TV screens**: © 2026 Ravitz Computers and aravitz90, released here as open source.
- **VLC for Android** (`libvlc-all`): © VideoLAN and contributors (LGPL-2.1-or-later).
- **ZXing** (QR codes): Apache-2.0. **Jetpack Compose for TV**: Apache-2.0.

### Trademarks

"Nextcloud" is a registered trademark of Nextcloud GmbH. Under Nextcloud's
[trademark guidelines](https://nextcloud.com/trademarks/), client apps may not put
"Nextcloud" in their name or use the Nextcloud logo, and must say clearly that they are
not the official client. That is why this app is called **NCTV**, has its own icon, and
says it is unofficial. All of Nextcloud's trademarked logo files were removed from this fork.
Please keep it that way in forks and pull requests.

## Security

See [SECURITY.md](SECURITY.md). Problems in the **Nextcloud server** itself should go to
Nextcloud, not here.
