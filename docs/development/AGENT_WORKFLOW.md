# Multi-agent workflow and token efficiency

## Starting a session
1. Clone or open https://github.com/coding-jona/JonaCraft and run a read-only status check.
2. Fetch main and inspect dev/foundation / current PRs and CI. The autonomous ChatGPT task may still be committing. Do not take its branch as a private scratch branch.
3. Read AGENTS.md. Claude Code imports it through CLAUDE.md. Project subagents are defined in .claude/agents/; use the /agents command to inspect them. These definitions do not themselves start sessions.
4. Choose the most important unfinished acceptance criteria. The coordinating session assigns explicit branch ownership and sends each worker a compact task: base SHA, relevant files, deliverable, test command, scope restrictions.
5. Typical active team: Core/Worldgen, Wildlife, Industry/Automation. Start fewer if limits are tight. Add Visual Content or QA as useful, within the concurrency budget. Avoid overlapping agents editing Gradle, shared Core APIs or documentation.
6. Start a worker using the installed Claude Code version's supported subagent/worktree facility. The project definitions request isolated worktrees; verify branch and working directory before edits. For separate full sessions, make explicit git worktrees/branches from a reviewed base. If the current client lacks worktree support, use a unique independent clone/branch.
7. Workers return factual short summaries and commits. Review and test incrementally. Integrate changes to the chosen development branch through focused PRs with visibility into CI. Do not claim a finished game solely from a successful Java build.

## Optional RTK (Rust Token Killer)
Upstream: https://github.com/rtk-ai/rtk (external project, not part of JonaCraft). RTK filters common terminal command output to reduce the text sent into coding-agent context. It may reduce input-token use; it does not guarantee a proportional reduction in weekly limits, reasoning tokens or cost. It is not a mod, runtime dependency, or requirement for builds/CI.

Install an appropriate official release for your own OS and verify the release provenance/checksum where supplied. Prefer the CLI-only open-source edition where available. Do not automatically install global hooks, alter settings, or enable an API proxy, telemetry, paid services or credential handling. Review the current upstream instructions before setup.
After installation, verify the binary identity and use explicit commands where supported:
```sh
rtk --version
rtk gain
rtk git status
rtk git diff
```
For commands with unsupported filters, use their normal forms and targeted output. When actual test failures, compiler diagnostics, a security concern or a suspicious diff is present, inspect the raw command output; filtered summaries are not proof.
Current upstream offers optional Claude Code global hook initialization via `rtk init -g --agent claude` and Codex via `rtk init -g --codex`. These modify user-level agent configuration: only run with user approval, after reviewing setup and declining unnecessary proxy/paid/telemetry components. Check the installed version's help; use explicit RTK commands without hooks when uncertain. Never change authentication, provider endpoints or permissions to reduce token usage.
Measure with `rtk gain` and compare meaningful outputs. No claims of guaranteed bill or limit savings from upstream output-reduction figures.

## Resource budget
Choose model/effort in the actual client, not unsupported hardcoded model IDs. Use moderate effort for routine implementation, lower for data generation, higher for problems that justify it. Prefer one worker on a small task. Two or three independent workers can help, but repeated context loading and parallel reasoning increase usage. Keep instructions short and references scoped; summarize completed work in DEVELOPMENT_STATUS.md. Do not buy top-ups or create paid services without explicit permission.

## Useful links
- Claude project instructions: https://code.claude.com/docs/en/memory
- Claude subagents and worktrees: https://code.claude.com/docs/en/sub-agents
- RTK upstream releases and setup: https://github.com/rtk-ai/rtk
