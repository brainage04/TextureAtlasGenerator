package io.github.brainage04.textureatlasgenerator.atlas;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

final class AtlasMappings {
    private static final int TEXT_CHARACTERS_PER_ENTRY = 48;
    private static final int CSS_CHARACTERS_PER_ENTRY = 96;
    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final EnumAtlasKind kind;
    private final List<AtlasCatalog.Entry> entries;
    private final AtlasLayout layout;
    private final List<String> imageFileNames;
    private final JsonObject extra;

    AtlasMappings(
            final EnumAtlasKind kind,
            final List<AtlasCatalog.Entry> entries,
            final AtlasLayout layout,
            final List<String> imageFileNames,
            final JsonObject extra) {
        this.kind = kind;
        this.entries = entries;
        this.layout = layout;
        this.imageFileNames = imageFileNames;
        this.extra = extra;
    }

    String json() {
        final int pixelSize = this.layout.pixelSize();
        final JsonObject root = new JsonObject();
        root.addProperty("atlas", this.kind.fileStem());
        root.addProperty("pixelSize", pixelSize);
        root.addProperty("itemCount", this.entries.size());
        final JsonArray pages = new JsonArray();
        for (int page = 0; page < this.layout.pages().size(); page++) {
            final AtlasLayout.Page sheet = this.layout.pages().get(page);
            final JsonObject json = new JsonObject();
            json.addProperty("image", this.imageFileNames.get(page));
            json.addProperty("columns", sheet.columns());
            json.addProperty("rows", sheet.columns());
            json.addProperty("width", sheet.side(pixelSize));
            json.addProperty("height", sheet.side(pixelSize));
            json.addProperty("firstIndex", sheet.firstEntry());
            json.addProperty("itemCount", sheet.entryCount());
            pages.add(json);
        }
        root.add("pages", pages);
        for (var property : this.extra.entrySet()) {
            root.add(property.getKey(), property.getValue());
        }

        final JsonArray items = new JsonArray();
        for (int index = 0; index < this.entries.size(); index++) {
            final AtlasCatalog.Entry entry = this.entries.get(index);
            final AtlasLayout.Cell cell = this.layout.cell(index);
            final JsonObject item = new JsonObject();
            item.addProperty("index", index);
            item.addProperty("name", entry.name());
            if (entry.displayName() != null) {
                item.addProperty("displayName", entry.displayName());
            }
            item.addProperty("cssClass", this.cssClass(entry));
            item.addProperty("page", cell.page());
            item.addProperty("column", cell.column());
            item.addProperty("row", cell.row());
            item.addProperty("x", cell.column() * pixelSize);
            item.addProperty("y", cell.row() * pixelSize);
            item.addProperty("width", pixelSize);
            item.addProperty("height", pixelSize);
            items.add(item);
        }
        root.add("items", items);
        return GSON.toJson(root) + '\n';
    }

    String text() {
        final boolean paged = this.layout.pages().size() > 1;
        final StringBuilder text =
                new StringBuilder(this.entries.size() * TEXT_CHARACTERS_PER_ENTRY);
        for (int index = 0; index < this.entries.size(); index++) {
            final AtlasCatalog.Entry entry = this.entries.get(index);
            final AtlasLayout.Cell cell = this.layout.cell(index);
            if (entry.displayName() != null) {
                text.append(entry.displayName()).append(" (").append(entry.name()).append(')');
            } else {
                text.append(entry.name());
            }
            text.append(": [").append(cell.column()).append(", ").append(cell.row()).append(']');
            if (paged) {
                text.append(" page ").append(cell.page() + 1);
            }
            text.append('\n');
        }
        return text.toString();
    }

    /**
     * The base class exposes the icon as {@code --tag-mask}, which the glint overlay stylesheet
     * uses to confine the glint to the icon.
     */
    String css() {
        final int pixelSize = this.layout.pixelSize();
        final String base = this.kind.fileStem();
        final StringBuilder css = new StringBuilder(this.entries.size() * CSS_CHARACTERS_PER_ENTRY);
        css.append("/* ")
                .append(String.join(", ", this.imageFileNames))
                .append(": ")
                .append(this.entries.size())
                .append(" items, ")
                .append(pixelSize)
                .append('x')
                .append(pixelSize)
                .append(" px cells");
        if (this.layout.pages().size() > 1) {
            css.append(", ").append(this.layout.pages().size()).append(" pages");
        }
        css.append(". Generated by Texture Atlas Generator. */\n");
        css.append('.')
                .append(base)
                .append(" {\n")
                .append("  --tag-image: url(\"")
                .append(this.imageFileNames.getFirst())
                .append("\");\n")
                .append("  --tag-mask: var(--tag-image) var(--tag-position, 0 0) no-repeat;\n")
                .append("  background: var(--tag-image) var(--tag-position, 0 0) no-repeat;\n")
                .append("  display: inline-block;\n")
                .append("  width: ")
                .append(pixelSize)
                .append("px;\n")
                .append("  height: ")
                .append(pixelSize)
                .append("px;\n")
                .append("}\n");
        for (int index = 0; index < this.entries.size(); index++) {
            final AtlasCatalog.Entry entry = this.entries.get(index);
            final AtlasLayout.Cell cell = this.layout.cell(index);
            css.append('.').append(this.cssClass(entry)).append(" { ");
            if (cell.page() > 0) {
                css.append("--tag-image: url(\"")
                        .append(this.imageFileNames.get(cell.page()))
                        .append("\"); ");
            }
            css.append("--tag-position: ")
                    .append(offset((long) cell.column() * pixelSize))
                    .append(' ')
                    .append(offset((long) cell.row() * pixelSize))
                    .append("; }");
            if (entry.displayName() != null) {
                css.append(" /* ").append(entry.displayName().replace("*/", "* /")).append(" */");
            }
            css.append('\n');
        }
        return css.toString();
    }

    private String cssClass(final AtlasCatalog.Entry entry) {
        return this.kind.fileStem() + '-' + entry.cssClass();
    }

    private static String offset(final long pixels) {
        return pixels == 0 ? "0" : "-" + pixels + "px";
    }
}
