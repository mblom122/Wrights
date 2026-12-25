package com.wrights.power;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsConfig;
import com.wrights.item.ModItems;

/** What a Crystal Generator burns: Amethyst Shards, Amethyst Blocks and finished Resonance Crystals, and nothing else. */
public final class CrystalFuel {
    /** The three fuels. Each has a look of its own on the generator's pedestal. */
    public enum Kind {
        SHARD, BLOCK, CRYSTAL;

        private static final Kind[] ALL = values();

        /** Amethyst as it is found, which makes less in a tick than a Resonance Crystal. */
        public boolean amethyst() {
            return this != CRYSTAL;
        }

        /** The name it is saved under. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Nullable
        public static Kind byId(String id) {
            for (Kind kind : ALL) {
                if (kind.id().equals(id)) {
                    return kind;
                }
            }
            return null;
        }

        /** 0 for none, then 1 to 3: how it travels to a window or a client. */
        public static int number(@Nullable Kind kind) {
            return kind == null ? 0 : kind.ordinal() + 1;
        }

        @Nullable
        public static Kind byNumber(int number) {
            return number < 1 || number > ALL.length ? null : ALL[number - 1];
        }

        public String nameKey() {
            return "screen.wrights.crystal_generator_fuel_" + id();
        }
    }

    private CrystalFuel() {
    }

    /** Which fuel that item is. Null for everything that does not burn there, and for a fuel the settings switch off. */
    @Nullable
    public static Kind kind(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Kind kind = stack.is(Items.AMETHYST_SHARD) ? Kind.SHARD : stack.is(Items.AMETHYST_BLOCK) ? Kind.BLOCK : stack.is(ModItems.RESONANCE_CRYSTAL.get()) ? Kind.CRYSTAL : null;
        return kind != null && CrystalLevels.ticks(kind) > 0 ? kind : null;
    }

    public static boolean is(ItemStack stack) {
        return kind(stack) != null;
    }

    /** How many Amethyst Shards one of that item is worth as fuel. 0 for everything that is not amethyst. */
    public static int shards(ItemStack stack) {
        Kind kind = kind(stack);
        return kind == Kind.SHARD ? 1 : kind == Kind.BLOCK ? WrightsConfig.crystalGeneratorBlockShards() : 0;
    }
}
