# Emergency Goose

A companion mod for Minecraft 1.21.1 and NeoForge 21.1.252. Install the same JAR on the server and clients. Craft the kit shapelessly with an egg, a feather and a redstone torch, then use it on a block. For an isolated test, run `/give @s emergency_goose:kit`.

The goose follows its owner, picks up one unit from an eligible dropped stack, then runs away. The owner can right-click it with bread to reclaim the item. If nobody catches it, it drops the item after 30 seconds. Its carried item survives a save and reload. A nearby goose can board its owner's slow-moving KuKirin through the scooter's passenger checks and honks when it detects deceleration.

## Private audio

Use `/gamerule emergencyGoosePrivateAudio true` to select the private sound slots for everyone on the server, or `false` to use the standard recordings. The rule is saved with the world. The addon installs **Emergency Goose — Private Honks** as a built-in client resource pack with a local overlay directory:

`config/emergency_goose/private-honks/assets/emergency_goose/sounds/private/`

Put authorized mono OGG Vorbis files there, then press F3+T. The supported names are `honk.ogg`, `step_1.ogg`, `step_2.ogg`, `step_3.ogg`, `flutter.ogg`, `snatch.ogg`, and `bread.ogg`. Missing files use the default CC0 recordings, even when the server selects private audio. Supplying the files to multiple clients requires authorization to share them; the gamerule selects a sound set and never transfers files.

The included hardhat model and texture are original. The Untitled Goose Game audio and model are pending permission and a source asset. The permission request is prepared separately.

## Build

`python3 build.py` uses the cached NeoForge development JAR and the matching Prism dependency manifests. Audio credits are included under META-INF.
