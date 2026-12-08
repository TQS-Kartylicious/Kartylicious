@operator-fleet @KARTY-55 @BR12
Feature: Service operators retire mini-karts

  @BR1
  Scenario: Retire an eligible mini-kart
    Given I am logged in as a Service operator and a mini-kart is in Available, Inactive, Low Battery or in Maintenance status
    When I select “Retire Vehicle” and confirm with a retirement reason,
    Then the mini-kart’s status changes permanently to Retired, it is unassigned from its hub, and it cannot be booked or activated again.

  @BR1
  Scenario: Reject retirement for a mini-kart in use or reserved
    Given a mini-kart is currently In Use or Reserved
    When I attempt to retire it,
    Then the system rejects the operation and displays “Cannot retire a mini-kart that is currently reserved or in use.”

  Scenario: Reject repeated retirement
    Given a mini-kart is already marked as Retired
    When I attempt to retire it again,
    Then the system rejects the operation and displays “Mini-kart is already retired.”

  Scenario: Require a retirement reason
    Given I am retiring a mini-kart
    When I submit the action without providing a retirement reason,
    Then the system prevents submission and displays “Retirement reason is required.”
