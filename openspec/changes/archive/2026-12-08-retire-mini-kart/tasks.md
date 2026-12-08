# Tasks

## 1. Unit-level retirement behavior (TDD)

- [x] 1.1 Confirm the Jira issue key corresponding to US2.7 and use it with `@Requirement` and the applicable `@BR1` / `@BR12` test tags; verify the key matches the Jira story before tests are linked to Xray.
- [x] 1.2 Add parameterized service unit tests for retirement from Available, Inactive, Low Battery, and In Maintenance, asserting Retired status, inactive state, persisted reason, and hub unassignment; run `./mvnw -Dtest=FleetManagementServiceTest test` and confirm the new tests fail before implementation.
- [x] 1.3 Add service unit tests for In Use, Reserved, already Retired, missing reason, and blank reason, asserting the exact required messages and no mutation on rejection; run `./mvnw -Dtest=FleetManagementServiceTest test`.
- [x] 1.4 Implement the fleet-service retirement transition and the required repository port operation under the kart lock; verify all retirement service unit tests pass with `./mvnw -Dtest=FleetManagementServiceTest test`.

## 2. API and persistence (TDD)

- [x] 2.1 Add web-slice tests for operator-only retirement and retired-fleet access, successful retirement response, missing-reason validation, invalid-state conflicts, and repeat-retirement conflict; run `./mvnw -Dtest=FleetManagementControllerTest test` and confirm the new cases fail before API implementation.
- [x] 2.2 Add Testcontainers persistence tests for reason/status/active persistence, nullable hub assignment, reduced hub occupancy, retired-list visibility, rejected booking and activation, and maintenance completion after retirement; run the focused `FleetManagementPersistenceIT` and confirm the new cases fail before persistence changes.
- [x] 2.3 Implement and test the persistence and API changes for a retained but unassigned retired kart, required reason storage, a retired-kart collection, hub-capacity exclusion, and exact error responses; verify with `./mvnw -Dtest=FleetManagementControllerTest test` and the focused `FleetManagementPersistenceIT`.
- [x] 2.4 Protect `RETIRED` from maintenance completion and other lifecycle status updates; verify a retired kart remains Retired and inactive after ticket completion, telemetry, reservation reconciliation, booking, and activation tests.

## 3. Operator UI and acceptance E2E (TDD)

- [x] 3.1 Add exactly four Playwright/Cucumber E2E scenarios, with Given/When/Then wording copied word-for-word from the four supplied acceptance criteria and no additional E2E scenarios; apply the confirmed Jira key and applicable BR tags, then verify the feature is discovered by the Cucumber suite.
- [x] 3.2 Add Playwright step definitions and deterministic test setup for the four acceptance scenarios, verifying eligible-state retirement, reserved/in-use rejection, repeat-retirement rejection, and the missing-reason message through the operator UI; run the focused E2E scenarios and confirm they fail before UI implementation.
- [x] 3.3 Add the Retire Vehicle confirmation with a required reason, display server validation messages, and render retired karts in a separate operator fleet section; verify `npm run lint` and `npm run build` pass in `frontend/` and the focused E2E scenarios pass against the E2E stack.

## 4. Full verification

- [x] 4.1 Run `./mvnw -B verify` from `backend/` and verify unit, API, Cucumber, and Testcontainers checks pass without weakening existing tests.
- [x] 4.2 Run `./mvnw -B -Pe2e verify` against the E2E stack and verify only the four exact acceptance scenarios are added and pass.
