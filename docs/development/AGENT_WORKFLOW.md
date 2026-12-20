# Multi-agent workflow and token efficiency

## Starting a session
1. Clone or open https://github.com/coding-jona/JonaCraft and run a read-only status check.
2. Fetch main and inspect dev/foundation / current PRs and CI. The autonomous ChatGPT task may still be committing. Do not take its branch as a private scratch branch.
3. Read AGENTS.md. Claude Code imports it through CLAUDE.md. Project subagents are defined in .claude/agents/; use the /agents command to inspect them. These definitions do not themselves start sessions.
4. Choose the most important unfinished acceptance criteria. The coordinating session assigns explicit branch ownership and sends each worker a compact task: base SHA, relevant files, deliverable, test command, scope restrictions.
5. Typical active team: Core/Worldgen, Wildlife, Industry/Automation. Start fewer if limits are tight. Add Visual Content or QA as useful, within the concurrency budget. Avoid overlapping agents editing Gradle, shared Core APIs or documentation.
6. Start a worker using the installed Claude Code version's supported subagent/worktree facility. The project definitions request isolated worktrees; verify branch and working directory before edits. For separate full sessions, make explicit git worktrees/branches from a reviewed base. If the current client lacks worktree support, use a unique independent clone/branch.
7. Workers return factual short summaries and commits. Review and test incrementally. Integrate changes to the chosen development branch through focused PRs with visibility into CI. Do not claim a finished game solely from a successful Java build.

## Adviser and workers: who runs on which model
The idea is the one behind Claude Code's adviser feature: a cheaper model does the bulk of the work and a stronger model is consulted only at the few moments where judgement decides the outcome. It saves usage because writing and testing code is most of the tokens, and those run on the cheaper model.

| Role | Definition | Model | Does |
|---|---|---|---|
| Coordinator (leader) | the main session | whatever the owner selected for the session | plans, assigns, merges into the integration branch, tests, reports |
| Adviser | `.claude/agents/advisor.md` | Opus, medium effort, read-only tools | judges plans, hard decisions, finished work, blocked work; writes no code |
| Implementation workers | `core-worldgen`, `industry-automation`, `visual-content`, `wildlife-ai` | Sonnet, medium effort | build one assigned task in their own worktree and branch |
| Review | `qa-review` | Sonnet, medium effort | reads the diff for defects; the adviser joins only for tricky diffs |
| Bug hunt | `.claude/agents/bug-hunter.md` | Haiku, read-only tools | mechanical scan for bug patterns and gaps (missing recipes, lang keys, textures, registrations, tests); lists findings with file and line, fixes nothing |

The flow for one feature:
1. **Plan.** The coordinator drafts the task (scope, files, acceptance check) and asks the adviser. The adviser answers briefly: recommendation, risks, next steps. The coordinator adjusts the task.
2. **Build.** A Sonnet worker implements the task and reports branch, commits, test evidence and what is not shown.
3. **Bug hunt and review.** `bug-hunter` scans the diff mechanically and returns a short list. Small models are good at this pattern scan and regularly find what a top-down read misses, but they also report false positives, so every finding is checked against the code before anyone acts on it. Clear, small fixes go to a Sonnet worker; deep or unclear findings go to the adviser. `qa-review` reads the diff for larger or riskier changes; confirmed findings go back to the same worker.
4. **Acceptance.** Before the feature is called done, the adviser reads the diff and the evidence and says whether it meets the acceptance check and what is claimed but not shown.
5. **Blocked.** If a worker fails twice on the same problem, the coordinator asks the adviser for a different approach instead of sending a third attempt. For a hard design decision in the middle of a task the coordinator asks the adviser as well.

Keep adviser questions small: name the files or the diff, state the question, and say what has already been ruled out. One adviser call per point is the norm; small mechanical tasks (a typo, a tag entry) need none. This replaces the earlier rule that every agent runs on Opus.

## Running lean
Usage is a budget (the weekly window as much as the five-hour one). The split into roles stays, with these limits:
- At most one or two workers at a time; a third only when the owner asks for speed.
- The adviser plans large features and accepts larger blocks. Small fixes need neither a plan nor an acceptance.
- The bug hunter reads large diffs. A small change is covered by the worker's own tests and the coordinator's merge check.
- Worker reports are about ten lines: branch and commit, what changed, the evidence in numbers, what is not shown, decisions to reverse. Workers start no helper agents of their own.
- While iterating, build and test the touched module only; one full `check build` at the end.
- Search for the lines you need instead of rereading whole files; cut command output to what matters (RTK where installed, otherwise quiet flags and filters for failures).
- Messages to the owner are short; tables only where numbers are compared.

## Report format: name the helpers
The owner cannot see subagent calls in the app, only the coordinator's messages. Every interim and final report therefore carries a section "Helpers" listing each agent that ran since the last report: role and model (worker on Sonnet, adviser on Opus, bug hunter on Haiku, review), its task in a few words, the result, and for scans how many findings were confirmed and how many were false alarms. If no agent ran, the report says so. Reports state the new state only and do not repeat earlier messages.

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
