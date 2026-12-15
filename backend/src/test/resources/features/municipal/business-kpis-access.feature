@KARTY-45
Feature: Protect access to business KPIs
  End Users must not be able to view municipal business KPIs.

  Rule: Only Municipal Workers can access business KPIs

    @KARTY-46 @BR12
    Scenario: End User cannot open the KPI dashboard or call the KPI endpoint
      Given I am signed in as an end user without municipal access
      Then the business KPI dashboard is not available
      And the business KPI endpoint denies the end user with status 403
