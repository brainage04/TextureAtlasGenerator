package io.github.brainage04.textureatlasgenerator.atlas;

public enum EnumAtlasKind {
    VANILLA("Vanilla items", "vanilla_items", "vanilla"),
    SKYBLOCK_ALL("Hypixel SkyBlock — all items", "hypixel_skyblock_items", "skyblock-all"),
    SKYBLOCK_BAZAAR(
            "Hypixel SkyBlock — Bazaar items", "hypixel_skyblock_bazaar_items", "skyblock-bazaar");

    private final String displayName;
    private final String fileStem;
    private final String commandName;

    EnumAtlasKind(final String displayName, final String fileStem, final String commandName) {
        this.displayName = displayName;
        this.fileStem = fileStem;
        this.commandName = commandName;
    }

    public String displayName() {
        return this.displayName;
    }

    public String fileStem() {
        return this.fileStem;
    }

    public String commandName() {
        return this.commandName;
    }

    public boolean usesPlayerHeads() {
        return this == SKYBLOCK_ALL || this == SKYBLOCK_BAZAAR;
    }
}
