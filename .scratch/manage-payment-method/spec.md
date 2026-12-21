# KARTY-42 — US5.1: Manage Payment Method

Status: ready-for-agent

## Problem Statement

An End User cannot save or replace a card for mini-kart rentals. The simulator currently authorizes deposits without a saved card, so a rental can proceed without the user choosing a Payment Method.

## Solution

Let an End User manage one simulated debit or credit card through Payment Settings. Require a usable card and successful Deposit Authorization for each new reservation or Immediate Ride. A Reserved Ride uses its existing authorization even if the user has since changed or removed the card.

## User Stories

The following describe the agreed scope. Only AC1–AC4 below define Gherkin coverage.

1. As an End User, I want to open Payment Settings from my dashboard so that I can manage my own card.
2. As an End User, I want to identify the sandbox so that I use only synthetic details.
3. As an End User, I want to save a card without a charge or hold so that I can prepare for a rental.
4. As an End User, I want feedback on invalid details so that I can correct them.
5. As an End User, I want to recognize my saved card by brand, last four digits and expiration so that I can check it safely.
6. As an End User, I want to replace or renew my card so that future deposits use the updated details.
7. As an End User, I want a failed update to preserve my previous card so that I can still use it.
8. As an End User, I want to confirm or cancel removal so that I control whether my card stays saved.
9. As an End User, I want to recognize an Expired Payment Method so that I can update or remove it.
10. As an End User, I want to browse karts and pricing without a card so that I can decide whether to rent.
11. As an End User, I want a direct route to Payment Settings when a rental is blocked so that I can fix the problem.
12. As an End User, I want to review refreshed availability before retrying so that I control when a rental starts.
13. As an End User, I want existing holds to survive card changes so that I can start, settle or cancel an authorized rental.
14. As an End User, I want a stale browser tab to warn me so that it cannot overwrite or remove my newer card.
15. As an End User, I want clear feedback when the gateway is unavailable so that I know to retry later.

## Implementation Decisions

### Payment Settings and access (FR17, BR12)

- Use existing React History API navigation at `/settings/payment`. Restrict navigation, page and every API operation to End Users managing their own account. Redirect unauthenticated visitors to login. Derive ownership from the JWT, never a request-supplied user ID. Other roles, including Admin, have no access.
- Provide accessible, responsive empty, saved, expired and editing states. Show “Test environment” and “Payments are simulated. Use test card details only.” Show masked current details while editing, with fresh inputs, Cancel and Update. Mark expired cards “Expired”.
- Require only number, MM/YY and CVC. Support paste, grouping, automatic slash, numeric keyboard hints and masked CVC. Disable repeat submission while pending. Clear inputs on success or cancellation.
- Confirm “Remove payment method?” with “You will need to add a payment method before making a new reservation or starting an immediate ride.” Offer Cancel and Remove. Confirmed removal returns to the empty state.
- Success messages: “Payment method saved.”, “Payment method updated.” and “Payment method removed.”

### Payment Method Validation and simulation

- Validate in both client and backend: 13–19 digits after removing presentation spaces, valid Luhn checksum, month 01–12, expiration through the end of the current UTC month or later, and 3–4 numeric CVC digits. Use an injected clock.
- Extend PaymentPort and SimulatedPaymentAdapter for tokenization and explicit token-based Deposit Authorization. Saving never places a hold. Accept only the documented synthetic catalogue, with valid expiry and CVC. Invalid, unknown or rejected details yield “Invalid card details”.

| Synthetic number | Outcome |
| --- | --- |
| 4242 4242 4242 4242 | Save and authorize |
| 5555 5555 5555 4444 | Save and authorize alternative card |
| 4000 0000 0000 0002 | Reject tokenization |
| 4000 0000 0000 9995 | Save; decline deposit for insufficient funds |
| 4000 0000 0000 0051 | Save; generic deposit decline |
| 4242 4242 4242 4241 | Reject invalid checksum |

- Issue a unique opaque token with masked metadata. Preserve simulated outcomes across restarts without storing card numbers or CVCs. Existing SIMULATED_PAYMENT_DECLINE_USER_ID overrides approval.
- Keep raw details transient. Exclude them from browser storage, logs, exception text, string representations, responses and persistence. Keep tokens internal and disable response caching.

### Persistence, API and concurrency

- Use a payments package with a thin controller, service transaction boundaries, validator, repository port and JPA adapter. Migrate to a separate table with ID, unique account foreign key, token, brand, last four digits, expiry month/year, version and creation/update timestamps. No row means no card; existing accounts start empty. Compute expiration on read and before authorization.
- For `/api/me/payment-method`: GET returns 200 with brand, lastFourDigits, expiryMonth, expiryYear and expired, or 204 if absent. POST creates (201; duplicate 409), PUT replaces (200), DELETE removes (204). Return an ETag based on record identity and version with current representations. Return 400 for invalid details, 401 for missing/invalid authentication and 403 for disallowed roles.
- Require If-Match for PUT and DELETE (428 if missing). Reject stale modifications, including after delete/recreate, with 412 and “Your payment method has changed. Please refresh and try again.”
- Lock the account consistently with booking and ride creation, preserving lock order. Replace atomically, including same-card renewals. On validation, tokenization or persistence failure preserve the original. Remove reusable token associations without retaining card history. Preserve authorization and settlement records.

### Rentals (BR7)

- Enforce eligibility in the UI and backend for new reservations and Immediate Rides. Do not call the gateway without a usable card. Require authorization before creation. Failures create no rental, pending operation or orphaned hold and do not consume kart availability. Keep declined cards saved.
- Distinguish HTTP 402 errors by code: missing “Add a payment method first.”, expired “Your payment method has expired. Update it first.”, declined “Update your payment method”. Offer Cancel and Go to Payment Settings. Return to refreshed availability for manual retry only.
- Gateway outages during validation or authorization return 503 and “Payment service unavailable. Please try again later.” Never retry rentals automatically.
- Allow changes and removal during reservations and rides. If removal wins the account lock first, block new authorization. If authorization succeeds first, allow that rental to finish creation. Verify the original authorization for Reserved Rides; if invalid, return 402 “Security deposit authorization failed.” without reauthorization or ride creation. Capture and release against the original authorization, including after card expiry or removal.

## Testing Decisions

Assert observable behavior through existing user journeys, authenticated HTTP endpoints and service contracts. Follow existing booking and ride tests and PersistentPaymentIT. Use synthetic data only. Include KARTY-42 in test classes, feature files and summaries for Xray.

### Exactly four Cucumber definitions

Tag each with @KARTY-42 and the indicated rule. Add no other Gherkin definitions for this story.

1. **AC1 — Scenario, @BR12:** Logged-in End User saves valid details in Payment Settings. Verify sandbox acceptance, persisted masked card and “Payment method saved.”
2. **AC2 — Scenario Outline, @BR12:** Submit invalid number/checksum, expired date, invalid month, invalid CVC, missing required fields or sandbox-rejected card. Verify rejection, “Invalid card details” and no saved card.
3. **AC3 — Scenario, @BR12:** Replace an existing card with valid details using Update. Verify replacement and use of the new card for future deposits.
4. **AC4 — Scenario Outline, @BR7:** With no card, attempt each of two operations: confirm a reservation or start an Immediate Ride. Verify blocked creation and “Add a payment method first.”

### Other automated coverage

- JUnit 5/Mockito: test validator boundaries below, at and above both length limits and month limits, previous/current/next month, service behavior with mocked ports, failed replacements, outage handling and rental eligibility.
- Spring Boot Test/Testcontainers with the simulator: verify HTTP contracts, JWT ownership and role isolation, uniqueness, rollback, persistence across restart, catalogue outcomes and forced declines. Check sensitive-data exclusions and caching. Verify original authorization capture/release after replacement or removal.
- Race add/add, update/update, update/remove, stale removal after recreation, and removal against reservation or Immediate Ride creation. Verify one consistent outcome, no duplicate cards and no orphaned holds.
- Playwright: cover navigation, refresh, masking, validation, replacement success/failure, removal cancellation/confirmation, unauthorized access, blocked rentals and manual recovery. Exercise real simulated approvals and declines.
- Provision synthetic cards explicitly for existing successful booking and ride fixtures and k6 account setup outside measured operations. Keep missing-card fixtures empty. Preserve existing assertions.

## Out of Scope

Multiple cards, default selection, wallets, bank accounts, real payments, Stripe, automatic rental retries, card history, additional Gherkin scenarios and a dedicated payment load suite.

## Further Notes

Completion requires the backend Maven verification build, frontend lint and build, verified Playwright coverage, passing affected regressions and CI/Sonar quality gate, Jira traceability and updated API and sandbox documentation. Playwright and k6 are separate from regular builds; run only when requested.
