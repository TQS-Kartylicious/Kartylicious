# Proposal

## Why

Service Operators need trustworthy fleet condition data to identify unsafe mini-karts before they are reserved. Telemetry processing already exists in part, but its behavior and operator visibility are not covered consistently by the requested acceptance criteria.

## What Changes

- Specify automatic application of valid telemetry battery, lock, and reported-location values to registered mini-karts.
- Specify rejection and identifier logging for telemetry about unregistered mini-karts, critical-fault ticket creation and reservation blocking, the 20% battery reservation boundary, and ignoring older events.
- Expose the telemetry state needed by operators in the fleet view; the E2E check will reload the view after ingestion rather than add live polling.
- Add test-first unit, web-slice, MQTT/PostgreSQL integration, and Playwright/Cucumber E2E coverage for the stated acceptance criteria.

## Capabilities

### New Capabilities

- `fleet-telemetry`: Ingest and apply ordered fleet telemetry, preserve safe reservation eligibility, and expose current telemetry state to operators.

### Modified Capabilities

None.

## Impact

- Backend telemetry service, MQTT adapter, kart telemetry persistence/read model, reservation eligibility, and operator fleet API.
- Operator fleet dashboard rendering.
- Unit, web-slice, Testcontainers MQTT/PostgreSQL integration, and Playwright/Cucumber E2E tests. The E2E fixture currently disables MQTT and will need deterministic telemetry publishing support.
- No new runtime dependency is expected.
