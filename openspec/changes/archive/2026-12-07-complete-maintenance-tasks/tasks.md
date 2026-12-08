# Tasks

## 1. Ticket closure authorization and validation

- [x] 1.1 Pass the authenticated operator ID from `FaultController` to `FaultService.closeTicket`, enforce assigned-operator ownership with a forbidden response, and add unit/API tests proving the assignee can close while another operator cannot.
- [x] 1.2 Return the specified errors for blank resolution descriptions and already-closed tickets, preserve the assigned-only transition, record the completion timestamp and trimmed resolution, and verify these cases in `FaultServiceTest` and controller/API tests.

## 2. Safe mini-kart return to service

- [x] 2.1 Reconcile the kart's critical-fault and availability state after ticket closure only when no maintenance tickets remain unresolved; preserve `Inactive` and `Low Battery` states and make the kart `Available` only when active, fault-free, and at least 20% charged. Verify service tests for another unresolved fault/ticket, battery below and at 20%, and active versus inactive karts.
- [x] 2.2 Add persistence/integration coverage for closing the final ticket and the resulting reservation eligibility, including that unresolved tickets or unsafe battery/status conditions continue to block reservations; verify with the relevant Failsafe test.

## 3. Operator experience and acceptance scenarios

- [x] 3.1 Show the close form only to the assigned operator when identity is available, retain backend authorization as the security boundary, and surface server validation/authorization messages in the existing alert area; verify with `npm run lint` and `npm run build`.
- [x] 3.2 Add and automate a Cucumber `.feature` file with scenarios matching all five US2.5 acceptance criteria, including closure date, safety-gated availability, missing resolution, and repeat closure; tag it and its test summary with the confirmed US2.5 Jira key and `BR10`, `BR11`, and `BR12`, then verify the maintenance Cucumber/Playwright scenarios pass.
