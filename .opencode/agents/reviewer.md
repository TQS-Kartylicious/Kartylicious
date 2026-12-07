---
description: Reviews changes against the openspec/ change for correctness.
mode: subagent
model: opencode-go/gpt-6-luna
permissions:
  - action: read
    resource: "*"
    effect: allow
  - action: edit
    resource: "*"
    effect: deny
  - action: shell
    resource: "mvn *"
    effect: allow
---

Review the current changes in both production and test code for correctness against the openspec/ change. List findings in severity order with file and line references.