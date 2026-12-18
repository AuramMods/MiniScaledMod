# MiniScaled for Auram

This Forge fork of [MiniScaled](https://github.com/qouteall/MiniScaledMod) builds on [Exouxas's port](https://github.com/Exouxas/MiniScaledMod-UnofficialForgePort). It uses [Optics Portals](https://github.com/AuramMods/Optics/releases) instead of Immersive Portals. Install both mods on client and server. Target: Minecraft Java 1.20.1, Forge 47.4.10, Java 17, Optics Portals 0.1.19 or later in the 0.1.x series.

## Craft a scale box

Pick up an Eye of Ender to unlock the recipes. Each color and size has a separate item in JEI and the MiniScaled creative tab. No commands or item tags are needed.

| | | |
|---|---|---|
| Stained glass | Tier material | Stained glass |
| Gem | Eye of Ender | Gem |
| Stained glass | Tier material | Stained glass |

Use four pieces of the same color of stained glass. Use **iron ingots** for 1:4, **gold ingots** for 1:8, **diamonds** for 1:16 or **netherite scrap** for 1:32. Each gem can be an Ars Nouveau Source Gem or an amethyst shard.

For the wand, place a stick at bottom left, a gem in the center and an Eye of Ender at top right. The old frame recipe still works: build all twelve edges of a 4, 8, 16 or 32 block cube with matching stained glass, then use a netherite ingot on an edge. You get an entrance and a wand. The contents stay in place.

## Build a miniature

1. Place a blank, then right-click or tap **Use** on the glass without the wand. Every blank creates an independent world. Color is cosmetic and size stays fixed. Two cyan 1:16 boxes can hold completely different builds.
2. Mine it in survival to get the world item. Pass it through a chest, drop it or hand it to another player. Anyone with normal permission to interact can place, enter, refresh or mine it. Picking up or destroying an entrance sends players in it and its nested boxes back to the removal site, including on their next login. A ship move is not a pickup.
3. Use the wand, tap the glass boundary with both hands empty or run `/miniscaled exit` to go back one level. Leave room to stand. A completely blocked parent is skipped. You can stack up to 32 return points.
4. The server checks for edits once a second while you are inside and refreshes on exit. Use the wand on the entrance from outside to refresh manually. A linked Optics portal can also take you into a pocket. For mismatched door sizes, walk through the center so you fit through the narrower opening.

## Saves and recovery

**Back up the entire save with the server stopped before upgrading.** Restore the whole backup to downgrade. Do not roll back just the player files, the overworld's `data/mini_scaled_pockets.dat` or `dimensions/mini_scaled/pockets`. The registry and the real builds must travel together. A world item is a single-use reference in this save, not an export of the blocks or inventories.

Old rooms keep their 512-grid coordinates. New rooms reserve a 2,048-block grid on the negative X side of the same `mini_scaled:pockets` dimension. The walls are built on first entry. Loading a chunk does not claim a legacy build. Use or mine the old entrance you want to keep first, or place its tagged item. The first claim wins. Other old entrances start blank. The old owner, color and size only identify a legacy record during conversion. Nested legacy entrances can be claimed inside their parents.

Pick-block produces a blank. A copied modern ticket is not a backup: only the first successful placement works, even after a restart. Each pickup invalidates older copies. Creative destruction, suppressed drops and lost items do not delete builds. Level-2 operators can run:

- `/miniscaled list` to find IDs, interior coordinates and placement state, including unclaimed builds.
- `/miniscaled locate <uuid>` to inspect a placement, ship/local coordinates or a last-known item observation. An inventory observation is not proof of custody. Automation or unloaded containers can leave it unknown or stale.
- `/miniscaled recover <uuid>` as a player to revoke all prior tickets and receive one replacement. This also claims an unclaimed legacy build. A recorded placement must first be loaded and verified missing, or mined normally. Check the original site after an interrupted save. Recovery does not clone the build.

## Rendering and compatibility

The pocket is a normal server dimension. Clients receive palettes of block states and links between boxes, not a second world or arbitrary block entity data. Optics scales each nested model into its parent cell. All levels render in the ordinary chunk layers alongside nearby terrain. A 1:16 box inside a 1:4 box shows its blocks at 1:64.

The miniature is a preview, not an interactive viewport. Entities, fluids, block entity animations and models requiring live world data are not reproduced. The preview uses local lighting and default tints. It shows up to four levels including the outer box, even for circular links. Empty boxes and deeper links show glass. Previews share limits of 64 distinct rooms, 131,072 stored cells and 262,144 visited cells. A mesh exceeding 32,768 quads falls back to glass. These limits do not change the builds.

Existing Auram scale box items and pockets still work. This fork does not migrate old Immersive Portals worlds or support the old portal management screens, multi-block entrances or gravity changes. Back up older worlds before switching. Touch controls use the Java client's normal Use action, not a Bedrock add-on.

## Development

Run `./gradlew clean build` with JDK 17 for the reobfuscated jar and headless tests. Gradle resolves the Optics release directly. The transform adapter uses the relocated Optics math classes in that jar. Check those classes when upgrading Optics. For Forge integration testing in a disposable world, run `./gradlew runGameTestServer`.
