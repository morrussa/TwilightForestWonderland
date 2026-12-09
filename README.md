# Twilight Wonderland

![Twilight Wonderland Cover](docs/images/cover_banner.png)

An addon mod for **Minecraft 1.20.1 / Forge**, built on top of **The Twilight Forest**.

## Important warnings

- **Save safety:** This mod makes extensive changes to the game and to existing content. Installing it into an existing world may cause irreversible changes or damage to that save. Back up your world before installing.
- **Content warning:** This mod contains horror elements and unsettling content. It may not be suitable for all players.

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
- Third-party content keeps its original license, including files under `src/main/resources/assets/twilightforest/`.

## Credits

- The Twilight Forest — TeamTwilight
- Minecraft Forge — MinecraftForge team
