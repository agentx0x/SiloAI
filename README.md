<div align="center">

<img src="docs/banner.svg" alt="SiloAI — Isolated Multi-AI Workspace for Android" width="100%" />

<br/>
<br/>

[![License: MIT](https://img.shields.io/badge/License-MIT-1A3DA8.svg?style=for-the-badge)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-0F172A.svg?style=for-the-badge&logo=android&logoColor=C8F338)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-1A3DA8.svg?style=for-the-badge&logo=kotlin&logoColor=white)](build.gradle.kts)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-0F172A.svg?style=for-the-badge&logo=jetpackcompose&logoColor=C8F338)](app/build.gradle.kts)
[![Release APK](https://img.shields.io/badge/APK-v1.1.2%20(2.2%20MB)-C8F338.svg?style=for-the-badge&labelColor=0F172A)](releases/SiloAI-v1.1.2.apk)

<p>
  <strong>Run multiple accounts across Claude, ChatGPT, Gemini, DeepSeek, Grok, Perplexity, Muse, Manus, and custom AI hosts</strong><br/>
  with per-account cookie isolation, built-in HTTP/SOCKS5 proxy routing, dual-send Split View, and broadcast prompting.
</p>

[Download APK (v1.1.2)](releases/SiloAI-v1.1.2.apk) •
[UI Showcase](#-ui-showcase) •
[Architecture](#-architecture) •
[Build from Source](#-build-from-source) •
[Security Model](#-security--privacy-model)

</div>

---

## Why SiloAI?

Managing multiple AI subscriptions, regional accounts, or work vs. personal logins on Android normally means juggling browsers, incognito tabs, and VPN toggles. **SiloAI** gives every AI account its own isolated container, optional dedicated proxy, and cross-model workflow tools in a single **2.2 MB** native Kotlin app.

| Capability | Standard Mobile Browser | SiloAI |
| :--- | :---: | :---: |
| Multiple accounts per AI provider (e.g. 3 Claude + 2 ChatGPT) | Manual sign-out / containers | **Isolated WebView profiles per account** |
| Per-account HTTP/S & SOCKS5 proxy with authentication | Not supported | **Built-in local relay + failover pools** |
| Compare two AIs side by side with one prompt | Copy/paste across tabs | **Adaptive Split View + Dual-Send bar** |
| Broadcast one prompt with `{{variables}}` across AIs | Manual | **Ask All + in-workspace Insert & Next stepper** |
| Proxy-aware file downloads without leaking real IP | Direct download leak | **Downloads routed through active proxy + profile cookies** |
| Offline encrypted config transfer between devices | Manual setup | **AES-256-GCM file, clipboard, or QR code** |

---

## UI Showcase

Captured directly on Android (Light & Dark themes):

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/01-home.png" alt="SiloAI Home Light" width="240" /><br/>
      <sub><b>Home (Light)</b> — Quick continue, prompt bar, categories &amp; providers</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/06-home-dark.png" alt="SiloAI Home Dark" width="240" /><br/>
      <sub><b>Home (Dark)</b> — Native dark surface palette &amp; instant switching</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/02-accounts.png" alt="SiloAI Accounts" width="240" /><br/>
      <sub><b>Accounts</b> — Isolated profiles, ordering, clear session &amp; proxy binding</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/03-ask-all.png" alt="SiloAI Ask All" width="240" /><br/>
      <sub><b>Ask All</b> — Template variables, broadcast queue &amp; prompt history</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/04-proxies.png" alt="SiloAI Proxies" width="240" /><br/>
      <sub><b>Proxies</b> — HTTP/S &amp; SOCKS5, bulk import, GeoIP test &amp; failover pools</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/05-settings.png" alt="SiloAI Settings" width="240" /><br/>
      <sub><b>Settings</b> — Theme, zoom, renderer, PIN lock, FLAG_SECURE &amp; backup</sub>
    </td>
  </tr>
</table>

---

## Features

### 1. Isolated Multi-Account Workspaces
- **Per-Account Profile Isolation**: Uses AndroidX WebKit `MULTI_PROFILE` (`ProfileStore`) so every account keeps separate cookies, localStorage, and login state — with an encrypted `LegacyCookieVault` fallback for older WebViews.
- **Warm WebView Pool**: Parks up to 2 recently used workspaces in memory (`WarmWebViewPool`) for instant switching while releasing memory automatically under OS trim callbacks.
- **In-Workspace Power Tools**: Overflow menu with Back/Forward, per-account **Desktop Site** mode, **Insert Template**, **Clip Selection to Notes**, **Text Zoom**, **Copy URL**, **Open in Browser**, OAuth popup handling, and runtime microphone permission for voice modes.

### 2. Built-In Local Proxy Relay & Failover Pools
- **HTTP/S & SOCKS5 (RFC 1928 / RFC 1929)**: Local loopback relay (`LocalProxyRelay`) handles authenticated HTTP proxies and SOCKS5 (IPv4, IPv6, and remote domain resolution) transparently for WebView.
- **Failover Proxy Pools**: Group multiple proxies into a pool; failed nodes automatically enter a 60-second cooldown and traffic fails over to the next healthy node (including HTTP `407`/`5xx` `CONNECT` validation).
- **Sticky IP Rotation**: One-tap session token rotation for Oxylabs, DataImpulse, Decodo, Bright Data, Webshare, and custom `{session}` patterns.
- **Bulk Import & GeoIP Testing**: Paste multi-line proxy lists (`host:port:user:pass`, `user:pass@host:port`, `http://`, `socks5://`), test exit IP + Country + ISP + latency through the exact relay path, and sort by **Fastest**.

### 3. Ask All & Adaptive Split View
- **Broadcast Prompting with `{{variables}}`**: Draft reusable prompt templates with dynamic placeholder fields, edit saved templates, and track which accounts were opened in the current batch.
- **One-Tap Auto-Fill & Stepper**: Opening an account from **Ask All** shows a compact workspace prompt bar with **Insert** (injecting directly into ChatGPT, Claude, Gemini, DeepSeek, Grok, Perplexity, or generic inputs) and **Next: `<Account>`**.
- **Dual-Send Split View**: Compare two AI accounts vertically in portrait or side-by-side in landscape, toggle split ratios (`50/50`, `65/35`, `35/65`), send one prompt to both panes simultaneously, and route different domains through their own proxies via host-based relay routing.

### 4. Markdown Notes & Encrypted Backup
- **Markdown Notes**: Clip selected AI responses or Split View comparisons into local Markdown notes, copy/share individual notes, or export all notes as `siloai-notes.md`.
- **Encrypted Sync & Selective Export**: Export **Full backup**, **Proxies only**, or **Templates only** encrypted with PBKDF2-HMAC-SHA256 + AES-256-GCM to a file, clipboard, or scannable QR code.

---

## Architecture

```mermaid
flowchart LR
    UI["Jetpack Compose UI\n(Home / Accounts / Ask All / Split / Notes)"]
    REPO["AppRepository\n(EncryptedSharedPreferences + IO Coroutines)"]
    WV["IsolatedWebView\n(ProfileStore / LegacyCookieVault + PromptInjector)"]
    PM["ProxyManager\n(WebView ProxyController)"]
    RELAY["LocalProxyRelay\n(127.0.0.1 Loopback · HTTP/SOCKS5 · Host & Pool Failover)"]
    DL["AndroidDownloadHelper\n(Profile Cookies + Active Proxy)"]
    UP["AI Providers\n(Claude, ChatGPT, Gemini, DeepSeek, Grok, ...)"]

    UI --> REPO
    UI --> WV
    UI --> PM
    PM --> RELAY
    WV --> PM
    WV --> DL
    DL --> RELAY
    RELAY --> UP
```

<details>
<summary><b>Supported AI Providers &amp; Proxy Presets</b></summary>

<br/>

| Built-In AI Providers | Default Endpoint | Proxy Provider Presets | Default Port |
| :--- | :--- | :--- | :---: |
| **Muse** | `https://muse.ai/` | **Oxylabs** (`pr.oxylabs.io`) | `7777` |
| **Claude** | `https://claude.ai/` | **DataImpulse** (`gw.dataimpulse.com`) | `823` |
| **ChatGPT** | `https://chatgpt.com/` | **Decodo** (`gate.decodo.com`) | `7000` |
| **Gemini** | `https://gemini.google.com/` | **Bright Data** (`brd.superproxy.io`) | `33335` |
| **DeepSeek** | `https://chat.deepseek.com/` | **Webshare** (`p.webshare.io`) | `80` |
| **Grok** | `https://grok.com/` | **Custom** (HTTP/S or SOCKS5) | `8080` |
| **Manus** | `https://manus.im/` | | |
| **Perplexity** | `https://www.perplexity.ai/` | | |
| **Custom** | Any `http(s)://` URL | | |

</details>

---

## Security & Privacy Model

- **Local-Only & Zero Telemetry**: No analytics, no crash-reporting SDKs, no cloud backend. All data stays on your device.
- **Encrypted At Rest**: Accounts, proxy credentials, notes, and settings are stored in `EncryptedSharedPreferences` (`AES256_SIV` keys + `AES256_GCM` values).
- **Hardened App Lock**: 4-digit PIN hashed with PBKDF2-HMAC-SHA256 (65,536 iterations + random 128-bit salt), biometric unlock, progressive brute-force cooldown, configurable auto-lock delay (`Immediate` / `1 min` / `5 min`), and optional `FLAG_SECURE` to hide screens in Recent Apps.
- **Network Security**: Cleartext HTTP is blocked globally via `network_security_config.xml` except for the local `127.0.0.1` / `localhost` relay.
- **Backup Safety**: `android:allowBackup="false"` disables unencrypted cloud backups; imported snapshots sanitize custom URLs (`http`/`https` only) and remove dangling references.

---

## Download & Install

Grab the signed, R8-minified APK directly from this repository:

- **[releases/SiloAI-v1.1.0.apk](releases/SiloAI-v1.1.0.apk)** (`2.2 MB`, Android 8.0+ / API 26+)

Or install via ADB:

```bash
adb install -r releases/SiloAI-v1.1.0.apk
```

---

## Build from Source

### Prerequisites
- **JDK 17**
- **Android SDK** (Compile SDK 35, Min SDK 26)

### Commands

```bash
git clone https://github.com/agentx0x/SiloAI.git
cd SiloAI

# Debug APK
./gradlew assembleDebug

# R8-minified Release APK
./gradlew assembleRelease
```

Outputs:
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release-unsigned.apk`

---

## Project Structure

```text
app/src/main/java/com/aihub/proxyapp/
├── MainActivity.kt                  # Edge-to-edge host, FLAG_SECURE, auto-lock timer
├── data/AppRepository.kt            # Encrypted storage, IO persistence, backup/import
├── model/Models.kt                  # Serializable accounts, proxies, pools, prompts, notes
├── proxy/
│   ├── LocalProxyRelay.kt           # HTTP/SOCKS5 local relay, host routing, pool failover
│   ├── ProxyManager.kt              # WebView ProxyController + Split View dual routing
│   ├── ProxyTester.kt               # Relay-backed GeoIP + latency tester
│   └── SessionRotator.kt            # Sticky session token rotation
├── security/SecurityUtils.kt        # PBKDF2 PIN hashing, AES-256-GCM backups, QR generator
└── ui/
    ├── AiHubApp.kt                  # Navigation shell & Ask All batch state
    ├── components/IsolatedWebView.kt# Profile-isolated WebView, OAuth popups, mic, downloads
    ├── webview/                     # PromptInjector, AndroidDownloadHelper, WarmWebViewPool
    └── screens/                     # Home, Accounts, Ask All, Proxies, Split View, Notes, Settings, PinLock
```

---

## License

Released under the [MIT License](LICENSE). Contributions, issues, and pull requests are welcome.
