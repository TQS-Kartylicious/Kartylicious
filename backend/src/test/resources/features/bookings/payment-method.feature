@KARTY-42
Feature: Manage payment method
  As an End User
  I want to add or update my payment method
  So that future security deposits can be authorized

  Rule: End Users can save supported synthetic payment methods

    @BR7 @BR12
    Scenario: Save a valid Visa payment method
      Given I am a newly registered End User without a payment method
      When I open Payment Settings
      And I save a valid Visa payment method
      Then the payment settings show "Payment method saved."
      And the payment method is shown as Visa ending in 4242

    @BR12
    Scenario: Reject an invalid payment method setup
      Given I am a newly registered End User without a payment method
      When I open Payment Settings
      And I submit an invalid payment method setup
      Then the payment settings show "Invalid payment method setup."

    @BR7 @BR12
    Scenario: Replace an existing payment method
      Given I am a newly registered End User without a payment method
      When I open Payment Settings
      And I save a valid Visa payment method
      And I replace it with a valid Mastercard
      Then the payment settings show "Payment method saved."
      And the payment method is shown as Mastercard ending in 4444

  Rule: A payment method is required before a new booking or immediate ride

    @BR7
    Scenario: Block booking without a payment method
      Given I am a newly registered End User without a payment method
      And the "K-101" mini-kart is available at the "Central Square" municipal hub
      When I select the "K-101" mini-kart
      And I choose a future start time and a duration of 30 minutes
      And I confirm the booking
      Then the booking page shows "Add a payment method first."

    @BR7
    Scenario: Block an immediate ride without a payment method
      Given I am a newly registered End User without a payment method
      And the "K-101" mini-kart is available at the "Central Square" municipal hub
      When I select the "K-101" mini-kart for an immediate ride
      And I click "Start Ride" for the "K-101" mini-kart
      Then I see the ride error "Add a payment method first."
