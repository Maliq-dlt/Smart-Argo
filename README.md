<div align="center">

<img src="public/favicon.svg" width="64" height="64" alt="">

# Tane

**Amati. Pahami. Rawat.**

Tane helps people care for potted plants and small gardens. It combines soil readings with a care journal<br>
so growers can see which pot needs attention and why.

[![Checks](https://github.com/Maliq-dlt/Smart-Argo/actions/workflows/checks.yml/badge.svg?branch=main)](https://github.com/Maliq-dlt/Smart-Argo/actions/workflows/checks.yml)
[![Deploy](https://github.com/Maliq-dlt/Smart-Argo/actions/workflows/deploy-pages.yml/badge.svg)](https://github.com/Maliq-dlt/Smart-Argo/actions/workflows/deploy-pages.yml)
[![Demo](https://img.shields.io/badge/Tane-demo-2f5a3c)](https://smart-agro-demo.pages.dev/)
[![Android](https://img.shields.io/github/v/release/Maliq-dlt/Smart-Argo?label=android&color=4b7a45)](https://github.com/Maliq-dlt/Smart-Argo/releases)

[Live demo](https://smart-agro-demo.pages.dev/) · [Live app](https://live.smart-agro-demo.pages.dev/) · [Android APK](https://github.com/Maliq-dlt/Smart-Argo/releases) · [Documentation](#documentation) · [Changelog](CHANGELOG.md)

<img src="docs/images/landing.webp" alt="Tane landing page: the soil sensor on a wooden planting table" width="900">

</div>

> [!NOTE]
> Tane is a university prototype with an Indonesian interface. This branch includes web, Android and iOS clients. The [bench checklist](firmware/UJI-BANGKU.md) still needs readings from physical hardware. See [project status](#project-status) for release and validation boundaries.

## Contents

- [Overview](#overview)
- [Features](#features)
- [Screenshots](#screenshots)
- [Architecture](#architecture)
- [Getting started](#getting-started)
- [Testing](#testing)
- [Deployment](#deployment)
- [Project status](#project-status)
- [Repository layout](#repository-layout)
- [Documentation](#documentation)
- [Contributing](#contributing) · [Security](#security) · [Acknowledgements](#acknowledgements) · [License](#license)

## Overview

Open **Hari ini** to find the pot that needs attention. Tap the plant for soil readings and the reason behind the advice. Use **Aktivitas** to look back on care and compare periods; the web app also exports the last seven days as CSV. **Akun** holds profile, appearance, security and device settings. The add button is separate from the three tabs.

- **A deterministic rule engine decides.** Every recommendation lists the readings, limits and profile it came from. An optional language model may reword the result; it never changes the decision, and its text is checked before it is shown.
- **Readings are evidence, not decoration.** Device packets are signed (Ed25519), replay-protected and tagged with per-sensor quality. Stale, missing and failed readings are shown as such instead of being smoothed over.
- **A plant without a curated profile still gets help.** The app learns the pot's own pattern from checks and measured waterings, and says so, instead of borrowing a generic standard.

The **demo** offers **Coba tanpa akun** for practice with sample data. The **live app** requires an account. Older links to `#simulasi`, `#bandingkan`, `#perangkat` and `#terminal` open **Hari ini** (`#statistik`).

## Features

| Area | What it does |
| --- | --- |
| **Plant care** | A prioritised list of pots by location, a plant detail view, moisture bands and a journal of care. Nagi guides actions and Ritsu helps explain the readings. |
| **Garden** | Personal pots, garden zones and plant cycles with retained history. The weather service uses Open-Meteo for outdoor sites with coordinates. On Android the sky over each pot shows the weather and the hour there: rain, drizzle, wind, cloud and lightning. [Client support](docs/cuaca.md) varies. |
| **Learning mode** | For plants without a curated profile: after 7 days of readings, 3 checks and 2 measured waterings, the app describes the pot's own pattern and labels it as such. |
| **Alerts** | Dry soil, a silent device, frequent upload gaps and a low battery, with hysteresis. Email alerts run every 30 minutes and can be switched off per account. |
| **Device and telemetry** | ESP32 node with soil moisture, soil temperature and daily pH. Signed v2 packets, a Wi-Fi setup network without USB, battery voltage, readings that follow the pot a device is moved to, and optional INA228 energy meters. |
| **Accounts and ownership** | Email and password or Google (PKCE), email codes, authenticator-app 2FA with recovery codes, QR product claims with device proof, one-time transfer codes with a 24-hour hold after security changes, a profile photo, and account deletion with a 14-day grace period. Row-level security on every table. |
| **Dompet Sinar** | Energy summaries, available points and reward redemptions. Practice balances are separate. The server credits eligible signed meter readings under a versioned policy. |
| **Android** | Kotlin and Jetpack Compose, cached readings, notifications, device setup and a home-screen widget. |
| **iOS** | SwiftUI and TaneCore, with optional ActivityKit monitoring on iOS 16.2+. The selected pot updates when the app refreshes. |

## Screenshots

These are Chrome and Android emulator captures of Tane in practice mode. The [product guide](PRODUCT.md) covers connected pots and accounts.

### Android

[![Tane on Android: a pot in the drizzle with its soil under a lens, the week of water in a jug, the soil by the hour, the sensor taken apart, the Sinar card, and a rainy night](docs/images/android.webp)](android/README.md)

A lens over the pot shows how wet the soil is. In practice mode one pot follows the real weather in Bandung; the others show sample weather at different hours. Activity pours the week's water into a glass jug and cuts the soil open hour by hour. Account opens with the Sinar balance on a card, and a chosen sensor comes apart into its seven parts.

### Web

<table>
  <tr>
    <td width="50%"><a href="docs/images/overview.webp"><img src="docs/images/overview.webp" alt="Priority pot and garden overview"></a><br><sub><b>Hari ini.</b> Check which pots need water.</sub></td>
    <td width="50%"><a href="docs/images/plant.webp"><img src="docs/images/plant.webp" alt="Pot detail, sensor readings and care advice"></a><br><sub><b>Detail.</b> Review the latest readings before watering.</sub></td>
  </tr>
  <tr>
    <td width="50%"><a href="docs/images/activity.webp"><img src="docs/images/activity.webp" alt="Weekly sensor summary, hourly grid and trends"></a><br><sub><b>Aktivitas.</b> Compare moisture, soil temperature and pH.</sub></td>
    <td width="50%"><a href="docs/images/plant-dark.webp"><img src="docs/images/plant-dark.webp" alt="Dark theme with the same pot and care advice"></a><br><sub><b>Dark mode.</b> Inspect conditions and log care.</sub></td>
  </tr>
</table>

## Architecture

[![Tane architecture](docs/diagram/v2/svg/10-arsitektur.svg)](docs/diagram/README.md)

Clients receive public configuration only. Database passwords, JWT secrets, the service-role key, SMTP and AI credentials stay on the server. Authenticated clients call PostgREST and Edge Functions. PostgreSQL enforces ownership through row-level security and transactional RPCs. The device submits signed readings to dedicated ingestion endpoints.

For local work, the same functions run inside a Node gateway in front of Supabase Auth, PostgREST and PostgreSQL in Docker.

<details>
<summary><b>Technology</b></summary>

| Layer | Stack |
| --- | --- |
| Web | React 18, TypeScript 5.9, Vite 6, Tailwind CSS 4, Radix UI, Framer Motion, Phosphor Icons; Three.js and Lenis on the landing page |
| Backend | PostgreSQL 17, Supabase Auth (GoTrue 2.198), PostgREST 14, Supabase Edge Functions (Deno) |
| Android | Kotlin 2.2, Jetpack Compose, AGSL shaders, Backdrop, Haze, WorkManager, Android 8.0 (API 26) and newer; the soil lens and the drops on the glass need Android 13 |
| iOS | Swift 6, SwiftUI, TaneCore, XcodeGen, iOS 16.0+ with an optional iOS 16.2+ widget extension |
| Firmware | ESP32-WROOM (Arduino): capacitive moisture probe, DS18B20, DS3231, pH with DMS, optional INA228 pair |
| Delivery | GitHub Actions, Cloudflare Pages, Docker Compose |

</details>

## Getting started

### Run everything with Docker

The quickest way to see the app with a working backend. Requires [Docker Desktop](https://www.docker.com/products/docker-desktop/) (Linux containers, Compose v2).

```sh
git clone https://github.com/Maliq-dlt/Smart-Argo.git
cd Smart-Argo
docker compose up --build -d --wait               # open http://127.0.0.1:8088
docker compose --profile tools run --rm verify    # check services, auth and access rules
docker compose stop                               # data and generated keys stay in named volumes
```

No Node.js, Supabase account or `.env` file is needed. Only port `8088` is published, on loopback. Sign-up is confirmed automatically in this mode, so no email is sent.

### Develop the web app

Requires Node.js **22.18** or newer.

```sh
npm ci
npm run dev                # http://127.0.0.1:5173 for local practice
npm run backend:local      # in a second terminal: Supabase in Docker on 54321, 54324 and 54325
```

The launcher applies pending migrations and writes `.env.local` if it is missing.

<details>
<summary><b>Optional configuration</b>: AI wording, Google sign-in, build modes, product keys</summary>

**Tane assistant.** For an opt-in local test, start CLIProxyAPI on loopback port 8317 and make `CLIPROXYAPI_API_KEY` available to the backend process. Run `npm run backend:luna` and then `npm run dev:local` in a second terminal. The latter uses the browser settings generated by the local stack. A connected, signed-in pot can request a verified explanation via `gpt-5.6-luna`. Practice mode stays local. See the [test results and operating notes](docs/2026-12-12-keamanan-asisten-cuaca.md).

**Other compatible providers.** Create `.tmp/phase1/ai.env` (ignored by Git) before starting the backend. Any OpenAI-compatible endpoint works; it must use HTTPS unless it is local. Without these variables, explanations come from the rule engine.

```sh
AI_BASE_URL=http://127.0.0.1:20128/v1
AI_API_KEY=<a key made for this app>
AI_MODEL=ag/gemini-3.8-flash-low
```

For Docker, pass the same variables to `docker compose up` with `AI_BASE_URL=http://host.docker.internal:20128/v1`.

**Google sign-in.** Create an OAuth client of type *Web application* with the redirect URI `http://127.0.0.1:54321/auth/v1/callback` (Docker: `http://127.0.0.1:8088/auth/v1/callback`). Put `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` in `.tmp/phase1/google.env`, or for Docker in `.env` next to `compose.yaml` together with `GOOGLE_ENABLED=true`, then restart the backend. Accounts created through Google have no password; they confirm sensitive actions with an authenticator code or by signing in with Google again.

**Build modes.**

| Command | Backend | Who can enter |
| --- | --- | --- |
| `npm run build` | `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY` at build time (`.env.local` locally) | Accounts and guests |
| `npm run build:cloud` | The hosted project in `.env.cloud` (public URL and publishable key only) | Accounts and guests (the demo) |
| `npm run build:live` | Public settings from `.env.cloud`, live flags from `.env.live` and optional overrides in `.env.live.local` | Account required. Guest practice is disabled. |

Never put a service-role or AI key in a `VITE_` variable, and never publish a local `npm run build` as the hosted app.

**Product keys.** Product manifests are signed with `node scripts/issuer.mjs` (`keygen <key-id>`, then `sign <key-id> <SERIAL>`). The private key and each unit's secrets stay in `.tmp/cloud/issuer/`; the public key is pinned in the `ISSUER_PUBLIC_KEYS` function secret and in `VITE_ISSUER_PUBLIC_KEYS`.

</details>

### Build the Android app

Use JDK 21 and Android SDK 36. Configure `android/local.properties` from its example. On Windows, run the wrapper script from the repository root to keep Gradle caches in the project.

```powershell
.\android\build.ps1
```

See [Android setup and signing](android/README.md) and [published APKs](https://github.com/Maliq-dlt/Smart-Argo/releases).

### Build the iOS app

Use macOS, Xcode and XcodeGen. From `ios/`, run `xcodegen generate --spec project.yml` and open `Tane.xcodeproj`. Select the **Tane** scheme. [iOS setup and simulator tests](ios/README.md) cover offline practice, account configuration and Live Activities.

### Flash the soil node

The node is one ESP32-WROOM DevKit with one measuring point. Wiring, calibration, provisioning with `node firmware/provision.mjs` and the Wi-Fi setup network are described in [firmware/README.md](firmware/README.md); the bill of materials is in [docs/rab](docs/rab/).

## Testing

| Suite | Command | Needs |
| --- | --- | --- |
| Lint and types | `npm run lint && npm run typecheck` | — |
| Unit | `npm test` | — |
| Backend integration | `npm run test:backend` | `npm run backend:local` |
| Browser | `node tests/<name>-browser.mjs` | Playwright with Google Chrome, a preview server (see each file's header) |
| Containers | `docker compose --profile tools run --rm verify` | The Docker stack |
| Android | `.\android\build.ps1` | Windows PowerShell, JDK 21, Android SDK 36 |
| iOS | [XcodeGen and simulator tests](ios/README.md#pengujian) | macOS, Xcode and an iOS simulator |
| Production smoke | `npm run build:cloud && node tests/cloud-smoke.mjs` | A published deployment; read-only |

Integration tests create their own synthetic accounts and devices on a local database and never touch a shared one. Generated keys and synthetic data do not prove sensor calibration, field accuracy or energy savings. Browser checks run in Chrome only.

## Deployment

Every pull request and every push to `main` runs [Checks](.github/workflows/checks.yml): the web application, the Docker images, the backend suite and the Android build. When Checks pass on `main`, [Deploy Cloudflare Pages](.github/workflows/deploy-pages.yml) builds that exact commit twice and publishes:

| Site | Build | Address |
| --- | --- | --- |
| Demo | `npm run build:cloud` | https://smart-agro-demo.pages.dev |
| Live app | `npm run build:live -- --outDir dist-live` | https://live.smart-agro-demo.pages.dev |

`tests/cloud-smoke.mjs` then checks both sites and every Edge Function. The workflow needs the repository secret `CLOUDFLARE_API_TOKEN` (Pages Write). The frontend deployment uses no Supabase administrator credential.

After backing up the database, a maintainer can release migrations and Edge Functions with the Supabase CLI. Set `PROJECT_REF` and `FUNCTION_NAME` for the intended target. Check the dry run before applying changes.

```sh
npx supabase db push --remote="$PROJECT_REF" --dry-run
npx supabase db push --remote="$PROJECT_REF"
npx supabase functions deploy "$FUNCTION_NAME" --use-api --remote="$PROJECT_REF"
```

The hosted functions accept the origins listed in the `APP_ORIGIN` secret (the demo and the live app), and Supabase Auth allows redirects to the same origins. Update both before changing a domain.

The [care alerts workflow](.github/workflows/care-alerts.yml) requests a check every 30 minutes. GitHub can delay scheduled runs. For production, the [Supabase Cron setup](docs/sensor-care-api.md) runs the schedule in the project database. Both schedulers call the `alert-dispatch` function, which also removes accounts whose deletion grace period has ended. The GitHub job is enabled by the repository variable `SMART_AGRO_MAINTENANCE_ENABLED=true` and needs the variable `SUPABASE_URL` and the secret `ALERT_DISPATCH_SECRET`, which must match the function secret of the same name.

## Project status

| Status | Features |
| --- | --- |
| **In this checkout** | Web demo and live modes, Android, iOS, account and device APIs, care history, signed telemetry, Sinar balances and energy summaries. Installed apps and hosted services can differ from this branch. |
| **Separate validation** | Verify iOS in Xcode and on devices. Check notification delivery, sign-in providers and Android App Links against the target environment. |
| **Not yet proven** | A physical ESP32 end to end, sensor calibration in real soil, and email delivery from the alert function in production. |

Sinar represents internal program points. Registration and transfer events use an outbox. No live token exchange or deployed on-chain settlement is implied. The session-proof code is retained for earlier records.

## Repository layout

```text
src/                   Web landing, guest practice and connected garden
  landing/             Landing page (Three.js, no React)
  components/          tane/ screens, shell/ navigation, account and garden panels
  lib/                 Rule engine, sessions, garden and species catalog, API clients, validation, proofs
supabase/
  migrations/          Schema, row-level security and transactional RPCs
  functions/           Edge Functions (Deno), shared with the local Node gateway
  templates/           Branded Indonesian email templates for Supabase Auth
android/               Native Android app (Kotlin, Jetpack Compose)
ios/                   SwiftUI app, TaneCore, widgets and simulator tests
firmware/              ESP32 soil node, provisioning script and bench test
scripts/               Local gateway and launcher, issuer, backups, email and asset tools
tests/                 Unit, integration, container and browser checks
docs/                  API contracts, operations, diagrams, audits and plans
public/                Fonts, landing media (beranda/), privacy page, security headers
```

## Documentation

| Topic | Documents |
| --- | --- |
| Product | [Product guide](PRODUCT.md) · [Implementation guide](docs/IMPLEMENTATION_PHASES.md) · [Diagram atlas](docs/diagram/README.md) · [Editable sources](docs/diagram/v2/README.md) · [Team workflow](docs/sistem-kerja-tim.md) |
| Mobile | [Android](android/README.md) · [iOS](ios/README.md) |
| API contracts | [Sensor care](docs/sensor-care-api.md) · [Care history](docs/care-history-api.md) · [Device lifecycle](docs/device-lifecycle-api.md) · [Telemetry v2](docs/telemetry-v2.md) · [Telemetry v1 files](docs/telemetry-v1.md) |
| Domain | [Profile curation](docs/profile-curation.md) · [Energy and rewards](docs/energy-rewards.md) · [Weather](docs/cuaca.md) |
| Operations | [Backend operations](docs/backend-operations.md) · [Privileged access](docs/privileged-access.md) · [SMTP setup](docs/panduan-smtp.md) · [Play data safety](docs/play-data-safety.md) |
| Hardware | [Firmware](firmware/README.md) · [Bench test](firmware/UJI-BANGKU.md) · [Bill of materials](docs/rab/) |
| Reviews | [Dated audits](docs/audits/) · [Hardware and app checks](docs/superpowers/plans/2026-11-23-perbaikan-hasil-analisis.md) |

Some operational guides are written in Indonesian, like the interface.

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request: it covers the local setup, the checks every change must pass, and the extra care that data, protocol and migration changes need.

Bugs and ideas go to [GitHub Issues](https://github.com/Maliq-dlt/Smart-Argo/issues).

## Security

Please do not report vulnerabilities in public issues. [SECURITY.md](SECURITY.md) explains how to report one and describes the security model: authentication, sessions and 2FA, device proof, row-level security and the limits of what is verified.

## Acknowledgements

Tane builds on open fonts, open media and open-source components; see [docs/ACKNOWLEDGMENTS.md](docs/ACKNOWLEDGMENTS.md). Weather data by [Open-Meteo](https://open-meteo.com/).

### AI contributors

Maliq Athaya Rinaldi leads the project. Three AI coding agents work with him, each in its own area; what each one added is listed in [docs/ACKNOWLEDGMENTS.md](docs/ACKNOWLEDGMENTS.md#development-assistance).

| Agent | Main areas |
| --- | --- |
| Claude (Anthropic, Claude Code) | Mobile and web UI, motion, Notch Island, Sinar wallet, debugging and releases |
| Codex (OpenAI) | Security, backend, Edge Functions, iOS foundation, release checks and Android motion/feature parts 36–43 |
| Gemini (Google, Antigravity) | Android Apple-style screens, launch and login animation, Three.js tuning, Tane rebrand, security hardening with Turnstile, iOS screens 1:1 with Android |

## License

The repository does not declare a project-wide open-source license, so all rights are reserved by the authors. Font licenses accompany the font files in `public/fonts/`, and third-party components keep their own licenses.
