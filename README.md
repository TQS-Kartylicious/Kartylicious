# Kartylicious

[![CI](https://github.com/TQS-Kartylicious/Kartylicious/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/TQS-Kartylicious/Kartylicious/actions/workflows/ci.yml)

## Local application

With the local environment configured from `.env.example`, start the application,
fleet simulator and private Mosquitto broker:

```sh
docker compose up -d --build
```

The simulator publishes 10 observations per second across its configured fleet.
It defaults to all 11 seeded karts with their seeded battery levels, hubs, and
lock states. The seeded in-use kart starts unlocked and outside the hubs. Set
`FLEET_SIMULATOR_FLEET` to a JSON map of kart IDs to initial battery levels,
and `FLEET_SIMULATOR_RATE` to change the total readings per second. MQTT is
available only to services on the internal Compose fleet network.

The topic is `kartylicious/karts/{kartId}/telemetry`. Each JSON message contains
`batteryLevel` (integer 0–100), `hubId` (seeded hub ID or explicit `null` outside
all hubs), `locked` and `criticalFault` (booleans), and `recordedAt` (ISO-8601
instant). The backend rejects future timestamps and invalid readings, and ignores
older readings and duplicate timestamps at microsecond precision. A critical
fault stays latched until an authorized maintenance resolution is implemented.

Start a ride on K-101 in the application, then report its simulated arrival:

```sh
docker compose exec simulator python simulator.py set K-101 --hub central-square
```

End the ride at Central Square after the next reading. The observation comes from
the simulator. Selecting a hub in the rider UI does not publish telemetry.
The same control accepts `--hub outside`, `--battery 19`, `--locked false`, and
`--critical-fault true`. Use a fresh disposable environment for critical fault demos.
Ride start and completion send simulated unlock/lock commands after commit.
These commands model simulator state; they provide no hardware confirmation.

To demonstrate activation of a newly registered kart, register it in the operator
dashboard first. Include its identifier in `FLEET_SIMULATOR_FLEET` when starting
or recreating the simulator, for example `{"K-NEW":0}`. Supply an observation
with `docker compose exec simulator python simulator.py set K-NEW --battery 20`.
After the dashboard reloads, check that the kart is still inactive at 20% and
activate it as an operator.

For a local SLO2 check, expose `health,metrics` via
`MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` on the backend **only in an isolated
test stack**. Query authenticated
`/actuator/metrics/fleet.telemetry.processing.lag` twice over a timed interval.
Divide the change in COUNT by elapsed seconds to check the rate, and divide the
change in TOTAL_TIME by the change in COUNT for mean lag. MAX is the rolling
maximum. The timer measures observation time to completed backend processing.
Use a fresh, disposable database for browser fixtures. The fixture override
disables scheduled expiry and MQTT and leaves the broker and simulator stopped.

```sh
docker compose -p kartylicious-fixtures -f docker-compose.yml -f docker-compose.fixtures.yml up -d --build --wait && (
  cd backend && \
  export E2E_DB_URL=jdbc:postgresql://127.0.0.1:5432/kartylicious_e2e \
    E2E_DB_USER=kartylicious_e2e E2E_DB_PASSWORD=kartylicious_e2e_only && \
  ./mvnw -B clean -Pe2e -Dit.test=CucumberSuite \
    -Dcucumber.filter.tags=@KARTY-47-empty-metrics verify && \
  ./mvnw -B -Pe2e \
    '-Dcucumber.filter.tags=not @KARTY-47-empty-metrics' verify
)
```

The destructive reset hooks require explicit `E2E_DB_*` settings, a loopback
PostgreSQL URL and a database marker created when the fixture volume is first
initialized. Use a new Compose project name if you have an older fixture volume.
If the default ports are occupied, give the fixture project separate loopback
ports and set `E2E_BASE_URL` and `E2E_DB_URL` accordingly.

## Reservation expiry

The backend checks for ended active reservations every 30 seconds by default,
independently of MQTT. It expires each kart's due reservations and releases
their simulated deposit holds in a single transaction per kart. Configure the
interval with `RESERVATION_EXPIRY_INTERVAL` (for example, `10s`). The automated
test and browser fixture configurations disable scheduling for deterministic setup.

## Payments

The local Compose stack always uses Stripe test mode. To test a real Stripe
authorization:

1. If you do not already have a local `.env`, copy the template:
   `cp .env.example .env`.
2. In your Stripe Dashboard, enable **test mode** and copy the test secret key
   (`sk_test_...`) and publishable key (`pk_test_...`) into `STRIPE_SECRET_KEY`
   and `STRIPE_PUBLISHABLE_KEY` in `.env`. Both are required; the app does not
   include fallback credentials. Never use live keys.
3. Start the app:

   ```sh
   docker compose up -d --build --wait
   ```

4. Open `http://localhost:3000`, sign in as an End User, and open **Payment
   Settings**. Add a card using Stripe's test card `4242 4242 4242 4242`, any
   future expiry date, and any three-digit CVC. Then choose an available kart
   (for example, K-101), select **Start Ride**, leave the deposit at **€20.00**,
   and authorize it. Stripe should create a manual-capture test authorization;
   the card is not charged the deposit at ride start.

The local stack does not require a webhook secret, which is enough for this
synchronous add-card and ride-start test. Webhook requests are rejected until
a secret is configured. To enable local webhook verification, start
`stripe listen --forward-to localhost:8080/api/stripe/webhook`, copy its
`whsec_...` secret into `.env` as `STRIPE_WEBHOOK_SECRET`, set
`PAYMENT_STRIPE_WEBHOOK_SECRET_REQUIRED=true`, and restart the Compose stack
while leaving `stripe listen` running. Live Stripe keys are rejected at startup.

Card numbers and CVVs never reach the backend. The browser uses Stripe.js to
confirm a SetupIntent, then sends only the SetupIntent identifier. The simulator,
when explicitly selected in automated tests, accepts a synthetic token of the form
`simsetup_<brand>_<last4>_<MM>_<YYYY>` and stores only brand, last four and
expiry. Every authorization is a manual-capture PaymentIntent for 20.00 EUR
for the selected deposit amount (minimum `5.00` EUR), with extended
authorization when available; the actual `capture_before` is persisted.

At ride end the fare is settled from the deposit:
`12.00` captures `12.00` and releases `8.00`; `20.00` captures `20.00`; `27.00`
captures the `20.00` deposit and charges the `7.00` overage as a separate
off-session payment. An expired authorization is reconciled and then charged
in full off-session. A payment failure never prevents the physical return of
the kart; the ride is completed and the settlement remains pending.

Cancellation, expiry, renewal and settlement use durable `payment_attempts`,
`payment_operations` and `payment_authorization_generations` rows. Provider
calls run outside database transactions and are resumed by the recovery
scheduler (`PAYMENT_RECOVERY_ENABLED`, default `true`).

The simulated payment provider remains available for automated tests and
explicitly configured test environments only; the provided Compose deployments
always use Stripe test mode.

For an isolated demo database, inspect the recorded payment with:

```sh
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select a.booking_id, a.ride_id, a.generation, a.status, a.capture_before, s.fare_minor, s.paid_minor, s.status from payment_authorization_generations a left join ride_settlements s on s.authorization_id = a.id order by a.created_at"'
```

The gateway does not backfill holds from before persistent payments.
Legacy reservations without a hold can be cancelled or expired, and attempts
to start them fail authorization. A legacy active ride without a hold cannot
be settled. Use a fresh disposable database for demos involving legacy test
data, or handle the records explicitly before deployment.

## Ride receipts

Ride completion returns the final charge and a `fare` breakdown containing
`baseFare`, `durationCharge` and `overtimeFee` in euros. The ride owner can
retrieve those saved amounts and the trip details from
`GET /api/rides/{rideId}/receipt` with an End User token. Older completed rides
retain their original `finalCharge` and have no fare breakdown.

Settlement records one simulated fare charge and closes its hold. The
simulator tracks authorization status without a monetary deposit balance.

An End User can read their completed rides through `GET /api/rides`, newest
first. These entries use the saved receipt amounts. The active ride response
includes an estimate priced at the time of the request. Active reservations
include a projection for their full booked duration. The dashboard labels
these separately from charges already paid.

## Production deployment

CI builds and scans the backend, frontend and fleet simulator images with the
digest-pinned Trivy release in the CI workflow. Each scan fails on a high or
critical OS or application dependency finding, including findings without an
available fix. Scanner failures also fail the check. The scan step log and the
`trivy-<image>` artifact show the affected package, severity and fix version
when available. Artifacts are uploaded on failure and retained for seven days.
The existing CD workflow requires a successful CI result before publishing.
The runtime images apply vendor updates to glibc and BusyBox. The simulator
installs its MQTT client at build time and drops the package installer and
its bundled wheel from the runtime image.

Every push to `main` runs the CI checks. When they pass, the separate CD
workflow publishes the backend, frontend and fleet-simulator images to GHCR
with an immutable `sha-<commit>` tag and can deploy them to a single Linux
server with Docker Compose. The production stack is defined in
`docker-compose.prod.yml`; only the frontend publishes a port.

The deployment job is prepared but disabled until the server and its GitHub
secrets are configured. See `DEPLOYMENT.md` for the required secrets, the
one-time server setup, the rollback procedure and the current database
migration limitations.
