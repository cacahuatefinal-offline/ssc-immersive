# Animal profiles: a guide for addon and resource-pack authors

*Written by Claude, 2026-11-27.* SSC-immersive gives every Shape Shifter Curse form animal senses
through **animal profiles**: small JSON files that say how one kind of animal sees, hears and
notices the world. Any mod or resource pack can add profiles for its own forms, or replace the
built-in ones.

## Where profiles go
```
assets/<your namespace>/ssc_immersive_profiles/<name>.json
```
They are client resources, so a **resource pack** works as well as a mod. The profile's id is
`<your namespace>:<name>` (used by `"@..."` entries in `attention`, below). A profile in a
resource pack with the same namespace and name as a built-in one replaces it.

## Which forms use a profile
```json
{
  "groups": ["shape-shifter-curse:anubis_wolf_form", "my_addon:fennec"],
  "forms":  ["shape-shifter-curse:snow_fox_3_sub_marbled_polecat"]
}
```
- `groups`: SSC form groups (every stage of that animal).
- `forms`: single forms. A single form wins over its group (SSC's snow fox uses `arctic_fox`, but
  its marbled polecat sub-form uses `weasel`).
- Forms without a profile get no senses.

## How strong
Every value is for the **final stage**. Earlier stages get a share of it: stage 0 15%, stage 1 40%,
stage 2 70%, final 100%, growing smoothly with the instinct bar between stages. Each effect also
has its own on/off switch in the player's settings. Leave a field out to give the animal none of it.

## Fields
All fields are optional. Numbers are decimals unless noted. Fields starting with `_` are ignored,
so `"_about"` is a good place for notes and sources.

### Sight: colour
| Field | What it does | Default |
|---|---|---|
| `colour_vision.red`, `.green`, `.blue` | 3x3 colour matrix, one row per output channel (each output = dot(input rgb, row)). Leave the rows out to change only the saturation | unchanged colours |
| `colour_vision.saturation` | colour strength after the matrix: 1 = unchanged, below 1 duller, above 1 richer | 1 |
| `colour_field` | less colour in part of the view: below `from` (0 = bottom of the screen, 1 = top) the saturation is multiplied by `lower_saturation`; above `to` it is full | none |
| `dusk_colour_loss` | colour lost in darkness, 0 to 1 (1 = grey in full dark) | 0 |

Ready-made matrices (Machado et al. 2009): red-green colour-blind (most mammals)
`[0.367322, 0.860646, -0.227968]`, `[0.280085, 0.672501, 0.047413]`, `[-0.011820, 0.042940, 0.968881]`;
red-blind (spider) `[0.152286, 1.052583, -0.204868]`, `[0.114503, 0.786281, 0.099216]`,
`[-0.003882, -0.048116, 1.051998]`.

### Sight: light
| Field | What it does | Default |
|---|---|---|
| `night_sight` | night vision strength, 0 to 1 (1 = the potion). Skipped for forms that already have a night vision power | 0 |
| `daylight_glare` | how much bright light dazzles eyes built for the dark, 0 to 1. Also drives glare from torches and lava | 0 |
| `harsh_daylight` | only with the player's **True Realistic** switch: `sharpness` (cycles per degree in full sun, an extra blur), `washout` (extra lasting glare, 0 to 1), `adapt_seconds` (time to get used to brighter light) | none (defaults inside: 0.5, 0, 5) |
| `field_of_view` | the animal's field of view in degrees (Minecraft's default is 70). By default the difference from 70 is **added** to the player's own FOV, never past 110 | player's own |

### Sight: sharpness
Sharpness is in **cycles per degree** (cpd): a human sees about 60, a screen shows about 8. The mod
turns it into blur for the player's screen.

| Field | What it does | Default |
|---|---|---|
| `sharpness.shape` | where the animal sees sharpest: `band` (along the horizon), `spot` (the centre) or `band_and_spot` | `spot` |
| `sharpness.zone_size` | size of the sharp zone, 1 = normal | 1 |
| `sharpness.sharp_zone` | sharpness inside the sharp zone | 60 |
| `sharpness.edges` | sharpness outside it | `sharp_zone` |
| `sharpness.whole_view` | sharpness for the even "Full screen" blur | `sharp_zone` |
| `sharpness.true_realistic` | `false` gives the animal the Shaped blur when the player picks True Realistic | `true` |
| `short_sight` | far things blurry, close things sharp, on land only (the axolotl): `sharpness` (cpd of far things), `clear_within` and `blurry_beyond` (blocks) | none (defaults inside: 2, 3, 12) |
| `echolocation` | a clear sound bubble (the bat): everything within `clear_within` blocks is clear, back to the eyes' blur by `range`; beyond it things blur at `far_sharpness` cpd (0 = the usual blur) | none (defaults inside: 8, 16, 0) |

### Hearing
| Field | What it does | Default |
|---|---|---|
| `keen_hearing.strength` | creature sounds carry farther and quiet ones are louder, 0 to 1 (1 = twice as far) | none |
| `keen_hearing.footsteps_only` | only footsteps (felt as vibrations, like a spider) | false |

### Needs
| Field | What it does | Default |
|---|---|---|
| `drying_haze` | the view hazes as the player dries out on land (air bubbles draining), 0 to 1 | 0 |
| `water_eyes` | underwater the view is clear at once and reaches farther, 0 to 1 | 0 |
| `heat` | suffering heat: `warm_above` and `hot_above` (biome temperature: plains 0.8, desert 2.0), `nether_hot`, `day_only`, `hot_delay` (seconds), `biome_pain_after` (seconds), `warm_haze` and `hot_haze` (0 to 1). Burns always hurt | none (defaults inside: 0.7, 1.0, true, true, 5, 30, 0.35, 1.0) |

### Instinct: prey and predators
At high instinct (and when hungry, for hunters) the creatures in `notices` keep their real colours
and stay sharp while the rest of the world looks the way the animal sees it.

```json
"attention": {
  "notices": ["minecraft:sheep", "#minecraft:skeletons", "@ssc_immersive:deer"],
  "moving": false,
  "hunter": true
}
```
- `notices`: entity type ids, entity type tags (`#namespace:path`), and **other players** in forms
  whose profile is listed (`@namespace:profile`, e.g. `@ssc_immersive:canine` for wolf-form players).
- `moving`: notices anything that moves, whatever it is (the spider).
- `hunter`: hunger sharpens its attention too.

Built-in profile ids you can point at: `ssc_immersive:canine`, `arctic_fox`, `feline`, `weasel`,
`deer`, `bat`, `avali`, `axolotl`, `spider`, `allay`.

## A complete example
A fennec fox for an addon, at `assets/my_addon/ssc_immersive_profiles/fennec.json`:
```json
{
  "_about": "Fennec fox: a desert fox with huge ears, active at night.",
  "groups": ["my_addon:fennec_form"],
  "colour_vision": {
    "red":   [0.367322, 0.860646, -0.227968],
    "green": [0.280085, 0.672501,  0.047413],
    "blue":  [-0.011820, 0.042940, 0.968881],
    "saturation": 1.0
  },
  "dusk_colour_loss": 0.6,
  "daylight_glare": 0.5,
  "night_sight": 0.6,
  "keen_hearing": { "strength": 1.0 },
  "sharpness": { "shape": "band", "zone_size": 1.2, "sharp_zone": 9, "edges": 3.5 },
  "attention": { "notices": ["minecraft:rabbit", "minecraft:chicken"], "hunter": true },
  "field_of_view": 80
}
```

## Checking your profile
The game log says how many form groups and single forms got profiles
(`Loaded animal profiles for N form groups and M single forms`). A file that can't be read is
named in the log with the reason, and the other profiles still load. Press F3+T to reload
resources after editing.

## Hunters: which animals fear a form
Prey that runs from players is decided by the server, so it has its own small files, in a mod or a
**data pack**:
```
data/<your namespace>/ssc_immersive_hunters/<name>.json
```
```json
{
  "groups": ["my_addon:fennec"],
  "forms": [],
  "prey": ["minecraft:rabbit", "minecraft:chicken", "#my_addon:small_prey"],
  "notice_distance": 9
}
```
- `groups` and `forms` work as in the profiles above: a single form wins over its group.
- `prey`: entity ids, or entity type tags with `#`. Animals that Minecraft moves with "brains"
  (goats, frogs, camels, axolotls, sniffers, tadpoles) don't react yet. Fish flee every player in
  vanilla; for a form that hunts them, from the last stage but one on, this replaces that.
- `notice_distance`: how far away, in blocks, prey facing a walking final-stage hunter notices it
  (default 10). Earlier stages, standing still, sneaking, tall grass, coming from behind and being
  out of sight shorten it; sprinting makes it longer. Underwater only the hunter's speed counts.
- A file with the same namespace and name as a built-in one replaces it.
