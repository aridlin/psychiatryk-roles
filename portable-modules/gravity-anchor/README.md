# Gravity Anchor

A Minecraft 1.21.1 mod for NeoForge 21.1.252. Install the mod on both client and server alongside Gravity Control 2 and Cloth Config.

The launcher is in Creative under Tools & Utilities. You can also get it with `/give @s gravity_anchor:launcher`.

- Right-click to fire. An anchor sticks to a solid block face. Its eight-block hemisphere extends out from that face and turns gravity toward it.
- Sneak-right-click with the launcher to switch modes. In tunnel mode, fire three anchors in order, 2–22 blocks apart. The glowing chain links the first two. The third completes a curved, seven-block-wide gravity tunnel that follows the chain and blends the pull between anchor faces as it bends and slopes. Unsupported stretches project a walkable cyan bridge.
- Hold the launcher to see field guides. Right-click one of your anchors to recall the whole field. Anchors expire after a minute.
- Tunnel acceleration follows a continuous vector. Gravity Control still uses six directions for the player’s collision box and movement controls. A short buffer around the field edge keeps gravity from flipping repeatedly if you stand on the boundary.

Impact recording by Anthousai, [Freesound, CC0](https://freesound.org/people/Anthousai/sounds/406493/).
[Gravity Control 2 for NeoForge 1.21.1](https://www.curseforge.com/minecraft/mc-mods/gravity-control/files/8332712).

The portable KuKirin is optional. You can fire the launcher from the driver's seat. The scooter keeps its momentum through a gravity turn, and the rider follows the rotated seat.

## Build

Run `python3 build.py` with Python 3 and Java 21. Place Gravity Control 2 at `dependencies/gravitychanger-neoforge-1.21.1-2.jar`. The script uses the libraries from a Prism installation of Minecraft 1.21.1 and NeoForge 21.1.252. Set `NEOFORGE_MAPPED_JAR` to the matching NeoForm mapped development JAR if it is outside the default Gradle cache path.
