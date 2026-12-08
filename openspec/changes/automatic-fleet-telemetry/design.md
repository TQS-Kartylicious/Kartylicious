# Design

## Context

See `proposal.md` for motivation and `specs/fleet-telemetry/spec.md` for the behavior contract. The MQTT adapter parses `kartylicious/karts/{kartId}/telemetry` messages and calls `FleetTelemetryService`, which validates and applies them through fleet and booking ports. `JpaKartEntity` currently stores battery, lock, reported hub, timestamp, and critical-fault state; its transition logic ignores timestamps that are not newer. The physical parking hub is stored separately. Critical telemetry opens a fault report and urgent maintenance ticket through `FaultService`.

The operator fleet endpoint returns hub/kart data, but its kart representation omits lock and reported-hub values, and the dashboard does not render fault or telemetry-location details. The MQTT integration test already uses PostgreSQL and Mosquitto Testcontainers. The E2E fixture disables MQTT and its current telemetry fixture writes directly to the database.

## Goals / Non-Goals

**Goals:**
- Establish the acceptance criteria as regression tests before changing implementation.
- Preserve the current MQTT ingestion and transaction boundaries while making valid telemetry and safety outcomes observable to operators.
- Test persisted telemetry through a real broker and deterministic browser scenarios.
- Preserve existing reservation, maintenance, and physical parking semantics.

**Non-Goals:**
- Add live polling, push notifications, a telemetry REST-ingestion endpoint, or a new runtime dependency.
- Change the 20% battery threshold or maintenance-ticket lifecycle.
- Treat reported telemetry location as a physical kart relocation.
- Expand coverage into payment behavior or unrelated fleet workflows.

## Decisions

1. **Keep the existing inbound MQTT-to-service boundary.** `MqttTelemetryAdapter` remains responsible for topic/payload parsing and calls `FleetTelemetryService`; the service continues to depend on repository and booking ports. `TelemetryPort` currently represents simulator reads/commands, not event ingestion. Recasting it as an inbound event port would add an architectural refactor without improving the requested behavior, so the existing boundary will be tested and retained.

2. **Keep reported location distinct from parked location.** The telemetry `hubId` remains the latest reported location, while `hub_id` continues to represent physical parking and occupancy. The operator read model will expose reported location without moving the kart between hubs. This follows the current persistence model and avoids changing hub capacity as a side effect of a location observation.

3. **Reject unknown IDs and log them at the MQTT boundary.** An unknown-kart outcome will retain the identifier so the adapter can emit a specific warning. The failed observation must not update a registered kart or create fault work. The integration test will check both the log identifier and persisted fleet state.

4. **Apply the timestamp guard before telemetry side effects.** Per-kart serialization remains in place. Only a strictly newer observation may update the stored snapshot or trigger a new critical-fault report/ticket. Stale input leaves battery, lock, reported location, fault state, and ticket count unchanged.

5. **Keep critical faults latched until maintenance resolves them.** A critical event records the fault and opens urgent maintenance work; later healthy telemetry does not clear the fault or restore reservation eligibility. Existing maintenance flows remain responsible for clearing resolved fault state.

6. **Expose the persisted snapshot in the operator fleet view.** Extend the operator-facing read model/UI to display battery, lock state, reported location, and fault state. The view will continue its existing load-based fetch behavior; the E2E scenario will reload after publishing telemetry instead of introducing polling or a push channel.

7. **Cover behavior at the layer that owns it.** Unit tests cover service/state transition decisions and the BR1 threshold. A web-slice test covers operator response serialization and role protection. `MqttTelemetryIT` covers broker parsing, persistence, critical-ticket side effects, unknown IDs, low-battery reservation blocking, and event ordering with Testcontainers. A Playwright/Cucumber E2E scenario publishes deterministic MQTT events and checks the operator view and reservation availability. The E2E-only fixture will provide a broker to the test process while keeping the autonomous simulator out of these deterministic scenarios.

## Risks / Trade-offs

- [Reported and parked hubs could be confused in the operator view] -> Label the telemetry location as reported and keep physical parking/occupancy unchanged.
- [Asynchronous MQTT delivery can make browser assertions flaky] -> Publish unique synthetic kart events and wait for the persisted/UI condition rather than sleeping for a fixed duration.
- [Unknown kart traffic could be noisy] -> Log the identifier at warning level only for the explicit unknown-kart outcome; keep malformed payload handling separate.
- [Adding read-model fields changes the operator response shape] -> Add fields compatibly and verify the response with the web-slice test.

## Migration Plan

No database migration is expected because battery, lock state, telemetry hub, timestamp, and critical-fault columns already exist. Deploy the additive operator response/UI changes with the telemetry behavior and tests. Rollback is an application rollback; existing telemetry columns remain compatible.
