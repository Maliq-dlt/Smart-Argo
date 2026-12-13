# Tane implementation guide

The [product guide](../PRODUCT.md) describes the current screens. This guide maps each part of the product to its implementation, integration tests and remaining validation. The same backend serves web, Android and iOS.

## Run locally

Use Node.js 22.18 or newer and Docker Desktop with Linux containers. Install the web dependencies with `npm ci`. From the repository root, start the local backend first.

```sh
npm run backend:local
```

The launcher starts PostgreSQL, Supabase Auth, PostgREST and a loopback Node gateway. It applies migrations and creates `.env.local` only if missing. Check an existing configuration before testing. The local Auth service automatically confirms email. That behavior provides no evidence of hosted mail delivery.

Start the web client in another terminal with `npm run dev`. Open [Hari ini](http://127.0.0.1:5173/#statistik) or [product management](http://127.0.0.1:5173/#ekosistem). To run integration tests, keep the local backend running and use `npm run test:backend`. These tests create local accounts, products and readings. Run policy-changing tests sequentially.

Stop the gateway in its terminal. To stop the development containers while preserving the database, use

```sh
docker compose --env-file .tmp/phase1/compose.env -p smart-agro-phase1 -f supabase/compose.phase1.yml stop
```

The root [compose.yaml](../compose.yaml) is a separate stack for the compiled site. See [Docker setup](../README.md#run-everything-with-docker) and use `docker compose --profile tools run --rm verify` for its smoke test. Preserve local state, signing material and backups when cleaning build output.

## 1. Accounts and ownership

- Supabase Auth covers email, Google sign-in and authenticator challenges. The public product QR carries a serial number. A sealed code and signed device challenge protect the first claim. A scan alone grants no rights.
- `product-provision` and `product-claim` are separate server operations. Keep issuer signing keys, service credentials and device secrets outside client builds. The public issuer key verifies the signed manifest.
- Ownership changes, placement history and revocations are covered by [device lifecycle](device-lifecycle-api.md). See [privileged access](privileged-access.md) for role, assurance and step-up checks. Account deletion has a 14-day grace period before scheduled processing.

## 2. Readings and care

| Path | Implementation | Validation |
| --- | --- | --- |
| Device → unit | `telemetry-ingest` checks [signed v2 packets](telemetry-v2.md) and rejects replay conflicts. Each sensor carries its own quality status. | `tests/telemetry.integration.mjs` and the [physical bench checklist](../firmware/UJI-BANGKU.md) |
| Unit → recommendation | [Sensor care](sensor-care-api.md) uses readings, calibration, moisture history and curated profiles. Missing inputs can leave a plant in learning mode. | `tests/sensor-care.integration.mjs` and `tests/unit-overview.integration.mjs` |
| Journal and history | [Care and reporting](care-history-api.md) cover owner-scoped journal entries, comparisons and server CSV export. | `tests/care-journal.integration.mjs` and `tests/history-reporting.integration.mjs` |
| Alerts | `alert-dispatch` handles eligible alerts and due account deletions. Configure one scheduler and check delivery logs. | `tests/account-deletion.integration.mjs` and an independent inbox check |
| Weather | [Weather service](cuaca.md) uses approximate coordinates for outdoor locations. | `tests/weatherForecast.test.ts` |

## 3. Explanations and curation

The rule result and its evidence are authoritative. `unit-explanation` can request constrained wording from an OpenAI-compatible provider configured on the server. When the provider is absent, unavailable or produces invalid output, the rule explanation remains available. Local tests exercise the contract with controlled inputs. A provider call and field validation are separate checks.

[Curated profiles](profile-curation.md) retain immutable versions. The reviewer, access policy and underlying evidence are part of the publication process. See `tests/curation.integration.mjs`, `tests/explanations.integration.mjs` and `tests/ai-explanation.integration.mjs`.

## 4. Energy and Sinar

[Energy evidence](energy-rewards.md) uses a separate meter signature. The ledger handles credits, reservations and debits. `my_energy_summary` provides the account view used by Dompet Sinar. Check `tests/energy.integration.mjs`, `tests/reward.integration.mjs` and `tests/reward-cases.integration.mjs`. Synthetic meter traffic can demonstrate accounting rules. Physical accuracy requires calibrated meters.

## 5. External commitments and deployment

Ownership events are recorded in an outbox. A queued commitment does not establish that a transaction was mined. The earlier session proof format remains in [chainProof.ts](../src/lib/chainProof.ts) and [its tests](../tests/chainProof.test.ts). The old simulator menu is no longer an entry point.

Apply [versioned migrations](../supabase/migrations/) in order. Deploy the [Edge Functions](../supabase/functions/) for the enabled features, including shared modules. Match allowed origins to the intended clients. Keep server secrets out of `VITE_` variables. Use [backend operations](backend-operations.md), [email setup](panduan-smtp.md) and [deployment instructions](../README.md#deployment) for the target environment. Verify the remote schema, functions, authentication redirects and scheduler independently of local builds.
