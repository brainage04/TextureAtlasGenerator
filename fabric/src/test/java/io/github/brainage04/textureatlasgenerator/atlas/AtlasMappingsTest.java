package io.github.brainage04.textureatlasgenerator.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

class AtlasMappingsTest {
    @Test
    void mappingFormatsAgreeAtPageBoundary() {
        final List<AtlasCatalog.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 65; i++) {
            entries.add(
                    new AtlasCatalog.Entry(
                            ItemStack.EMPTY, "item:" + i, "Item " + i, "item-" + i, "", null));
        }
        final AtlasMappings mappings =
                new AtlasMappings(
                        EnumAtlasKind.VANILLA,
                        entries,
                        AtlasLayout.of(65, 1024),
                        List.of("first.webp", "second.webp"),
                        new JsonObject());
        final JsonObject json = JsonParser.parseString(mappings.json()).getAsJsonObject();
        final JsonObject last = json.getAsJsonArray("items").get(64).getAsJsonObject();
        assertEquals(1, last.get("page").getAsInt());
        assertEquals(0, last.get("x").getAsInt());
        assertEquals(0, last.get("y").getAsInt());
        final JsonObject second = json.getAsJsonArray("pages").get(1).getAsJsonObject();
        assertEquals("second.webp", second.get("image").getAsString());
        assertEquals(64, second.get("firstIndex").getAsInt());
        assertEquals(1, second.get("itemCount").getAsInt());
        assertEquals(1024, second.get("width").getAsInt());
        assertEquals("Item 63 (item:63): [7, 7] page 1", mappings.text().lines().toList().get(63));
        assertEquals("Item 64 (item:64): [0, 0] page 2", mappings.text().lines().toList().get(64));
        assertTrue(
                mappings.css()
                        .contains(
                                ".vanilla_items-item-64 { --tag-image: url(\"second.webp\"); --tag-position: 0 0; }"));
    }

    @Test
    void headMappingsOmitDisplayNameAndProtectCssComments() {
        final AtlasMappings heads =
                new AtlasMappings(
                        EnumAtlasKind.SKYBLOCK_ALL,
                        List.of(
                                new AtlasCatalog.Entry(
                                        ItemStack.EMPTY, "HEAD", null, "head", "", null)),
                        AtlasLayout.of(1, 16),
                        List.of("heads.webp"),
                        new JsonObject());
        assertFalse(
                JsonParser.parseString(heads.json())
                        .getAsJsonObject()
                        .getAsJsonArray("items")
                        .get(0)
                        .getAsJsonObject()
                        .has("displayName"));
        final AtlasMappings named =
                new AtlasMappings(
                        EnumAtlasKind.VANILLA,
                        List.of(
                                new AtlasCatalog.Entry(
                                        ItemStack.EMPTY,
                                        "item",
                                        "Unsafe */ name",
                                        "item",
                                        "",
                                        null)),
                        AtlasLayout.of(1, 16),
                        List.of("item.webp"),
                        new JsonObject());
        assertTrue(named.css().contains("/* Unsafe * / name */"));
        // An atlas of one item once said "1 items".
        assertTrue(named.css().contains("/* item.webp: 1 item, 16x16 px cells. "), named.css());
    }
}
