# Build instructions (foundation alpha)
Development branch: dev/foundation. The initial Core is not a playable content mod.
Requirements: Java 21 JDK and Internet access to the official Gradle, Maven and Mojang servers. The checked-in Gradle 8.8 wrapper downloads a checksum-pinned distribution; no global Gradle installation is required. See gradle/wrapper/PROVENANCE.md. Game compatibility remains provisional until smoke tests pass.
From the repository root:
```sh
./gradlew --no-daemon check build
./gradlew :core:runClient
```
On Windows, use `gradlew.bat` instead of `./gradlew`. The latter command starts a Fabric development client when the environment supports graphics. Build output is under core/build/libs; install only the remapped non-sources JAR with the matching Minecraft/Fabric loader and Fabric API. No public release is approved yet.
CoreSelfTest covers bounded configuration, priority and fairness, stale-work guards, backpressure, exceptions, time budget, thread ownership, deterministic scoped seeds, module diagnostics, migration and typed capability lookup. Fabric lifecycle integration and reference-laptop benchmarks require additional verification.

The world state store is available during the server lifecycle; state format is versioned and atomic writes preserve prior data on unsupported atomic replacement. Modules are responsible for payload migrations. Pure-Java persistence tests cover missing state, corruption, replacement, limits and path validation.


Optional Gradle property: `-PmodmenuJar=/path/to/modmenu-11.0.5.jar` makes `check` compare core's Mod Menu signature stub with a real Mod Menu JAR (read only; skipped without it, see docs/design/SETTINGS.md). `check` always fails if a `com/terraformersmc` class is in core's JAR.

## Optional development example
The sibling project `:core-example` under `examples/core-bridge` publishes a separate development-only mod. Its compile dependency uses Loom's namedElements configuration (see https://wiki.fabricmc.net/documentation:fabric_loom). It does not embed Core or contribute gameplay content.
Install Core and the example remapped JAR alongside the matching Fabric API into a disposable test instance. Open a new world and run `/jonacraft diagnostics` (read-only, rows capped). With commands enabled run `/jonacraft_example`; it queues one pure task and logs a deterministic demonstration value. Diagnostics should show the example module's counters. Stop and reopen the world; the session's counters should restart. Remove the example and check that Core still loads and its diagnostics work. This is a manual smoke protocol, not an already completed test. Never put the example in a release pack.

## Local companion mods in the development client (not part of JonaCraft)
The owner's development client loads a few third-party mods from `candidate/run/mods/`. That folder is git-ignored: none of these files is in the repository or in the distributed JonaCraft JARs, and the project does not depend on them. To remove one, delete its file from that folder and restart the client.

| Mod | Version | Source | Licence as stated by the source | Why |
|---|---|---|---|---|
| Sound Physics Remastered | 1.5.5 for 1.21.1 | Modrinth | see the mod's page | sound check together with the atmosphere module |
| Simple Voice Chat | 2.6.28 for 1.21.1 | Modrinth | All Rights Reserved | the optional voicechat module talks to it |
| Mod Menu | 11.0.5 | Modrinth, github.com/TerraformersMC/ModMenu | MIT | mod list and, later, the JonaCraft settings screen |
| C2ME | 0.3.0+alpha.0.364 for 1.21.1 | Modrinth, github.com/RelativityMC/C2ME-fabric | LGPL-3.0 on Modrinth, MIT in the JAR's metadata | faster chunk generation |

C2ME is an alpha version and reaches deep into chunk generation. It was tried on the headless test server on 2026-12-20 with the Highlands world type: for one seed no JonaCraft block differed with or without it, streams and citrine counts were identical, and the test region was ready in 70 and 81 s against 106 and 110 s without it (machine under load, so treat the times as a hint). It has not been tested in a client, with the other companion mods, or over a long session. Newer C2ME versions need Fabric Loader 0.18.3 or later and do not fit this project's 0.16.14. If worlds fail to load, chunks go missing or the game hangs while generating, remove C2ME first.
