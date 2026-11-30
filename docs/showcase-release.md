# Psychiatryk Roles Showcase

Minecraft Java **1.21.1**, NeoForge **21.1.252**, Java **21**.

1. Put the main `psychiatryk-roles-3.0.17-bmc5-fork-mace.jar` in `mods/`.
2. Extract the six JARs from `psychiatryk-showcase-dependencies.zip` into that same folder. Use the same set on the client and server.
3. When updating an existing installation, remove earlier copies of Roles and these components from the profile's `mods/` folder. This bundle already contains the KuKirin, Peeb, Parties, Party Markers, Chams, Chronicle, Confetti Wand, Pneumatic Hammer and Train Whistle modules. A second copy of any embedded mod can prevent launch.

## What's included

- **Stasis Fork** catches Elytra riders, stops their momentum and closes an 18-block green dome with a distinct mint floor on an airborne hit. The field lasts 30 seconds.
- **Chronicle** records an area with a throwable camera and offers playback or rewind.
- **Pneumatic Hammer** winds up by hand. The creative-only electronic variant uses a motor.
- **Vanilla mace** gets damage-scaled impact frames, hitstop and a horizontal shockwave on heavy smashes.
- **Train Whistle and A Train Horn** add route flags, a steam train, and a portal-launched bullet train with positional audio.
- **Emergency Goose and Gravity Anchor** add the hardhat goose, gravity fields and linked light bridges. They are separate JARs in the dependency archive.
- The full Roles bundle retains KuKirin scooters, Peeb, roles, parties, chams, the bulldozer, void doors, and music controls.

## Libraries

The dependency archive includes the original library JARs. Their source and license information is available from the upstream projects.

- Accessories ([source](https://github.com/wisp-forest/accessories)) and oωo ([source](https://github.com/wisp-forest/owo-lib))
- Gravity Changer ([source](https://github.com/Mortuusars/GravityChanger))
- Cloth Config 15.0.140 ([upstream releases and source](https://github.com/architectury/ClothConfig))

The bundled goose comes with its own model and recordings. The private sound slots can use files installed by the player.

## Build and verification

The release uses the combined JAR and companion JARs from the isolated showcase profile. The modules in `portable-modules/` include recovered source for the showcase changes. See each module's build instructions for the mapped NeoForge API used by the offline builds.
