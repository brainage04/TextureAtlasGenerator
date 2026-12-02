package io.github.brainage04.textureatlasgenerator.atlas;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.brainage04.textureatlasgenerator.image.WebPWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Util;

/**
 * Exports one atlas cell of the item enchantment glint as a looping animated WebP on a transparent
 * background, for drawing over website icons.
 *
 * <p>The glint is computed exactly as 26.3 draws it on an item in the inventory, rather than
 * captured from the screen: the {@code enchanted_glint_item} texture (bilinear, repeating) is
 * sampled through {@code TextureTransform.GLINT_TEXTURING} at the enchanted book sprite's
 * item-atlas UVs, scaled by the default glint strength and blended with {@code BlendFunction.GLINT}
 * ({@code SRC_COLOR, ONE}), which adds {@code (strength × texel)²} to the icon. The scroll repeats
 * every 330,000 {@code TextureTransform} units, which at the default glint speed is 82.5 s.
 *
 * <p>Each pixel stores that addition {@code C} as colour {@code C / max(C)} with alpha {@code
 * max(C)}, so {@code mix-blend-mode: plus-lighter} reproduces the in-game result exactly and
 * ordinary alpha blending gives a close approximation.
 */
public final class GlintExporter {
    public static final int DEFAULT_PIXEL_SIZE = 64;
    public static final int FRAME_MILLIS = 50;

    /** One full loop of both glint layers at the default glint speed: 82.5 s. */
    public static final int FRAMES = 1650;

    public static final String FILE_STEM = "enchantment_glint";

    static final double GLINT_STRENGTH = 0.75;

    private static final double GLINT_SPEED = 0.5;
    private static final int COLOR_CHANNELS = 3;
    private static final int MAX_CHANNEL = 255;
    private static final float MAX_CHANNEL_FLOAT = MAX_CHANNEL;
    private static final int PROGRESS_FRAME_INTERVAL = 50;
    private static final double MILLIS_PER_SECOND = 1000.0;
    private static final long GLINT_U_PERIOD_UNITS = 110000L;
    private static final long GLINT_V_PERIOD_UNITS = 30000L;
    private static final int SUPERSAMPLE_RESOLUTION = 32;
    private static final double SAMPLE_CENTER_OFFSET = 0.5;
    private static final double TEXEL_CENTER_OFFSET = 0.5;
    private static final double ROTATION = Math.PI / 18;
    private static final double SCALE = 8.0;
    private static final Identifier REFERENCE_SPRITE =
            Identifier.withDefaultNamespace("item/enchanted_book");

    private final int pixelSize;
    private final float[] glint;
    private final int glintWidth;
    private final int glintHeight;
    private final float u0;
    private final float v0;
    private final float u1;
    private final float v1;

    private GlintExporter(
            final int pixelSize,
            final float[] glint,
            final int glintWidth,
            final int glintHeight,
            final TextureAtlasSprite sprite) {
        this.pixelSize = pixelSize;
        this.glint = glint;
        this.glintWidth = glintWidth;
        this.glintHeight = glintHeight;
        this.u0 = sprite.getU0();
        this.v0 = sprite.getV0();
        this.u1 = sprite.getU1();
        this.v1 = sprite.getV1();
    }

    public static boolean start(
            final Minecraft client, final int pixelSize, final AtlasExporter.IListener listener) {
        if (pixelSize < AtlasExporter.MIN_PIXEL_SIZE || pixelSize > AtlasExporter.MAX_PIXEL_SIZE) {
            throw new IllegalArgumentException(
                    "Pixel size must be between "
                            + AtlasExporter.MIN_PIXEL_SIZE
                            + " and "
                            + AtlasExporter.MAX_PIXEL_SIZE);
        }
        if (!AtlasExporter.claim()) {
            return false;
        }
        final GlintExporter exporter;
        try {
            final TextureAtlasSprite sprite =
                    client.getAtlasManager()
                            .getAtlasOrThrow(AtlasIds.ITEMS)
                            .getSprite(REFERENCE_SPRITE);
            final Optional<Resource> resource =
                    client.getResourceManager()
                            .getResource(ItemFeatureRenderer.ENCHANTED_GLINT_ITEM);
            if (resource.isEmpty()) {
                throw new IllegalStateException(
                        "Missing " + ItemFeatureRenderer.ENCHANTED_GLINT_ITEM);
            }
            try (InputStream in = resource.get().open();
                    NativeImage image = NativeImage.read(in)) {
                final int width = image.getWidth();
                final int height = image.getHeight();
                final float[] texels = new float[width * height * COLOR_CHANNELS];
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        final int argb = image.getPixel(x, y);
                        final int at = (y * width + x) * COLOR_CHANNELS;
                        texels[at] =
                                ((argb >>> AtlasImage.RED_SHIFT) & AtlasImage.BYTE_MASK)
                                        / MAX_CHANNEL_FLOAT;
                        texels[at + 1] =
                                ((argb >>> AtlasImage.GREEN_SHIFT) & AtlasImage.BYTE_MASK)
                                        / MAX_CHANNEL_FLOAT;
                        texels[at + 2] = (argb & AtlasImage.BYTE_MASK) / MAX_CHANNEL_FLOAT;
                    }
                }
                exporter = new GlintExporter(pixelSize, texels, width, height, sprite);
            }
        } catch (Throwable error) {
            AtlasExporter.release();
            listener.onFailure(error);
            return true;
        }

        final Path directory = client.gameDirectory.toPath().resolve("texture-atlases");
        final String fileBase = FILE_STEM + '_' + pixelSize + 'x' + pixelSize;
        listener.onProgress(
                new AtlasExporter.Progress(
                        AtlasExporter.EnumStage.RENDERING, 0, FRAMES, "Rendering glint frames…"));
        Util.backgroundExecutor()
                .execute(
                        () -> {
                            final Path temporary = directory.resolve(fileBase + ".tmp.webp");
                            try {
                                final AtlasExporter.Result result =
                                        exporter.write(
                                                directory,
                                                fileBase,
                                                temporary,
                                                completed ->
                                                        client.schedule(
                                                                () ->
                                                                        listener.onProgress(
                                                                                new AtlasExporter
                                                                                        .Progress(
                                                                                        AtlasExporter
                                                                                                .EnumStage
                                                                                                .RENDERING,
                                                                                        completed,
                                                                                        FRAMES,
                                                                                        "Rendering glint frames…"))));
                                client.schedule(
                                        () -> {
                                            AtlasExporter.release();
                                            listener.onSuccess(result);
                                        });
                            } catch (Throwable error) {
                                AtlasExporter.deleteQuietly(temporary);
                                client.schedule(
                                        () -> {
                                            AtlasExporter.release();
                                            listener.onFailure(error);
                                        });
                            }
                        });
        return true;
    }

    private interface IFrameProgress {
        void completed(int frames);
    }

    private AtlasExporter.Result write(
            final Path directory,
            final String fileBase,
            final Path temporary,
            final IFrameProgress progress)
            throws IOException {
        Files.createDirectories(directory);
        final int[] frame = new int[this.pixelSize * this.pixelSize];
        try (WebPWriter.Animation animation =
                new WebPWriter.Animation(temporary, this.pixelSize, this.pixelSize, 0)) {
            for (int index = 0; index < FRAMES; index++) {
                this.renderFrame((long) index * FRAME_MILLIS, frame);
                animation.addFrame(frame, FRAME_MILLIS);
                if ((index + 1) % PROGRESS_FRAME_INTERVAL == 0 || index + 1 == FRAMES) {
                    progress.completed(index + 1);
                }
            }
        }

        final String imageName = fileBase + ".webp";
        final Path image = directory.resolve(imageName);
        final Path json = directory.resolve(fileBase + ".json");
        final Path css = directory.resolve(fileBase + ".css");
        final Path temporaryJson = directory.resolve(fileBase + ".json.tmp");
        final Path temporaryCss = directory.resolve(fileBase + ".css.tmp");
        try {
            AtlasExporter.writeTemporary(
                    temporaryJson,
                    new GsonBuilder()
                                    .setPrettyPrinting()
                                    .disableHtmlEscaping()
                                    .create()
                                    .toJson(this.description(imageName))
                            + '\n');
            AtlasExporter.writeTemporary(temporaryCss, this.css(imageName));
            AtlasExporter.replace(temporary, image);
            AtlasExporter.replace(temporaryJson, json);
            AtlasExporter.replace(temporaryCss, css);
        } finally {
            AtlasExporter.deleteQuietly(temporaryJson);
            AtlasExporter.deleteQuietly(temporaryCss);
        }
        return new AtlasExporter.Result(
                "the "
                        + (FRAMES * FRAME_MILLIS / MILLIS_PER_SECOND)
                        + " s enchantment glint loop ("
                        + FRAMES
                        + " frames)",
                List.of(image),
                List.of(json, css),
                directory);
    }

    private void renderFrame(final long millis, final int[] argb) {
        final long units =
                (long) (millis * GLINT_SPEED * TextureTransform.MAX_ENCHANTMENT_GLINT_SPEED_MILLIS);
        final float offsetU = (float) (units % GLINT_U_PERIOD_UNITS) / (float) GLINT_U_PERIOD_UNITS;
        final float offsetV = (float) (units % GLINT_V_PERIOD_UNITS) / (float) GLINT_V_PERIOD_UNITS;
        final double cos = Math.cos(ROTATION);
        final double sin = Math.sin(ROTATION);
        final int samples = Math.max(1, Math.ceilDiv(SUPERSAMPLE_RESOLUTION, this.pixelSize));
        final double[] sum = new double[COLOR_CHANNELS];
        final float[] texel = new float[COLOR_CHANNELS];
        for (int y = 0; y < this.pixelSize; y++) {
            for (int x = 0; x < this.pixelSize; x++) {
                sum[0] = 0;
                sum[1] = 0;
                sum[2] = 0;
                for (int sy = 0; sy < samples; sy++) {
                    final double v =
                            this.v0
                                    + (y + (sy + SAMPLE_CENTER_OFFSET) / samples)
                                            / this.pixelSize
                                            * (this.v1 - this.v0);
                    for (int sx = 0; sx < samples; sx++) {
                        final double u =
                                this.u0
                                        + (x + (sx + SAMPLE_CENTER_OFFSET) / samples)
                                                / this.pixelSize
                                                * (this.u1 - this.u0);
                        final double scaledU = u * SCALE;
                        final double scaledV = v * SCALE;
                        final double s = cos * scaledU - sin * scaledV - offsetU;
                        final double t = sin * scaledU + cos * scaledV + offsetV;
                        this.sample(s, t, texel);
                        for (int channel = 0; channel < COLOR_CHANNELS; channel++) {
                            final double source = texel[channel] * GLINT_STRENGTH;
                            sum[channel] += source * source;
                        }
                    }
                }
                final int red = toByte(sum[0] / (samples * samples));
                final int green = toByte(sum[1] / (samples * samples));
                final int blue = toByte(sum[2] / (samples * samples));
                final int alpha = Math.max(red, Math.max(green, blue));
                argb[y * this.pixelSize + x] =
                        alpha == 0
                                ? 0
                                : alpha << AtlasImage.ALPHA_SHIFT
                                        | unpremultiply(red, alpha) << AtlasImage.RED_SHIFT
                                        | unpremultiply(green, alpha) << AtlasImage.GREEN_SHIFT
                                        | unpremultiply(blue, alpha);
            }
        }
    }

    private void sample(final double s, final double t, final float[] out) {
        final double x = s * this.glintWidth - TEXEL_CENTER_OFFSET;
        final double y = t * this.glintHeight - TEXEL_CENTER_OFFSET;
        final int x0 = (int) Math.floor(x);
        final int y0 = (int) Math.floor(y);
        final float fx = (float) (x - x0);
        final float fy = (float) (y - y0);
        final int left = Math.floorMod(x0, this.glintWidth);
        final int right = Math.floorMod(x0 + 1, this.glintWidth);
        final int top = Math.floorMod(y0, this.glintHeight);
        final int bottom = Math.floorMod(y0 + 1, this.glintHeight);
        for (int channel = 0; channel < COLOR_CHANNELS; channel++) {
            final float a = this.glint[(top * this.glintWidth + left) * COLOR_CHANNELS + channel];
            final float b = this.glint[(top * this.glintWidth + right) * COLOR_CHANNELS + channel];
            final float c =
                    this.glint[(bottom * this.glintWidth + left) * COLOR_CHANNELS + channel];
            final float d =
                    this.glint[(bottom * this.glintWidth + right) * COLOR_CHANNELS + channel];
            out[channel] = (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
        }
    }

    private static int toByte(final double value) {
        return (int) Math.clamp(Math.round(value * MAX_CHANNEL), 0, MAX_CHANNEL);
    }

    private static int unpremultiply(final int value, final int alpha) {
        return Math.min(MAX_CHANNEL, (value * MAX_CHANNEL + alpha / 2) / alpha);
    }

    private JsonObject description(final String imageName) {
        final JsonObject json = new JsonObject();
        json.addProperty("image", imageName);
        json.addProperty("width", this.pixelSize);
        json.addProperty("height", this.pixelSize);
        json.addProperty("frames", FRAMES);
        json.addProperty("frameMilliseconds", FRAME_MILLIS);
        json.addProperty("loopSeconds", FRAMES * FRAME_MILLIS / MILLIS_PER_SECOND);
        json.addProperty("blend", "plus-lighter");
        json.addProperty(
                "usage",
                "Draw over an icon with mix-blend-mode: plus-lighter, masked by the icon's alpha "
                        + "(see the .css file). Each pixel's colour times its alpha is what Minecraft adds to the icon.");
        final JsonObject source = new JsonObject();
        // The version the glint was cut from, not the running game's:
        // SharedConstants.getCurrentVersion().name() is
        // "Development Version" in a Loom dev run, where version.json is absent
        // (DetectedVersion.java:20,46-50).
        source.addProperty("minecraft", "26.3");
        source.addProperty("texture", ItemFeatureRenderer.ENCHANTED_GLINT_ITEM.toString());
        source.addProperty("sprite", REFERENCE_SPRITE.toString());
        final JsonArray uv = new JsonArray();
        uv.add(this.u0);
        uv.add(this.v0);
        uv.add(this.u1);
        uv.add(this.v1);
        source.add("spriteUv", uv);
        source.addProperty("glintSpeed", GLINT_SPEED);
        source.addProperty("glintStrength", GLINT_STRENGTH);
        json.add("source", source);
        return json;
    }

    private String css(final String imageName) {
        return "/* "
                + imageName
                + ": the "
                + (FRAMES * FRAME_MILLIS / MILLIS_PER_SECOND)
                + " s Minecraft enchantment glint loop, "
                + this.pixelSize
                + "x"
                + this.pixelSize
                + " px. Generated by Texture Atlas Generator.\n"
                + "   Add the tag-glint class to an atlas icon, e.g.\n"
                + "   <span class=\"vanilla_items vanilla_items-minecraft-diamond_sword tag-glint\"></span>.\n"
                + "   The glint is confined to the icon through the atlas stylesheet's --tag-mask. */\n"
                + ".tag-glint {\n"
                + "  position: relative;\n"
                + "  isolation: isolate;\n"
                + "}\n"
                + ".tag-glint::after {\n"
                + "  content: \"\";\n"
                + "  position: absolute;\n"
                + "  inset: 0;\n"
                + "  pointer-events: none;\n"
                + "  background: url(\""
                + imageName
                + "\") 0 0 / 100% 100% no-repeat;\n"
                + "  mix-blend-mode: plus-lighter;\n"
                + "  -webkit-mask: var(--tag-mask);\n"
                + "  mask: var(--tag-mask);\n"
                + "}\n";
    }
}
