# Texture Atlas Generator

Texture Atlas Generator is a client-side Fabric and NeoForge mod for Minecraft 26.3 that exports item-model texture atlases from inside Minecraft.

## Features

- **Vanilla atlas**: exports every registered vanilla item model, with every potion variant of potions, splash potions, lingering potions and tipped arrows (including the "uncraftable" default stack of each), drawn with whatever resource packs are enabled, for example the built-in Programmer Art pack
- **Glint**: exports the enchantment glint as one animated cell, its full 82.5-second loop on a transparent background, for drawing over website icons
- **SkyBlock heads**: exports all 2,545 legacy Hypixel SkyBlock player-head textures, and the 351-item Bazaar subset
- **Item sizes**: supports item sizes from 1×1 through 1024×1024 pixels, independent of GUI scale and window size
- **Output**: writes square, lossless WebP atlases, split into square pages of at most 8192 × 8192 px when larger, with JSON, plain-text and CSS mappings
- **Preview**: a searchable in-game preview draws the items exactly as the export will, at the chosen pixel size, with a progress display
- **Large atlases**: renders in bounded GPU pages and encodes the image band by band, so atlases far larger than a render target can be written
- **Generator screen**: selects the atlas type and pixel size (the `−` and `+` buttons halve and double it, and any size can be typed), previews its entries as the export will draw them, and starts the export, and **Export glint** exports the glint loop at the selected size
- **Resource packs**: the atlas uses the enabled resource packs, so enabling the built-in Programmer Art pack (Options → Resource Packs) before exporting draws the items it covers with their pre-1.14 textures, while newer items keep their current ones
- **Player-head skins**: skins are downloaded before rendering, and if any skin cannot be loaded, the export stops without writing an atlas and reports which entries failed together with the HTTP result of re-requesting one of them

## Requirements

- Minecraft 26.3
- Java 25+
- Fabric Loader 0.19.5+ w/ [Fabric API](https://modrinth.com/mod/fabric-api) or NeoForge 26.3.0.99+

## Commands/Keybinds

- `G` - opens the generator screen
- `/atlas` - opens the generator screen, which Fabric also opens through the optional [Mod Menu](https://modrinth.com/mod/modmenu)
- `/atlas <pixels>` - exports the vanilla atlas
- `/atlas vanilla [<pixels>]` - exports the vanilla atlas
- `/atlas skyblock-all [<pixels>]` - exports all legacy SkyBlock player heads
- `/atlas skyblock-bazaar [<pixels>]` - exports the Bazaar subset
- `/atlas glint [<pixels>]` - exports the enchantment glint loop

Pixel sizes must be between 1 and 1024, and an atlas without a size exports at 256 and the glint at 64. Command exports open the generator screen to show their progress, and the result, or the reason an export failed, is also posted in chat.

## Documentation

- [Building and GameTests](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/GRADLE_RUN_TASKS.md)
- [Releases](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/RELEASE.md)
- [Modrinth publishing](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/MODRINTH.md)
- [CurseForge publishing](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/CURSEFORGE.md)
- [Export files](docs/EXPORTS.md) - image layout, mappings and glint stylesheets
- [Development](docs/DEVELOPMENT.md) - what differs from the shared build docs
