# MiniScaled for Auram

This Forge fork of [MiniScaled](https://github.com/qouteall/MiniScaledMod) builds on [Exouxas's port](https://github.com/Exouxas/MiniScaledMod-UnofficialForgePort). It uses [Optics Portals](https://github.com/AuramMods/Optics/releases/tag/v0.1.18) instead of Immersive Portals. Install MiniScaled and Optics Portals on both client and server. Target: Minecraft Java 1.20.1, Forge 47.4.10, Java 17, Optics Portals 0.1.18.

## Build a miniature

1. Make the twelve edges of a cube from one color of stained glass. Count the corners in the edge length: 4, 8, 16 or 32 blocks. Use a netherite ingot on any edge. The frame becomes an entrance and a wand. Anything inside the frame stays where it is. In Creative, find the items under Tools & Utilities.
2. Place the entrance. Use it without the wand to enter an empty, full-size build space. Only the owner can enter. Entrances with the same owner, size and color share one build. Breaking and replacing the entrance keeps the build.
3. Build normally. Use the wand to return, or tap the outer glass with both hands empty. The backup command is `/miniscaled exit`. No custom key bindings are needed. Leave room to stand when you come back.
4. The entrance shows the build at 1:4, 1:8, 1:16 or 1:32. The server checks for edits once a second while you are inside and refreshes on exit. To refresh manually, use the wand on the entrance from outside.

## Rendering and compatibility

The pocket is a normal server dimension. Clients receive a palette of block states, not a second world or its block entity data. Optics transforms the vertices of baked block models into one block. The miniature renders in the ordinary chunk layers alongside nearby terrain. An empty box displays a glass outline.

Travel uses Minecraft's dimension change, not seamless portal traversal. The miniature is a preview, not an interactive viewport. Entities, fluids, block entity animations and models requiring live world data are not reproduced. The preview uses local lighting and default tints. To bound mesh memory, a preview exceeding 32,768 quads falls back to the glass outline. The build itself is unaffected.

This version uses a new pocket dimension and save index. It does not migrate old Immersive Portals worlds or support the old portal management screens, multi-block entrances, nesting, or gravity changes. Back up older worlds before switching. Touch controls use the Java client's normal Use action, not a Bedrock add-on.

## Development

Run `./gradlew clean build` with JDK 17 for the reobfuscated jar and headless tests. Gradle resolves the Optics release directly. The transform adapter uses the relocated Optics math classes in that jar. Check those classes when upgrading Optics. For Forge integration testing in a disposable world, run `./gradlew runGameTestServer`.
