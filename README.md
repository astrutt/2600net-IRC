# 2600net IRC

<!-- Replace <OWNER>/<REPO> with your GitHub repository path once published -->
[![Release](https://img.shields.io/github/v/release/<OWNER>/<REPO>?label=release&color=blue)](https://github.com/<OWNER>/<REPO>/releases)
[![Build APK](https://img.shields.io/github/actions/workflow/status/<OWNER>/<REPO>/release-apk.yml?label=APK%20build)](https://github.com/<OWNER>/<REPO>/actions/workflows/release-apk.yml)
![Android API 24+](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)
![License: Unspecified](https://img.shields.io/badge/license-unspecified-lightgrey)

A multi-server Android IRC client built with **Kotlin** and **Jetpack Compose (Material 3)**, pre-configured with **2600net** (`irc.scuttled.net:6697`, SSL/TLS). It combines a resilient dual-engine TLS stack, hardware-backed credential encryption, encrypted portable backups, local Room logging, CTCP support, mIRC formatting, and customizable terminal themes.

- **Current version:** `v17.0` (`versionCode = 17`)
- **Application ID:** `com.aistudio.scuttleirc.k4x9mw`
- **Minimum Android version:** Android 7.0 (API 24) · **Target SDK:** 36 · **Compile SDK:** 36.1
- **Website:** [https://scuttled.net](https://scuttled.net)

---

## Screenshots

<!-- Add captured PNGs to a docs/screenshots/ folder and update the paths below -->

| Chat Workspace | Navigation Drawer | Networks & TLS Pinning | Settings & Themes | Logs & Backups |
| :---: | :---: | :---: | :---: | :---: |
| *Screenshot placeholder*<br>`docs/screenshots/chat.png` | *Screenshot placeholder*<br>`docs/screenshots/drawer.png` | *Screenshot placeholder*<br>`docs/screenshots/networks.png` | *Screenshot placeholder*<br>`docs/screenshots/settings.png` | *Screenshot placeholder*<br>`docs/screenshots/logs.png` |

---

## Features

### Multi-Server Networking & Presets
- Connect to multiple IRC networks concurrently, kept alive in the background by a dedicated foreground service (`IrcForegroundService` with `remoteMessaging` service type).
- Ships pre-seeded with **2600net** (`irc.scuttled.net:6697`, SSL/TLS, auto-join `##2600`), plus quick-add presets for:
  - **Libera.Chat** (`irc.libera.chat:6697`, SSL/TLS, `#libera`)
  - **OFTC** (`irc.oftc.net:6697`, SSL/TLS, `#oftc`)
  - **EFnet** (`irc.efnet.org:6697`, SSL/TLS, `#efnet`)
- Per-server authentication options: **None**, **SASL PLAIN**, and **NickServ Identify**.
- Optional per-server auto-connect, auto-join channel list (with optional channel keys), and custom quit/part/away messages.
- Automatic server lag tracking and disconnect/mention notifications.

### Navigation Drawer & Channel Management
- **Collapsible server sections** and collapsible **`Channels (N)` sub-lists** inside each server.
- Collapsed states persist across app restarts via Jetpack DataStore.
- Collapsed headers display **aggregated unread and mention badge totals** so you never miss activity.
- Channel entries use a Forum icon instead of a redundant `#` prefix; the icon is highlighted when saved to auto-join.
- **Long-press a channel icon** to toggle saving that channel to auto-join (with haptic feedback and confirmation toast).
- Configurable alphabetical channel sorting and optional auto-join-first ordering.

### Chat Experience & Formatting
- Full **mIRC color and formatting rendering** (toggleable).
- Configurable timestamps (show/hide, 24-hour vs. 12-hour clock, optional seconds).
- Deterministic **colorized nicknames** and optional **user mode symbols** (`@`, `+`, `%`) across both chat messages and the channel user list.
- **Nick autocomplete suggestions** as you type.
- Presence events (`JOIN`, `PART`, `QUIT`, `NICK`) can be shown, hidden, or **collapsed into compact expandable summary rows**.
- Unified **Close Keyboard on Send** toggle affecting both the keyboard Enter/Send key and the on-screen Send button (OFF falls back to system default).
- Notice routing toggle (keep notices in status/current context vs. route to active buffer).

### CTCP, Ignores, Highlights & Logging
- Built-in CTCP engine supporting `ACTION`, `CLIENTINFO`, `FINGER`, `PING`, `SOURCE`, `TIME`, `USERINFO`, and `VERSION`.
- Configurable **CTCP stealth mode** and **flood protection** (max 3 replies per sender / 6 replies per server per 10-second window).
- Custom global and per-server **ignore rules** (nick or hostmask) and **highlight words**.
- **Local Room database logging** with per-server defaults and per-channel overrides (`/log on|off|default`), plus log browsing and export.
- Integrated **[scuttled.net/paste](https://scuttled.net/paste/)** uploader (aligned with `v1.1.5`) supporting text pastes (`500 KB`), images (`10 MB`), video/GIFs (`50 MB`), and any file/audio (`50 MB`), with **Unlisted (default) / Public** visibility switching, **dead drop (burn after read)** support, long-paste prompts, expiry display, and saved deletion tokens.

### Themes
Seven built-in palettes with instant switching:

| Theme | Description |
| :--- | :--- |
| **Follow System** | Obsidian in dark mode, Paper Light in light mode |
| **Obsidian** *(default)* | Signature slate-dark terminal |
| **AMOLED** | True black OLED canvas |
| **Retro CRT** | Classic green phosphor terminal |
| **Amber CRT** | Warm vintage amber display |
| **Paper Light** | Crisp daylight terminal |
| **Solarized Light** | Warm parchment low-glare light |

### Permissions
| Permission | Purpose |
| :--- | :--- |
| `INTERNET` | IRC server connections and `scuttled.net/paste` uploads |
| `ACCESS_NETWORK_STATE` | Connectivity awareness for reconnect handling |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_REMOTE_MESSAGING` | Keeps IRC sessions connected in the background |
| `POST_NOTIFICATIONS` | Mentions, private messages, disconnect alerts, and ongoing connection notification |

---

## Slash Commands Reference

| Command | Usage | Description |
| :--- | :--- | :--- |
| `/help` | `/help` | Show available commands in the current buffer |
| `/join`, `/j` | `/join #channel [key]` | Join a channel (with optional channel key) |
| `/part`, `/leave` | `/part [message]` | Leave the active channel |
| `/quit`, `/disconnect` | `/quit [message]` | Disconnect from the active server |
| `/nick` | `/nick <new_nick>` | Change your nickname |
| `/me` | `/me <action>` | Send a CTCP `ACTION` message in a channel or PM |
| `/msg`, `/privmsg` | `/msg <target> <text>` | Send a private message to a nick or channel |
| `/query`, `/q` | `/query <nick>` | Open a private message buffer with a user |
| `/notice` | `/notice <target> <text>` | Send an IRC `NOTICE` |
| `/topic` | `/topic [new_topic]` | View or set the current channel topic |
| `/whois` | `/whois <nick>` | Request WHOIS information for a user |
| `/away` | `/away [message]` | Mark yourself away with an optional reason |
| `/back` | `/back` | Clear your away status |
| `/kick` | `/kick <nick> [reason]` | Kick a user from the active channel |
| `/mode` | `/mode <modes> [args]` | Set channel or user modes |
| `/names` | `/names` | Refresh the user list for the active channel |
| `/log` | `/log [on\|off\|default]` | View or override logging for the active buffer |
| `/paste` | `/paste [text]` | Open the `scuttled.net/paste` sheet, or upload inline text directly |
| `/ping` | `/ping <nick\|#chan> [arg]` | Send a CTCP `PING` |
| `/version` | `/version <nick\|#chan>` | Send a CTCP `VERSION` request |
| `/time` | `/time <nick\|#chan>` | Send a CTCP `TIME` request |
| `/finger` | `/finger <nick\|#chan>` | Send a CTCP `FINGER` request |
| `/userinfo` | `/userinfo <nick\|#chan>` | Send a CTCP `USERINFO` request |
| `/clientinfo` | `/clientinfo <nick> [cmd]` | Send a CTCP `CLIENTINFO` request |
| `/source` | `/source <nick\|#chan>` | Send a CTCP `SOURCE` request |
| `/ctcp` | `/ctcp <target> <cmd> [arg]` | Send any CTCP command |
| `/ignore` | `/ignore [-global] [nick\|mask]` | List ignores or add a per-server / global (`-global` / `-g`) rule |
| `/unignore` | `/unignore <nick\|mask>` | Remove an ignore rule |
| `/raw`, `/quote` | `/raw <IRC line>` | Send a raw IRC protocol command |
| `/clear` | `/clear` | Clear ephemeral messages and stored logs for the active buffer |

*Any unrecognized `/command` is forwarded as a raw uppercase IRC command when connected.*

---

## Settings Reference

All preferences are stored locally in Jetpack DataStore (`scuttle_irc_prefs`) and included in encrypted configuration backups (drawer collapse states are stored locally only).

| Setting | Default | Notes |
| :--- | :--- | :--- |
| App Theme | `Obsidian` | Choose from 7 palettes including `Follow System` |
| Chat Font Size | `13 sp` | Adjustable from `10 sp` to `20 sp` |
| Show Timestamps | `ON` | Display message timestamps in chat |
| 24-Hour Clock | `ON` | Use 24-hour (`ON`) or 12-hour (`OFF`) time format |
| Show Seconds | `OFF` | Include seconds in message timestamps |
| Show User Mode Symbols | `OFF` | Show `@`, `+`, `%` prefixes in chat and channel user list |
| Colorize Nicknames | `ON` | Assign distinct deterministic colors to nicknames |
| Show Nick Changes, Joins & Parts | `ON` | Display `JOIN`, `PART`, `QUIT`, and `NICK` events |
| Collapse Nick Changes, Joins & Parts | `OFF` | Group consecutive presence events into tap-to-expand summary rows |
| Suggest Nicknames as You Type | `ON` | Show inline nick completion suggestions while composing |
| Route Notices to Active Buffer | `OFF` | Display server notices inside the currently active buffer |
| Render mIRC Colors | `ON` | Parse and render mIRC color/style control codes |
| Close Keyboard on Send | `ON` | Dismiss keyboard on both Enter/Send key and Send button (`OFF` = system default) |
| Sort Channels Alphabetically | `ON` | Sort channel lists alphabetically in the drawer |
| Sort Auto-Join Channels First | `OFF` | Place saved auto-join channels above other channels |
| Notify on Mentions | `ON` | Post notifications for highlights and mentions |
| Notify on Disconnect | `ON` | Post notifications when a server disconnects |
| Default Quit Message | `2600net IRC — Leaving the network` | Used when `/quit` has no argument |
| Default Part Message | `Leaving channel` | Used when `/part` has no argument |
| Default Away Message | `Away from keyboard` | Used when setting away status |
| CTCP Stealth Mode | `OFF` | Suppress automatic replies to incoming CTCP requests |
| CTCP Flood Protection | `ON` | Rate-limit CTCP replies (3/sender, 6/server per 10s) |
| CTCP VERSION Reply | `2600net IRC v<version> (Android) — https://scuttled.net` | Dynamically tracks `BuildConfig.VERSION_NAME` unless customized |
| CTCP USERINFO Reply | `2600net IRC User` | Custom reply for CTCP `USERINFO` queries |

---

## Security, TLS & Encrypted Backups

### Dual-Engine TLS Stack (`IrcTlsHelper.kt`)
- Bundles **Bouncy Castle** (`bcprov-jdk18on:1.80` + `bctls-jdk18on:1.80`) as a **locally scoped `BouncyCastleJsseProvider`**—never registered globally in `java.security.Security`, avoiding collisions with Android's built-in provider, Keystore, or OkHttp.
- **Engine ordering:**
  - **Android 10+ (native TLS 1.3 available):** Attempts native system TLS 1.3/1.2 first, then falls back to `BCJSSE` Modern (TLS 1.3/1.2), `BCJSSE` TLS 1.2 Expanded, and `BCJSSE` TLS 1.2 No-SNI.
  - **Android 8–9 (no OS TLS 1.3):** Leads with `BCJSSE` Modern (TLS 1.3/1.2), then `BCJSSE` TLS 1.2 tiers, then system TLS 1.2 fallback.
  - **Legacy TLS 1.1/1.0 tier:** Strictly restricted to **Android 8–14 (API < 35)** as a last-resort compatibility tier and **never attempted on Android 15+**.
- **Network resilience:** Resolves IPv4 addresses before IPv6 (with a 4 s connect timeout for secondary IPv6 when IPv4 is present, vs. 10 s otherwise), skips unreachable IPs across tiers, and paces same-IP retries by 1.5 s to avoid IRCd connect-flood throttling.
- **Certificate validation & TOFU pinning:** Always verifies peer hostnames strictly in CA mode (including on no-SNI and BCJSSE paths). On untrusted, self-signed, expired, or mismatched certificates, handshake fallback stops immediately and prompts the user to review and optionally **pin the SHA-256 fingerprint** (constant-time `MessageDigest.isEqual` check on subsequent connects).

### Credential Encryption at Rest (`CredentialCipher.kt`)
- Server passwords, SASL passwords, and NickServ passwords stored in Room are encrypted with a **hardware-backed Android Keystore AES-256-GCM key** (`enc:v1:` format with randomized IVs and AAD `scuttle-irc-cred-v1`).
- Key material never leaves the device keystore.
- `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` explicitly exclude the local Room database directory and `scuttle_irc_wrapped_keys.xml` from Android cloud backups and device-to-device transfers.

### Encrypted Portable Backups (`.scuttlebackup`)
- Implemented in `BackupCrypto.kt` and `ConfigBackupManager.kt`.
- **Cryptography:** **PBKDF2-HMAC-SHA256** (210,000 iterations, random 16-byte salt; legacy SHA-1 decrypt supported for compatibility) + **AES-256-GCM** (random 12-byte IV, 128-bit tag). Header fields (`app`, `formatVersion`, `kdf`, `iterations`, `cipher`) are authenticated via GCM Additional Authenticated Data (AAD).
- Minimum passphrase length: **8 characters**.
- **Contents:** Server profiles, channel preferences (mute & logging overrides), highlight words, ignore entries, and app settings. **Passwords** and **chat logs** are optional (import caps chat logs at 100,000 entries).
- **Import modes:** `MERGE` (add alongside existing data) or `REPLACE`.

---

## Developer Guide

### Prerequisites
- **JDK 21** for Gradle execution (CI uses Temurin 21; bytecode target is Java 11)
- **Android SDK** with platform **API 36 (minor 1)**
- **AGP:** `9.1.1` · **Kotlin:** `2.4.21` · **Compose BOM:** `2024.09.00` · **Room:** `2.7.0` (KSP `2.3.14`) · **DataStore:** `1.1.7` · **OkHttp:** `4.10.0` · **Bouncy Castle:** `1.80`

### Project Architecture
```text
app/src/main/java/com/example/
├── AppVersionInfo.kt              # Version helpers backed by BuildConfig.VERSION_NAME
├── MainActivity.kt                # Single-activity Compose entry point
├── ScuttleIrcApp.kt               # Application initialization
├── data/
│   ├── IrcRepository.kt           # Unified data access & default 2600net seeding
│   ├── db/                        # Room entities, DAOs, and ScuttleDatabase
│   └── prefs/                     # DataStore AppPreferencesRepository & AppSettings
├── irc/
│   ├── IrcConnectionManager.kt    # Multi-server lifecycle & slash command router
│   ├── IrcServerSession.kt        # Per-server socket/protocol session
│   ├── IrcTlsHelper.kt            # Dual-engine TLS, fallback tiers & TOFU pinning
│   ├── IrcProtocolParser.kt       # RFC IRC message parser
│   ├── IrcForegroundService.kt    # Background keep-alive foreground service
│   ├── IrcNotificationHelper.kt   # Mention & disconnect notifications
│   ├── CtcpEngine.kt              # CTCP handling, stealth mode & flood control
│   ├── MircFormatting.kt          # mIRC color/style parser & renderer
│   ├── ScuttledPasteClient.kt     # scuttled.net/paste HTTP upload/delete client
│   ├── ScuttledPasteParser.kt     # Response validation & long-paste detection
│   ├── ChatDisplayHelpers.kt      # Timestamps, nick colors, sorting & badge totals
│   ├── IgnoreMatcher.kt           # Nick/hostmask ignore matching
│   ├── LoggingPolicy.kt           # Server default vs. per-channel logging rules
│   ├── NoticeRouter.kt            # Notice routing logic
│   └── ServerLagTracker.kt        # PING/PONG latency tracking
├── security/
│   ├── CredentialCipher.kt        # Android Keystore AES-256-GCM credential encryption
│   ├── BackupCrypto.kt            # PBKDF2-HMAC-SHA256 + AES-256-GCM backup crypto
│   ├── ConfigBackupManager.kt     # Portable .scuttlebackup serialization & import
│   ├── Base64Codec.kt             # Portable Base64 helper
│   └── SimpleJson.kt              # Dependency-free JSON encoder/decoder
└── ui/
    ├── IrcViewModel.kt            # StateFlow-based UI state & actions
    ├── components/                # Shared terminal UI, paste sheet & dialogs
    ├── screens/                   # ChatWorkspace, Drawer, Networks, Editor, Logs, Settings
    └── theme/                     # 7 color palettes, typography & Material 3 theme
```

### Building Locally
Build a debug APK:
```bash
./gradlew :app:assembleDebug
```

Build with custom version overrides (the same properties used by CI):
```bash
./gradlew :app:assembleDebug -PappVersionName=17.1 -PappVersionCode=18
```

For a release APK, configure the upload keystore environment variables read by `app/build.gradle.kts` (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`, key alias `upload`) and run:
```bash
./gradlew :app:assembleRelease
```

### Running Unit Tests
The project includes pure-JVM unit test suites under `app/src/test/java/com/example/`:

```bash
./gradlew :app:testDebugUnitTest \
  --tests "com.example.ChatDisplayHelpersTest" \
  --tests "com.example.ChatScrollFollowStateTest" \
  --tests "com.example.CredentialSecurityAndBackupTest" \
  --tests "com.example.CtcpEngineTest" \
  --tests "com.example.IgnoreMatcherTest" \
  --tests "com.example.IrcProtocolTest" \
  --tests "com.example.IrcTlsTest" \
  --tests "com.example.LoggingPolicyTest" \
  --tests "com.example.NoticeRouterTest" \
  --tests "com.example.ScuttledPasteParserTest" \
  --tests "com.example.ServerLagTrackerTest" \
  --tests "com.example.ThemeSupportTest" \
  --tests "com.example.ExampleUnitTest"
```

> **Note:** Running unfiltered `:app:testDebugUnitTest` also invokes `ExampleRobolectricTest`, which requires downloadable Robolectric runtime artifacts. Use the targeted `--tests` filter above in offline environments.

### Automated Releases (GitHub Actions)
`.github/workflows/release-apk.yml` automates APK packaging and SHA-256 checksum generation:
- **Triggers:** Publishing a GitHub Release, pushing a `v*` tag, or manually running `workflow_dispatch` (with optional `version_name`, `version_code`, and `create_release` inputs).
- **Signing:** Add the following repository secrets under **Settings → Secrets and variables → Actions** for release-signed builds:
  - `KEYSTORE_BASE64` (base64-encoded upload keystore with key alias `upload`)
  - `STORE_PASSWORD`
  - `KEY_PASSWORD`
- If those secrets are not configured, the workflow falls back to building a debug-signed APK (`2600net-irc-v<version>-debug.apk`).
- Every run uploads the APK and `.sha256` checksum as workflow artifacts and cleans up temporary keystore files afterward.

---

## Contributing & Issue Reporting

### Reporting Issues
When filing a bug report, please include:
1. App version (e.g., `v17.0`) and Android version / device model.
2. Steps to reproduce, expected behavior, and actual behavior.
3. For connection or TLS issues, include the diagnostic lines shown in the status buffer or error dialog.
4. **Redact sensitive data** before posting—never include server/SASL/NickServ passwords, private messages, backup passphrases, or paste deletion tokens.

### Submitting Pull Requests
1. Keep changes focused and modular, following the existing `data/`, `irc/`, `security/`, and `ui/` package structure.
2. Avoid committing keystores, `.env` files, or secrets.
3. Run the pure-JVM unit tests (and `./gradlew :app:assembleDebug` when changing Android/UI code) before opening a pull request.
4. Add unit tests under `app/src/test/java/com/example/` for new protocol, TLS, security, or display logic.

---

## License

No `LICENSE` file is currently present in this repository. License terms are **unspecified** until the project maintainer adds a `LICENSE` file.
