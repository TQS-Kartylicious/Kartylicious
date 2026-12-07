# Design

## Context

See `proposal.md` for the motivation and `specs/mini-kart-lifecycle/spec.md` for the behavior contract. The fleet lifecycle already has a `RETIRED` status and activation rejects it, but there is no retirement operation or reason. Kart persistence requires a non-null hub relationship, the hub view is the only operator fleet listing, and hub occupancy currently counts every status except `IN_USE`. Maintenance completion can change an inactive kart to `INACTIVE`, so it can overwrite a retired state unless retirement is protected in that path.

## Goals / Non-Goals

**Goals:**

- Make retirement an atomic Service Operator operation that preserves the kart record and retirement reason.
- Clear physical hub assignment and capacity usage without losing the retired kart from the operator fleet view.
- Keep `RETIRED` terminal across booking, activation, telemetry, reservation, and maintenance lifecycle events.
- Make invalid-state and missing-reason failures observable with the specified messages.

**Non-Goals:**

- Change BR1's 20% battery boundary or any booking safety rule.
- Delete retired kart records or change maintenance ticket ownership and closure rules beyond preserving retired status.
- Add a separate audit log or new external service.

## Decisions

1. **Retire through the fleet service under the kart lock.** Validate the reason and current status while holding the existing kart row lock. Reject `IN_USE`, `RESERVED`, and `RETIRED` before mutation. For eligible statuses, atomically persist the reason, set `RETIRED` and inactive, and clear the hub relationship. This serializes retirement against booking and ride state transitions that also lock the kart. A status-only update or a controller-owned transition would not protect these concurrent state changes or keep business rules in the service.

2. **Keep the kart record, but make physical hub assignment nullable.** A retired kart remains addressable by its stable identifier and retains its reason; it is not deleted. The operator fleet view obtains retired karts through a separate retired collection, such as a status-filtered kart collection, rather than relying on hub nesting. The telemetry-reported location remains a separate snapshot from physical hub assignment. Deleting the row would lose the reason and make repeat-retirement behavior impossible to observe.

3. **Exclude `RETIRED` from hub occupancy.** Occupancy continues to exclude `IN_USE` karts and also excludes retired karts. This allows hub capacity to be reused after retirement while preserving the fleet record.

4. **Treat retirement as terminal in downstream transitions.** Preserve the existing booking and activation guards, and ensure the persistence operations for maintenance completion and any other lifecycle event cannot replace `RETIRED`. Retiring from maintenance may leave tickets to be closed later; closing the final ticket must not return that kart to `INACTIVE` or `AVAILABLE`.

5. **Keep RBAC at the fleet API boundary.** Expose retirement and retired-fleet reads under the existing operator-protected route. The UI provides a reason-required confirmation and a separate retired fleet list; backend authorization and validation remain authoritative.

6. **Keep acceptance wording separate from test mechanics.** Add only the four supplied acceptance criteria as Playwright/Cucumber E2E scenarios, preserving their Given/When/Then wording exactly. Fixture setup and lower-level checks belong in step definitions, unit tests, and persistence/API integration tests rather than extra E2E scenarios.

## Risks / Trade-offs

- [Nullable hub assignment affects the persistence relationship and hub aggregation] -> Update persistence mapping and read paths together; verify an unassigned retired kart persists, remains visible in the retired list, and no longer affects occupancy.
- [A lifecycle path could overwrite `RETIRED`] -> Cover maintenance completion after retirement and audit every kart status mutation path in tests.
- [Removing the kart from its hub removes it from the current fleet UI query] -> Add and test the separate retired-kart collection before relying on unassignment in the UI.

## Migration Plan

Existing karts remain assigned to their current hubs; the relationship becomes nullable for future retirements. Add the retirement-reason persistence field with a schema update compatible with existing rows. Deploy the backend and operator view together so retired karts remain inspectable after hub unassignment. Rollback should restore the prior application version only after retired records and nullable assignments are handled; do not delete retired records as part of rollback.
