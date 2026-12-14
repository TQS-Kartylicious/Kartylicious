@KARTY-41
Feature: View personal trip activity and charges

  @BR8 @BR12
  Scenario: View a projected reservation cost and recover the active ride estimate
    Given I am logged in and viewing the hub directory for rides
    And the "K-101" mini-kart is available at the "Central Square" municipal hub
    When I reserve the "K-101" mini-kart for an immediate ride
    Then my active trips show the pickup hub "Central Square" and a projected cost of "€8.50"
    When I click "Start Ride" for my reserved mini-kart
    Then the active ride shows the pickup hub "Central Square" and a current cost estimate
    When I reload the ride dashboard
    Then the active ride shows the pickup hub "Central Square" and a current cost estimate

  @BR8 @BR12
  Scenario: A new rider starts with empty history and can reopen a completed receipt
    Given I am logged in and viewing the hub directory for rides
    Then my trip history is empty
    Given the "K-101" mini-kart is available at the "Central Square" municipal hub
    When I click "Start Ride" for the "K-101" mini-kart
    Then the ride is started for the "K-101" mini-kart
    Given latest telemetry reports the "K-101" mini-kart at the "Central Square" municipal hub
    When I end the active ride at the "Central Square" municipal hub
    Then my trip history shows the receipt for "K-101" from "Central Square" to "Central Square"
    When I log out and back in as the rider
    Then my trip history shows the receipt for "K-101" from "Central Square" to "Central Square"
