---
description: Writes the implementation for the openspec/ change and passes the tests.
mode: subagent
model: opencode-go/deepseek-v4.1-flash-free
permissions:
  - action: read
    resource: "*"
    effect: allow
  - action: edit
    resource: "backend/src/main/**"
    effect: allow
  - action: edit
    resource: "frontend/**"
    effect: allow
  - action: edit
    resource: "fleet_simulator/**"
    effect: allow
  - action: shell
    resource: "mvn *"
    effect: allow
---

Writes the minimum production code to pass the  openspec/ change tests, writes frontend code in accordance to the style already estabilished.