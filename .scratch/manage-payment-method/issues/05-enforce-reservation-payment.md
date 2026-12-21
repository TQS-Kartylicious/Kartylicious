# 05: Require a Payment Method when booking a kart

**What to build:** An End User can browse freely but can confirm a reservation only after a successful Security Deposit authorization against their saved card.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] Enforce eligibility in the UI and backend. Without calling the gateway, return distinct 402 errors for missing (“Add a payment method first.”) and expired (“Your payment method has expired. Update it first.”) cards.
- [ ] Coordinate with 06 on one token-based PaymentPort contract. Authorize before confirmation. Honor simulated card outcomes and forced user declines. Keep declined cards saved and return 402 “Update your payment method”.
- [ ] Return 503 for outages with the specified feedback. Failures leave no reservation, pending retry, orphaned hold or change in kart availability.
- [ ] Offer Cancel and Go to Payment Settings for card problems. Refresh availability and require explicit retry on return.
- [ ] Add the reservation example to the single shared @KARTY-42 @BR7 AC4 Scenario Outline, creating it if needed. Cover success, declines and recovery with unit, integration and Playwright tests.
- [ ] Provision synthetic cards for successful booking fixtures and outside timed performance operations. Preserve missing-card cases, update API guidance and pass applicable checks.
