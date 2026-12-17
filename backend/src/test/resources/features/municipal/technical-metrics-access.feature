@KARTY-47
Feature: Protect access to technical metrics
  End Users and other non-municipal roles must not access technical health metrics.

  Rule: Only Municipal Workers can read technical metrics

    @BR12
    Scenario: End User cannot view the dashboard or call the technical metrics endpoint
      Given I am signed in as an end user without municipal access
      Then the technical metrics dashboard is not available
      And the technical metrics endpoint denies the end user with status 403
