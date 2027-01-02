package io.github.brainage04.textureatlasgenerator.atlas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ExportFilesTest {
    @TempDir Path directory;

    @Test
    void blockedLastMappingRestoresThePreviousSetAndRemovesNewPages() throws IOException {
        final Path first = Files.writeString(this.directory.resolve("items_1.webp"), "old image");
        final Path json = Files.writeString(this.directory.resolve("items.json"), "old index");
        final Path blocked = Files.createDirectory(this.directory.resolve("items.css"));
        final Map<String, String> mappings = new LinkedHashMap<>();
        mappings.put("items.json", "new index");
        mappings.put("items.txt", "new text");
        mappings.put("items.css", "new style");
        try (ExportFiles files = new ExportFiles(this.directory, "items")) {
            Files.writeString(files.stage("items_1.webp"), "new image");
            Files.writeString(files.stage("items_2.webp"), "new page");
            assertThrows(IOException.class, () -> files.publish(mappings));
        }
        assertEquals("old image", Files.readString(first));
        assertEquals("old index", Files.readString(json));
        assertEquals(Set.of(first, json, blocked), this.contents());
    }

    @Test
    void missingNewImageRestoresTheTargetThatWasJustBackedUp() throws IOException {
        final Path old = Files.writeString(this.directory.resolve("glint.webp"), "original");
        try (ExportFiles files = new ExportFiles(this.directory, "glint")) {
            files.stage("glint.webp");
            assertThrows(IOException.class, () -> files.publish(Map.of("glint.css", "new style")));
        }
        assertEquals("original", Files.readString(old));
        assertEquals(Set.of(old), this.contents());
    }

    @Test
    void unfinishedExportDoesNotClobberAnotherWritersFiles() throws IOException {
        final Path image = Files.writeString(this.directory.resolve("items.webp"), "previous");
        final Path json = this.directory.resolve("items.json");
        final Path other = Files.writeString(this.directory.resolve("items.json.tmp"), "unrelated");
        try (ExportFiles unfinished = new ExportFiles(this.directory, "items")) {
            final Path partial = Files.writeString(unfinished.stage("items.webp"), "unfinished");
            try (ExportFiles files = new ExportFiles(this.directory, "items")) {
                Files.writeString(files.stage("items.webp"), "complete");
                assertEquals(List.of(json), files.publish(Map.of("items.json", "index")));
            }
            assertEquals("unfinished", Files.readString(partial));
        }
        assertEquals("complete", Files.readString(image));
        assertEquals("index", Files.readString(json));
        assertEquals("unrelated", Files.readString(other));
        assertEquals(Set.of(image, json, other), this.contents());
    }

    private Set<Path> contents() throws IOException {
        try (var children = Files.list(this.directory)) {
            return children.collect(Collectors.toSet());
        }
    }
}
