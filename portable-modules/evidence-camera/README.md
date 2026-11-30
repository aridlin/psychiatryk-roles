# Chronicle in Psychiatryk Roles

Evidence Camera 0.2.9 and Confetti Wand 1.2.1 are embedded in the Psychiatryk Roles 3.0.17-bmc5 build in this folder. The gameplay checks use NeoForge 21.1.252. Install the same version on the server and client.

- Find **GoPro** in Tools & Utilities or craft it from iron, a spyglass, amethyst and redstone. Hold use to wind up an overhead throw, then release.
- **Chronicle I–III** captures a sphere with a radius of 8, 10 or 12 blocks for 15 seconds. A plain camera has a 3-block radius.
- Watch the expanding shell filter the scene behind it through four inks. The shell uses the broken-stripes atlas and adjacent-tone coverage steps from the **Dumb-ass dither** mode in Dither Press. Binary runes and sparks accompany the impact. A trailing air ripple refracts the scene. Dust lifts off the edge, and a multiply-blended sigil follows the terrain. A low thump marks the settled boundary. At the end of a take the shell turns glossy and icy, with a crack and branching fracture lines.
- **Approve clip** saves an Evidence Clip and starts spectator playback. The thrown camera returns on exit from this first playback. Display the saved clip in an item frame and right-click it, or use it in hand for later playback. Sneak exits early.
- On freeze, every other player inside sees **Give [operator] AIDS?** for three seconds. **Yes** releases everyone, saves the clip and applies the Confetti Wand’s full effect to the operator, including the fanfare, lethal confetti burst, and doctor’s-office scene. **No** allows the rewind and is also the timeout default. F1 and F2 occasionally swap, as shown on the ballot.
- **Rewind area** works in Survival and multiplayer. The operator can choose it after the vote closes or everyone answers No. Anyone who was offered a vote gets one minute of protection against another sealed dome. The camera returns after rewind, or after any playback the operator starts.
- A live rewind restores block states, supported block entities, scheduled block/fluid ticks, supported entities and dropped stacks, and participants’ positions, motion, health, hunger, XP, inventories, Ender Chests, and crafting slots. If the checkpoint is invalidated, **Rewind preview** plays it backward in the spectator stage.

Recordings store visual block changes, player poses, skins, equipment, projectile motion, and supported entity data. The spectator stage can render KuKirin when its mod is installed. Existing 0.1 clips retain their original sample interval.

During an enchanted take, the server checks the shell against entity movement, player interactions, pickups, fluid flow, hopper transfer, pistons, explosions, and dimension travel. Stasis also pauses local block and fluid ticks, block entities, actor ticks, and player translation. The checkpoint falls back to preview for detected unsupported storage and entities, boundary-adjacent block entities, untracked commands, and changes to participation. Mod data stored outside the captured area may require a dedicated integration.

With Java 21, build `portable-modules/confetti-wand` first, then run `python build.py` here. Use `CONFETTI_WAND_JAR` to point to an alternate compatible build. The build uses cached Prism Launcher libraries. Override the development API location with `NEOFORGE_MAPPED_JAR` if needed.

The four-color warm palette and the atlas come from the local `signal-geometry` Dither Press project. Recorded CC0 audio sources are credited inside the JAR in `META-INF/EVIDENCE-AUDIO-CREDITS.txt`.

To package another Roles build, run `python bundle_roles.py BASE_ROLES.jar CAMERA.jar OUTPUT.jar --confetti WAND.jar`. The script uses [NeoForge Jar-in-Jar](https://docs.neoforged.net/toolchain/docs/dependencies/jarinjar/) and preserves the base JAR's existing modules.

The combined build includes the wand. Remove any separate Confetti Wand or Evidence Camera JAR from the same mod folder before loading the bundle.

Stasis Fork uses the Chronicle shell renderer. The fork embeds in living targets and stays attached while they move. A direct hit on an airborne player or mob forms a green dome with a solid mint floor. The thrower can sneak and press Use with an empty main hand to recall the fork and close its field early. The 30-second cooldown still applies after an impact.
