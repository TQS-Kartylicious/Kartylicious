# Design

## Context

See `proposal.md` for the motivation and `specs/maintenance-tickets/spec.md` for the behavior contract. The existing PATCH endpoint already requires the Operator role, and tickets persist their assigned operator, status, completion timestamp, and resolution. The controller does not currently pass the authenticated operator to the service, which only permits tickets in `Assigned` status. Kart maintenance completion currently combines clearing the critical-fault flag with the active/battery checks, so a failed return-to-service check can leave the fault flag set.

## Goals / Non-Goals

**Goals:**
- Enforce assignee ownership in the backend using the authenticated JWT subject.
- Separate successful ticket closure from the decision to make the kart bookable.
- Keep reservation safety enforced by the existing fleet and booking invariants.
- Avoid changing the ticket persistence schema or endpoint route.

**Non-Goals:**
- Change ticket assignment policy or allow unassigned `Open` tickets to be closed.
- Change the minimum battery threshold or other fleet business rules.
- Add a new external service or dependency.

## Decisions

1. **Pass the authenticated operator ID from the controller to the service.** The controller will obtain the UUID from the JWT principal and pass it with the ticket ID and resolution. The service will compare it with `assignedTechnicianId`; a mismatch will be rejected as an authorization failure (HTTP 403). Checking only the Operator role or hiding the action in the UI is insufficient because either allows another operator to invoke the API directly.

2. **Make closure validation explicit and preserve the specified errors.** Continue to require an assigned ticket and a non-blank resolution. Detect `Closed` status explicitly and return `Maintenance ticket is already closed.`; missing resolution returns `Resolution description is required.`. The successful update stores the trimmed resolution and current clock instant. A closed status check precedes the remaining close validations so repeat attempts receive the required duplicate-close error.

3. **Treat ticket closure and vehicle release as separate outcomes.** Persist a valid ticket closure even if the kart remains unsafe. After closure, check whether any maintenance ticket remains unresolved. Only when none remain may the fleet clear the repaired critical-fault state and reconcile kart status: inactive karts remain `Inactive`, active karts below 20% remain `Low Battery`, and active karts at or above 20% with no critical fault may become `Available`. Existing reservation checks remain authoritative for booking.

4. **Serialize the final safety decision on the kart.** Keep the ticket row lock, acquire the kart lock before closing/updating and checking for unresolved tickets, then reconcile maintenance state in the same transaction. This prevents concurrent closure of multiple tickets for one kart from each observing the other's ticket as unresolved and leaving the kart stuck in maintenance after both closures commit. Keep persistence and fleet access behind their existing ports.

5. **Keep the operator UI consistent with backend authorization.** Continue to submit the existing PATCH request and display server failures through the existing alert area. Where the authenticated operator identity is available to the UI, show the close form only for that ticket's assignee; the backend check remains mandatory regardless of UI visibility.

## Risks / Trade-offs

- [Changing maintenance reconciliation can affect telemetry and activation transitions] -> Preserve the existing `Inactive`, `Low Battery`, and `Available` states and verify recharge/reactivation paths at the battery and active-state boundaries.
- [Concurrent ticket closure or critical-fault reporting can race with the final release decision] -> Keep the kart lock and ticket updates within one transaction, and test that reservations remain blocked while any unresolved ticket or critical fault exists.
- [Authorization failures may be surfaced differently from current validation errors] -> Use an explicit forbidden response for non-assignees and retain the existing UI alert rendering.

## Migration Plan

No database migration is expected: assignment, status, completion date, and resolution fields already exist. Deploy the backend ownership and reconciliation changes with the UI update; rollback is an application rollback with no persisted-data transformation required.
