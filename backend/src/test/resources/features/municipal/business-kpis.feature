@KARTY-45
Feature: View business KPIs
  As a Municipal Worker
  I want to view business KPIs for the mini-kart service over a chosen period
  So that I can understand how the service is used and decide on rules based on data

  Background:
    Given I am signed in as a municipal worker

  Rule: The KPI dashboard shows the agreed metrics for the selected period

    @BR15
    Scenario: Municipal Worker views utilization, uses per day, repair time and a breached SLA
      Given the municipal KPI service reports business data for the selected period
      When I select the KPI period from "2026-11-01" to "2026-11-03"
      And I apply the KPI filter
      Then the business KPIs show utilization "25.5%"
      And the business KPIs show "1.5" uses per day
      And the business KPIs show an average repair time of "4.5" hours
      And the KPI dashboard shows current availability "90%" against the "95%" target
      And the KPI dashboard reports that the SLA is breached
      And the KPI dashboard explains that utilization uses the current fleet size

    @BR15
    Scenario: Municipal Worker sees that the SLA is met when availability reaches the target
      Given the municipal KPI service reports availability equal to the SLA target
      When I select the KPI period from "2026-11-01" to "2026-11-03"
      And I apply the KPI filter
      Then the KPI dashboard shows current availability "95%" against the "95%" target
      And the KPI dashboard reports that the SLA is met

    @BR15
    Scenario: Municipal Worker sees a neutral unavailable SLA state without a fleet
      Given the municipal KPI service reports unavailable fleet availability
      When I select the KPI period from "2026-11-01" to "2026-11-03"
      And I apply the KPI filter
      Then the KPI dashboard reports that the SLA is unavailable

  Rule: The selected period must be valid

    @BR12
    Scenario: Municipal Worker selects a period whose end date precedes its start date
      Given the municipal KPI service rejects an invalid period
      When I select the KPI period from "2026-11-03" to "2026-11-01"
      And I apply the KPI filter
      Then the KPI dashboard shows "The end date must be after the start date."

  Rule: Periods without rides or tickets are communicated clearly

    Scenario: No trips or tickets exist in the selected period
      Given the municipal KPI service reports no data for the selected period
      When I select the KPI period from "2026-11-01" to "2026-11-01"
      And I apply the KPI filter
      Then the KPI dashboard shows "No data available for this period."
