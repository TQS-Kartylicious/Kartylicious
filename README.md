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

## Local observability

Copy the two observability credential placeholders from `.env.example` into
`.env` and replace them with unique values. The Compose stack exposes Grafana
at `http://localhost:3001` and Prometheus at `http://localhost:9090`; sign in
to Grafana as `admin` using `GRAFANA_ADMIN_PASSWORD`. The provisioned
**Kartylicious SLO overview** dashboard shows booking/read p95 latency, 5xx
rate, telemetry processing lag, and 30-day availability. Prometheus evaluates
the SLO1, SLO2, SLO3, SLO4, and SLO6 alert rules every 15 seconds. The
Prometheus scrape endpoint requires `PROMETHEUS_PASSWORD`; the public health
endpoint is probed separately for availability.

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
  E2E_DB_URL=jdbc:postgresql://127.0.0.1:5432/kartylicious_e2e \
  E2E_DB_USER=kartylicious_e2e E2E_DB_PASSWORD=kartylicious_e2e_only \
  ./mvnw -B -Pe2e verify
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

## Payment method

An End User manages one simulated debit or credit card through Payment Settings
(`/settings/payment` in the dashboard). Saving a card only tokenizes it and
never places a charge or hold. Existing accounts start with no card.

The API is scoped to the authenticated End User (BR12); ownership is derived
from the JWT, never a request-supplied user ID.

- `GET /api/me/payment-method` returns `204` when no card is saved, or `200`
  with `brand`, `lastFourDigits`, `expiryMonth`, `expiryYear` and `expired`,
  plus an identity/version `ETag`. Responses disable caching with
  `Cache-Control: no-store`.
- `POST /api/me/payment-method` accepts
  `{"number":"4242 4242 4242 4242","expiryMonth":12,"expiryYear":2030,"cvc":"123"}`
  and returns `201` with the masked card and `ETag`. A duplicate card returns
  `409`. Invalid or rejected details return `400` with
  `{"message":"Invalid card details"}`. A simulated gateway outage returns
  `503` with
  `{"message":"Payment service unavailable. Please try again later."}` and
  leaves no saved card.
- `PUT /api/me/payment-method` replaces or renews the saved card with the same
  JSON body and requires `If-Match` set to the card's current `ETag`. It returns
  `200` with refreshed masked metadata and a new `ETag`; the update is atomic
  and preserves the previous card on invalid details, sandbox rejection, outage
  or persistence failure. A missing `If-Match` returns `428`; a stale `ETag`
  returns `412` with
  `{"message":"Your payment method has changed. Please refresh and try again."}`.
  Same-card renewal updates the expiry and token in place.
- `DELETE /api/me/payment-method` removes the saved card and its reusable
  simulator token and requires `If-Match` set to the card's current `ETag`. It
  returns `204` with no body, removes the card even when it is expired or while
  a reservation or ride is active, preserves authorization and settlement
  records, and retains no card history. A missing `If-Match` returns `428`; a
  stale `ETag`, including after delete and recreate, returns `412` with
  `{"message":"Your payment method has changed. Please refresh and try again."}`.
- Missing or invalid authentication returns `401`; other roles return `403`.

### Concurrent payment operations (KARTY-42)

Card writes, reservations and Immediate Ride creation lock the account first.
Two simultaneous saves leave one card (`201`, then `409`). With the same ETag,
only the first update or removal succeeds. On `412`, refresh Payment Settings
and review the current card before retrying. Replacement retires the previous
simulator token in the same transaction.

If removal commits first, a new rental returns `402` without a hold. If the
rental commits first, removal leaves its original deposit available for capture
or release. A rolled-back rental leaves neither a hold nor a kart allocation.

### Reservation payment eligibility

`POST /api/bookings` requires a saved payment method. Before checking kart
availability or calling the payment gateway, the backend reads the saved card:
a missing card returns `402` with `{"code":"PAYMENT_METHOD_MISSING","message":"Add a payment method first."}`
and an expired card returns `402` with
`{"code":"PAYMENT_METHOD_EXPIRED","message":"Your payment method has expired. Update it first."}`. Neither
case changes kart status or creates a booking or hold.

With an eligible card, the backend authorizes the simulated deposit using the
saved token. A decline or insufficient funds returns `402` with
`{"code":"PAYMENT_DECLINED","message":"Update your payment method"}`; the saved card is kept. A gateway
outage returns `503` with
`{"message":"Payment service unavailable. Please try again later."}`. Both
failures roll back the reservation and leave the kart available and no hold or
booking persisted.

In the hub directory, confirming a reservation checks for a saved card before
submitting. Missing or expired cards, and a `402` decline response, show the
matching message with `Cancel` and `Go to Payment Settings` actions. `Cancel`
clears the problem and refreshes availability; changing the card opens Payment
Settings, and returning to the directory requires explicitly submitting the
reservation again.

Both the Payment Settings form and the backend validate the card number,
expiry and CVC. The number must contain 13–19 digits after removing spaces and
pass the Luhn checksum, the month must be `01`–`12`, the card must be valid
through the current UTC month or later, and the CVC must contain 3–4 digits.
The UI groups digits, adds the expiry slash automatically, supports pasted
values, masks the CVC, uses numeric keyboard hints and disables repeat
submission while a save is pending. `GET` computes the `expired` indicator on
read and the saved-card view marks an aged-out card as `Expired`. While editing
a saved card, the page keeps showing the masked current card above blank
replacement fields; Cancel clears the inputs without changing the saved card,
and a successful Update clears the inputs and shows “Payment method updated.”.
The saved-card view offers removal of any saved card, including an expired one.
Removal asks “Remove payment method?” with “You will need to add a payment
method before making a new reservation or starting an immediate ride.” Cancel
keeps the card; Remove clears it, shows “Payment method removed.” and returns
to the empty state, which remains after a refresh.

### Synthetic card catalogue

Only these synthetic cards are accepted; unknown cards and tokenization
failures caused by invalid details return `400` with `Invalid card details`.
Saved outcomes are preserved across restarts in internal token metadata without
storing card numbers or CVCs.

| Synthetic number       | Simulated outcome                                   |
| ---------------------- | --------------------------------------------------- |
| `4242 4242 4242 4242`  | Save and authorize                                  |
| `5555 5555 5555 4444`  | Save and authorize alternative card (`Mastercard`)  |
| `4000 0000 0000 0002`  | Reject tokenization (`Invalid card details`)        |
| `4000 0000 0000 9995`  | Save; decline deposit for insufficient funds        |
| `4000 0000 0000 0051`  | Save; generic deposit decline                       |
| `4242 4242 4242 4241`  | Reject invalid checksum (`Invalid card details`)    |

Tokens are internal, and full card numbers and CVCs are never persisted,
logged, returned or written to browser storage. Only the token and masked
metadata are stored in the `payment_methods` table, with a unique account key
enforcing one card per account. The simulator stores each token's future
authorization outcome separately in `simulated_payment_tokens`.

## Simulated payments

For an immediate ride, call `POST /api/rides` with `hubId` and `kartId`.
The server authorizes the deposit against the saved card. A missing, expired
or declined card returns `402` with the same feedback as a reservation. A
gateway outage returns `503`. The kart stays available; refresh availability
and retry manually after resolving the problem. For a reserved ride, include
`bookingId` to use the existing hold without checking the current card.

Replacing a card retires its token immediately. New reservations and immediate
rides use only the replacement; removing it blocks both until another card is
saved. Neither change nor card expiry affects an existing hold. At pickup,
the server verifies that the booking's hold is still authorized for the rider.
An invalid hold returns `402` with `{"message":"Security deposit authorization failed."}`
without starting the ride or trying another card. Cancellation or reservation
expiry releases the original hold. Ending a ride captures the fare against
that hold even if the rider removed the card during the ride.

The gateway uses PostgreSQL to store simulated holds (`AUTHORIZED`, `RELEASED`
or `SETTLED`) and at most one fare capture per ride and hold. There are no card
details or money transfers. A reserved ride uses the booking ID as its hold
reference. An immediate ride uses its ride ID. Cancellation, expiry and
settlement participate in the same transactions as the booking or ride.

To demo a decline, set `SIMULATED_PAYMENT_DECLINE_USER_ID` to a synthetic
End User's UUID in your local Compose environment and recreate the backend
with `docker compose up -d --force-recreate backend`. This declines new holds
for that user while existing holds remain usable. Remove the setting and
recreate the backend to resume normal simulation.

To demo persistence, reserve a kart, start the ride during the reservation
window, then run `docker compose restart backend`. Log back in if needed,
report the simulated arrival using the command above, and end the ride.
For an isolated demo database, inspect the recorded payment with:

```sh
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select a.operation_id, a.status, s.ride_id, s.amount from payment_authorizations a left join payment_settlements s on s.authorization_id = a.operation_id"'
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
