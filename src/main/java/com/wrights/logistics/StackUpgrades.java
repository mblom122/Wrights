package com.wrights.logistics;

import com.wrights.research.ResearchNode;

/**
 * The Stack Upgrades of the mod's own chests. One goes into a chest, and every slot of that chest then holds
 * several stacks of one kind of item: 2, 4, 8 or 16 of them. All the numbers are here. No game classes, so they
 * can be tested on their own.
 */
public final class StackUpgrades {
    /** The tiers, I to IV. */
    public static final int TIERS = 4;

    private StackUpgrades() {
    }

    /** How many stacks a slot holds with the upgrade of a tier in the chest; one without an upgrade. */
    public static int stacks(int tier) {
        return tier <= 0 ? 1 : 1 << Math.min(tier, TIERS);
    }

    /** The project that lets a player make and use the upgrade of a tier, or null for no tier. */
    public static ResearchNode node(int tier) {
        return switch (tier) {
            case 1 -> ResearchNode.STACK_UPGRADE_1;
            case 2 -> ResearchNode.STACK_UPGRADE_2;
            case 3 -> ResearchNode.STACK_UPGRADE_3;
            case 4 -> ResearchNode.STACK_UPGRADE_4;
            default -> null;
        };
    }

    /** The most of one kind a slot holds: the item's own stack size times the stacks of the chest. */
    public static int limit(int stackSize, int stacks) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(1, stackSize) * Math.max(1, stacks));
    }

    /**
     * A count as it is written on a slot: the number itself below a thousand, and from there in thousands with one
     * decimal while that fits in four signs, as 1.0k, 9.9k, 10k and 55k. Never rounded up, so a slot never shows
     * more than it holds.
     */
    public static String text(int count) {
        if (count < 1000) {
            return Integer.toString(Math.max(0, count));
        }
        if (count < 10_000) {
            int tenths = count / 100;
            return tenths / 10 + "." + tenths % 10 + "k";
        }
        if (count < 1_000_000) {
            return count / 1000 + "k";
        }
        int tenths = count / 100_000;
        return tenths < 100 ? tenths / 10 + "." + tenths % 10 + "M" : count / 1_000_000 + "M";
    }
}
