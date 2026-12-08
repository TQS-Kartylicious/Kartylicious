# Design

## Context

See `proposal.md` for the motivation and `specs/fleet-telemetry/spec.md` and `specs/maintenance-tickets/spec.md` for observable behavior. The operator dashboard already loads hub data with nested operational karts, maintenance tickets, and active technicians. Backend authorization already restricts these endpoints to Service Operators. Kart responses include lifecycle status and reservation eligibility; tickets include status, priority, SLA deadline, kart identifier, and assigned technician ID.

## Goals / Non-Goals

**Goals:**
- Derive the fleet overview and vehicle details from the same fleet responses used by the operator fleet view.
- Present reservation availability from the backend's existing eligibility value, preserving BR1, BR10, BR11, and BR14 behavior.
- Present open maintenance ticket details and resolve assigned technician IDs to names using the existing technician response.
- Show the empty-fleet message and zero total when the fleet contains no registered mini-karts.

**Non-Goals:**
- Change booking eligibility, telemetry processing, ticket lifecycle, SLA calculation, or maintenance safety behavior.
- Add a new persistence model, endpoint, dependency, or live-push/polling mechanism.
- Change access policy or expose the operator dashboard to other roles.

## Decisions

1. **Compose the overview from existing operator fleet responses.** Derive the total and status breakdown from the registered mini-karts already loaded by the fleet view. A new aggregate endpoint was considered, but it would duplicate data already loaded by this screen and add API surface without being required by the current contract.

2. **Use lifecycle status for status counts and backend eligibility for availability.** Count each registered mini-kart by its returned lifecycle status. For vehicle availability, use the returned reservation-eligibility value rather than reproducing battery, activity, reservation, or fault rules in the browser. Show the empty-fleet message with a zero total when the loaded fleet contains no registered mini-karts.

3. **Present open maintenance ticket details from existing data.** Use the existing ticket response for the affected mini-kart, priority, and SLA deadline, and resolve assigned technician IDs to names using the existing technician response. This does not change ticket state transitions.

4. **Keep the current load-time refresh model.** The current views load their data when opened and after mutations. No periodic refresh or push channel is introduced; fleet totals are calculated from the fleet data loaded for the view rather than fetched from a separate summary snapshot.

## Risks / Trade-offs

- **Fleet data can change between loads.** Calculate totals from the fleet data loaded for the view and retain existing reload behavior; a cross-endpoint transactional snapshot is outside this change.
- **The fleet and ticket endpoints return unpaginated lists.** This design adds no duplicate summary request and reuses the already-loaded data. Pagination or server aggregation can be considered if fleet scale later requires it.
- **An assigned technician name may not resolve in the technician list.** Keep the existing safe fallback label rather than rendering a raw identifier or hiding the ticket.

## Migration Plan

No database or API migration is required. Deploying the dashboard change is additive at the presentation layer; rollback consists of reverting the UI change.

## Acceptance-Criteria Coverage

The automated Gherkin coverage uses the confirmed US4.2 key `KARTY-54` and consists of four scenarios: fleet total and status breakdown, open maintenance ticket details, vehicle-list details, and the empty-fleet state.
