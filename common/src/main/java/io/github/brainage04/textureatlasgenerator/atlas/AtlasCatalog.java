package io.github.brainage04.textureatlasgenerator.atlas;

import com.google.common.collect.ArrayListMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

public final class AtlasCatalog {
    private static final int POTION_VARIANT_CAPACITY = 256;

    private AtlasCatalog() {}

    public record Entry(
            ItemStack stack,
            String name,
            @Nullable String displayName,
            String cssClass,
            String searchText,
            @Nullable GameProfile profile) {
        public Entry {
            stack = stack.copy();
            searchText = searchText.toLowerCase(Locale.ROOT);
        }

        public String label() {
            return this.displayName == null ? this.name : this.displayName + " (" + this.name + ")";
        }
    }

    public static List<Entry> create(final EnumAtlasKind kind) {
        final List<Entry> entries =
                switch (kind) {
                    case VANILLA -> vanilla();
                    case SKYBLOCK_ALL -> skyBlock(SkyBlockData.all());
                    case SKYBLOCK_BAZAAR -> skyBlock(SkyBlockData.bazaar());
                };
        requireUniqueKeys(kind, entries);
        return entries;
    }

    private static List<Entry> vanilla() {
        final List<Entry> entries =
                new ArrayList<>(BuiltInRegistries.ITEM.size() + POTION_VARIANT_CAPACITY);
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
                continue;
            }

            final String id = BuiltInRegistries.ITEM.getKey(item).toString();
            final ItemStack stack = new ItemStack(item);
            entries.add(entry(stack, id));
            if (!stack.has(DataComponents.POTION_CONTENTS)) {
                continue;
            }
            for (Potion potion : BuiltInRegistries.POTION) {
                final Holder<Potion> holder = BuiltInRegistries.POTION.wrapAsHolder(potion);
                final ItemStack variant = new ItemStack(item);
                variant.set(DataComponents.POTION_CONTENTS, new PotionContents(holder));
                entries.add(entry(variant, potionVariantName(id, holder)));
            }
        }
        return List.copyOf(entries);
    }

    private static List<Entry> skyBlock(final List<SkyBlockData.Entry> source) {
        final List<Entry> entries = new ArrayList<>(source.size());
        for (int index = 0; index < source.size(); index++) {
            final SkyBlockData.Entry sourceEntry = source.get(index);
            final UUID uuid =
                    UUID.nameUUIDFromBytes(
                            ("textureatlasgenerator:" + sourceEntry.name())
                                    .getBytes(StandardCharsets.UTF_8));
            final ArrayListMultimap<String, Property> properties = ArrayListMultimap.create();
            properties.put("textures", new Property("textures", sourceEntry.skinValue()));
            final GameProfile profile =
                    new GameProfile(uuid, "Atlas" + index, new PropertyMap(properties));

            final ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
            stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile));
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
            entries.add(
                    new Entry(
                            stack,
                            sourceEntry.name(),
                            null,
                            cssClass(sourceEntry.name()),
                            sourceEntry.name().replace('_', ' '),
                            profile));
        }
        return List.copyOf(entries);
    }

    private static Entry entry(final ItemStack stack, final String name) {
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
        final String displayName = stack.getHoverName().getString();
        return new Entry(stack, name, displayName, cssClass(name), name + ' ' + displayName, null);
    }

    private static String potionVariantName(final String itemId, final Holder<Potion> potion) {
        final String potionId =
                potion.unwrapKey()
                        .orElseThrow(
                                () -> new IllegalStateException("Unregistered potion " + potion))
                        .identifier()
                        .toString();
        return itemId + "[potion_contents=\"" + potionId + "\"]";
    }

    static String cssClass(final String name) {
        String slug = name.replaceAll("[^A-Za-z0-9_-]+", "-").replaceAll("^-+|-+$", "");
        if (slug.isEmpty() || Character.isDigit(slug.charAt(0))) {
            slug = "_" + slug;
        }
        return slug;
    }

    private static void requireUniqueKeys(final EnumAtlasKind kind, final List<Entry> entries) {
        final Map<String, String> names = new HashMap<>();
        final Map<String, String> classes = new HashMap<>();
        for (Entry entry : entries) {
            String previous = names.put(entry.name(), entry.name());
            if (previous != null) {
                throw new IllegalStateException(
                        kind + " atlas has duplicate entry " + entry.name());
            }
            previous = classes.put(entry.cssClass(), entry.name());
            if (previous != null) {
                throw new IllegalStateException(
                        kind
                                + " atlas entries "
                                + previous
                                + " and "
                                + entry.name()
                                + " share CSS class "
                                + entry.cssClass());
            }
        }
    }
}
