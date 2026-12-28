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
4. The server checks for edits once a second while you are inside and refreshes on exit. Use the wand on the entrance from outside to refresh manually. A linked Optics portal can also take you into a placed box. Optics requires a loaded destination and room to fit through both openings. MiniScaled does not keep empty rooms loaded for external portals. Packing a box closes portal access to it and its descendants until you place it again.

## Saves and recovery

**Back up the entire save with the server stopped before upgrading.** Restore the whole backup to downgrade. Do not roll back just the player files, the overworld's `data/mini_scaled_pockets.dat` or `dimensions/mini_scaled/pockets`. The registry and the real builds must travel together. A world item is a single-use reference in this save, not an export of the blocks or inventories.

Old rooms keep their 512-grid coordinates. New rooms reserve a 2,048-block grid on the negative X side of the same `mini_scaled:pockets` dimension. The walls are built on first entry. Loading a chunk does not claim a legacy build. Use or mine the old entrance you want to keep first, or place its tagged item. The first claim wins. Other old entrances start blank. The old owner, color and size only identify a legacy record during conversion. Nested legacy entrances can be claimed inside their parents.

The version 2 registry stores each room's origin, placement or single-use ticket, preview and pending returns. It writes a compressed `.dat.tmp` before replacing the `.dat` file. If the registry is unreadable or only the temporary file remains, the server refuses to create a replacement. Stop the server, keep a copy of both files and restore a consistent full backup. Do not delete the registry to get past a load error. The registry, chunks and player files are not a single atomic Minecraft save.

Pick-block produces a blank. A copied modern ticket is not a backup: only the first successful placement works, even after a restart. Each pickup invalidates older copies. Creative destruction, suppressed drops and lost items do not delete builds. Level-2 operators can run:

- `/miniscaled list` to find IDs, interior coordinates and placement state, including unclaimed builds.
- `/miniscaled locate <uuid>` to inspect a placement, ship/local coordinates or a last-known item observation. An inventory observation is not proof of custody. Automation or unloaded containers can leave it unknown or stale.
- `/miniscaled recover <uuid>` as a player to revoke all prior tickets and receive one replacement. This also claims an unclaimed legacy build. A recorded placement must first be loaded and verified missing, or mined normally. Check the original site after an interrupted save. Recovery does not clone the build.

## Rendering and compatibility

**Inside looking out.** Look through any wall, floor or ceiling to see the current host's surroundings. Moving eight blocks in a 1:16 room moves the outside viewpoint half a block. On a Sable vessel, the deck stays aligned with the room while the landscape turns and moves. From a nested box you can see through the enclosing rooms to the outside world, up to four levels including the room you occupy. Each room scales the view again. A block in a nearer room hides what lies behind it. Move close to a wall, target it or hold the wand to highlight the edges. The projection is visual only. The solid boundary and the blocks you can use are in the real pocket.

**Outside looking in.** Placed boxes and their held, dropped and inventory items share cached 3D models. Open a chest on another client and the preview loads on demand. A blank or unavailable preview uses the item icon or a faint shell. Aim at a placed box within two blocks to see moving occupants. The close-up stays active out to 2.35 blocks to avoid flicker. Active Zume zoom also works up to 64 blocks away. Looking away, opening a menu or releasing zoom at a distance stops the close-up. Items never open a live view.

Edit `config/mini_scaled-client.toml` on each client. These settings do not affect travel or change the server's view distance.

| Setting | Default | Effect |
|---|---|---|
| `exterior` | `"CINEMATIC"` | `"CLEAR"` uses full resolution. `"CINEMATIC"` softens the distant background. Nearby projected blocks keep full resolution and write their own depth. Both sample motion every two ticks. `"PERFORMANCE"` samples every five ticks and limits redraws to 20 Hz while the camera is still. Moving or turning redraws the view immediately. `"STATIC"` keeps one scene sample per visit, releases the live feed and disables live close-ups. |
| `blur` | `0.7` | Range 0 to 3. Higher values render the distant exterior at lower resolution and smooth it on enlargement. Performance mode uses at most half resolution per axis. Clear mode ignores this setting. |
| `closeUp` | `true` | Set to `false` to keep placed boxes on baked models only. |

Optics supplies the scale transforms and ship integration. MiniScaled shares each room’s exterior scene across viewers, including those in nested rooms. The server samples each enclosing room and a 32³ area around the outer host. It also samples a separate 32³ section of the vessel when present and coarse ground heights across a 64×64 footprint where loaded. It checks terrain every ten ticks or after significant movement.

In live modes with Neo-Voxy 0.4.89-beta.1 or later on both sides and a portal-capable shader such as AuramBliss, an outer box also draws opaque distant terrain from the host dimension. The normal Voxy client and server ranges and available terrain apply. Its colors use approximate daylight. Distant water, shadows and other translucent effects are not part of this pass. Nested views use the same distant terrain when the outer host is within the four-level limit. Without Voxy or a compatible shader, the local scene still works.

Up to 32 nearby living entities per level use interpolated positions. Sky, time, rain, lighting and tints are approximations. Equipment, detailed fluid surfaces, block entity animations, custom sky shaders and models requiring live world data may differ or be absent. An unavailable feed leaves an isolated background or the last sample.

Block previews use palettes and nested links, not inventories or arbitrary block entity data. A 1:16 box inside a 1:4 box shows its blocks at 1:64. Each preview allows four levels including the outer box, 64 distinct rooms, 131,072 stored cells and 262,144 visited cells. A mesh exceeding 32,768 quads falls back to the shell. These limits do not change the builds. The client invalidates models when a contributing room changes or resources reload.

Existing Auram scale box items and pockets still work. This fork does not migrate old Immersive Portals worlds or support the old portal management screens, multi-block entrances or gravity changes. Back up older worlds before switching. Touch controls use the Java client's normal Use action, not a Bedrock add-on.

## Development

Run `./gradlew clean build` with JDK 17 for the reobfuscated jar and headless tests. Gradle resolves the Optics release directly. The transform adapter uses the relocated Optics math classes in that jar. Check those classes when upgrading Optics. For Forge integration testing in a disposable world, run `./gradlew runGameTestServer`. See [the multiplayer and rendering checks](docs/portable-worlds-qa.md) for hands-on tests and measurement notes.
