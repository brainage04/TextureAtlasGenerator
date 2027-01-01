package io.github.brainage04.textureatlasgenerator.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.brainage04.textureatlasgenerator.atlas.AtlasExporter;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class SavedAtlasTest {
    @Test
    void countsThePages() {
        assertSaved(1, "0.webp.", "0.webp and a.json");
        assertSaved(2, "0.webp and 1 more page.", "0.webp, the other page and a.json");
        assertSaved(3, "0.webp and 2 more pages.", "0.webp, the other 2 pages and a.json");
    }

    private static void assertSaved(final int pages, final String status, final String links) {
        final List<Path> images =
                IntStream.range(0, pages).mapToObj(page -> Path.of(page + ".webp")).toList();
        final AtlasExporter.Result result =
                new AtlasExporter.Result(
                        "9 items", images, List.of(Path.of("a.json")), Path.of("atlases"));
        assertEquals("Saved 9 items to " + status, TextureAtlasScreen.savedStatus(result));
        assertEquals(
                "[TextureAtlasGenerator] Saved 9 items: " + links,
                TextureAtlasScreen.savedMessage(result).getString());
    }
}
