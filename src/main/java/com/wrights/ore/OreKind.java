package com.wrights.ore;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One kind of ore, whatever rock it lies in. Its id is the block tag its ores share, such as "c:ores/iron", or the
 * id of the block when it has none. Name and colour come from the id alone, so a client can show a kind it is told of.
 */
public final class OreKind {
    private static final String GROUP = "c:ores/";
    /** The colours of the game's own ores, in the order they are listed. */
    private static final List<Map.Entry<String, Integer>> VANILLA = List.of(
            Map.entry("iron", 0xD8AF93), Map.entry("copper", 0xE0734D), Map.entry("gold", 0xFCEE4B),
            Map.entry("redstone", 0xFF3B3B), Map.entry("lapis", 0x4F7BFF), Map.entry("coal", 0x9AA0A6),
            // Not its own near white, which would look like an unknown signal.
            Map.entry("quartz", 0xFFB4C8),
            Map.entry("diamond", 0x4AEDD9), Map.entry("emerald", 0x17DD62), Map.entry("netherite_scrap", 0xC9925F));
    /** What an ore is drawn in while the player cannot tell what it is. */
    public static final int UNKNOWN_COLOR = 0xFFFFFF;

    private OreKind() {
    }

    /** The kind of a block with those tags. With several groups it is the first by name, so it is always the same one. */
    static String id(String block, Collection<String> tags) {
        return tags.stream().filter(tag -> tag.startsWith(GROUP) && tag.length() > GROUP.length()).sorted().findFirst().orElse(block);
    }

    /** The colour of its marks. An ore of another mod gets a strong one from its id, the same in every world. */
    public static int color(String kind) {
        int place = place(kind);
        if (place < VANILLA.size()) {
            return VANILLA.get(place).getValue();
        }
        float hue = Math.floorMod(kind.hashCode() * 0x9E3779B9, 360) / 60F;
        int low = 80;
        int mid = low + Math.round((255 - low) * (1F - Math.abs(hue % 2F - 1F)));
        return switch ((int) hue) {
            case 0 -> rgb(255, mid, low);
            case 1 -> rgb(mid, 255, low);
            case 2 -> rgb(low, 255, mid);
            case 3 -> rgb(low, mid, 255);
            case 4 -> rgb(mid, low, 255);
            default -> rgb(255, low, mid);
        };
    }

    private static int rgb(int red, int green, int blue) {
        return red << 16 | green << 8 | blue;
    }

    /** Its place among the game's own ores, or after them all. */
    static int place(String kind) {
        for (int i = 0; i < VANILLA.size(); i++) {
            if (kind.equals(GROUP + VANILLA.get(i).getKey())) {
                return i;
            }
        }
        return VANILLA.size();
    }

    public static Component name(String kind) {
        if (kind.startsWith(GROUP)) {
            return Component.translatableWithFallback("ore.wrights." + kind.substring(GROUP.length()), plain(kind));
        }
        ResourceLocation id = ResourceLocation.tryParse(kind);
        return id == null ? Component.literal(plain(kind)) : BuiltInRegistries.BLOCK.getOptional(id)
                .map(block -> (Component) block.getName()).orElseGet(() -> Component.literal(plain(kind)));
    }

    public static Component unknown() {
        return Component.translatable("ore.wrights.unknown");
    }

    /** A name made from the id: "c:ores/rose_quartz" is Rose Quartz. */
    static String plain(String kind) {
        String last = kind.substring(Math.max(kind.lastIndexOf('/'), kind.lastIndexOf(':')) + 1);
        StringBuilder name = new StringBuilder();
        for (String word : last.split("_")) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
            }
        }
        return name.toString();
    }
}
