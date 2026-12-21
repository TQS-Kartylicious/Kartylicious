# 06: Require a Payment Method for Immediate Rides

**What to build:** An End User can start an Immediate Ride only after a successful Security Deposit authorization against their saved card.

**Blocked by:** 02

**Status:** ready-for-human

- [x] Enforce eligibility in the UI and backend. Without calling the gateway, return distinct 402 errors for missing (“Add a payment method first.”) and expired (“Your payment method has expired. Update it first.”) cards.
- [x] Coordinate with 05 on one token-based PaymentPort contract. Honor simulated card outcomes and forced user declines. Keep declined cards saved and return 402 “Update your payment method”.
- [x] Return 503 for outages with the specified feedback. Failures leave no ride, pending retry, orphaned hold or change in kart availability. Keep Reserved Ride entry separate.
- [x] Offer Cancel and Go to Payment Settings for card problems. Refresh availability and require explicit retry on return.
- [x] Add the Immediate Ride example to the single shared @KARTY-42 @BR7 AC4 Scenario Outline, creating it if needed. Cover success, declines and recovery with unit, integration and Playwright tests.
- [x] Provision synthetic cards for successful ride fixtures and outside timed performance operations. Preserve missing-card cases, update API guidance and pass applicable checks.

## Comments

Implemented in `7bd457b` and integrated on `KARTY-42-integration` at `66ac129`.

Evidence: `RidePersistenceIT` covers missing/expired eligibility, declined authorization, outage rollback and kart availability; `PaymentSettingsPlaywrightIT.immediateRideRequiresManualRetryAfterReplacingDeclinedCard` verifies declined Immediate Ride recovery only after explicit user retry; `save-payment-method.feature` has the shared AC4 outline with both reservation and Immediate Ride examples; `README.md` documents payment eligibility, the synthetic catalogue and manual recovery.

Checks: `./mvnw -B verify` passed (Surefire 399/399; Failsafe 211/211). Frontend lint and build passed. Focused `PaymentSettingsPlaywrightIT` passed 23/23 (`backend/target/failsafe-reports/pt.ua.kartylicious.payments.e2e.PaymentSettingsPlaywrightIT.txt`).
