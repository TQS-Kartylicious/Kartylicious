@operator-fleet @KARTY-53 @BR1 @BR10 @BR14
Feature: Fleet telemetry is visible to operators and blocks unsafe reservations
  Service Operators reload the fleet view after deterministic telemetry is ingested
  so that battery, lock, reported location and fault state are trustworthy.

  Background:
    Given I am signed in as a fleet operator

  Scenario: Valid telemetry updates the snapshot and low battery blocks reservations
    Given I register an operator hub with capacity 1
    And I register the test mini-kart at that operator hub
    When the fleet telemetry publisher reports 35 percent, locked and located at "riverside-park" for the test mini-kart
    Then the operator fleet view shows the test mini-kart with 35 percent, "Locked" lock state and reported location "Riverside Park"
    And the hub shows 1 of 1 spaces occupied
    When I choose "Activate" for the test mini-kart
    And the fleet telemetry publisher reports 15 percent, unlocked and located at "riverside-park" for the test mini-kart
    Then the operator fleet view shows the test mini-kart with 15 percent, "Unlocked" lock state and reported location "Riverside Park"
    And the operator fleet view marks the test mini-kart as unavailable for reservation
    And the hub shows 1 of 1 spaces occupied

  Scenario: A critical fault is shown and remains latched after a later healthy reading
    Given I register an operator hub with capacity 1
    And I register the test mini-kart at that operator hub
    When the fleet telemetry publisher reports 84 percent, locked and located at "central-square" for the test mini-kart
    Then the operator fleet view shows the test mini-kart with 84 percent, "Locked" lock state and reported location "Central Square"
    When I choose "Activate" for the test mini-kart
    And the fleet telemetry publisher reports a critical fault with 80 percent, locked and located at "central-square" for the test mini-kart
    Then the operator fleet view shows the test mini-kart with 80 percent, "Locked" lock state and reported location "Central Square"
    And the operator fleet view reports a critical fault for the test mini-kart
    And the operator fleet view marks the test mini-kart as unavailable for reservation
    When the fleet telemetry publisher reports 81 percent, locked and located at "central-square" for the test mini-kart
    Then the operator fleet view shows the test mini-kart with 81 percent, "Locked" lock state and reported location "Central Square"
    And the operator fleet view reports a critical fault for the test mini-kart
    And the operator fleet view marks the test mini-kart as unavailable for reservation
