# Pneumatic Hammer

A NeoForge 1.21.1 module for Psychiatryk Roles, built and tested with NeoForge 21.1.252.

- Craft it with iron blocks, a piston, copper, a breeze rod and a chain, or find it in Tools & Utilities.
- Hold Use with the hammer in your main hand for ten seconds to build pressure. Releasing early stores partial pressure on that hammer. Full pressure makes the hammer vibrate and vent steam.
- Press Attack at full pressure. Aim through the wind-up. A mob hit rings like a gong with a short metallic reverb tail, holds the impact for three server ticks, then launches the target. Striking terrain releases a travelling air-distortion wave at one block per server tick that throws nearby mobs, PvP-eligible players and loose items. The wielder is exempt.
- Striking glass shatters up to 256 face-connected glass blocks and panes in loaded chunks, subject to server block-break permissions. Diagonals and gaps do not connect the cluster.

Minecraft’s standard rendering pipeline shows an animated crank and a two-handed pose when the supporting hand is free. The attacker gets a black hit frame, followed by the edge-detected strike and a short fade with impact lines centered on the actual strike point. The cut lasts about 68 ms, with one black frame. Compatible shader packs may need a separate rendering check.

Build the module with Java 21 and `python build.py`. To regenerate the item artwork and recipe, run `python model_art.py` with Pillow installed.

## Survey Tripod and Spider Drill Bot

Use the tripod kit on opposite corners on the same plane. Use it in the air to raise the depth or sneak-use in the air to lower it. The cut is limited to 8 blocks on each axis. The first face and the exact mining order appear on the terrain before launch.

Sneak-use the calibrated tripod on a clear floor outside the cut. Put a chest or barrel against one of its sides, then use a Spider Drill Bot on the tripod. Use an empty hand on the tripod to pause or resume. Sneak-use the bot to recover it and any remaining cargo, then sneak-use the tripod to pack it.

The grid advances as the bot cuts. The bot returns to unload when the cargo bay fills or the cut finishes. It waits if the output is full and leaves protected blocks, block entities, fluids, and unmineable blocks in place.

## Sticker and zipper controls

Hold use on a surface to peel and press a large functional sticker. Release early to cancel. The PRESS sticker powers redstone as a pressure plate. The Do Not Cross strip still blocks a two-block-high plane.

Normal stickers preview before they are applied to an item or a block. Choose Apply sticker to commit. Escape closes the workbench. To remove a normal block sticker, spray it with a prepared Lessa can, wait three seconds, then sneak-use it with an empty hand. For wall vinyl, sneak-use the treated sheet after the same wait.

Hold the use button and aim along a zipper to move the pull. Release the button from anywhere to let go. Sneak-use the closed zipper to remove it and restore the old blocks.
