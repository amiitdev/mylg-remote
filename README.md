<div align="center">

<img src="docs/icon.png" alt="MyLG Remote icon" width="128">

# MyLG Remote

**A clean, private Android remote for LG webOS TVs — plus the ad-free YouTube install that goes with it.**

No LG account · no ads · no analytics · no LG branding. Just your TV, over your Wi‑Fi.

[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](#)
[![webOS](https://img.shields.io/badge/LG%20webOS-TV-A50034?logo=lg&logoColor=white)](#)
[![Build](https://img.shields.io/badge/build-no%20Gradle-blue)](#build-from-source)
[![Language](https://img.shields.io/badge/Java-8-007396?logo=openjdk&logoColor=white)](#)

</div>

---

## What's new in v1.1

| | Clean Remote (old) | **MyLG Remote (this repo)** |
|---|---|---|
| Name | Clean Remote | **MyLG Remote** |
| Launcher icon | Android default | **LG‑inspired red icon**, 5 densities |
| Startup | straight into app | **2.4 s animated splash** (rotating LG ring, pulse, progress) |
| APK | `CleanRemote.apk` | **`mylg-remote.apk`** |
| Package ID | `com.amit.lgremote` | `com.amit.lgremote` *(kept — so `adb install -r` upgrades your existing install instead of creating a duplicate)* |

<div align="center">

| Splash | App |
|:---:|:---:|
| <img src="docs/splash.png" width="230"> | <img src="docs/app.png" width="230"> |

</div>

---

## Features

- Pair once over the local network (SSAP / LG ThinQ protocol) — no cloud, no account.
- Full remote: D‑pad, OK, Back, Home, Menu, Info, Exit, colour keys, volume, channels, transport keys.
- Mouse cursor pad: drag to move, tap to click.
- Power off and Wake‑on‑LAN.
- HDMI input switching.
- YouTube launch + **voice search** via `https://www.youtube.com/tv?q=<query>`.
- Network scan for TVs, saved IP, auto‑reconnect.
- Bonus in this repo: **sideloaded ad‑free YouTube** for the TV, with a one‑command reinstall script.

> Known limitation: "Send text to TV" only works for *system* text fields. YouTube draws its own keyboard, so use **voice search** there.

---

## Quick start (phone)

1. Phone and TV on the same Wi‑Fi. TV on.
2. Install: `adb install -r mylg-remote.apk`
3. Open **MyLG Remote** → **Settings**:
   - **TV IP** — e.g. `192.168.29.114` (or tap **Scan**)
   - **TV MAC** — only needed for Wake‑on
   - **Voice language** — e.g. `en-IN`, `hi-IN`, `en-US`
4. **Save & connect** → accept the pairing prompt **on the TV**. Done; the client key is remembered.

---

## Build from source

Verified on Linux Mint 22.3 with Android SDK platform 34 and build‑tools 34/37. No Gradle.

```bash
# 0. prerequisites: JDK, adb, Android SDK platform 34,
#    build-tools 34.0.0 (aapt/zipalign/apksigner) and 37.0.0 (d8)
SDK=/home/amit/Android/Sdk

# 1. regenerate the launcher icon (optional; PNGs are already committed)
python3 tools/make_icon.py

# 2. build: compile -> d8 -> aapt (manifest + res/mipmap-*) -> zip -> zipalign -> sign
bash build.sh

# 3. verify the APK
/home/amit/Android/Sdk/build-tools/34.0.0/apksigner verify --verbose mylg-remote.apk
/home/amit/Android/Sdk/build-tools/34.0.0/aapt dump badging mylg-remote.apk | head

# 4. install / upgrade on the phone
adb install -r mylg-remote.apk
adb shell monkey -p com.amit.lgremote -c android.intent.category.LAUNCHER 1
```

`build.sh` does exactly this, in order:

```bash
javac -encoding UTF-8 --release 8 -cp $SDK/platforms/android-34/android.jar \
      -d build/classes $(find src -name '*.java')

( cd build/classes && $SDK/build-tools/37.0.0/d8 --min-api 24 \
    --lib $SDK/platforms/android-34/android.jar --output ../ \
    $(find . -name '*.class') )

$SDK/build-tools/34.0.0/aapt package -f -M AndroidManifest.xml \
    -I $SDK/platforms/android-34/android.jar -S res -F build/base.apk

cp build/base.apk build/final.apk
( cd build && zip -q -u final.apk classes.dex )
$SDK/build-tools/34.0.0/zipalign -f 4 build/final.apk build/aligned.apk

$SDK/build-tools/34.0.0/apksigner sign \
    --ks ~/.android/debug.keystore --ks-pass pass:android --key-pass pass:android \
    --out mylg-remote.apk build/aligned.apk
```

Source layout:

| File | What it does |
|---|---|
| `src/com/amit/lgremote/SplashActivity.java` | code‑only animated splash (Canvas + `ValueAnimator`, tap to skip) |
| `src/com/amit/lgremote/MainActivity.java` | programmatic UI, settings, scan, voice search, cursor pad |
| `src/com/amit/lgremote/TvClient.java` | SSAP pairing, requests, buttons, text input, app launch, inputs, WoL |
| `src/com/amit/lgremote/WsClient.java` | minimal RFC6455 WebSocket client (trust‑all TLS for the TV's self‑signed cert) |
| `tools/make_icon.py` | generates `res/mipmap-*/ic_launcher.png` with PIL |
| `AndroidManifest.xml` | label, icon, SplashActivity (launcher) + MainActivity |

---

## Part 2 — Ad‑free YouTube on the LG TV

This section is the **complete record of what we did**, in the order it happened, with the exact commands.

### 2.1 Enable Developer Mode on the TV

1. Home → **LG Content Store** → search **Developer Mode** → Install → Open.
2. Sign in with an LG Developer account (create one at <https://webostv.developer.lge.com/> if needed).
3. Set **Dev Mode Status = ON** → confirm → TV reboots.
4. Open Developer Mode again → **Key Server = ON** → note the 6‑character passphrase (ours was `76B1A2`) → **leave that screen open** until the key is fetched.

### 2.2 Register the TV with the CLI

```bash
ares-setup-device -a LGTV \
  -i "username=prisoner" \
  -i "host=192.168.29.114" \
  -i "port=9922" \
  -i "default=true"

ares-setup-device --list
```

```
name            deviceinfo                    connection  profile
LGTV (default)  prisoner@192.168.29.114:9922  ssh         tv
emulator        developer@127.0.0.1:6622      ssh         tv
```

### 2.3 Fetch the SSH key

```bash
printf '76B1A2\n' | ares-novacom --device LGTV --getkey
# SSH Private Key: /home/amit/.ssh/LGTV_webos
```

### 2.4 Three gotchas we hit — and the exact fixes

| Symptom | Cause | Fix |
|---|---|---|
| `All configured authentication methods failed` | `ares-setup-device` never stored a `privatekey` for LGTV (only the emulator had one) | `ares-setup-device -m LGTV -i "privatekey=LGTV_webos_openssh"` |
| same failure, and `ssh-keygen -lf` says *"is not a key file"* | `ares-novacom` saves an **encrypted PEM** (`Proc-Type: 4,ENCRYPTED`), protected by the TV passphrase | `openssl rsa -in ~/.ssh/LGTV_webos -passin pass:76B1A2 -out /tmp/dec.pem` |
| `Cannot parse privateKey: Unsupported key format` | the CLI's bundled `ssh2@1.17.0` rejects plain PEM; it needs **OpenSSH format** | `ssh-keygen -p -N '' -f /tmp/key` → `-----BEGIN OPENSSH PRIVATE KEY-----` |
| direct `ssh` says *"no matching host key type"* / *"no mutual signature supported"* | this TV offers only legacy `ssh-rsa` | add `-o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa` |

Verification that worked:

```bash
ssh -i ~/.ssh/LGTV_webos_openssh -p 9922 \
    -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa \
    prisoner@192.168.29.114 'echo AUTH_OK; uname -a'
# AUTH_OK
# Linux LGwebOSTV 5.4.96-132.60.nattai.1 ... aarch64 GNU/Linux

ares-install -l -d LGTV -v     # connects; apps: [] is normal on this firmware
```

### 2.5 Install the ad‑free YouTube

The IPKs in `adfree-youtube/` use the **same app ID as the official YouTube** (`Package: youtube.leanback.v4`), so they *replace* it — the two cannot coexist. The project's requirement is to uninstall the original first.

Current build: **0.8.5** from the [NicholasBly fork](https://github.com/NicholasBly/youtube-webos) — enhanced schema-based ad blocking, QR/shop overlay removal, SponsorBlock, DeArrow, Return YouTube Dislike, guest mode, playback speed (webOS 23+), and support for webOS 3–25.

| File | For |
|---|---|
| `youtube.leanback.v4_0.8.5_all_webOS22+.ipk` | **2022+ TVs (webOS 22–25)** — default, lighter and optimized |
| `youtube.leanback.v4_0.8.5_all.ipk` | older TVs (webOS 3–21) |
| `youtube.leanback.v4_0.5.3_all.ipk` | archived previous build, kept for reference |

```bash
ares-install -r youtube.leanback.v4 -d LGTV          # removes old / official app
ares-install 'adfree-youtube/youtube.leanback.v4_0.8.5_all_webOS22+.ipk' -d LGTV
# Success
ares-launch -d LGTV youtube.leanback.v4
# Launched application youtube.leanback.v4
```

Confirm what's on the TV:

```bash
ssh -i ~/.ssh/LGTV_webos_openssh -p 9922 \
    -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa \
    prisoner@192.168.29.114 \
    'ls /media/developer/apps/usr/palm/applications/; \
     cat /media/developer/apps/usr/palm/applications/youtube.leanback.v4/appinfo.json | head'
# youtube.leanback.v4
# "title": "YouTube AdFree", "vendor": "webosbrew.org"
```

### 2.6 Finding it on the TV / killing the ads

- The launcher calls it **YouTube AdFree**, not "YouTube".
- Sideloading needs **one TV restart** before a tile appears: Settings → General → Restart, then Home → All Apps → add it to favorites (blue button or long‑press OK).
- The LG Content Store page for "YouTube" is only a catalog listing — don't press Install there or it overwrites the mod.
- To configure: open the app, press the **🟩 GREEN** button for the settings screen (ad blocking, SponsorBlock, DeArrow, themes, shortcuts). **🟥 RED** toggles black-screen/OLED mode. If the green button shows nothing, restart the TV / reinstall the IPK.
- Deleting "YouTube" from the TV menu also deletes the mod, because the app ID is identical. Just run the reinstall script afterwards.

### 2.7 Dev Mode expiry — and the one‑command recovery

Developer Mode lasts **1000 hours**; when it expires, LG uninstalls every app installed through it. The official YouTube does **not** come back automatically — reinstall it from LG Content Store, or put the mod back with:

```bash
# On the TV: Developer Mode -> Dev Mode Status ON -> Key Server ON -> new passphrase
./reinstall-adfree-youtube.sh <new-passphrase>       # prompts if omitted

# If the existing SSH key is still valid:
SKIP_KEY=1 ./reinstall-adfree-youtube.sh

# Don't auto-launch the app:
LAUNCH=0 ./reinstall-adfree-youtube.sh <passphrase>
```

The script: re‑registers the device (IP/port/key), fetches + decrypts + converts the SSH key, verifies the link, removes the old app, installs the IPK, launches it, and reminds you to press **EXTEND** in the Developer Mode app. Old keys are backed up to `~/.ssh/webos-key-backups/`.

To restore the **official** YouTube instead:

```bash
ares-install -r youtube.leanback.v4 -d LGTV
# then install YouTube from LG Content Store on the TV
```

---

## Command reference

| Command | Purpose |
|---|---|
| `bash build.sh` | build + sign `mylg-remote.apk` |
| `python3 tools/make_icon.py` | regenerate launcher icons |
| `adb install -r mylg-remote.apk` | install/upgrade on phone |
| `adb shell monkey -p com.amit.lgremote -c android.intent.category.LAUNCHER 1` | launch app |
| `ares-setup-device -a LGTV -i "host=..." -i "port=9922" -i "username=prisoner"` | add TV |
| `ares-setup-device -m LGTV -i "privatekey=LGTV_webos_openssh"` | attach key |
| `printf '<pass>\n' \| ares-novacom -d LGTV --getkey` | fetch key from TV |
| `ares-install -l -d LGTV` | verify connection / list dev apps |
| `ares-install -r youtube.leanback.v4 -d LGTV` | uninstall app by ID |
| `ares-install <file.ipk> -d LGTV` | sideload IPK |
| `ares-launch -d LGTV youtube.leanback.v4` | open app on TV |
| `./reinstall-adfree-youtube.sh <pass>` | full recovery after Dev Mode reset |

---

## Troubleshooting

| Problem | Fix |
|---|---|
| TV doesn't show pairing prompt | Phone and TV on same Wi‑Fi; TV settings allow network pairing |
| `Not connected` in the app | Settings → check IP → **Reconnect**; accept the prompt on TV |
| Voice search misses the search box | Use the **Search** key → **Send text to TV** for system fields, or re‑try voice (`en-IN`/`hi-IN`) |
| YouTube tile missing after sideload | Restart the TV, then check All Apps → add to favorites |
| Ads inside "YouTube AdFree" | Green button → enable **Ad blocking**; restart app/TV if the config screen won't open |
| Dev Mode expired, apps vanished | Re‑enable Dev Mode, get new passphrase, run `reinstall-adfree-youtube.sh` |
| `ssh-rsa` negotiation errors | Add `-o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa` |

---

## Repository map

```
.
├── AndroidManifest.xml                 # label, icon, SplashActivity + MainActivity
├── build.sh                            # no-Gradle build pipeline
├── mylg-remote.apk                     # signed, ready to install
├── adfree-youtube/
│   ├── youtube.leanback.v4_0.8.5_all_webOS22+.ipk   # default, webOS 22-25
│   ├── youtube.leanback.v4_0.8.5_all.ipk            # older webOS
│   └── youtube.leanback.v4_0.5.3_all.ipk            # legacy
├── reinstall-adfree-youtube.sh         # TV-side recovery script
├── src/com/amit/lgremote/
│   ├── SplashActivity.java             # animated splash (new in v1.1)
│   ├── MainActivity.java               # UI, settings, voice, cursor pad
│   ├── TvClient.java                   # SSAP protocol
│   └── WsClient.java                   # RFC6455 + TLS trust-all
├── tools/make_icon.py                  # icon generator
├── res/mipmap-*/ic_launcher.png        # launcher icon, 5 densities
└── docs/                               # icon, splash and app screenshots
```

## Credits

- webOS TV protocol knowledge: LG webOS Developer site and community.
- Ad‑free YouTube 0.8.5: [NicholasBly/youtube‑webos](https://github.com/NicholasBly/youtube-webos) (fork of [webosbrew/youtube‑webos](https://github.com/webosbrew/youtube-webos)).
- Built by Amit ([@amiitdev](https://github.com/amiitdev)).

*Personal project. Use on your own TV/phone only.*
