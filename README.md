# Twilight Wonderland

![Twilight Wonderland Cover](docs/images/cover_banner.png)

A dark-fairytale psychological horror and adventure addon for **Minecraft 1.20.1 / Forge**, built on top of **The Twilight Forest** (`twilight_wonderland:wonderland`).

Rather than relying on jumpscares or world-griefing gimmicks, **Twilight Wonderland** reimagines the Twilight Forest as a separate, uncanny Alice-in-Wonderland dream frozen at 00:00—with dual-sanity perception, a renegade timekeeper rabbit bound to your chest, bespoke first-person cinematics, abyssal lake exploration, firearms, and ground-up Wonderland Naga and Lich overhauls—designed to coexist cleanly inside adventure modpacks alongside original Twilight Forest.

## Important warnings

- **Age rating: 17+ / ESRB M (Mature 17+).** This mod is intended for mature players only. It contains intense psychological horror, graphic body horror and gore, on-screen death, and disturbing audio/visual content.
- **Use a fresh world if upgrading from v0.2.0 or earlier.** Wonderland uses its own dimension (`twilight_wonderland:wonderland`); saves from before the dimension split are not migrated.
- **Content warning:** This mod contains psychological horror, unsettling audio/visual anomalies, and body-horror elements. It may not be suitable for all players.

## Entering the two dimensions

- **Original Twilight Forest (`twilightforest:twilight_forest`)**: A diamond opens The Twilight Forest's original portal under its default settings. Its dimension, progression, and original Naga remain untouched.
- **Wonderland (`twilight_wonderland:wonderland`)**: In the Overworld, drop a **live rabbit** (High SEN / painted fairytale entry) or **raw rabbit** (Low SEN / blood-pool entry) into a Twilight Forest-style portal pool (2×2 or larger, surrounded by grass/dirt and flowers or portal decorations). Ordinary portal returns are disabled by default; follow the twilight to the **Final Castle guillotine** to wake up in the Overworld.
- **Wonderland Naga (`twilight_wonderland:wonderland_naga`)**: Courtyards inside Wonderland spawn Wonderland's standalone reworked Naga boss (whole-body animation, aerial capture, resonant scales, and segment dismemberment with twitching remnants), leaving `twilightforest:naga` completely untouched in the original Twilight Forest. Set `wonderlandNagaEnabled = false` under `[naga]` in `serverconfig/twilight_wonderland-server.toml` to use the original Naga inside Wonderland as well.
- **Twilight Forest armor bonuses**: Wonderland's set bonuses for Twilight Forest armor sets apply in all dimensions by default. Set `twilightForestSetBonuses = false` under `[armor]` in `serverconfig/twilight_wonderland-server.toml` and restart to keep upstream armor behavior.

## Core systems

### Dual-SEN perception & psychological anomalies

- **High vs. Low SEN**: Entering via the white rabbit portal starts at high sanity; entering via raw rabbit plunges straight into low SEN, and darkness, ominous biomes, or trauma gradually peel away the painted fairytale. Use **Drink Me** / **Eat Me** to shift SEN deliberately.
- **Layered narrative & guidance**: Nine biome chapters whisper different impressions depending on SEN, 40+ Twilight Forest relics reveal hidden low-SEN annotations, seven archive folios are scattered across dungeon chests, and low SEN reveals personal Cheshire grins pointing toward unopened loot chests while cutting background music to dead silence.
- **Zero-jumpscare personal hallucinations**: Strictly per-player visual and audio distortions (peripheral head-locking animals, entity phase desync, client-side rear blood decals, delayed footsteps, and sensory food inversion) that can be suppressed with **Batch 115 Sedative Syringes** or **Sedative Tablets** (craftable with Overworld or Wonderland-native materials). All modules are individually toggleable on both server and client.

### The White Rabbit Stopped at 00:00, Embodiment & Time Stop

- **White Rabbit Messenger & Companion**: Encounter the messenger upon entering Wonderland to bind **The White Rabbit Stopped at 00:00** into your Curios `charm` slot (locked in survival, kept on death). Press **G** to open face-to-face dialogue, equip her with armor, weapons, a 27-slot satchel, and mirrored Curios slots, and command her with the **Rabbit Pocket Watch** command wheel.
- **Six-stage progression reversal**: Starts with six restrained offensive marks; each Wonderland boss milestone permanently reverses a mark into an anomalous defensive/bodily trait (including the 1-HP absorption shell, doubled armor, doubled effect durations, and 10-second phase survival), calibrated for adventure modpacks.
- **Embrace, Embodiment & Spherical Time Stop**: Embracing the White Rabbit triggers a first-person cinematic sequence that places you inside her vessel. While embodied, using the **Rabbit Pocket Watch** unleashes a **00:00 Spherical Time Stop** with sequential Time Shatter hit bursts compatible with multipart bosses. Inject a **Batch 115 Sedative Syringe** to pull yourself back into your own body.

### Final Castle & Alice's set

- Wonderland generates a **single unique Final Plateau & Final Castle** per world. At its summit stands the ceremonial **Guillotine**, triggering a first-person awakening sequence back to the Overworld (with automatic Iris/Oculus shader-safe 2D fallback) and awarding the final piece of **Alice's Set** (which can be combined into the **Alice Dreaming of Wonderland** charm).

### Six O’Clock & the Capfolk

- Look for a red mushroom with a brass clock in Wonderland’s mushroom forests. The tower is rare, optional, and open even if the White Rabbit is gone. The tea table is one flight above the bakery, through the arch marked **VI**.
- Seven shopkeepers take turns minding their counters, visiting neighbours and having tea. They return to shelter in rain. **Right-click** to trade, or **sneak + right-click with an empty hand** to talk. What you hear depends on your SEN.
- Each shop has four offers, with six uses per offer. Stock is shared by visitors and replenished back at the shop at least 12,000 game ticks after the first sale. Previously generated empty towers welcome their first residents on approach; a lost shopkeeper is not replaced on the next visit.

### Lake of Tears & the Devil's Revolver

- **Lakes of Tears**: Multi-tier abyssal lakes featuring gothic, classic, and ruined lighthouses, sunken wards, tear vents, bell lanterns, and underwater diving curios. Regular wooden boats sink in Wonderland's water; fold a **paper boat** from a single sheet of paper to cross safely.
- **The Devil's Invitation**: The former ironwood revolver recipe now makes an invitation. In Wonderland, place a cartography table between two parallel rows of three lit candles, one per block. Stand at the open end and use the invitation on the table. Leave a clear seat opposite you with a solid floor and three blocks of headroom.
- **The Dealer**: Win two rounds of three chips each for the revolver and 100 XP. Stake two levels up front for a 240 XP prize. A live round costs its target a chip. A blank aimed at yourself keeps your turn. Losing costs 15 SEN. Walking away after signing incurs three minutes of debt. Breaking the contract requires another invitation to clear.
- **The Devil's Revolver**: Use to fire. Sneak and hold use to load the selected cartridge one chamber at a time and mix all six chambers freely. Tap the gun controls key (default **V**) for attachments (such as a tied **scalpel** or **abyssal mercury weight**), or hold **V** and scroll to switch cartridges or ready the inward-facing roulette pose.

Each shapeless recipe crafts six cartridges from one gunpowder, one copper ingot, and the extra ingredient below:

| Cartridge | Extra ingredient | In-game effect |
| --- | --- | --- |
| Standard | Iron nugget | Single high-impact shot |
| Tracer | Torchberries | Luminous trail + underwater sonar ping |
| Scatter | Sand | Short-range spread |
| Brine-Salt | Tear salt crystal | Armor-piercing shot amplified at Low SEN |
| Blank | None | Report and flash, no damage (jolts lucidity on self-fire) |

## Requirements

| Mod | Version | Side |
| --- | --- | --- |
| Minecraft | 1.20.1 | Client + Server |
| Forge | 47.4.1 or newer | Client + Server |
| The Twilight Forest | 4.3.2508 (4.3.x) | Client + Server |
| GeckoLib | 4.8.6 (below 5) | Client + Server |
| Curios API | 5.14.1+1.20.1 or newer | Client + Server |
| Pehkui | 3.8.2+1.20.1-forge (below 4) | Client + Server |

All dependencies are required on both the client and the server. The release JAR does not bundle them.

## Installation

1. Install Minecraft 1.20.1 and Forge 47.4.1 or newer.
2. Place this mod's JAR and all required dependencies into the `mods/` folder.
3. Launch the client or server.

## Downloads

See [Releases](https://github.com/morrussa/TwilightForestWonderland/releases).

## Building

Requires Java 17. From the project root:

```powershell
$env:JAVA_HOME = '<path to JDK 17>'
.\build.ps1 build
```

The release artifact is written to `build/libs/twilight_wonderland-0.9.0.jar`. Editable Blockbench models are in [`src/art/blockbench`](src/art/blockbench).

## License

- **Code** — GNU General Public License v3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE).
- **Resources** — All Rights Reserved. Textures, models, animations, sounds, language files, logos and other non-code assets may not be reused without permission. See [LICENSE-ASSETS](LICENSE-ASSETS).
- The Twilight Forest's blocks, biomes, structures and rendering resources are referenced from the installed dependency at runtime, not bundled in this JAR.

## Credits

- The Twilight Forest — TeamTwilight
- Minecraft Forge — MinecraftForge team
