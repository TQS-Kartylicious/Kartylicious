# Design

## Context

See `proposal.md` for the motivation and `specs/fleet-telemetry/spec.md` and `specs/maintenance-tickets/spec.md` for observable behavior. The operator dashboard already loads hub data with nested non-retired karts, a separate retired-kart list, maintenance tickets, and active technicians. Backend authorization already restricts these endpoints to Service Operators. Kart responses include lifecycle status and reservation eligibility; tickets include status, priority, SLA deadline, kart identifier, and assigned technician ID.

## Goals / Non-Goals

**Goals:**
- Derive the fleet overview and vehicle details from the same fleet responses used by the operator fleet view.
- Present reservation availability from the backend's existing eligibility value, preserving BR1, BR10, BR11, and BR14 behavior.
- Present only unresolved maintenance tickets and resolve assigned technician IDs to names using the existing technician response.
- Keep retired vehicles represented in aggregate counts while retaining their separate list and avoiding a false empty-fleet state.

**Non-Goals:**
- Change booking eligibility, telemetry processing, ticket lifecycle, SLA calculation, or maintenance safety behavior.
- Add a new persistence model, endpoint, dependency, or live-push/polling mechanism.
- Change access policy or expose the operator dashboard to other roles.

## Decisions

1. **Compose the overview from existing operator fleet responses.** Flatten the mini-karts nested under managed hubs and combine them with the retired-kart response for total and status counts. The existing hub grouping remains the source of assigned-hub labels for operational mini-karts, while retired mini-karts remain in their separate list because retirement clears their hub assignment. A new aggregate endpoint was considered, but it would duplicate data already loaded by this screen and add API surface without being required by the current contract.

2. **Use lifecycle status for status counts and backend eligibility for availability.** Count each kart by its returned lifecycle status, including `RETIRED`. For vehicle availability, use the returned reservation-eligibility value rather than reproducing battery, activity, reservation, or fault rules in the browser. The total is the combined count of hub-assigned and retired records; show the empty-fleet message only after both responses succeed and that total is zero.

3. **Treat unresolved tickets as `Open` plus `Assigned`.** Filter the existing ticket response to those two statuses and exclude `Closed`. Preserve the existing technician-ID-to-username lookup for assigned tickets and show each ticket's existing priority and SLA deadline. This keeps assignment visible as work in progress without changing ticket state transitions.

4. **Keep the current load-time refresh model.** The current views load their data when opened and after mutations. No periodic refresh or push channel is introduced; fleet totals are calculated from the fleet data loaded for the view rather than fetched from a separate summary snapshot.

## Risks / Trade-offs

- **Fleet endpoints are loaded independently, so telemetry or retirement changes may occur between responses.** Calculate totals from the responses used to render the same fleet view and retain existing reload behavior; a cross-endpoint transactional snapshot is outside this change.
- **The fleet and ticket endpoints return unpaginated lists.** This design adds no duplicate summary request and reuses the already-loaded data. Pagination or server aggregation can be considered if fleet scale later requires it.
- **An assigned technician name may not resolve in the technician list.** Keep the existing safe fallback label rather than rendering a raw identifier or hiding the ticket.

## Migration Plan

No database or API migration is required. Deploying the dashboard change is additive at the presentation layer; rollback consists of reverting the UI change.

## Open Questions

- The Jira key associated with US4.2 has not been provided. Confirm it before tagging the story's automated Gherkin scenarios, as required by the project's test conventions.
