package com.wrights.logistics;

import com.wrights.platform.Nbt;
import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;

/**
 * How a tagged chest's name is shown on the plate on its front. The name itself is the tag's name.
 *
 * @param glow  the plate is drawn at full brightness, so it reads in the dark
 * @param color the dye colour of the text, 0 to 15, or {@link #ROLE_COLOR} for the colour of the chest's role
 * @param icon  the item the player picked as the chest's picture, or null to let the chest propose one
 * @param sort  the way the chest's Sort button puts its contents in order; kept here with the other things set from the open chest
 */
public record ChestLabel(boolean glow, int color, @Nullable ResourceLocation icon, ChestSort sort) {
    public static final int ROLE_COLOR = -1;
    public static final int COLORS = 16;
    public static final ChestLabel DEFAULT = new ChestLabel(true, ROLE_COLOR, null, ChestSort.TYPE);
    /** Text on the dark plate is never darker than this, by the usual weights for red, green and blue. */
    public static final int READABLE = 96;

    public ChestLabel {
        color = color < 0 || color >= COLORS ? ROLE_COLOR : color;
        sort = sort == null ? ChestSort.TYPE : sort;
    }

    /** A label for a chest that sorts by type. */
    public ChestLabel(boolean glow, int color, @Nullable ResourceLocation icon) {
        this(glow, color, icon, ChestSort.TYPE);
    }

    public ChestLabel withGlow(boolean next) {
        return new ChestLabel(next, color, icon, sort);
    }

    public ChestLabel withColor(int next) {
        return new ChestLabel(glow, next, icon, sort);
    }

    public ChestLabel withIcon(@Nullable ResourceLocation next) {
        return new ChestLabel(glow, color, next, sort);
    }

    public ChestLabel withSort(ChestSort next) {
        return new ChestLabel(glow, color, icon, next);
    }

    /** Writes into {@code tag} only what differs from the default, so an old tag and a plain new one look the same. */
    public void save(CompoundTag tag) {
        if (!glow) {
            tag.putBoolean("glow", false);
        }
        if (color != ROLE_COLOR) {
            tag.putInt("color", color);
        }
        if (icon != null) {
            tag.putString("icon", icon.toString());
        }
        if (sort != ChestSort.TYPE) {
            tag.putString("sort", sort.id());
        }
    }

    /** Reads what {@link #save} wrote. Data from before there were labels gives the default. */
    public static ChestLabel load(CompoundTag tag) {
        return new ChestLabel(!tag.contains("glow") || Nbt.getBoolean(tag, "glow"), tag.contains("color") ? Nbt.getInt(tag, "color") : ROLE_COLOR,
                tag.contains("icon") ? ResourceLocation.tryParse(Nbt.getString(tag, "icon")) : null, ChestSort.byId(Nbt.getString(tag, "sort")));
    }

    /** The colour the text is drawn in, with the dark dyes lifted until they read on the dark plate. Opaque. */
    public static int textColor(int color, int roleColor) {
        if (color < 0 || color >= COLORS) {
            return 0xFF000000 | roleColor;
        }
        return 0xFF000000 | readable(DyeColor.byId(color).getTextColor());
    }

    /** The same hue, mixed with white until it is bright enough. */
    public static int readable(int rgb) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        for (int step = 0; step < 32 && brightness(r, g, b) < READABLE; step++) {
            r += Math.max(1, (255 - r) / 8);
            g += Math.max(1, (255 - g) / 8);
            b += Math.max(1, (255 - b) / 8);
        }
        return Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
    }

    public static int brightness(int r, int g, int b) {
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    public static int brightness(int rgb) {
        return brightness(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF);
    }
}
