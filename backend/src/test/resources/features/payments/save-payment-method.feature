@KARTY-42
Feature: Save and view a payment method
  As an End User
  I want to save a synthetic card in Payment Settings
  So that I can prepare for a future rental

  Background:
    Given I am logged in as an End User with no saved payment method

  Rule: An End User can save a synthetic card without a charge or hold

    @KARTY-42 @BR12
    Scenario: Save a valid synthetic card in Payment Settings
      When I open Payment Settings from the dashboard
      And I save the synthetic card "4242 4242 4242 4242" with expiry "12/34" and CVC "123"
      Then the payment page shows "Payment method saved."
      And my saved card shows brand "Visa" and last four digits "4242"
      And the card form inputs are cleared
      And no card details are kept in browser storage
      And the saved card details remain after refreshing

  Rule: Invalid card details are rejected without saving a card

    @KARTY-42 @BR12
    Scenario Outline: Reject invalid card details
      When I open Payment Settings from the dashboard
      And I save the synthetic card "<number>" with expiry "<expiry>" and CVC "<cvc>"
      Then the payment page shows "Invalid card details"
      And no payment method is saved

      Examples:
        | case                    | number               | expiry | cvc |
        | invalid checksum        | 4242 4242 4242 4241  | 12/34  | 123 |
        | expired date            | 4242 4242 4242 4242  | 01/20  | 123 |
        | invalid month           | 4242 4242 4242 4242  | 13/34  | 123 |
        | invalid CVC             | 4242 4242 4242 4242  | 12/34  | 12  |
        | missing required fields |                      |        |     |
        | sandbox-rejected card   | 4000 0000 0000 0002  | 12/34  | 123 |

  Rule: An End User can replace a saved card

    @KARTY-42 @BR12
    Scenario: Replace a saved card with valid details
      Given my saved test card declines deposits
      When I open Payment Settings from the dashboard
      And I replace the saved card with "5555 5555 5555 4444" expiry "11/31" and CVC "456"
      Then the payment page shows "Payment method updated."
      And my saved card shows brand "Mastercard" and last four digits "4444"
      And the card form inputs are cleared
      And the replaced saved card details remain after refreshing
      When I return to the dashboard from Payment Settings
      And the "K-101" mini-kart is available at the "Central Square" municipal hub
      And I select the "K-101" mini-kart
      And I choose a future start time and a duration of 30 minutes
      And I confirm the booking
      Then the booking page shows "Booking confirmed."
      And my active trips include the "K-101" mini-kart

  Rule: A rental needs a saved payment method

    @KARTY-42 @BR7
    Scenario Outline: Block a rental without a saved payment method
      Given the "K-101" mini-kart is available at the "Central Square" municipal hub
      When I attempt to "<operation>" without a saved payment method
      Then the booking page shows "Add a payment method first."
      And the booking page shows "No active trips."
      And the "K-101" mini-kart has status "Available"

      Examples:
        | operation               |
        | reserve a kart          |
        | start an immediate ride |
