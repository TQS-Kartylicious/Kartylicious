# 08: Prevent conflicting payment and rental operations

**What to build:** An End User working in multiple tabs cannot silently overwrite a newer card or leave an inconsistent rental when removal races with authorization.

**Blocked by:** 03, 04, 05, 06

**Status:** ready-for-human

- [x] Serialize mutations with rental operations using consistent account locking and lock order. Concurrent creation leaves one saved card and one 409 response.
- [x] Race update/update and update/remove. Only one succeeds; the stale request receives 412 and the refresh prompt. A stale deletion cannot remove a recreated card.
- [x] Race removal against both reservation and Immediate Ride creation. Removal first blocks the new authorization; successful authorization first permits completion against the original hold.
- [x] Verify rollback leaves no unintended rental, duplicate Payment Method or orphaned hold.
- [x] Use deterministic KARTY-42 concurrency integration tests, unit coverage for new logic and a two-tab Playwright regression. Document conflicts, preserve exactly four Gherkin definitions and pass applicable build and quality checks.

## Comments

Implemented in `8f0d855` and integrated on `KARTY-42-integration` at `66ac129`.

Evidence: `PaymentMethodPersistenceIT` uses PostgreSQL lock observation to deterministically verify concurrent create, stale update/removal, and removal-versus-booking/Immediate Ride outcomes; `PaymentMethodServiceTest` covers mutation and locking behavior; `PaymentSettingsPlaywrightIT.staleTabCannotRemoveTheCardUpdatedInAnotherTab` verifies the two-tab regression; `save-payment-method.feature` contains exactly four KARTY-42 scenario definitions; `README.md` documents account-lock ordering and race outcomes.

Checks: `./mvnw -B verify` passed (Surefire 399/399; Failsafe 211/211). Frontend lint and build passed. Focused `PaymentSettingsPlaywrightIT` passed 23/23 (`backend/target/failsafe-reports/pt.ua.kartylicious.payments.e2e.PaymentSettingsPlaywrightIT.txt`).
