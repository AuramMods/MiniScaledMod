# Portable world checks

Use a disposable server directory and two separate client profiles. Never run these checks on a live save. Start with Minecraft 1.20.1, Forge 47.4.10, Java 17, Optics Portals 0.1.19 and the same MiniScaled build on both sides. Start without Sable or Zume. Give one player operator permission level 2 for diagnostics. Keep the other player unprivileged.

## Automated checks

From a clean checkout with a disposable `run` directory, run:

```sh
./gradlew clean build
./gradlew runGameTestServer
```

The build produces the reobfuscated jar in `build/libs` and JUnit results in `build/reports/tests/test`. Check for a successful GameTest summary in the second run. The Forge tests cover variants, the frame recipe, placement through `ItemStack.useOn`, Forge vetoes, copied hosts, transfers, survival drops, suppressed drops and relocation events. The relocation test moves block entities through the Optics event contract. It does not simulate vessel physics.

## Transfer, duplication and recovery

1. Place two `mini_scaled:cyan_scale_box_16` blanks. Use `/miniscaled list` to record their different IDs and origins. Build different landmarks. Put 11 diamonds in a chest inside the first one and a lever on a lamp. Confirm the second room has neither. Check that creative pick-block yields a blank.
2. Mine the first in survival. Expect one item with the original ID. Inspect its dropped and held models. Store it in an ordinary chest and close the menu. Inspect `/miniscaled locate <uuid>`. Start the second client without previously viewing the room. Open the chest and wait for the 3D preview. Take the item, place it elsewhere, enter and check the diamonds and lamp. Refresh with the wand. No step should require the original player.
3. In this test save only, duplicate a packed stack with creative inventory controls. Have both players try to place it. Only one placement can succeed. Keep the loser, pick up the winner, save, restart and try both items. The older ticket still fails. Also clone a placed block with `/clone`. The copy must not provide entry, a usable preview or another valid drop. Unload the original chunk, reload it and verify that the original still works.
4. Cancel a placement and a survival break with protection events. The item must still work after a placement veto. A break veto must leave the host and everyone inside it alone. The automated tests install temporary Forge listeners for these vetoes.
5. Try `/miniscaled recover <uuid>` on a live host as the operator. Expect refusal. Use `/setblock <x> <y> <z> air` on the host to remove it without loot. Check that its build survives and that recovery now works. Recover twice before placing anything. Only the last replacement should work. Check that the non-operator cannot recover a room.

## Travel and the exterior

- Put another cyan 1:16 in the first room. Check each exit method: wand, empty hands on the boundary and `/miniscaled exit`. The child returns to the parent, then the parent to the current host. Try placing a packed ancestor back inside a descendant in the automated containment tests.
- Leave one player in the parent and another in the child. Remove the outer block. Both should return near the removal site on separate safe blocks when space permits. Repeat with a player offline. Block the exact landing cell and re-place the item five blocks away before reconnecting. The returning player should land beside the **old** site, not in the re-placed room. Verify a player in an unrelated room stays there.
- Link two 5×5 vertical Optics openings, one outside and one well inside an open 1:16 room. Keep the destination loaded with a second player, or temporarily use `/execute in mini_scaled:pockets run forceload add <x> <z>` at the destination. Walk through the center and exit via the box. Mine the host, then try the same portal again while the destination is still loaded. Expect cancellation. Remove any test ticket with the matching `forceload remove` command. Also try a direct teleport into an active room and remove its host while the visitor is inside.
- Put pillars of gold, emerald, brick and lapis on different sides of the host. Put a second landmark behind the gold. Look around all six faces, including the floor and ceiling. In a 1:16 room, hold yaw and pitch constant and move from local X=4 to X=12. The camera offset should change from −0.25 to +0.25 exterior blocks and shift the near pillar more than the distant one. Repeat at 1:4, 1:8 and 1:32. Check the boundary close up and with the wand. No tiled panes or other pockets should show through, even during resource reload (`F3+T`).
- Change the outside time and weather. Move a mob past the host, then leave the room occupied with no outside player. Check that the exterior keeps updating and interior edges stay sharp. Repeat with `CLEAR`, `CINEMATIC`, `PERFORMANCE` and `STATIC` in `config/mini_scaled-client.toml`. In static mode, moving the camera still changes perspective, but the scene stops receiving live samples. Set `closeUp = false` to check the baked-only view from outside.
- Repeat with Oculus and AuramBliss enabled, then with shaders off. Swing an empty hand while turning and switching items in `CINEMATIC` and `PERFORMANCE`. Check that the landmarks fill the view behind interior blocks, that no hand trails persist, and that no old frame shows through during entry or a resource reload.
- Place grass against the host and a pillar several blocks behind it. Walk and strafe with view bobbing on, then off. Watch the floor meet the wall: the exterior should not bounce relative to the room. With AuramBliss active, compare AuramFlow on and off along the same path. Look for doubled grass edges or shimmer through gaps between blades. Repeat in `PERFORMANCE` and check that turning or strafing never holds the previous view.
- Test the floor at a shoreline and over grass. Strafe along the inside edge, look up in rain, then look down at the floor. Check for stripes, doubled cutouts and dark sky triangles. The edge highlight and empty-hand exit must still work.
- With Neo-Voxy 0.4.89-beta.1 and AuramBliss, compare a distant opaque ridge through a regular portal and from inside the box. Let the destination load. Repeat on a dedicated server, with both views active, after exit and after shader reload. Place a 1:4 box near one wall of a 1:32 parent. From inside the child, look through a gap in the opposite wall at the ridge. Close the gap and check that the wall hides the ridge. Add two more nested boxes and repeat. At the fifth level the view should stop before reaching the overworld. Without Voxy, check that the local terrain and sky remain visible.
- With Zume 1.2.2 installed, aim at the box from five blocks away. Press and release the actual zoom binding. A moving occupant should appear only while zooming. Without zoom, approach within two blocks, step back beyond 2.35, turn away and open a menu. Check for a single active view only when eligible. Changing normal FOV alone should not enable it.

## Sable flight

Repeat the transfer with a supported Sable setup. Put the entrance on a 5×5 deck with a distinct landmark and free landing space. Assemble it with occupants in both the parent and child. Check that the ID stays put and no item drops. Fly at least ten blocks sideways, rise above the ground and turn roughly 80 degrees. The deck should stay aligned while the landscape moves. Check an ordinary exit and re-entry. Break the outer box in flight. Compare both landings and the single transferable drop against the current deck, not its assembly coordinates or ship storage. Separately, disassemble an intact host and verify that it still opens the same room.

## Upgrade fixture

With the previous build (`876e287`), place two aliases of one room and keep an old tagged entrance item. Nest a different room inside, put a diamond block and a chest of 29 emeralds there, then save and stop. Back up the entire directory. Upgrade a copy. Load both aliases before using either. Neither chunk load should claim a build. Use the second alias first, enter the child and check the original coordinates, barriers, chest and preview. Use the first alias and the old tagged item: both should now start independent rooms. Stop and restart again. Confirm stable IDs, origins, room count and contents with `/miniscaled list` and in person. In the test fixture, old origins stayed at X=512 and 1,024. New origins were X=−2,048 and −4,096, all at Y=64, Z=0.

## Measuring live work

For a repeatable comparison, arrange 17 populated cyan 1:16 boxes on a platform, one in front and the others behind it. Use a grass floor, gold and redstone towers and a moving pig in the front box. Keep the same window size and test each camera position separately. In a development client, count completed render ticks and divide elapsed wall time by that count. Inspect `MiniatureModel.rebuilds()` for cumulative cache loads and `SceneClient.exterior.target` for the render target. On the server inspect `ScaleBoxRecord.scenes`: count `scenes` and inspect the viewer's `inward.level` for a held close-up ticket. These are debugger measurements, not player commands.

These samples came from a disposable Forge development client at 880×550 on Linux ARM64, Xvfb and software OpenGL. They include warm-up and camera changes. Use the counts to check resource lifetimes, not the timings to predict GPU performance.

| View | Frames | Mean ms/frame | Mesh loads so far | Inward leases | Exterior scenes | Exterior target |
|---|---:|---:|---:|---:|---:|---|
| Distant boxes | 27 | 85.82 | 17 | 0 | 0 | No |
| One close-up | 34 | 54.86 | 17 | 1 | 0 | No |
| Turned away | 17 | 57.70 | 17 | 0 | 0 | No |
| Inside, cinematic | 52 | 30.06 | 17 | 0 | 1 | Yes |
| Inside, performance | 32 | 20.33 | 17 | 0 | 1 | Yes |
| Inside, static | 34 | 23.34 | 17 | 0 | 0 | Yes |
| After edit and pickup, dropped | 68 | 31.77 | 18 | 0 | 0 | No |
| Held | 82 | 34.91 | 18 | 0 | 0 | No |
| Inventory | 19 | 43.30 | 18 | 0 | 0 | No |

The separate Zume run showed 0 → 1 → 0 inward leases with no extra model load. Two dedicated-server clients also tested handoff, nested ejection and reconnect. The flight run used Sable `2.0.5-port.1-auram.1`, Create `6.0.8` and Veil `1.0.0.296` with the Veil debug editor disabled for the headless environment. The clients used development mappings and temporary test drivers. Neither those drivers nor the editor workaround ship in the jar.
