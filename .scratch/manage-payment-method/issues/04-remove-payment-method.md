# 04: Remove a saved Payment Method

**What to build:** An End User can cancel or confirm removal of their own card, including during a reservation or ride, without losing existing transaction records.

**Blocked by:** 01

**Status:** ready-for-agent

- [ ] Show “Remove payment method?” with the warning about needing a card for new reservations and Immediate Rides. Cancel preserves the card.
- [ ] Confirming removal returns 204, deletes the card and reusable token association, preserves authorization and settlement records, and retains no card history.
- [ ] Show “Payment method removed.” and the empty state, including after refresh. Allow removal of expired cards.
- [ ] Enforce owner-only access and If-Match. Return 428 for missing preconditions and 412 for stale removal with “Your payment method has changed. Please refresh and try again.”
- [ ] Verify KARTY-42 FR17 and BR12 with unit, integration and Playwright coverage only. Document deletion and pass applicable build and quality checks.
