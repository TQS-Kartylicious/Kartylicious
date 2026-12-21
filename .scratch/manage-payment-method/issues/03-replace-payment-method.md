# 03: Replace a saved Payment Method

**What to build:** An End User can replace or renew a card while keeping the previous Payment Method usable if the change fails.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] Show masked current details and blank replacement fields. Cancel clears inputs without changing the saved card.
- [ ] Accept an owner-only conditional update, including same-card renewal. On success return 200 with refreshed metadata and ETag, clear inputs and show “Payment method updated.”
- [ ] Replace atomically. Preserve the previous card on invalid details, sandbox rejection, outage or persistence failure.
- [ ] Require If-Match (428 if absent). Reject stale updates with 412 and “Your payment method has changed. Please refresh and try again.”
- [ ] Start the single @KARTY-42 @BR12 AC3 scenario with successful replacement. Ticket 07 extends it to future deposits. Cover cancellation, renewal and failure preservation with unit, integration and Playwright tests. Document the update contract and pass applicable checks.
