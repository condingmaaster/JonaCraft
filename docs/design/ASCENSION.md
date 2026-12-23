# JonaCraft Ascension — skills that grow with use

Status: first development slice (module `ascension`, mod id `jonacraft_ascension`), built on 2026-12-23 without owner review. Depends on Fabric API only. Masterplan: "Skills in gathering, crafting, engineering, farming, combat, endurance, nature, magic and research; unlock new mechanics without mandatory linear questing" — this slice is the base for that, three skills, no unlocks yet.

## What exists
- **Skills:** gathering, farming, combat, endurance. Level 0-20; reaching level n needs a total of 25·n·(n+1) experience (5: 750, 10: 2750, 20: 10500).
- **Experience:** breaking a block that is harvested properly (right tool, hardness 0.5 or more, not an unfinished crop) gives gathering XP equal to its hardness, 1-10 (stone 2). Breaking a fully grown crop gives 3 farming XP, a young plant none. Killing a hostile mob gives max health / 4, 1-20 (zombie 5). Creative mode earns nothing; animals give no combat XP.
- **Endurance:** 1 XP per 100 blocks sprinted (the sprint statistic, looked at every 10 seconds; a fraction is kept for the next look, creative and spectators earn nothing), +0.5 % movement speed per level (maxed +10 %).
- **Bonuses (permanent, linear):** gathering +1.5 % mining speed per level (attribute modifier), combat +1 % melee damage per level (attribute modifier), farming +2 % chance per level that breaking a ripe crop drops one extra of its main item (maxed: +30 % speed, +20 % damage, +40 % chance).
- **Saving:** persistent Fabric data attachment on the player, kept on death. Bonuses are re-applied on join.
- **Command:** `/jonacraft skills` lists level, experience and experience to the next level. A level-up shows an action-bar line and a sound.
- **Tests:** `AscensionSelfTest` (curve, caps, resources) and three gametests with a mock player (levels and modifiers after awards; stone, ripe and young wheat, zombie kill through the real events).

## Decisions made alone (change freely)
Linear small bonuses and a cap of 20 so no skill makes others pointless; no experience for placing, only for harvested drops that need the right tool; no animal-kill XP to avoid farm loops; no skill points or choices yet.

## Open
Crafting, engineering, endurance, nature, magic and research skills; unlocks (recipes, machine tiers, abilities); a skill screen (the interface module comes last, until then the command); settings entries; balance after play; a per-skill switch.
