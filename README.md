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

1. Place the box, then right-click or tap **Use** on the glass without the wand. Only the owner can use the entrance. Breaking and replacing it keeps the build.
2. Build normally. To start a different build inside this one, place and enter another color or size. The same owner, color and size always link to the same build, even inside itself.
3. Use the wand, tap the glass boundary with both hands empty or run `/miniscaled exit` to go back one level. Leave room to stand. A completely blocked parent is skipped. You can stack up to 32 return points.
4. The server checks for edits once a second while you are inside and refreshes on exit. Use the wand on the entrance from outside to refresh manually. A linked Optics portal can also take you into a pocket. For mismatched door sizes, walk through the center so you fit through the narrower opening.

## Rendering and compatibility

The pocket is a normal server dimension. Clients receive palettes of block states and links between boxes, not a second world or arbitrary block entity data. Optics scales each nested model into its parent cell. All levels render in the ordinary chunk layers alongside nearby terrain. A 1:16 box inside a 1:4 box shows its blocks at 1:64.

The miniature is a preview, not an interactive viewport. Entities, fluids, block entity animations and models requiring live world data are not reproduced. The preview uses local lighting and default tints. It shows up to four levels including the outer box, even for circular links. Empty boxes and deeper links show glass. Previews share limits of 64 distinct rooms, 131,072 stored cells and 262,144 visited cells. A mesh exceeding 32,768 quads falls back to glass. These limits do not change the builds.

Existing Auram scale box items and pockets still work. This fork does not migrate old Immersive Portals worlds or support the old portal management screens, multi-block entrances or gravity changes. Back up older worlds before switching. Touch controls use the Java client's normal Use action, not a Bedrock add-on.

## Development

Run `./gradlew clean build` with JDK 17 for the reobfuscated jar and headless tests. Gradle resolves the Optics release directly. The transform adapter uses the relocated Optics math classes in that jar. Check those classes when upgrading Optics. For Forge integration testing in a disposable world, run `./gradlew runGameTestServer`.
