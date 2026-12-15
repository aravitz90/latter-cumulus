<!--
 ~ SPDX-FileCopyrightText: 2026 aravitz90
 ~ SPDX-License-Identifier: AGPL-3.0-or-later
-->
# Latter Cumulus: the Nextcloud Android app, with a TV interface

Latter Cumulus is the [Nextcloud Android app](https://github.com/nextcloud/android) with a full
**Android TV and Google TV** interface added, made to be used with a remote. Because it is
the same app underneath, the same APK also installs on your **phone or tablet**, where it works
like the normal Nextcloud app.

> **Latter Cumulus is unofficial.** It is not made, endorsed or supported by Nextcloud GmbH.
> "Nextcloud" and the Nextcloud logo are trademarks of Nextcloud GmbH. This project
> uses the name only to say which servers the app works with. It does not use the logo.
> See [Trademarks](#trademarks).

> **Used to be called NCTV.** The app ID (`io.github.aravitz90.nctv`), the build options (`-Pnctv.…`)
> and the `NCTV_…` signing secrets keep the old name, so installed apps can still be updated.

![Latter Cumulus's first screen on a TV](doc/latter-cumulus/tv-setup.png)

## Get Latter Cumulus on your TV (no coding needed)

Latter Cumulus doesn't hand out APKs. Instead, GitHub builds one for you, with your settings, for free.
It takes about 5 minutes of clicking and about 10 minutes of waiting.

**1. Make your own copy**

1. Sign in to [GitHub](https://github.com) (a free account is fine).
2. Open [github.com/aravitz90/latter-cumulus](https://github.com/aravitz90/latter-cumulus) and click **Fork**, then **Create fork**.

**2. Build your APK**

1. In your copy, open the **Actions** tab. The first time, click the green button
   **I understand my workflows, go ahead and enable them**.
2. On the left, click **Build my APK**, then **Run workflow** on the right.
3. Fill in the small form:
   - **TV's processor type**: leave it on **arm-32** if you're not sure. It works on almost every
     Android TV and Google TV. Pick **arm-64** for an NVIDIA Shield or another 64-bit-only
     device, or **x86-64** for the Android TV emulator on a PC.
   - **Server address** (optional): your Nextcloud's address, for example `cloud.example.com`.
     The TV then goes straight to the sign-in code, without typing the address with the remote.
4. Click the green **Run workflow** button.
5. Wait for the yellow dot to turn into a green tick (about 10 minutes). Refresh the page to check.
6. Click the finished run. Under **Artifacts** at the bottom, click **latter-cumulus-…** to download
   a ZIP. Unzip it to get `latter-cumulus-….apk`.

**3. Put it on the TV**

Pick whichever is easiest:

- **USB stick**: copy the APK onto it, plug it into the TV and open it with a file manager app on the TV.
- **Send Files to TV**: install the free *Send Files to TV* app on your phone and on the TV and
  send the APK across.
- **From a computer**: turn on *Developer options* and *USB/network debugging* on the TV, then run
  `adb connect <TV's IP address>` and `adb install latter-cumulus-….apk`.

The TV asks you to allow installing apps from that source. Say yes. Latter Cumulus then shows up with your
other apps.

**4. Sign in**

Open Latter Cumulus, enter your server address (unless you filled it in above) and scan the code with
your phone. You sign in on your phone, so you never type a password with the remote.

**Updating later**: run **Build my APK** again. Before the first update, either uninstall Latter Cumulus
from the TV first (it signs you out), or set up your own signing key once so updates install
over the old version. See [Your own signing key](#your-own-signing-key-optional).

> **Good to know:** your copy is public, like Latter Cumulus itself. Anyone can see its build runs,
> including the server address you typed, and download the APK while GitHub keeps it (14 days).
> The APK holds no password or account. If you'd rather not show your server address, leave
> it blank and type it on the TV. A signing key you add as a secret stays hidden.

---

**Status: early, community-driven.** The first version builds and opens on an Android TV
emulator. It has **not been tested end to end against a real server yet**. This is a
starting point that others are welcome to pick up and finish. See [What's left to do](#whats-left-to-do).

---

## What it does

On a TV (any Android TV / Google TV device), Latter Cumulus opens its own TV layout:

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

## Build it on your own computer

Most people should use [Get Latter Cumulus on your TV](#get-latter-cumulus-on-your-tv-no-coding-needed) above.
This section is for building on your own computer, for example to change the code.

Requirements:

- **JDK 21** (for example Eclipse Temurin 21)
- **Android SDK** with platform **37** and build-tools (Android Studio installs these)
- About 10 GB of free disk space, and an internet connection the first time (Gradle downloads dependencies)

```sh
git clone https://github.com/aravitz90/latter-cumulus.git
cd latter-cumulus
git checkout tv                    # the Latter Cumulus branch
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew assembleGenericDebug     # Windows: gradlew.bat assembleGenericDebug
```

The APK ends up in `app/build/outputs/apk/generic/debug/app-generic-debug.apk`.

- Build only the **`generic`** flavour. It has no Google services, the same as F-Droid.
  The `gplay`, `huawei`, `qa` and `versionDev` flavours are inherited from upstream and
  have not been looked at for Latter Cumulus.
- By default the APK carries every processor type plus VLC, so it is large (about 320 MB).
  See [A smaller APK](#a-smaller-apk) below.
- Gradle **dependency verification** is on (`gradle/verification-metadata.xml`). When you
  add or update a dependency, regenerate it with
  `./gradlew --write-verification-metadata pgp,sha256 assembleGenericDebug` and check the diff.

### A smaller APK

A TV needs only one processor type. Build just that one with `-Pnctv.abi=`:

```sh
./gradlew assembleGenericDebug -Pnctv.abi=armeabi-v7a   # most TVs (also runs on 64-bit ARM)
./gradlew assembleGenericDebug -Pnctv.abi=arm64-v8a     # 64-bit ARM, e.g. NVIDIA Shield
./gradlew assembleGenericDebug -Pnctv.abi=x86_64        # the Android TV emulator
```

That takes the APK from about 320 MB to about 145 MB. A **release** build
(`./gradlew assembleGenericRelease -Pnctv.abi=armeabi-v7a`) is about 125 MB. A release APK
must be signed before a TV will install it, so set up a signing key first (next section).

To fill in your server address ahead of time, add `-Pnctv.server=cloud.example.com`.

### Your own signing key (optional)

Android installs an update over the old app only when both were signed with the same key.
With your own key, updates keep you signed in. Without one, uninstall Latter Cumulus before each update.

Make the key once (`keytool` comes with Java) and keep the file and passwords safe:

```sh
keytool -genkeypair -v -keystore nctv.jks -alias nctv -keyalg RSA -keysize 4096 -validity 10000
```

**On your computer**: put `nctv.jks` in the project folder and create `keystore.properties` next
to it (both are ignored by Git, so they never get committed):

```properties
storeFile=nctv.jks
storePassword=your password
keyAlias=nctv
keyPassword=your password
```

**With Build my APK on GitHub**: in your copy, open **Settings → Secrets and variables → Actions**
and add these four **repository secrets**:

| Name | Value |
| --- | --- |
| `NCTV_KEYSTORE_BASE64` | the key file as text. On Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("nctv.jks")) \| Set-Clipboard`, then paste. On Mac or Linux: `base64 -i nctv.jks \| pbcopy` or `base64 -w0 nctv.jks` |
| `NCTV_KEYSTORE_PASSWORD` | the key file's password |
| `NCTV_KEY_ALIAS` | `nctv` |
| `NCTV_KEY_PASSWORD` | the key's password (the same one, unless you chose another) |

From then on **Build my APK** makes a smaller, signed release APK. Secrets stay in your copy:
GitHub hides them in the build log, and forks of your copy don't get them.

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

Everything Latter Cumulus adds sits in its own places, so merging new upstream releases stays easy.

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
2. **Version numbers**: Latter Cumulus still says 35.0.2, from upstream. It needs its own.
3. **A build check on pull requests** (optional). Latter Cumulus's only workflow is
   `.github/workflows/build-my-apk.yml`, which people run by hand. Upstream's workflows were
   removed, since they were written for Nextcloud's own infrastructure. Latter Cumulus doesn't
   publish APKs, so no release pipeline is planned.
4. **F-Droid** (optional): the store text is in `fastlane/metadata/android/en-US/`. F-Droid
   builds from source itself, so anyone who wants Latter Cumulus there can submit it to
   [fdroiddata](https://gitlab.com/fdroid/fdroiddata).
5. **Branding leftovers**: some phone screens and texts still say "Nextcloud". Where they
   mean the server that's fine. Where they mean this app, they should use `@string/app_name`.
6. **Office documents** on the TV: Nextcloud Office or Collabora editing with a remote.
7. **Translations**: TV strings are English only (`res/values/tv.xml`).
8. Phone-to-TV hand-off using the phone app (scan the TV's code in Latter Cumulus on a phone and grant
   in one tap). Vanilla Nextcloud has no relay for this, so it needs a design that adds
   no server-side pieces.

## Licence

Latter Cumulus is free software under the **GNU Affero General Public License v3.0 or later**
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
not the official client. That is why this app is called **Latter Cumulus**, has its own icon, and
says it is unofficial. All of Nextcloud's trademarked logo files were removed from this fork.
Please keep it that way in forks and pull requests.

## Security

See [SECURITY.md](SECURITY.md). Problems in the **Nextcloud server** itself should go to
Nextcloud, not here.
