# Tasks

## 1. Fleet overview and vehicle list

- [ ] 1.1 Extend the operator fleet view to show the total and per-status counts derived from hub-assigned and retired mini-karts; verify the total equals the sum of all status counts, including `Retired`.
- [ ] 1.2 Show each operational mini-kart's identifier, assigned hub, battery level, and backend-provided reservation availability; verify the details and availability against the loaded fleet response without duplicating safety rules in the UI.
- [ ] 1.3 Show `No mini-karts registered` and a zero total only when fleet and retired-kart data have loaded successfully and the combined total is zero; verify loading, error, empty, and retired-only cases do not display a false empty state.
- [ ] 1.4 Add core Gherkin coverage for overview counts, retired-kart accounting, vehicle details, empty-fleet behavior, and Service Operator access; confirm the Jira key for US4.2 and tag the scenarios with it and the applicable business-rule tags, then verify the scenarios pass.

## 2. Unresolved maintenance tickets

- [ ] 2.1 Update the dashboard maintenance list to show only `Open` and `Assigned` tickets with mini-kart, priority, and SLA deadline, and show the assigned technician for assigned tickets; verify closed tickets are excluded and existing assignment/closure actions remain usable.
- [ ] 2.2 Add core Gherkin coverage for open and assigned ticket details, technician display, closed-ticket exclusion, and Service Operator access; verify the scenarios pass with the US4.2 Jira key and applicable business-rule tags.

## 3. Integration verification

- [ ] 3.1 Run `./mvnw -B verify` from `backend/` and verify the full backend test and quality checks pass.
