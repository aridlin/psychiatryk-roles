# Psychiatryk Confetti Wand

Minecraft 1.21.1 / NeoForge 21.1.252+. Companion addon for the current pack; it uses a unique mod ID and does not replace Psychiatryk Roles.

Give yourself the wand:

    /give @s psychiatryk_confetti:aids_wand

Also available in Creative → Tools & Utilities. No survival recipe is registered, preserving the pack's existing restriction on custom survival crafting.

Left-click a living target: rainbow announcement and positional fanfare, then a burst of 320 fluttering paper strips and a lethal effect after 30 server ticks (1.5 seconds at 20 TPS). The strips settle on solid surfaces, stay for about seven seconds, and fade out. No terrain explosion. The death uses the normal living-entity kill path, so normal death/inventory rules and other mods' death handling remain relevant. Creative players are affected too.

Left-click empty air: the server verifies the held item, cooldown, block ray and entity ray; a genuine miss rebounds into a visible self-bonk and applies the same effect to the wielder. Pending hits cannot be stacked or extended.

Player victims see a local doctor-office vignette with their own standing player model, a librarian villager doctor, a block-built clinic, and timed speech bubbles. Continue becomes available after two seconds; the scene automatically returns to the normal death screen after 7.5 seconds. No teleport or extra world is used. Disconnecting clears the effect. Minecraft subtitles describe both bundled sounds.

## Install

Install the same addon JAR on both clients and server. Do not replace or remove the existing Roles JAR. This build has not been installed in production or added to its AutoModpack feed.

## Build

    python3 build.py

The offline helper uses the locally cached mapped NeoForge 21.1.252 API and Prism/Gradle libraries, emits Java 21 bytecode and runs deterministic countdown tests. Override `NEOFORGE_MAPPED_JAR` if the development JAR is elsewhere. This is an isolated build using the retained API cache, not a rebuild of the archived legacy Roles source.

## Verification

- Java 21 compilation against Minecraft 1.21.1 + NeoForge 21.1.252.
- Countdown, duplicate hits, independent targets, one-shot firing, disconnect cancellation and server restart tests.
- Packet codec round-trip and bounded custom names.
- Full OGG audio decode and sound/resource references.
- Both clients must use the same addon version.

The fanfare, bonk, and throat clear use CC0 recordings. See the JAR’s META-INF/CONFETTI-AUDIO-CREDITS.txt. The diagnosis appears in speech bubbles.
