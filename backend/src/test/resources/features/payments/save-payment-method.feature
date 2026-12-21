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
