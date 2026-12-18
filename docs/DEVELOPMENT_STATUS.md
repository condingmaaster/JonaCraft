# Implementation status — 2026-12-18
Development authorized by Jona; working branch dev/foundation, draft PR #1. Main remains the documented baseline. No playable content release.

## Verified CI evidence
- Initial persistence foundation: commit 94c18c5d4de457d933e7652a345b4aa426c3f982, [PR run 4](https://github.com/coding-jona/JonaCraft/actions/runs/50196642714): Linux build, remapJar, artifact and 48 CoreSelfTest checks passed.
- Scheduler priority, stale guard, per-module cancellation and bounded counters: f172efba26d6cc2aa3aa387afd4234948da32c9f, [PR run 6](https://github.com/coding-jona/JonaCraft/actions/runs/50197403820): 334 checks, build and remapJar passed.
- Config byte limit/UTF-8 validation, explicit bounded migration and scoped deterministic seeds: 8baa934a1d095b32d4ada688fd325e0f9d122a63, [PR run 8](https://github.com/coding-jona/JonaCraft/actions/runs/50197818763): 355 checks and full builds on Linux and Windows.
- Diagnostic command, optional independent development example: 6225cc10b2b8b64ab9130c3395d6afe1332a1e7d, [PR run 10](https://github.com/coding-jona/JonaCraft/actions/runs/50198145860): 381 checks, remapped Core and example JARs on Linux and Windows. This verifies build/linkage, not in-game command execution.
- Official Gradle wrapper 8.8: 884027dc9bf4f4c2f02c7990755406ef097c2d32. JAR hash manually matched official checksum, scripts' Git object hashes matched upstream v8.8.0, shell syntax validated; [PR run 12](https://github.com/coding-jona/JonaCraft/actions/runs/50198373700) Linux succeeded, Windows pending at this writing.
- New Terra Java-only deterministic mountain/valley preview: source and tests added, Python independent numerical check of seven seeds/adjacent slopes passed; Java test and CI pending at this point. It does not generate Minecraft worlds.

## Handover 2026-12-18
- Repository moved to https://github.com/condingmaaster/JonaCraft (main and dev/foundation with full history). Claude continues the work started by ChatGPT; the old repository is no longer the workspace.
- First run in the new repository on 8ba885e: [run 50242028035](https://github.com/condingmaaster/JonaCraft/actions/runs/50242028035), Linux and Windows succeeded, CoreSelfTest 381 checks, TerrainSelfTest 323219 checks. This closes the pending wrapper/Windows and Terra Java checks above.
- Terra biome selection v1 (branch agent/terra-biome-selection): pure-Java `BiomeRule`/`BiomeSelector` with `BiomeSelfTest` (519730 checks in a local JVM run; `./gradlew check build` succeeded in a Linux cloud container). Not Minecraft biome registration.
- By Jona's instruction the mod is not started in Minecraft yet; gate 2 below stays open.

## Decisions and limits
- 256 module IDs per session for bounded diagnostics; 3 urgent tasks at most before normal work in the same module, inter-module round-robin always; validity guards count against dequeue/elapsed budget. Counters exclude stale tasks from executed and include throwing guards as failed attempts.
- Migration helper does not overwrite existing data; modules validate and explicitly commit the result. No automatic migration of unknown future versions.
- Atmosphere prototype design and reference test protocol documented. No external shader requirement, no foreign game assets.
- Build platform baseline remains Minecraft 1.21.1 / Fabric / Java 21; Linux and Windows compile compatibility verified; actual client/server and optimization mod compatibility still pending. No changes to user's system, license, visibility or release status.

## Wildlife decision slice — local evidence 2026-12-18
- Local Linux build of dev/foundation at 8ba885e with OpenJDK 21.0.13: `./gradlew --no-daemon check build` succeeded; CoreSelfTest 381 checks, TerrainSelfTest 323219 checks, Core and example JARs built. Minecraft was not started.
- Wildlife pure-Java decision slice (branch agent/wildlife-needs, new `wildlife` subproject, no Minecraft/Fabric imports): bounded needs with capped catch-up, wolf species profile, personality, bounded decaying memory (32 recent / 16 durable), injected perception and a deterministic utility selector (idle/forage/drink/rest/flee) with feasibility gates, hysteresis, timeouts, retry budget and failure cooldown. Same local command succeeded with WildlifeSelfTest 212412 checks. Local only; no CI run for this branch yet.
- Independent review found and fixed: fear below the emergency threshold was ignored by forage/drink/rest scoring; a continued action reported another candidate's score; failure records could evict a known food/water memory first.
- Known gaps: no entity wiring, persistence, groups, trust or animation; sociability and territoriality are stored but unused; flee has no direction; the selector assumes monotonic game time and is recreated on reload; NaN threat input sanitizes to 0; all rates and thresholds are provisional and untuned in game.

## Developer candidate 0.1.0-dev.1 — evidence 2026-12-18
- Branch agent/core-dev-candidate combines agent/terra-maple-biome (Fabric mod `jonacraft_terra`, data-driven `maple_wood` biome and `maple_wood_preview` world preset), agent/industry-mill (new `jonacraft_industry` mod with the hand mill block, iron concentrate item and conserved-item logic) and agent/wildlife-wolf-entity (`jonacraft_wildlife` mod attaching the decision slice to wild vanilla wolves through an access widener, with debug commands). New dev-only `candidate` project runs all modules together and collects their JARs in `candidate/build/dev-candidate`.
- Local `./gradlew --no-daemon check build` succeeded: CoreSelfTest 381, IndustrySelfTest 8509, BiomeSelfTest 519730, TerrainSelfTest 323219, WorldgenDataSelfTest 295, WildlifeSelfTest 232646 checks.
- First Minecraft start, authorized by Jona for a headless dedicated server in a disposable folder (deleted afterwards, EULA accepted only there): Fabric loaded all four mods with no ERROR or exception lines; a world using the preview preset generated; `execute if biome` and `locate biome` confirmed `jonacraft_terra:maple_wood` at spawn; a placed hand mill turned 1 raw iron into 2 iron concentrate from 60 stored rotation, dropped mill, input and output when broken, and kept its NBT state and facing across a server restart; a summoned wild wolf received the goal, ate dropped beef (hunger fell, one food memory) and showed its debug name tag. Wolf state restarted fresh after the restart, as designed.
- Not verified: any client rendering, the Create World preset entry, player interaction with the mill, wolf behaviour feel, performance, optimization-mod compatibility. No client was started. The laptop FPS target remains unmeasured.

## Developer candidate 0.1.0-dev.2 — evidence 2026-12-18
- Jona started candidate 1 as a development client (`:candidate:runClient`) and used the biome, mill and wolf in game. Feedback: the biome must have its own blocks rather than recoloured vanilla, and taking items out of the mill was not discoverable.
- Branch agent/core-dev-candidate-2 adds agent/terra-maple-blocks (nine maple blocks incl. three leaf tones, sapling and fallen leaves; seven data-driven maple tree features in three sizes replacing the vanilla trees in `maple_wood`) and agent/industry-mill-screen (container menu and screen for the hand mill backed by the conserved `MillState`; sneak + empty hands opens it).
- Local `./gradlew --no-daemon check build` succeeded: CoreSelfTest 381, IndustrySelfTest 46710, BiomeSelfTest 519730, TerrainSelfTest 323219, WorldgenDataSelfTest 1439, WildlifeSelfTest 232646 checks.
- Headless dedicated server (standing permission from Jona, disposable folder deleted afterwards): all mods loaded with no ERROR or exception lines; in the 32x32x32 volume around spawn the generated world contained 104 maple logs, 474 red, 482 orange and 420 golden leaves and 52 fallen-leaf blocks; `place feature` succeeded for small, medium and large maple trees and the sapling selector; loot tables for log and fallen leaves dropped one item each (leaves dropped nothing on that roll); mill block entity created.
- Not verified: any client rendering of the new blocks, trees and the mill screen; menu behaviour (needs a player); sapling growth, stripping, leaf decay; performance.

## Developer candidate 0.1.0-dev.3 — evidence 2026-12-18
- PRs #3 and #4 were merged into dev/foundation with Jona's approval after Jona played candidate 2 in a development client and accepted it ("das ist schon gut").
- Branch agent/core-dev-candidate-3 adds agent/terra-wood-families: a reusable `WoodFamily` registration helper; maple completed to 13 wood blocks (stripped wood, stairs, slab, fence, fence gate, door, trapdoor, button, pressure plate) plus leaves, sapling and litter; a redwood family of 15 blocks; `redwood` and 2x2-trunk `mega_redwood` tree features; biome `old_growth_redwood`; presets `old_growth_redwood_preview` and `terra_preview` (checkerboard of both biomes). Signs were skipped because their block-entity and client texture hooks could not be verified without launching; boats are excluded as vehicles.
- Local `./gradlew --no-daemon check build` succeeded: CoreSelfTest 381, IndustrySelfTest 46710, BiomeSelfTest 519730, TerrainSelfTest 323219, WorldgenDataSelfTest 6279, WildlifeSelfTest 232646 checks.
- Headless dedicated server with the `terra_preview` preset (disposable folder, deleted afterwards): no ERROR or exception lines and no feature-order failure at world creation; `locate biome` found both biomes next to spawn; `place feature` succeeded for `redwood` and `mega_redwood`; all 29 placement commands for the wood-set blocks of both families succeeded; log and slab loot tables dropped their item.
- Optional companion for the local development client only: Sound Physics Remastered (third-party, GPL-3.0-only) via `-Pcompanions`; not bundled, not in CI.
- Not verified: client rendering of the new blocks, doors, fences and trees; 2x2 sapling growth; leaf decay on giant crowns; performance.

## Next gates
1. Inspect latest CI; resolve any failures before adding features. Verify wrapper and TerrainSelfTest across both OSes.
2. Actual Minecraft client/server startup, Core + example commands, world close/reopen and state-store lifecycle; Fabric GameTest integration with explicit test environment and EULA handled by tester. Verify GeckoLib/Sodium/Lithium versions and combinations; compare Fabric vs NeoForge using actual evidence before final platform lock.
3. Implement Terra world preset and connect preview to actual terrain/biome generation only after integration tests; inspect fixed seeds and generation-order seams. Add original three forest assets and bounded Climate/hydrology tests.
4. Then Wildlife wolf needs/memory, Industry mechanical mill and one optional Atmosphere effect; combine and test in a disposable world. No new dimension, horror, vehicle or human-NPC simulation.
5. Reference laptop 45 FPS / 20 TPS and <=5 GB distribution remain unmeasured; execute docs/VERIFICATION.md before a release. Continue roadmap only after evidence-based gates.
