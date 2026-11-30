# Sound Scissors and Bass Cannon

Minecraft Java 1.21.1, NeoForge 21.1.252 and Java 21.

- **Sound Scissors:** aim toward a sound from the last few seconds and use the scissors to capture it as a Sound Sample.
- **Bass Cannon:** use a sample on the cabinet, drop one into its funnel, or feed it with a hopper. Empty-hand use or a redstone pulse winds up the cabinet and fires one sample. Cover can block the wave.
- **Grinder:** mobs and survival players that enter the funnel turn red and slowly sink into the rollers. The grinder uses the placer's kill credit and respects server damage protections. Villagers leave a quiet grinder and hurt-sound loop that persists through reloads. Sneak-use with an empty hand to pause or resume the grinder and its loop.
- **KuKirin:** put the scooter in the smithing base slot and the Bass Cannon in the addition slot. Leave the template slot empty. Use a Sound Sample while driving to fire along the scooter’s heading.

The combined Roles JAR contains this module. Install the existing Showcase dependency archive alongside it.

## Build

Run `python3 build.py` to build the standalone module. Set `NEOFORGE_MAPPED_JAR` to override the local mapped NeoForge API path. To package the build into Roles, run `python3 bundle.py ROLES_JAR BASS_CANNON_JAR OUTPUT_JAR`.
