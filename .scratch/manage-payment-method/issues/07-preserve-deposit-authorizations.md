# 07: Preserve existing Deposit Authorizations across card changes

**What to build:** An End User can change, remove or let a card expire without disrupting a rental already secured by a valid Deposit Authorization.

**Blocked by:** 03, 04, 05, 06

**Status:** ready-for-human

- [x] Start a Reserved Ride with its original valid authorization even when the saved card has changed, expired or been removed. Never place a second hold.
- [x] Reject invalid existing authorizations with 402 “Security deposit authorization failed.” Create no ride and do not retry against a replacement card.
- [x] Settle completed rides and release cancelled or expired reservations against the original authorization, including after removal during an active rental.
- [x] Verify new reservations and Immediate Rides use only the replacement card and are blocked after removal.
- [x] Extend the existing KARTY-42 AC3 scenario to verify future deposit behavior using distinguishable synthetic outcomes. Cover BR7 and FR8 through unit, simulator integration and Playwright tests. Document the lifecycle and pass applicable checks.

## Comments

Implemented in `57782bd` and integrated on `KARTY-42-integration` at `66ac129`.

Evidence: `PersistentPaymentIT` covers replacement/removal/expiry with original-hold pickup and settlement, blocks new reservations and Immediate Rides after removal, and verifies release after cancellation/expiry; `RidePersistenceIT.karty42InvalidHoldDoesNotTriggerAnotherAuthorization` verifies invalid holds create no ride or second authorization; AC3 in `save-payment-method.feature` uses a declining original card and a distinguishable replacement before successfully reserving; `PaymentSettingsPlaywrightIT.reservedRideStartsAfterRemovingTheCard` covers the UI lifecycle; `README.md` documents capture, release and reservation pickup behavior.

Checks: `./mvnw -B verify` passed (Surefire 399/399; Failsafe 211/211). Frontend lint and build passed. Focused `PaymentSettingsPlaywrightIT` passed 23/23 (`backend/target/failsafe-reports/pt.ua.kartylicious.payments.e2e.PaymentSettingsPlaywrightIT.txt`).
