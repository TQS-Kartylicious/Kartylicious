# Tasks

## 1. Fleet overview and vehicle list

- [x] 1.1 Show the total number of registered mini-karts and a breakdown by current status; verify the breakdown sums to the total.
- [x] 1.2 Show each operational mini-kart's identifier, assigned hub, battery level, and backend-provided reservation availability without duplicating safety rules in the UI.
- [x] 1.3 When no mini-karts are registered, show `No mini-karts registered` and a zero total in the fleet overview.
- [x] 1.4 Add Gherkin coverage for fleet totals/statuses, vehicle details, and the empty-fleet state; use a Service Operator session, tag the scenarios with `KARTY-54` and applicable business-rule tags, and verify them.

## 2. Unresolved maintenance tickets

- [x] 2.1 Show open maintenance ticket details: affected mini-kart, priority, assigned technician when present, and SLA deadline.
- [x] 2.2 Add one Gherkin scenario for the open maintenance ticket details acceptance criterion; tag it with `KARTY-54` and applicable business-rule tags, and verify it.

## 3. Integration verification

- [x] 3.1 Run `./mvnw -B verify` from `backend/` and verify the full backend test and quality checks pass.
