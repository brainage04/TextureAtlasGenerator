package io.github.brainage04.textureatlasgenerator.atlas;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.github.brainage04.textureatlasgenerator.TextureAtlasGenerator;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Util;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * Warming {@code SkinManager} alone is not enough: its entries expire 15 seconds after last access,
 * and the head renderer resolves skins through {@code PlayerSkinRenderCache}, which asks {@code
 * SkinManager} again. A head whose skin finished loading more than 15 seconds before its page was
 * drawn therefore started a fresh asynchronous load and was drawn with a default skin, without any
 * error.
 */
final class PlayerHeadSkins {
    private static final int MAX_CONCURRENT_LOADS = 8;
    private static final int REPORTED_FAILURES = 5;
    private static final int PROBE_TIMEOUT_MILLIS = 10_000;

    private final Minecraft client;
    private final PlayerSkinRenderCache cache;
    private final List<AtlasCatalog.Entry> entries;
    private final CompletableFuture<Void> loaded = new CompletableFuture<>();
    private final List<String> failures = new ArrayList<>();
    private IntConsumer progress;
    private AtlasCatalog.Entry firstFailure;
    private int nextIndex;
    private int active;
    private int completed;

    PlayerHeadSkins(final Minecraft client, final List<AtlasCatalog.Entry> entries) {
        this.client = client;
        this.cache = client.playerSkinRenderCache();
        this.entries = entries;
    }

    CompletableFuture<Void> preload(final IntConsumer progress) {
        this.progress = progress;
        this.startMore();
        return this.loaded;
    }

    void whenReady(
            final List<AtlasCatalog.Entry> page,
            final Runnable render,
            final Consumer<Throwable> failure) {
        final List<CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>>> pending =
                new ArrayList<>();
        for (AtlasCatalog.Entry entry : page) {
            final CompletableFuture<Optional<PlayerSkinRenderCache.RenderInfo>> lookup =
                    this.cache.lookup(profile(entry));
            if (!lookup.isDone()) {
                pending.add(lookup);
            }
        }
        if (pending.isEmpty()) {
            this.verifyAndRun(page, render, failure);
            return;
        }

        if (this.progress != null) {
            TextureAtlasGenerator.LOGGER.info(
                    "{} player-head skins expired from Minecraft's skin cache before rendering; reloading them",
                    pending.size());
        }
        CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new))
                .whenComplete(
                        (ignored, error) ->
                                this.client.schedule(
                                        () -> {
                                            if (error != null) {
                                                failure.accept(error);
                                            } else {
                                                this.verifyAndRun(page, render, failure);
                                            }
                                        }));
    }

    private void verifyAndRun(
            final List<AtlasCatalog.Entry> page,
            final Runnable render,
            final Consumer<Throwable> failure) {
        for (AtlasCatalog.Entry entry : page) {
            final String problem =
                    problem(
                            entry,
                            this.cache.lookup(profile(entry)).getNow(Optional.empty()),
                            null);
            if (problem != null) {
                failure.accept(new SkinLoadException(entry.name() + ": " + problem));
                return;
            }
        }
        render.run();
    }

    private void startMore() {
        while (this.active < MAX_CONCURRENT_LOADS && this.nextIndex < this.entries.size()) {
            final AtlasCatalog.Entry entry = this.entries.get(this.nextIndex++);
            this.active++;
            this.cache
                    .lookup(profile(entry))
                    .whenComplete(
                            (info, error) ->
                                    this.client.schedule(() -> this.complete(entry, info, error)));
        }
    }

    private void complete(
            final AtlasCatalog.Entry entry,
            final Optional<PlayerSkinRenderCache.RenderInfo> info,
            final Throwable error) {
        this.active--;
        this.completed++;
        final String problem = problem(entry, info, error);
        if (problem != null) {
            if (this.firstFailure == null) {
                this.firstFailure = entry;
            }
            this.failures.add(entry.name() + " (profile " + entry.profile().id() + "): " + problem);
        }
        this.progress.accept(this.completed);
        if (this.completed < this.entries.size()) {
            this.startMore();
        } else if (this.failures.isEmpty()) {
            this.loaded.complete(null);
        } else {
            this.reportFailures();
        }
    }

    private static String problem(
            final AtlasCatalog.Entry entry,
            final Optional<PlayerSkinRenderCache.RenderInfo> info,
            final Throwable error) {
        if (error != null) {
            final Throwable cause =
                    error instanceof CompletionException && error.getCause() != null
                            ? error.getCause()
                            : error;
            return cause.toString();
        }
        if (info == null || info.isEmpty()) {
            return "Minecraft could not load the skin (see the 'Failed to load texture for profile "
                    + entry.profile().id()
                    + "' warning in latest.log)";
        }
        if (!(info.get().playerSkin().body() instanceof ClientAsset.DownloadedTexture)) {
            return "resolved to a default skin instead of its textures property";
        }
        return null;
    }

    /** Re-requests one failed skin URL so the HTTP result is in the message. */
    private void reportFailures() {
        final AtlasCatalog.Entry probe = this.firstFailure;
        CompletableFuture.supplyAsync(
                        () -> probe(probe.profile(), this.client.getProxy()), Util.ioPool())
                .whenComplete(
                        (result, error) ->
                                this.client.schedule(
                                        () -> {
                                            final StringBuilder message =
                                                    new StringBuilder()
                                                            .append(this.failures.size())
                                                            .append(" of ")
                                                            .append(this.entries.size())
                                                            .append(
                                                                    " player-head skins failed to load; no atlas was written. ");
                                            for (int index = 0;
                                                    index
                                                            < Math.min(
                                                                    REPORTED_FAILURES,
                                                                    this.failures.size());
                                                    index++) {
                                                message.append(index == 0 ? "" : "; ")
                                                        .append(this.failures.get(index));
                                            }
                                            if (this.failures.size() > REPORTED_FAILURES) {
                                                message.append("; and ")
                                                        .append(
                                                                this.failures.size()
                                                                        - REPORTED_FAILURES)
                                                        .append(" more");
                                            }
                                            message.append(". Re-requesting ")
                                                    .append(probe.name())
                                                    .append("'s skin: ")
                                                    .append(
                                                            error != null
                                                                    ? error.toString()
                                                                    : result)
                                                    .append('.');
                                            final SkinLoadException exception =
                                                    new SkinLoadException(message.toString());
                                            for (String failure : this.failures) {
                                                TextureAtlasGenerator.LOGGER.error(
                                                        "Player-head skin failed: {}", failure);
                                            }
                                            this.loaded.completeExceptionally(exception);
                                        }));
    }

    /** Requests the skin URL through the same proxy as Minecraft's skin downloader. */
    private static String probe(final GameProfile profile, final Proxy proxy) {
        final String url;
        try {
            final Property textures = profile.properties().get("textures").iterator().next();
            final JsonObject decoded =
                    JsonParser.parseString(
                                    new String(
                                            Base64.getDecoder().decode(textures.value()),
                                            StandardCharsets.UTF_8))
                            .getAsJsonObject();
            url =
                    decoded.getAsJsonObject("textures")
                            .getAsJsonObject("SKIN")
                            .get("url")
                            .getAsString();
        } catch (RuntimeException error) {
            return "the textures property could not be decoded (" + error + ")";
        }
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(url).toURL().openConnection(proxy);
            connection.setConnectTimeout(PROBE_TIMEOUT_MILLIS);
            connection.setReadTimeout(PROBE_TIMEOUT_MILLIS);
            final int status = connection.getResponseCode();
            return "GET " + url + " returned HTTP " + status;
        } catch (IOException | RuntimeException error) {
            return "GET " + url + " failed: " + error;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static ResolvableProfile profile(final AtlasCatalog.Entry entry) {
        return entry.stack().get(DataComponents.PROFILE);
    }

    static final class SkinLoadException extends RuntimeException {
        SkinLoadException(final String message) {
            super(message);
        }
    }
}
