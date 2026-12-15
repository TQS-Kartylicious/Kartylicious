@KARTY-43
Feature: Settle a ride and display its fare

  @BR8 @BR12
  Scenario: Return a reserved kart within its booked period
    Given I am logged in and viewing the hub directory for rides
    And the "K-101" mini-kart is available at the "Central Square" municipal hub
    When I reserve the "K-101" mini-kart for an immediate ride
    And I click "Start Ride" for my reserved mini-kart
    Then the ride is started for the "K-101" mini-kart
    Given latest telemetry reports the "K-101" mini-kart at the "Central Square" municipal hub
    When I end the active ride at the "Central Square" municipal hub
    Then the itemized receipt shows an overtime fee of "€0.00"

  @BR8 @BR12
  Scenario: Return a reserved kart after its booked period
    Given I am logged in and viewing the hub directory for rides
    And the "K-101" mini-kart is available at the "Central Square" municipal hub
    When I reserve the "K-101" mini-kart for an immediate ride
    And I click "Start Ride" for my reserved mini-kart
    Then the ride is started for the "K-101" mini-kart
    Given the reserved period for the "K-101" mini-kart has ended
    And latest telemetry reports the "K-101" mini-kart at the "Central Square" municipal hub
    When I end the active ride at the "Central Square" municipal hub
    Then the itemized receipt shows an overtime fee of "€2.00"

  @BR7
  Scenario: Show payment method guidance when booking authorization is declined
    Given I am logged in and viewing the hub directory for booking
    And the "K-101" mini-kart is available at the "Central Square" municipal hub
    And the booking authorization will be declined
    When I select the "K-101" mini-kart
    And I choose a future start time and a duration of 30 minutes
    And I confirm the booking
    Then the booking page shows "Update your payment method"
    And the booking page shows "No active trips."
    And the "K-101" mini-kart has status "Available"
