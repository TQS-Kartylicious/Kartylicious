# Tasks

## 1. Unit tests first

- [ ] 1.1 Add `@KARTY-53` unit cases for telemetry service acceptance, validation, critical-fault reporting, and unknown-kart rejection; run the focused Surefire tests and confirm failures identify the missing behavior.
- [ ] 1.2 Add focused kart telemetry transition tests for battery/lock/reported-location updates, the BR1 19%/20% reservation boundary, critical-fault latching, and stale-event preservation; run the focused Surefire tests and confirm failures identify the missing behavior.

## 2. Web-slice tests first

- [ ] 2.1 Extend the operator fleet controller slice with `@KARTY-53` assertions for battery, lock state, reported location, fault state, and reservation availability fields; verify an Operator can read them and other roles remain denied by running `FleetManagementControllerTest`.

## 3. MQTT and persistence integration tests first

- [ ] 3.1 Extend `MqttTelemetryIT` with `@KARTY-53 @BR14` coverage for valid registered-kart updates and changed lock state while asserting reported location does not move physical parking; run the focused Failsafe test against PostgreSQL and Mosquitto Testcontainers.
- [ ] 3.2 Add broker-backed checks that a critical event records the fault, creates one urgent maintenance ticket, blocks a new reservation, and remains blocked after a later healthy reading; run the focused Failsafe test and inspect persisted kart, report, ticket, and booking state.
- [ ] 3.3 Add broker-backed checks that battery telemetry from 35% to 15% updates state and blocks a new reservation, that a stale event leaves the newer snapshot unchanged, and that an unknown identifier is logged without changing registered karts; run the focused Failsafe test and assert persisted state and captured log output.

## 4. Playwright/Cucumber E2E tests first

- [ ] 4.1 Add a `@KARTY-53 @BR1 @BR10 @BR14` fleet telemetry feature and Playwright steps that publish deterministic MQTT observations, reload the operator fleet view, and verify displayed telemetry plus blocked reservation availability; run it with `./mvnw -B -Pe2e verify` against the E2E stack.
- [ ] 4.2 Update the E2E-only Compose fixture and publisher support to enable the MQTT adapter and provide the test process a broker connection without starting the autonomous simulator; verify the E2E suite receives and processes its synthetic events.

## 5. Implement the tested behavior

- [ ] 5.1 Update telemetry handling so unknown-kart outcomes retain the identifier for an explicit MQTT warning and stale observations cause no state or fault-ticket side effects; verify the unit and MQTT integration tests pass.
- [ ] 5.2 Extend the operator fleet read model/API with latest lock, reported location, and fault state while keeping reported location separate from physical parking; verify the web-slice and persistence integration tests pass.
- [ ] 5.3 Render battery, lock, reported location, and fault state in the operator fleet view without adding live polling; verify the Playwright/Cucumber telemetry scenario passes after reloading the view.

## 6. Integration verification

- [ ] 6.1 Run `./mvnw -B verify` and confirm all unit, web-slice, Cucumber, and Testcontainers checks pass.
- [ ] 6.2 Run the full E2E stack and `./mvnw -B -Pe2e verify`; confirm the telemetry acceptance scenarios pass using the MQTT fixture.
