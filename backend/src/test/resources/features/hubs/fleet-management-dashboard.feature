@operator-fleet @KARTY-54
Feature: US4.2 Fleet management dashboard overview
  Service Operators need a fleet overview with the total number of registered
  mini-karts and a breakdown of their current statuses, operational vehicle
  details, and a clear empty-fleet state.

  Background:
    Given I am signed in as a fleet operator

  Scenario: Service Operator sees the total number of registered mini-karts and their status breakdown
    Given the fleet dashboard receives mini-karts with multiple statuses
    When the fleet dashboard is ready
    Then the fleet overview shows a total of 4 registered mini-karts
    And the fleet overview shows each status count

  @BR1 @BR10 @BR11 @BR14
  Scenario: Service Operator sees each mini-kart identifier, assigned hub, battery level and availability status
    Given the fleet dashboard receives operational mini-karts assigned to a hub
    When the fleet dashboard is ready
    Then each operational mini-kart shows its identifier, assigned hub, battery level and availability

  Scenario: No mini-karts are registered
    Given the fleet dashboard receives no hub or retired mini-karts
    When the fleet dashboard is ready
    Then the fleet overview shows "No mini-karts registered" and a total of zero
