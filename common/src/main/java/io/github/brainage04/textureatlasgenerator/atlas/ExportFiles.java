package io.github.brainage04.textureatlasgenerator.atlas;

import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stages one export beside its destinations, so even large images only need renaming. */
final class ExportFiles implements AutoCloseable {
    private final Path directory;
    private final Path staging;
    private final Map<Path, Path> outputs = new LinkedHashMap<>();

    ExportFiles(final Path directory, final String base) throws IOException {
        this.directory = Files.createDirectories(directory);
        this.staging = Files.createTempDirectory(directory, "." + base + "-");
    }

    Path stage(final String name) {
        final Path source = this.staging.resolve(name);
        this.outputs.put(this.directory.resolve(name), source);
        return source;
    }

    /** Writes the mappings last and returns their final paths in the caller's order. */
    List<Path> publish(final Map<String, String> texts) throws IOException {
        final List<Path> mappings = new ArrayList<>(texts.size());
        for (Map.Entry<String, String> text : texts.entrySet()) {
            Files.writeString(this.stage(text.getKey()), text.getValue());
            mappings.add(this.directory.resolve(text.getKey()));
        }
        final LinkedHashMap<Path, Path> previous = new LinkedHashMap<>();
        try {
            for (Map.Entry<Path, Path> output : this.outputs.entrySet()) {
                final Path target = output.getKey();
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Cannot replace non-file output " + target);
                    }
                    final Path backup = this.staging.resolve("previous-" + target.getFileName());
                    Files.move(target, backup);
                    previous.put(target, backup);
                }
                Files.move(output.getValue(), target);
                if (!previous.containsKey(target)) {
                    previous.put(target, null);
                }
            }
        } catch (IOException failure) {
            for (Map.Entry<Path, Path> entry : previous.reversed().entrySet()) {
                try {
                    if (entry.getValue() == null) {
                        Files.deleteIfExists(entry.getKey());
                    } else {
                        restore(entry.getValue(), entry.getKey());
                    }
                } catch (IOException rollback) {
                    // Leave any unrestored backup in the staging directory for recovery.
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        for (Path backup : previous.values()) {
            if (backup != null) {
                deleteQuietly(backup);
            }
        }
        return List.copyOf(mappings);
    }

    private static void restore(final Path backup, final Path target) throws IOException {
        try {
            Files.move(
                    backup,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public void close() {
        this.outputs.values().forEach(ExportFiles::deleteQuietly);
        deleteQuietly(this.staging);
    }

    static void deleteQuietly(final Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException error) {
            TextureAtlasGenerator.LOGGER.warn("Could not delete {}", path, error);
        }
    }
}
