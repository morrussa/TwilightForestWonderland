# Twilight Wonderland

![Twilight Wonderland Cover](docs/images/cover_banner.png)

An addon mod for **Minecraft 1.20.1 / Forge**, built on top of **The Twilight Forest**.

## Important warnings

- **New world required:** This is a breaking dimension change. Worlds created with an earlier Wonderland build are not supported and are not migrated. Start a new world and keep any old saves separately.
- **Content warning:** This mod contains horror elements and unsettling content. It may not be suitable for all players.

## Entering the two dimensions

- A diamond opens The Twilight Forest's original portal under its default settings. This portal and its return route are owned by The Twilight Forest.
- In the Overworld, a live rabbit or raw rabbit in a flower-bordered 4×4 pool opens a Wonderland portal. Both variants lead to `twilight_wonderland:wonderland`. Ordinary Wonderland portal returns are disabled by default; the Final Castle guillotine is a separate way out.
- The Naga overhaul applies globally by default, including in the original Twilight Forest. Set `enabled=false` in `config/twilight_wonderland-naga.properties` and restart to use the upstream Naga in both dimensions. Dedicated servers and their clients must use the same setting.
- Wonderland's bonuses for Twilight Forest armor sets apply in all dimensions by default. To keep the original armor behavior, set `twilightForestSetBonuses = false` under `[armor]` in the world's `serverconfig/twilight_wonderland-server.toml` and restart. This does not change the Alice set.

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

The release artifact is written to `build/libs/twilight_wonderland-0.2.0.jar`.

## License

- **Code** — GNU General Public License v3.0 only (`GPL-3.0-only`). See [LICENSE](LICENSE).
- **Resources** — All Rights Reserved. Textures, models, animations, sounds, language files, logos and other non-code assets may not be reused without permission. See [LICENSE-ASSETS](LICENSE-ASSETS).
- The Twilight Forest's blocks, biomes, structures and rendering resources are referenced from the installed dependency at runtime, not bundled in this JAR.

## Credits

- The Twilight Forest — TeamTwilight
- Minecraft Forge — MinecraftForge team
