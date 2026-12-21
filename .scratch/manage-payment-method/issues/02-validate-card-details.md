# 02: Validate card details and handle sandbox failures

**What to build:** An End User can enter a synthetic card easily and distinguish invalid details from a temporary sandbox outage.

**Blocked by:** 01

**Status:** ready-for-agent

- [ ] Support paste, grouped digits, automatic expiration formatting, numeric keyboard hints and masked CVC. Prevent repeated submissions while pending.
- [ ] Validate required fields in the UI and backend: 13–19 digits excluding spaces, Luhn checksum, month 01–12, valid through the current UTC month, and 3–4 numeric CVC digits.
- [ ] Implement and document the specification’s synthetic catalogue. Reject unknown cards and tokenization failures due to invalid details with 400 “Invalid card details”. Preserve distinct future authorization outcomes across restarts.
- [ ] Return 503 “Payment service unavailable. Please try again later.” for outages. Failed saves leave no card. Show an Expired indicator when a saved card ages out.
- [ ] Cover KARTY-42 AC2 with one @KARTY-42 @BR12 Scenario Outline. Include fixed-clock and length boundary unit tests, direct API and simulator integration tests, and Playwright feedback checks. Pass applicable build and quality checks.
