# Proposal

## Why

Service Operators need to record completed repairs while keeping unsafe mini-karts unavailable. Ticket closure must be restricted to the responsible operator and vehicle availability must continue to reflect outstanding maintenance, critical faults, battery level, and active status.

## What Changes

- Allow only the Service Operator assigned to a maintenance ticket to close it, with a required resolution description and recorded completion time.
- Return the specified errors for missing resolution descriptions and attempts to close an already-closed ticket.
- Release a mini-kart for reservations only when all maintenance tickets and critical faults are resolved, it is active, and its battery is at least 20%; otherwise preserve the appropriate unavailable state.
- Add unit coverage for assignment ownership, closure validation, and vehicle safety conditions, plus Gherkin scenarios matching the US2.5 acceptance criteria.

## Capabilities

### New Capabilities

- `maintenance-tickets`: Assigned-operator ticket closure, resolution recording, and safe vehicle return-to-service behavior.

### Modified Capabilities

## Impact

- Backend maintenance-ticket controller and service, including passing the authenticated operator identity to the closure operation.
- Fleet maintenance/availability coordination and operator maintenance UI feedback/actions.
- Unit tests and a Cucumber feature file for US2.5; no external dependencies or API route changes are anticipated.
