# Proposal

## Why

Service Operators need a reliable way to permanently remove end-of-life or irreparably damaged mini-karts from service. The existing retired status blocks activation, but there is no retirement operation, retirement reason, or hub-unassignment behavior to complete decommissioning safely.

## What Changes

- Add operator-authorized mini-kart retirement with a required, persisted reason.
- Permit retirement only from Available, Inactive, Low Battery, and In Maintenance; reject Reserved and In Use karts.
- Mark retired karts inactive, remove their hub assignment and capacity usage, and retain them in a separate operator-visible retired fleet list.
- Reject repeat retirement without changing the kart, and preserve retired status through subsequent maintenance or other lifecycle events.
- Ensure retired karts cannot be booked, started, activated, or returned to service.
- Add unit, persistence/API integration, and Playwright/Cucumber coverage. E2E scenario wording will match the four supplied acceptance criteria exactly.

## Capabilities

### New Capabilities

- `mini-kart-lifecycle`: Operator-controlled permanent retirement and its effects on fleet membership and service eligibility.

### Modified Capabilities

None.

## Impact

Changes affect fleet lifecycle service and API behavior, kart persistence and hub assignment, hub occupancy calculations, the operator fleet view, and lifecycle tests. Fleet routes remain protected for Service Operators.
