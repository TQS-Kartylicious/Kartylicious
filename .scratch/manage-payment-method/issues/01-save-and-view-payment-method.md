# 01: Save and view a Payment Method

**What to build:** An End User opens Payment Settings from the dashboard, saves a synthetic card without a charge or hold, and recognizes it after refreshing.

**Blocked by:** None (can start immediately)

**Status:** ready-for-agent

- [ ] Provide accessible empty and saved states, the sandbox notice and protected navigation. Existing accounts start empty.
- [ ] Scope access to the authenticated End User (BR12). Reject unauthenticated requests with 401 and other roles with 403. Prevent cross-account access.
- [ ] Support the approved synthetic success cards through simulated tokenization. Show “Payment method saved.” and clear sensitive inputs on success.
- [ ] Enforce one card per account through a migration. Creation returns 201 or 409 for duplicates. Retrieval returns 204 when empty or 200 with brand, last four digits, expiry, expired indicator and an identity/version ETag.
- [ ] Keep tokens internal, disable response caching and exclude full numbers and CVCs from persistence, logs, responses and browser storage. Verify masked details survive restart.
- [ ] Cover KARTY-42 AC1 with one @KARTY-42 @BR12 Cucumber scenario, unit, integration and Playwright tests. Document the API and pass applicable build and quality checks.
