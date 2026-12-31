package com.wrights.research;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.wrights.WrightsConfig;
import com.wrights.drone.PartSlot;
import com.wrights.item.FreeWork;
import com.wrights.sound.ModSounds;
import com.wrights.platform.Players;

/**
 * Going from one age of research to the next. The player builds, flies and researches until the goals
 * of their age are met, and then pays a wright core, some metal and levels.
 */
public final class Breakthrough {
    /** What stands between a player and the next age: the first thing that is missing, or nothing. */
    public enum Missing {
        NONE, LAST_AGE, BLOCKS, WRIGHT, PROJECTS, LAB, CORE, METAL, LEVELS
    }

    /** What opening the age after {@code age} costs, besides levels. */
    public record Price(Item core, Item metal, int metalCount) {
    }

    /** How far a player is: the goals of their age, and what they carry of the price. {@code free} players pay nothing. */
    public record Status(int age, Ages.Goals goals, int cores, int metal, int metalGoal, int levels, int levelGoal, boolean free) {
        public Missing missing() {
            if (age >= Ages.LAST) {
                return Missing.LAST_AGE;
            }
            if (goals.blocks() < goals.blocksGoal()) {
                return Missing.BLOCKS;
            }
            if (!goals.flown()) {
                return Missing.WRIGHT;
            }
            if (goals.found() < goals.foundGoal()) {
                return Missing.PROJECTS;
            }
            if (!goals.key()) {
                return Missing.LAB;
            }
            if (free) {
                return Missing.NONE;
            }
            return cores < 1 ? Missing.CORE : metal < metalGoal ? Missing.METAL : levels < levelGoal ? Missing.LEVELS : Missing.NONE;
        }
    }

    private Breakthrough() {
    }

    /** The items it takes to leave {@code age}; null in the last one. */
    public static Price price(int age) {
        return switch (age) {
            case 1 -> new Price(PartSlot.CORE.item(1), Items.IRON_INGOT, 16);
            case 2 -> new Price(PartSlot.CORE.item(2), Items.GOLD_INGOT, 8);
            case 3 -> new Price(PartSlot.CORE.item(3), Items.DIAMOND, 4);
            case 4 -> new Price(PartSlot.CORE.item(4), Items.NETHERITE_INGOT, 1);
            default -> null;
        };
    }

    /** How far this player is, on the server. */
    public static Status check(ServerPlayer player) {
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        return status(player, ledger.age(player.getUUID()), ledger.built(player.getUUID()), ledger.flown(player.getUUID()),
                ledger.mask(player.getUUID()));
    }

    /** How far a player is with that research behind them. The lab's screen asks too, with what the server has told it. */
    public static Status status(Player player, int age, int built, boolean flown, ResearchSet mask) {
        Price price = price(age);
        ResearchNode key = Ages.key(age);
        Ages.Goals goals = new Ages.Goals(built, WrightsConfig.ageBlocks(age), flown, Ages.found(age, mask),
                Ages.needed(age, WrightsConfig.ageResearchPercent()), key == null || key.done(mask));
        Inventory inventory = player.getInventory();
        return new Status(age, goals, price == null ? 0 : inventory.countItem(price.core()), price == null ? 0 : inventory.countItem(price.metal()),
                price == null ? 0 : price.metalCount(), player.experienceLevel, WrightsConfig.ageLevels(age), FreeWork.of(player));
    }

    /**
     * Opens the next age for this player. Everything is checked again here, whatever their screen showed,
     * and the price is taken in full or not at all.
     */
    public static boolean open(ServerPlayer player) {
        if (player == null || !WrightsConfig.research()) {
            return false;
        }
        Status status = check(player);
        if (status.missing() != Missing.NONE) {
            return false;
        }
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        if (!ledger.advance(player.getUUID())) {
            return false;
        }
        if (!status.free()) {
            Price price = price(status.age());
            take(player.getInventory(), price.core(), 1);
            take(player.getInventory(), price.metal(), price.metalCount());
            player.giveExperienceLevels(-status.levelGoal());
        }
        Research.sync(player);
        player.sendSystemMessage(Component.translatable("message.wrights.age_opened", Component.translatable(Ages.nameKey(status.age() + 1)))
                .withStyle(ChatFormatting.GREEN));
        Players.hear(player, ModSounds.RESEARCH_BREAKTHROUGH.get(), player.getSoundSource(), 0.7F, 1.0F);
        return true;
    }

    private static void take(Inventory inventory, Item item, int count) {
        for (int slot = 0; slot < inventory.getContainerSize() && count > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                count -= inventory.removeItem(slot, Math.min(count, stack.getCount())).getCount();
            }
        }
    }
}
