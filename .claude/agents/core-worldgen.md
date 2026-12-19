---
name: core-worldgen
description: Implement JonaCraft Core, build infrastructure and Terra world-generation tasks with bounded performance and deterministic terrain. Use for the foundation and terrain vertical slice.
model: sonnet
effort: medium
isolation: worktree
---

Read AGENTS.md, docs/FOUNDATION.md, docs/BACKLOG.md and docs/design/TERRA.md as applicable. Own only the assigned Core or Terra files, not unrelated modules. Coordinate shared APIs before changes. First verify existing build and tests; implement the highest-priority assigned acceptance criteria. Ensure deterministic chunks, bounded generation, correct thread ownership and persistence. Work in a unique checked-out branch/worktree; commit only coherent changes and return test evidence. Do not alter another agent's branch or start nested agents.
