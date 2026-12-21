# PlainApp

English · [简体中文](README.zh-CN.md)

Manage your Android phone from your computer’s browser. Browse photos, move files, play music, or mirror your screen over your local network. No account or desktop app required.

**[Try the live demo](https://demo.plain.icu/)** with sample files and photos. No phone or installation required. The demo shows the newer web interface; your installed version may look different.

[<img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt='Get it on Google Play' height="80">](https://play.google.com/store/apps/details?id=com.ismartcoding.plain)
[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt='Get it on F-Droid' height="80">](https://f-droid.org/packages/com.ismartcoding.plain/)
[<img src="https://raw.githubusercontent.com/plainhub/plain-app/main/assets/get-it-on-github.png" alt='Get it on GitHub' height="80">](https://github.com/plainhub/plain-app/releases/latest)

PlainApp runs on **Android 9 or later**. The Google Play version does not include SMS or call-log access. For those features, use the F-Droid or GitHub version and grant the requested permissions.

[![PlainApp photo gallery with the Weekend sample album](https://plainapp.app/screenshots/home-hero/en/web-2-768.webp)](https://demo.plain.icu/)

[Watch the 9-second file download demo](https://plainapp.app/guides/android-to-pc/en/files.mp4)

## Open PlainApp in your browser

1. Connect your phone and computer to the same Wi-Fi network.
2. Open PlainApp on your phone and turn on browser access.
3. Enter the full address shown on your phone in your computer’s browser. Follow the sign-in prompt. If your phone asks you to approve the connection, confirm it there.

[Connection help and common questions](https://plainapp.app/docs/faq)

## What you can do

| Area | Features |
|---|---|
| **Files** | Search, tag, move, copy, rename, upload, ZIP, restore from Trash |
| **Photos** | Albums, tags, full-size preview, editing, original downloads |
| **Video and music** | Browser playback, playlists, queue, artists and folders |
| **Share links** | Read-only file or folder links with expiry and password options |
| **Nearby chat** | Messages, attachments and folder links |
| **Screen mirroring** | Live screen, phone audio and remote control |
| **SMS, calls, contacts** | Read and send SMS; view call logs and contacts |
| **Notifications** | See phone alerts in the browser; share clipboard text |
| **Apps and device info** | Export APKs; see storage, battery and network details |
| **Notes and RSS** | Markdown notes and a built-in feed reader |
| **TV** | Cast to a DLNA player or use PlainApp as a receiver |
| **Tools** | Pomodoro timer, bookmarks and sound meter |
| **USB** | Browse Android files through desktop Chrome |
| **Automation** | GraphQL API and optional remote terminal |

Features vary by build, device and permissions. Nearby chat can use LAN, Wi-Fi Aware or Bluetooth on supported devices. See [USB setup](https://plain.icu/usb) and the [API reference](https://plainapp.app/api-docs).

## Architecture and performance

- **Rust Core:** [plain-core](https://github.com/plainhub/plain-core) owns the local HTTP server, GraphQL API, file operations and SQLite indexes. Android uses Kotlin and Compose for the UI and calls the shared Core through JNI.
- **One web UI:** [plain-desktop](https://github.com/plainhub/plain-desktop) builds the Vue and TypeScript dashboard used in the browser and Tauri desktop app. Native and HTTP clients use the same main GraphQL schema.
- **Stream large files:** Direct file responses read in chunks of up to 64 KiB, not one whole-file buffer. HTTP Range requests let the browser seek without fetching the entire video.
- **Load smaller images:** The gallery shows cached thumbnails. Open a photo when you need the full-size image.

## Security and privacy

Local browser access does not need an online account or cloud relay.

| Scope | Current Core |
|---|---|
| HTTPS | TLS 1.3 / 1.2; hybrid `X25519MLKEM768` with compatible clients |
| Signed-in web traffic | XChaCha20-Poly1305 over HTTP and WebSocket in encrypted mode |
| Password login | OPAQUE; no password sent over the network |
| Pairing | Ed25519 signatures; ML-KEM-768 key agreement |
| One-to-one chat | XChaCha20-Poly1305 with the pairing key |
| Replay protection | Request IDs and WebSocket sequence numbers |

ML-KEM-768 uses a 1,184-byte temporary public key and a 1,088-byte ciphertext. Compare the pairing codes when prompted. Chat pairing does not grant file access. Use HTTPS: the HTTP page itself is not protected by TLS. These protections cover data in transit, not storage.

[Authentication](https://plainapp.app/api-docs/auth) · [Pairing](https://plainapp.app/docs/pairing-flow) · [Peer protocol](https://plainapp.app/api-docs/peer-graphql) · [Core source](https://github.com/plainhub/plain-core)

## How PlainApp compares

| Feature | **PlainApp** | AirDroid | KDE Connect | AnExplorer | Pushbullet |
|---|---|---|---|---|---|
| Open source | AGPL-3.0 | ✗ | GPL | Public source | ✗ |
| No cloud relay | Local web | Lite mode | Local pairing | Local web | Account-based |
| Encryption | TLS + XChaCha¹ | HTTPS / E2EE² | TLS | HTTP / HTTPS | Optional E2EE³ |
| Ad-free | Yes | Premium | Yes | Pro | Yes |
| Paid tier | ✗ | Premium | ✗ | Pro | Pro |
| Browser access | Dashboard | Web / Lite | Desktop app | Web file manager | Web / extension |
| Browse phone files | Web | Web | Desktop app | Web | Send only |
| Send SMS | Supported builds | Yes | Desktop app | ✗ | App / extension |
| Screen mirroring | Web | Web / desktop | ✗ | ✗ | ✗ |
| Stream media in browser | Yes | Yes | ✗ | Yes | ✗ |
| Mirror notifications | Web | Yes | Yes | ✗ | Yes |
| RSS reader | Yes | ✗ | ✗ | ✗ | ✗ |
| Markdown notes | Yes | ✗ | ✗ | Markdown editor | ✗ |
| Chat and file sharing | Direct | Nearby transfer | Direct files | Local files | Account-based |
| TV casting | DLNA | Screen mirroring | ✗ | DLNA / Chromecast | ✗ |
| Installable web app (PWA) | Supported browsers | ✗ | ✗ | ✗ | ✗ |
| No account required | Yes | Lite mode | Yes | Local access | ✗ |

**¹** PlainApp: see encrypted mode above. **²** AirDroid Lite uses HTTP; E2EE applies to its desktop client. **³** Pushbullet E2EE covers SMS, notifications and clipboard.

## Help and community

- [Documentation](https://plainapp.app/docs) · [Report a bug](https://github.com/plainhub/plain-app/issues)
- [Reddit](https://www.reddit.com/r/plainapp) · [Discord](https://discord.gg/RQWcS6DEEe)

QQ Group: 812409393

## Donate

[Support PlainApp on Ko-fi](https://ko-fi.com/ismartcoding) or scan the code with WeChat.

<img src="assets/donate-wechat.jpeg" alt="Donate with WeChat" width="160" />

## Build from source

Install JDK 21, the Android SDK and NDK, and Rust via rustup. From the repository root, build a debug APK:

```bash
./gradlew :app:assembleGithubDebug
```

A debug build does not require a release key. The APK is written under `app/build/outputs/apk/`.

### Work on plain-core

Keep [plain-core](https://github.com/plainhub/plain-core) next to this repository. Run from this repository root.

```bash
./scripts/core local        # Use local plain-core
./scripts/core local --off  # Stop using local paths
./scripts/core update       # Lock this project to the latest remote commit
```

Before publishing Rust consumer changes, publish Core first, run `./scripts/core update`, and commit the resulting `plain-rs/Cargo.lock` with the consumer source. Verify with local overrides disabled:

```bash
bash scripts/check-ui.sh
./gradlew :plain-common:testAndroidHostTest :shared:testAndroidHostTest
./gradlew :app:assembleDebug
```

CI also runs `./gradlew :shared:checkAppFeatureParity` to compare Kotlin's `AppFeatureType` with the Cargo-locked Core enum. The check requires Node.js; normal Android builds do not run it.

### Change a workflow

Actions in `.github/workflows` are pinned by commit and recorded in `actions.lock`, GitHub's [workflow dependency lockfile](https://docs.github.com/en/actions/how-tos/secure-your-work/lock-workflow-dependencies). After you add or change a `uses:` line, regenerate it with the GitHub CLI extension and commit it with the workflow:

```bash
gh extension install github/gh-actions-lock
gh actions-lock --no-narrow
```

### Sign a release build

1. Create your own signing key at `app/release.jks`.

```bash
keytool -genkeypair -v -keystore ./app/release.jks -alias release -keyalg RSA  -keysize 4096 -validity 36500
```

2. Create `keystore.properties` at the repository root. Fill in your passwords locally and do not commit this file or the key.

```
storePassword=
keyPassword=
keyAlias=release
storeFile=release.jks
```

See [release signing](https://plainapp.app/docs/release-signing) for how official downloads are signed and how to verify them.

## License

PlainApp is licensed under the [GNU AGPL v3](LICENSE).
