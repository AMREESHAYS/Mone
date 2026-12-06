<div align="center">

<img src="images/logo.png" width="128" alt="Mone logo" />

# Mone

**Download videos from Instagram, Pinterest, X & 1000+ sites — straight to your gallery.**

A clean, open-source Android video downloader powered by [yt-dlp](https://github.com/yt-dlp/yt-dlp).

<br/>

[![Release](https://img.shields.io/github/v/release/AMREESHAYS/Mone?style=for-the-badge&color=FFC93C&labelColor=1A1A1A)](https://github.com/AMREESHAYS/Mone/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/AMREESHAYS/Mone/total?style=for-the-badge&color=FFC93C&labelColor=1A1A1A)](https://github.com/AMREESHAYS/Mone/releases)
[![License](https://img.shields.io/github/license/AMREESHAYS/Mone?style=for-the-badge&color=FFC93C&labelColor=1A1A1A)](LICENSE)
[![Stars](https://img.shields.io/github/stars/AMREESHAYS/Mone?style=for-the-badge&color=FFC93C&labelColor=1A1A1A)](https://github.com/AMREESHAYS/Mone/stargazers)

![Platform](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![yt-dlp](https://img.shields.io/badge/powered%20by-yt--dlp-red?style=flat-square)

<br/>

<a href="https://github.com/AMREESHAYS/Mone/releases/latest">
<img src="https://img.shields.io/badge/⬇%20Download%20APK-FFC93C?style=for-the-badge&labelColor=1A1A1A&color=FFC93C" alt="Download APK" height="44" />
</a>

</div>

<br/>

<div align="center">
<img src="images/screenshot-home.png" width="300" alt="Mone home screen" />
</div>

<br/>

## ✨ Features

- 🔗 **Paste & download** — reels, posts, and videos from 1000+ sites yt-dlp supports.
- 🎚️ **Quality picker** — choose Best / 1080p / 720p, or **Audio only (M4A)** to grab just the sound. Mone remembers your last choice, and the share dialog offers the same options.
- ✂️ **Clip trimmer** — keep only a section of a video or audio track (e.g. `0:30`–`1:15`). The full file is downloaded, then cut without re-encoding, so cuts land on the nearest keyframe.
- 🖇️ **Download queue** — paste multiple links at once; they process a few at a time with a live list, per-item cancel, the reason a download failed, and one-tap **Retry**. Downloads Android kills mid-way are offered for restart next time you open Mone.
- 🌆 **Image links too** — direct image URLs are fetched straight to your gallery.
- 📲 **Share to Mone** — share a reel straight from Instagram into the app. No copy-paste.
- 🔐 **In-app Instagram login** — sign in with your own account for login-gated reels. Your session is kept in the app's private internal storage (never shared), and the login shows *your* device, not a fake one.
- 🎬 **Real quality, ready to play** — on sites that serve video and audio separately (e.g. Instagram, X, Pinterest), downloads the best of each and merges them with ffmpeg (no re-encode), instead of settling for a lower-quality combined file. H.264 is preferred so every phone plays the result. Sites with only one combined file get that file. Files are named after the video's title.
- 💬 **WhatsApp status saver** — browse statuses you've viewed and **save them all** to your gallery, organized by date.
- 🔔 **Notifications & background downloads** — downloads keep running when you leave the app; tap the notification to play.
- 🕑 **History & queue** — everything you've downloaded, one tap to replay; long-press to share the file, copy the original link or download it again.
- 🔄 **Update check** — the app checks GitHub for new releases and offers to install them. The yt-dlp engine is bundled, so it updates with each app release.

## 📥 Install

> [!IMPORTANT]
> **Requires a 64-bit Android phone** (`arm64-v8a`) running **Android 7.0+**. The download engine (embedded Python + yt-dlp + ffmpeg) ships 64-bit binaries only, so Mone **cannot install on 32-bit-only devices** (`armeabi-v7a`) — you'll get `INSTALL_FAILED_NO_MATCHING_ABIS`. Practically every phone since ~2017 is 64-bit; only some very low-end/old models are affected.

1. Download the latest **`Mone-vX.Y.Z-arm64-v8a.apk`** from the [**Releases**](https://github.com/AMREESHAYS/Mone/releases/latest) page. It fits every phone Mone supports. `Mone-vX.Y.Z-universal.apk` also includes `x86_64` libraries for emulators and is about 11 MB bigger. Mone's engine has no 32-bit (`armeabi-v7a`, `x86`) builds, so there are no APKs for those.
2. Open it on your Android phone and allow **install from unknown sources**.
3. On first launch, grant **All files access** (to save into the `Mone` folder) and **notifications**.

> Sideload only — not on Google Play, by design.

### 📱 Xiaomi / MIUI / HyperOS users — important

MIUI aggressively freezes background apps, which can interrupt downloads. For reliable **background downloads**, give Mone these once:

1. **Autostart** — Settings → Apps → **Mone** → enable **Autostart**
   *(or Security app → Permissions → Autostart → turn on Mone).*
2. **No battery restrictions** — Settings → Apps → **Mone** → **Battery saver** → set to **No restrictions**.
3. **Lock in recents** — open Recents, swipe down on Mone's card (or long-press it) → tap the **lock** 🔒 so the system won't kill it.

Other heavy-handed skins (Samsung One UI, Oppo/Realme ColorOS, Vivo Funtouch) have similar "Autostart" / "Allow background activity" toggles — enable them for Mone too.

## 🚀 Usage

- **Any video:** paste the link and tap **Download**.
- **Instagram reels:** share or paste the link. If a reel needs an account, tap **Log in to Instagram** once and sign in with your own account.
- **From other apps:** hit **Share → Mone** and confirm.

## 🌐 Site support

yt-dlp knows 1000+ sites, but many block the free on-device engine (no browser impersonation, no JavaScript runtime) or need an account. Tested in October 2026 by downloading a current public post from each site in Mone itself (bundled yt-dlp 2026.06.09, no login):

| | Sites |
|---|---|
| ✅ Works | X / Twitter (up to 4K), Pinterest, Rumble, Twitch clips, Kick clips, LinkedIn, Snapchat Spotlight, Bluesky, Imgur, VK, Archive.org, SoundCloud, Bandcamp, Mixcloud (slow) |
| ⚠️ Some links | Facebook (public videos only) |
| 🔐 Login for some | Instagram (public reels usually work without logging in; use the in-app login for the rest) |
| ❌ Doesn't work | Vimeo, TikTok, Tumblr, 9GAG, Dailymotion and Bilibili (block the engine; Dailymotion and Bilibili since late 2026), Reddit (needs a logged-in account; Mone only supports Instagram login), Threads (not supported by yt-dlp) |
| 🎲 Unreliable | YouTube (see FAQ) |

Sites change often, so this list can go out of date between releases.

## 🛠️ Build from source

Requires Android Studio, JDK 17+, and an `arm64-v8a` device. An `x86_64` emulator runs the app, but ffmpeg-kit ships no `x86_64` libraries, so trimming, merging and audio conversion fail there.

```bash
git clone https://github.com/AMREESHAYS/Mone.git
cd Mone
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-arm64-v8a-debug.apk (phones) and app-universal-debug.apk
```

## 🧩 How it works

Mone is a thin Kotlin front-end. The heavy lifting is done by:

| Layer | Library |
|-------|---------|
| Download engine | [**yt-dlp**](https://github.com/yt-dlp/yt-dlp) (embedded Python via [yt-dlp-android](https://github.com/ffmpegkit-maintained/yt-dlp-android)) |
| Media merging | [**ffmpeg-kit**](https://github.com/ffmpegkit-maintained/ffmpeg-kit) |
| Auth | WebView Instagram login → local cookies |

## ⚠️ Limitations

- Some Instagram reels require logging in with your own account.
- Vimeo, TikTok, Tumblr, 9GAG, Dailymotion, Bilibili and Reddit don't work (see [Site support](#-site-support)).
- Uses the free/LGPL ffmpeg build — some codecs and max-resolution merges may be limited.
- yt-dlp is bundled at a fixed version and only updates with new app releases; sites change often, so an extractor can break until the next release.
- Built on a young third-party library — treat as experimental.

## ❓ FAQ

**Why won't it install on my phone? (`INSTALL_FAILED_NO_MATCHING_ABIS`)**
Your phone is **32-bit (`armeabi-v7a`)** and Mone requires a **64-bit (`arm64-v8a`)** device. This isn't a packaging choice we can toggle: the download engine is a bundled **Python + yt-dlp + ffmpeg**, and those libraries only publish **64-bit** binaries — there are no 32-bit versions to include. Forcing the install wouldn't help either, since 64-bit code can't run on a 32-bit system. Nearly every phone since ~2017 is 64-bit; only some very old/low-end models are affected. Use a 64-bit phone, or download on a PC.

**Why does YouTube sometimes fail when Instagram/Pinterest work?**
YouTube is the hardest target: it rate-limits automated requests (HTTP 429), demands a "confirm you're not a bot" login, and needs a JavaScript runtime to solve its signature challenge — which this on-device engine doesn't have. It may work intermittently, but it's unreliable by nature. Instagram, Pinterest, X and most sites are solid.

**Do I have to log in to Instagram?**
Only for login-gated reels. Instagram serves nothing to anonymous requests for those, so you sign in with **your own** account once; the session stays in the app's private storage on your device and is never shared.

## 🤝 Contributing

Issues and pull requests are welcome. Fork it, branch, and open a PR.

> **Note for forkers:** this repo's commit history was rewritten in July 2026 to correct commit authorship, and the repository was detached from its earlier fork network. If you have an **older fork**, please **re-fork from the current `main`** to avoid stale history.

## 📄 Disclaimer

Mone is for **personal use only**. Downloading content may violate the terms of service of Instagram, YouTube, Pinterest, and other platforms, and redistributing others' content may infringe copyright. **You are solely responsible for how you use this app.** It is not affiliated with, endorsed by, or connected to any of these platforms.

## 🙏 Credits

- [yt-dlp](https://github.com/yt-dlp/yt-dlp) — the download engine
- [yt-dlp-android](https://github.com/ffmpegkit-maintained/yt-dlp-android) — Android bindings
- [ffmpeg-kit](https://github.com/ffmpegkit-maintained/ffmpeg-kit) — media muxing

## 📜 License

[GPL-3.0](LICENSE) © [AMREESHAYS](https://github.com/AMREESHAYS)

<div align="center">
<br/>
Made with 🍌 and yt-dlp
</div>
