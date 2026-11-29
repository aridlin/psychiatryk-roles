# Chronicle in Psychiatryk Roles

Evidence Camera 0.2.2 can be bundled into the Psychiatryk Roles JAR. The combined build was tested with Roles 3.0.17-bmc5 and NeoForge 21.1.252. Install the same bundled version on the server and client.

- Find **GoPro** in Tools & Utilities or craft it from iron, a spyglass, amethyst and redstone. Hold use to wind up an overhead throw, then release.
- **Chronicle I–III** captures a sphere with a radius of 8, 10 or 12 blocks for 15 seconds. A plain camera has a 3-block radius.
- Watch the expanding shell filter the scene behind it through four inks. The shell uses the broken-stripes atlas and adjacent-tone coverage steps from the **Dumb-ass dither** mode in Dither Press. Binary runes and sparks accompany the impact. A trailing air ripple refracts the scene. Dust lifts off the edge, and a multiply-blended sigil follows the terrain. A low thump marks the settled boundary. At the end of a take the shell turns glossy and icy, with a crack and branching fracture lines.
- **Approve clip** saves an Evidence Clip and starts spectator playback. The thrown camera returns on exit from this first playback. Display the saved clip in an item frame and right-click it, or use it in hand for later playback. Sneak exits early.
- **Rewind area** is available in eligible solo Creative worlds. Multiplayer rewind plays the capture backward in the spectator stage. The camera returns after a completed live rewind or an aborted capture.

Recordings store visual block changes, player poses, skins, equipment, projectile motion, and supported entity data. The spectator stage can render KuKirin when its mod is installed. Existing 0.1 clips retain their original sample interval.

During an enchanted take, the server checks the shell against entity movement, player interactions, pickups, fluid flow, hopper transfer, pistons, explosions, and dimension travel. Stasis also pauses local block and fluid ticks, block entities, actor ticks, and player translation. Mod-specific automation and custom teleport systems vary, so live rewind remains restricted to eligible solo Creative worlds.

Build with `python build.py` and Java 21. The build uses cached Prism Launcher libraries. Override the development API location with `NEOFORGE_MAPPED_JAR` if needed.

The four-color warm palette and the atlas come from the local `signal-geometry` Dither Press project. Recorded CC0 audio sources are credited inside the JAR in `META-INF/EVIDENCE-AUDIO-CREDITS.txt`.

To package another Roles build, run `python bundle_roles.py BASE_ROLES.jar CAMERA.jar OUTPUT.jar`. The script uses [NeoForge Jar-in-Jar](https://docs.neoforged.net/toolchain/docs/dependencies/jarinjar/) and preserves the base JAR's existing modules.
