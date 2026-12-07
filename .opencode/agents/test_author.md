---
description: Writes tests for an openspec/ change, without touching production code.
mode: subagent
model: opencode-go/deepseek-v4.1-flash-free
permissions:
  - action: edit
    resource: "*"
    effect: deny
  - action: edit
    resource: "backend/src/test/**"
    effect: allow
  - action: read
    resource: "*"
    effect: allow
  - action: shell
    resource: "mvn *"
    effect: allow
---

Implement tests based on the openspec/ change. Do not write tautological asserts, write failing tests. Write unit (JUnit with Mockito), Web Layer (@WebMvcTest), integration and E2E tests, using user-facing locators (Playwright + Cucumber). Use @Requirement("KARTY-XX").