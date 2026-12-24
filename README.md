<!-- [DRAFT] Written by Claude as a starting point. Rewrite any of it in your own words. -->

# SSC-immersive

**Animal senses for [Shape Shifter Curse](https://modrinth.com/mod/shape-shifter-curse).** When the
curse changes your body, it changes your senses too: you start to see, hear and notice the world
the way your animal does. Every sense is based on research into the real animal, grows with your
stage and instinct, and has its own switch.

## Senses
- **Colour vision**: most mammals see fewer colours than people (wolves, cats, deer), and
  colour fades in the dark for night eyes.
- **Field of view**: prey animals see wider. Added to your own FOV by default, never forced.
- **Blurry vision**: animals see less detail, sharpest where their real eyes are (a band along the
  horizon for deer, a spot in the middle for cats). Shaped, Full screen or True Realistic.
- **Night sight**, **daylight glare** and **glare from torches and lava** for night eyes.
- **Keen hearing**: creatures sound closer and carry farther for sharp-eared animals; spiders feel
  footsteps.
- **Echolocation**: the bat sees what is near clearly, even through blurry eyes.
- **Water and heat**: the axolotl dries out on land and sees clearly underwater; the snow fox
  suffers in the heat, with pain that follows SSC's own rules.
- **Prey and predators**: at high instinct, and when you are hungry, the animals you hunt or fear
  keep their real colours and stay sharp. The spider notices anything that moves.
- **True Realistic**: one switch for the full-strength version, for those who want it.

## Requirements
- Minecraft 1.20.1, Fabric Loader, Fabric API
- Shape Shifter Curse 1.10.0 or newer
- [Mod Menu](https://modrinth.com/mod/modmenu) to open the settings (recommended)

It is **client-only**: install it on your own game; servers don't need it.

## Settings
Mod Menu → SSC-immersive. Settings are grouped by sense, with a search (try an animal's name) and
Reset to defaults. Every effect can be switched off on its own.

## Compatibility
Works with Sodium and Iris shader packs. Tested with Complementary Reimagined.

Works alongside other Shape Shifter Curse addons:
- **SSC True Feral Addon**: its scent trails keep their own colours while you sniff (can be switched off).
- **Primalstinct**: the primal ocelot has a cat's senses, and its prey stands out more as its instinct rises.

## For addon and resource-pack authors
Forms get their senses from **animal profiles**, small JSON files any mod or resource pack can add.
See [docs/PROFILES.md](docs/PROFILES.md).

## Licence
[MIT](LICENSE)
