# Twilight Wonderland

![Twilight Wonderland Cover](docs/images/cover_banner.png)

An addon mod for **Minecraft 1.20.1 / Forge**, built on top of **The Twilight Forest**.

## Important warnings

- **Use a fresh world if upgrading from v0.2.0 or earlier.** Wonderland now has a separate dimension; saves from before the split are not migrated. In worlds that already use the separate dimension, generated chunks are left untouched.
- **Content warning:** This mod contains horror elements and unsettling content. It may not be suitable for all players.

## Entering the two dimensions

- A diamond opens The Twilight Forest's original portal under its default settings. This portal and its return route are owned by The Twilight Forest.
- In the Overworld, a live rabbit or raw rabbit in a Twilight Forest-style portal pool (2×2 or larger, up to Twilight Forest's `maxPortalSize`, surrounded by grass/dirt and flowers or other portal decorations) opens a Wonderland portal. Both variants lead to `twilight_wonderland:wonderland`. Ordinary Wonderland portal returns are disabled by default; the Final Castle guillotine is a separate way out.
- The Naga overhaul applies globally by default, including in the original Twilight Forest. Set `enabled=false` in `config/twilight_wonderland-naga.properties` and restart to use the upstream Naga in both dimensions. Dedicated servers and their clients must use the same setting.
- Wonderland's bonuses for Twilight Forest armor sets apply in all dimensions by default. To keep the original armor behavior, set `twilightForestSetBonuses = false` under `[armor]` in the world's `serverconfig/twilight_wonderland-server.toml` and restart. This does not change the Alice set.

## Lake of Tears

Wonderland generates multiple expansive Lakes of Tears; not every Lake of Tears has a lighthouse at its center, and those that do choose probabilistically among three architectural styles (gothic, classic, and ruined). To find the nearest lighthouse with commands, run `/locate structure twilight_wonderland:lake_lighthouse` from inside Wonderland. The lakes and lighthouses only generate in new chunks; use a fresh world to see them as intended.

Craft a **paper boat** from one sheet of paper. Regular wooden boats sink in Wonderland's water; boats in the original Twilight Forest and the Overworld are unaffected.

The **revolver** uses ironwood in its recipe. Use to fire; sneak and hold use to load the selected type, one cartridge at a time. Release after any insertion and select another type to mix the six chambers. The highlighted chamber fires next. Rounds already present in older saves count as standard cartridges.

Each shapeless recipe makes six cartridges from one gunpowder, one copper ingot and the ingredient below:

| Cartridge | Extra ingredient | In-game effect |
| --- | --- | --- |
| Standard | Iron nugget | Single shot |
| Tracer | Torchberries | A luminous trail to the impact |
| Scatter | Sand | Short-range spread |
| Blank | None | Report and flash, no damage |

With the revolver in the main hand, tap the gun controls key (default **V**) for attachments, or hold it and scroll to select a cartridge or action. Release to select. The inward-facing action only readies the pose: press use separately to fire the next chamber, or cancel with the controls key or by switching slots. No additional key binding is needed. Fit a **scalpel** in the attachments screen for one string, or craft the gun with a scalpel and string. Both preserve the loaded cartridges and their order.

## Requirements

| Mod | Version | Side |
| --- | --- | --- |
| Minecraft | 1.20.1 | Client + Server |
| Forge | 47.4.1 or newer | Client + Server |
| The Twilight Forest | 4.3.2508 (CurseForge file 5468648) | Client + Server |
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

The release artifact is written to `build/libs/twilight_wonderland-0.5.2.jar`. The editable paper boat, revolver and scalpel models are in [`src/art/blockbench`](src/art/blockbench).

## License

- **Code** — GNU General Public License v3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE).
- **Resources** — All Rights Reserved. Textures, models, animations, sounds, language files, logos and other non-code assets may not be reused without permission. See [LICENSE-ASSETS](LICENSE-ASSETS).
- The Twilight Forest's blocks, biomes, structures and rendering resources are referenced from the installed dependency at runtime, not bundled in this JAR.

## Credits

- The Twilight Forest — TeamTwilight
- Minecraft Forge — MinecraftForge team
