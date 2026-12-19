# Claude Code — JonaCraft
@AGENTS.md

The main Claude Code session is the coordinator. Work from the live GitHub repository and synchronize current branches before editing. First inspect active PRs/automation and choose one high-priority task from docs/BACKLOG.md. Use the project agents in .claude/agents/ when independent work is useful; do not launch them all by default. Keep at most three implementation workers active, with distinct branches/worktrees. No worker should overwrite a concurrent autonomous ChatGPT/Codex change.

Use /agents to inspect project agent definitions. Implementation workers and qa-review run on Sonnet with medium effort; the `advisor` agent (Opus, read-only) is asked when planning a feature, before a hard design decision, before a feature is called done, and when a worker has failed twice on the same problem. Do not buy usage or modify user settings. See docs/development/AGENT_WORKFLOW.md for the handoff process and optional RTK development tooling. Do not load all module specs eagerly: read the relevant ones on demand.
