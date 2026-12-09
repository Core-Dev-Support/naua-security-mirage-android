<p align="center">
  <img src="https://capsule-render.vercel.app/api?type=waving&color=0:6C63FF,100:00D4FF&height=170&section=header&text=NAUA%20Security%20Mirage&fontSize=44&fontColor=ffffff&animation=fadeIn&fontAlignY=36&desc=VLESS%20%E2%80%A2%20Reality%20%E2%80%A2%20Android%206.0%2B&descAlignY=60&descSize=15" alt="NAUA Security Mirage" />
</p>

<p align="center">
  <img src="icon_512x512.png" width="104" height="104" alt="NAUA Security Mirage" />
</p>

<p align="center">
  <b>A native Android VPN built on VLESS + Reality: traffic is indistinguishable from ordinary HTTPS, the tunnel comes up in one tap, and there is no advertising in the app at all.</b>
</p>

<p align="center">
  <a href="https://github.com/Core-Dev-Support/naua-security-mirage-android/releases/latest"><img src="https://img.shields.io/github/v/release/Core-Dev-Support/naua-security-mirage-android?style=for-the-badge&logo=android&logoColor=white&label=RELEASE&color=6C63FF" alt="Latest release" /></a>
  <a href="https://github.com/Core-Dev-Support/naua-security-mirage-android/actions/workflows/build-release.yml"><img src="https://img.shields.io/github/actions/workflow/status/Core-Dev-Support/naua-security-mirage-android/build-release.yml?branch=main&style=for-the-badge&label=BUILD" alt="Build status" /></a>
  <img src="https://img.shields.io/github/downloads/Core-Dev-Support/naua-security-mirage-android/total?style=for-the-badge&logo=github&label=DOWNLOADS" alt="Downloads" />
  <img src="https://img.shields.io/github/stars/Core-Dev-Support/naua-security-mirage-android?style=for-the-badge&logo=github&label=STARS&color=FFB800" alt="Stars" />
  <img src="https://img.shields.io/badge/Android-6.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 6.0+" />
  <img src="https://img.shields.io/badge/AD_ID-removed-success?style=for-the-badge&logo=shield&logoColor=white" alt="No ad id" />
</p>

<p align="center">
  <a href="https://github.com/Core-Dev-Support/naua-security-mirage-android/releases/latest"><img src="https://img.shields.io/badge/%E2%9A%89_DOWNLOAD_APK-v1.4.2.1-6C63FF?style=for-the-badge" alt="Download APK" /></a>
  &nbsp;&nbsp;
  <a href="https://t.me/News_And_Updates_Apps"><img src="https://img.shields.io/badge/%F0%9F%93%A3_Telegram-2AABEE?style=for-the-badge&logo=telegram&logoColor=white" alt="Telegram" /></a>
  &nbsp;&nbsp;
  <a href="https://t.me/NAUA_Security_Mirage_Bot"><img src="https://img.shields.io/badge/%F0%9F%A4%96_Telegram_Bot-2AABEE?style=for-the-badge&logo=telegram&logoColor=white" alt="Telegram Bot" /></a>
  &nbsp;&nbsp;
  <a href="README.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-0F172A?style=for-the-badge" alt="Russian" /></a>
</p>

<p align="center">
  <sub>Latest release: <b>v1.4.2.1</b> · Android 6.0+ (API 23–35) · <code>arm64-v8a</code> / <code>armeabi-v7a</code></sub>
</p>

<p align="center">
  <a href="#-quick-start">Quick Start</a> ·
  <a href="#whats-inside">Features</a> ·
  <a href="#-protocols">Protocols</a> ·
  <a href="#-screens">Screens</a> ·
  <a href="#-how-it-works">Architecture</a> ·
  <a href="#-security-and-privacy">Security</a> ·
  <a href="#-faq">FAQ</a>
</p>

---

## ⚡ Quick Start

1. Download `NAUA-Security-Mirage-v1.4.2.1-arm64-v8a.apk` (or `armeabi-v7a` for older 32-bit devices) from [**Releases → Latest**](https://github.com/Core-Dev-Support/naua-security-mirage-android/releases/latest).
2. Install the APK and tap the big button on the home screen — the app automatically picks the best node (or enable **Auto-VPN** to start protection automatically when selected apps open).
3. Verify the tunnel in the diagnostics card or on [ipleak.net](https://ipleak.net) / [dnsleaktest.com](https://dnsleaktest.com).

---

## What's inside

One big button, and the tunnel is up. There is no location to pick: the client measures latency (including accurate QUIC UDP probes), packet loss, and jitter across all available nodes, starts the Xray core on the best one, and checks that traffic actually flows rather than trusting a successful core start. If the chosen node does not hold up, it fails over automatically, and switching **Wi-Fi ↔ mobile data** happens seamlessly without dropping.

**🚀 Auto-VPN on app open (`NEW`).** Pick your apps once (with a "Defaults (RU)" preset) — NAUA Security Mirage automatically turns VPN on when they open and disconnects after you leave (configurable delay: immediately, 5s, 15s, 30s, or 1m). Works without root via Usage access.

**🛡 Masquerade & protocols.** `VLESS + Reality` (ordinary HTTPS TLS mimicry against DPI), `Hysteria 2 (hy2)` (fast throughput on lossy mobile networks), and `XHTTP (SplitHTTP)` with auto-selection and a protocol switcher for paid nodes.

**⚡ Split-tunneling.** Per-App Proxy, your own domains direct, and all of `.ru` outside the tunnel at full speed.

**🧭 Guarded start.** The app does not launch on a tampered signature, a rooted device, an emulator, with a debugger attached, or with Frida present.

**🔒 DNS stays inside.** Plus a warning card when system Private DNS would break routing.

**🔄 In-app updates.** Download and install with mandatory v2/v3 signature verification — a foreign signature cancels the install.

**📴 Screen protection.** `FLAG_SECURE`, plus a dialog explaining the risk if you really need to capture the screen.

**🧩 Your own panel.** Themes, 5 button styles, animation controls, hide and reorder sections, Russian and English.

**🤖 Telegram Bot & Cross-Platform Subscription:**
- 🤖 **Official Bot**: [@NAUA_Security_Mirage_Bot](https://t.me/NAUA_Security_Mirage_Bot) — fast subscription management and account linking.
- 🎁 **Free Trial Without Card Binding**: activate 24 hours of free access to dedicated paid nodes — issued once per account and per device with no credit card required and no recurring billing traps.
- 📺 **1 Subscription for All Devices**: export personal keys and QR codes directly from the app for use on PC (Happ, v2rayN, Nekoray), iPhone/iPad (Happ, Shadowrocket, Streisand), and Smart TV.
- ⚡ **No Auto-Renewal**: one-time payments via **Cashera** only for the chosen duration (from 1.12 ₽/day on the annual plan), zero unexpected charges.

---

## 🔌 Protocols

| Protocol | Transport / Masquerade | Status | Purpose |
| :--- | :--- | :--- | :--- |
| **VLESS + Reality** | TCP / TLS 1.3 (uTLS) | Released (`v1.4.2`) | Primary DPI & TSPU circumvention without identifiable fingerprints |
| **Hysteria 2 (`hy2`)** | QUIC / UDP | Released (`v1.4.2`) | High throughput on lossy mobile networks |
| **XHTTP (`SplitHTTP`)** | HTTP/2–3 over TLS | Released (`v1.4.2`) | Fallback transport for heavily filtered networks |

---

## 📱 Screens

<p align="center">
  <table>
    <tr>
      <td align="center"><img src="docs/screenshots/App_Slide_1.jpg" width="170" alt="Home" /><br /><sub><b>Home</b><br />connect · nodes · protocol</sub></td>
      <td align="center"><img src="docs/screenshots/App_Slide_2.jpg" width="170" alt="Settings" /><br /><sub><b>Settings</b><br />account · tiles · Kill Switch</sub></td>
      <td align="center"><img src="docs/screenshots/App_Slide_3.jpg" width="170" alt="Split tunneling" /><br /><sub><b>Split-tunneling</b><br />.ru · apps · sites · DNS</sub></td>
      <td align="center"><img src="docs/screenshots/App_Slide_4.jpg" width="170" alt="Appearance" /><br /><sub><b>Appearance</b><br />themes · New Year · button style</sub></td>
    </tr>
    <tr>
      <td align="center"><img src="docs/screenshots/App_Slide_5.jpg" width="170" alt="Colors" /><br /><sub><b>Colors</b><br />button · text · switches</sub></td>
      <td align="center"><img src="docs/screenshots/App_Slide_6.jpg" width="170" alt="Diagnostics" /><br /><sub><b>Diagnostics</b><br />nodes · speed · autoping</sub></td>
      <td align="center"><img src="docs/screenshots/App_Slide_7.jpg" width="170" alt="Log" /><br /><sub><b>Journal</b><br />levels · export · share</sub></td>
      <td align="center"><b>618 strings</b><br /><sub>Russian and English,<br />switched at runtime</sub></td>
    </tr>
  </table>
</p>

---

## 🔬 How it works

```mermaid
flowchart TD
    A["📱 App<br/>VpnService · TUN · Material 3"] --> S{"Node selection"}
    S -->|"paid subscription"| P["🌍 Dedicated nodes<br/>server-driven app-config<br/>(e.g. Netherlands · Turkey)"]
    S -->|"free plan"| F["🌐 Free node pool<br/>sorted by latency & loss"]
    P --> C["⚙️ libXray<br/>libgojni.so<br/>VLESS + Reality + geosite"]
    F --> C
    C --> W{"Traffic flowing?"}
    W -->|no| S
    W -->|yes| N["🌍 Internet"]

    G["👤 Supabase Auth<br/>email + Google, PKCE"] -.->|JWT in EncryptedSharedPreferences| A
    Y["💳 Cashera (create-payment)<br/>cashera-webhook · from 50 ₽"] -.->|subscription| G
    B["📡 app-config · node-status<br/>latest-release · send-release-push"] -.-> A
    T["🤖 telegram-bot<br/>telegram-auth · telegram-subscription"] -.-> G

    style A fill:#6C63FF,stroke:#fff,stroke-width:2px,color:#fff
    style C fill:#FF6B35,stroke:#fff,stroke-width:2px,color:#fff
    style N fill:#00D4FF,stroke:#fff,stroke-width:2px,color:#000
```

1. **Node selection.** Latency, packet loss, and jitter are measured across candidates, the core starts on the best one, and actual traffic flow is verified. If it does not hold, the next node is taken.
2. **Integrity.** On start the APK signing certificate is hashed with SHA-256 and compared against a value compiled into the binary; debugger attachment, `TracerPid`, hooking frameworks, Frida, root, and emulator are all checked.
3. **Routing.** DNS stays inside the tunnel, while `geosite.dat` sends `.ru` and the domains you picked straight out.
4. **Control.** Speed, latency, and session time appear on screen and in the notification; paid-node state and outage history live in the diagnostics card; background workers watch updates, the subscription, and node availability.

Details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## 🧱 Stack

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/AGP-9.4.1-3DDC84?style=flat-square&logo=android&logoColor=white" alt="AGP" />
  <img src="https://img.shields.io/badge/minSdk-23-00D4FF?style=flat-square&logo=android&logoColor=white" alt="minSdk 23" />
  <img src="https://img.shields.io/badge/targetSdk-35-00D4FF?style=flat-square&logo=android&logoColor=white" alt="targetSdk 35" />
  <img src="https://img.shields.io/badge/Xray--core--libgojni-FF6B35?style=flat-square&logo=github&logoColor=white" alt="Xray" />
  <img src="https://img.shields.io/badge/R8_full--mode-6C63FF?style=flat-square&logo=proguard&logoColor=white" alt="R8" />
  <img src="https://img.shields.io/badge/Supabase-3ECF8E?style=flat-square&logo=supabase&logoColor=white" alt="Supabase" />
  <img src="https://img.shields.io/badge/Deno_Edge-000000?style=flat-square&logo=deno&logoColor=white" alt="Deno" />
  <img src="https://img.shields.io/badge/WorkManager-FFCA28?style=flat-square&logo=android&logoColor=black" alt="WorkManager" />
  <img src="https://img.shields.io/badge/Firebase-FFCA28?style=flat-square&logo=firebase&logoColor=black" alt="Firebase" />
  <img src="https://img.shields.io/badge/GitHub_Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="Actions" />
</p>

- **Client** — Kotlin, `VpnService` (TUN, `specialUse` FGS), 2 Quick Settings tiles, WorkManager, OkHttp, `EncryptedSharedPreferences`.
- **Core** — Xray (`libgojni.so`, `arm64-v8a` + `armeabi-v7a`), VLESS + Reality, Hysteria 2 (`hy2`), XHTTP (`SplitHTTP`), `geosite.dat` in assets with in-app updates.
- **Backend** — Supabase Auth (email + Google, PKCE) and **15 Deno Edge functions**:
  - *Config & nodes:* `app-config`, `france-config`, `belarus-config`, `finland-config`, `node-status`
  - *Payments & trial:* `create-payment`, `cashera-webhook`, `yoomoney-webhook`, `free-trial`
  - *Telegram bot & auth:* `telegram-bot`, `telegram-auth`, `telegram-subscription`
  - *Releases & push:* `latest-release`, `register-device`, `send-release-push`
- **CI/CD** — secret-scan → `deno check` and `deno test` → 68 Android unit tests (13 files) → R8 build → manifest check for advertising identifiers → v2/v3 signature requirement.

---

## 🚀 Install

1. Open [**Releases → Latest**](https://github.com/Core-Dev-Support/naua-security-mirage-android/releases/latest).
2. Download the APK for your CPU: `NAUA-Security-Mirage-v1.4.2.1-arm64-v8a.apk` (≈ 17 MB, most phones) or `...-armeabi-v7a.apk` for older 32-bit devices.
3. Allow installation from unknown sources and install the package.
4. Tap the big button.

**Requirements:** Android 6.0+ (API 23), `arm64-v8a` or `armeabi-v7a`, any internet connection. The universal `NAUA-Security-Mirage-v1.4.2.1.apk` is larger and only needed for unusual cases.

<details>
<summary><b>Subscribing to dedicated paid nodes</b></summary>

Sign in with email or Google, then choose a duration and pay via **Cashera** — from **50 ₽ for 30 days** (or 140 ₽ for 3 mo., 250 ₽ for 6 mo., 410 ₽ for 1 year). One-time payment, no auto-renewals. The nodes activate within 1–2 minutes. The subscription is bound to your account, not to a device; the active node catalog is loaded dynamically from `app-config`.

</details>

<details>
<summary><b>How to verify the tunnel really works</b></summary>

The app has a node card with an "N of M responding" check, an outage history for the paid node, and a live speed panel. Independent check: open [ipleak.net](https://ipleak.net) or [dnsleaktest.com](https://dnsleaktest.com) in a browser while connected — you should see the node's IP and DNS, not your provider's.

</details>

---

## 🔨 Build from source

Requires **JDK 17** and the **Android SDK (API 35)**:

```bash
git clone https://github.com/Core-Dev-Support/naua-security-mirage-android.git
cd naua-security-mirage-android

./gradlew assembleDebug          # debug build
./gradlew testDebugUnitTest      # unit tests (68 tests)
./gradlew assembleRelease        # release build with R8
```

Secrets (`SUPABASE_URL`, `FRANCE_*`, `YOOMONEY_WALLET` and the rest) are read from `local.properties`, environment variables or Gradle properties and **never end up in code**. The signing key is `mirage-release.jks`. `*.jks`, `key.properties`, `google-services.json` and `local.properties` are not committed.

CI builds the signed APK, verifies release file digests, requires a v2 or v3 signature, checks that the merged manifest carries no `AD_ID` or ad permissions, and only then publishes the Release.

---

## 📁 Layout

```
naua-security-mirage-android/
├── app/                     Android client
│   └── src/main/
│       ├── java/com/naua_security_mirage/app/
│       │   ├── ui/          MainActivity, adapters, custom views
│       │   ├── vpn/         MirageVpnService, XrayVpnController, tiles
│       │   ├── data/        Supabase, repositories, models, AppConfig
│       │   ├── util/        AppShield, updates, logging, animations
│       │   ├── work/        WorkManager: node, subscription, updates
│       │   └── push/        FCM receiver
│       ├── jniLibs/         libgojni.so — arm64-v8a, armeabi-v7a
│       ├── assets/geo/      geosite.dat
│       └── test/            13 test files (68 unit tests)
├── desktop/                 Compose Multiplatform client (work in progress)
├── supabase/functions/      15 Deno Edge functions + _shared
├── docs/                    Architecture, releases, bot, legal, screenshots
└── .github/workflows/       build-release, secret-scan, live-check, build-desktop, node-watchdog, pages
```

---

## 🛡 Security and privacy

- **No traffic logs.** Visited sites, DNS queries and packet contents are neither collected nor stored.
- **Minimal permissions.** No `QUERY_ALL_PACKAGES` — the app list comes from targeted `<queries>`. `AD_ID`, `ACCESS_ADSERVICES_*` and the referrer service are stripped from the manifest, and CI verifies this before publishing.
- **Tokens** live in `EncryptedSharedPreferences`, app backup is disabled (`allowBackup=false`) and cleartext traffic is denied (`usesCleartextTraffic=false`).
- **Guarded start.** APK signature, debugger, `TracerPid`, hooking frameworks, Frida, root and emulator are checked on launch. A forged build does not run.
- **Updates** only install when the v2/v3 signature matches.
- **Telemetry** is anonymous Firebase crash and usage data, switched off with a single toggle; traffic content is never sent.
- **No secrets in the repository.** CI fails if a host, password or key is found in source.

Found a vulnerability? Do not open a public issue — see [SECURITY.md](SECURITY.md).

---

## 📋 Releases

| Version | Status | Highlights |
| :--- | :--- | :--- |
| **v1.4.2.1** | released | Fixed startup black-screen crash on Android 6.0–9.0 (API 23–28 radial gradients) · `QuickTileCompat` & API 23+ launcher icons · low-RAM New Year backdrop optimization · outlined full changelog button |
| **v1.4.2** | released | **Festive New Year theme** (starry winter sky, snowdrifts, village houses, decorated tree & gifts, Santa sleigh with reindeer, interactive snowfall & fairy garland, frosted UI) · smooth hint toggle & render optimization |
| **v1.4.1** | released | **Auto-VPN on app open** · Hysteria 2 & XHTTP + protocol selector · Cashera billing · seamless Wi-Fi ↔ LTE handover · accurate QUIC/median latency · VIP badge |
| **v1.4.0** | released | Google sign-in without a browser · subscription with an end date · server-driven nodes & pricing · 3, 6 & 12-month renewals · free trial day · English UI |
| **v1.3.0** | released | Google sign-in · dedicated paid node · screenshot protection (`FLAG_SECURE`) · tunnel logs · free-mode DNS fixes |

Release notes: [docs/releases/](docs/releases/). Full history: [CHANGELOG.md](CHANGELOG.md). Plans: [ROADMAP.md](ROADMAP.md).

---

## ❓ FAQ

<details>
<summary><b>Is it free?</b></summary>

Yes, there is a free mode on a pool of free nodes. Dedicated paid nodes (server-driven catalog in `app-config`, e.g. Netherlands and Turkey) cost a one-time **from 50 ₽ for 30 days** via Cashera, with no auto-renewals.

</details>

<details>
<summary><b>What subscription plans and trial options exist?</b></summary>

You can renew for 1 month (50 ₽), 3 months (140 ₽), 6 months (250 ₽), or 1 year (410 ₽) — days are added to your active subscription. New users get a **free trial day**: 24 hours on paid nodes, issued once per account and per device by the server.

</details>

<details>
<summary><b>Why do banking and government sites work without the VPN?</b></summary>

Split-tunneling: `.ru` sites and the apps and domains you selected go direct, everything else goes through the tunnel.

</details>

<details>
<summary><b>What do you see?</b></summary>

No URLs, no DNS, no traffic content. Strict No-Logs at the application level, and the advertising identifier is stripped from the manifest.

</details>

<details>
<summary><b>Why does Android ask me to disable another VPN?</b></summary>

The system allows only one active VPN at a time. That is an Android limitation, not an app one.

</details>

<details>
<summary><b>Will it be in app stores?</b></summary>

Currently GitHub Releases, from which the app updates itself with signature verification.

</details>

---

## 🤝 Contributing

- ⭐ A star is the best support this project can get.
- 🐛 Found a bug? — [bug report](https://github.com/Core-Dev-Support/naua-security-mirage-android/issues/new/choose).
- 💡 Have an idea? — [feature request](https://github.com/Core-Dev-Support/naua-security-mirage-android/issues/new/choose) or [Discussions](https://github.com/Core-Dev-Support/naua-security-mirage-android/discussions).
- 🔧 Want to send code? — [CONTRIBUTING.md](CONTRIBUTING.md); PR and issue templates are already configured.
- 📣 [Telegram channel for updates](https://t.me/News_And_Updates_Apps).

---

## 📜 License

The source is available for review, testing and **independent security audit**. All rights to the **NAUA Security Mirage** brand, design, graphics and code belong to **Core Dev Support**. Full terms: [LICENSE](LICENSE).

<p align="center">
  <a href="https://github.com/Core-Dev-Support/naua-security-mirage-android/releases/latest"><b>⬇️ Download APK</b></a>
  &nbsp;•&nbsp;
  <a href="mailto:coredevsupport@gmail.com">coredevsupport@gmail.com</a>
  &nbsp;•&nbsp;
  <a href="https://t.me/News_And_Updates_Apps">Telegram</a>
</p>
