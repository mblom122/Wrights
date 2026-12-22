package com.wrights.item;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.wrights.WrightsConfig;
import com.wrights.drone.Swarm;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * Upgrades fitted in a wrightport, the placed block and the personal one alike. Energy Upgrades
 * grow the energy store, Wright Bay Upgrades the number of wrights it holds. Each kind has its own
 * slot and stacks in it; research sets how many of a kind the slot takes (levels 1 to 3).
 * <p>
 * A port with no upgrades holds {@link #BASE_BAYS} wrights and a quarter of the configured
 * {@code portEnergy}; each upgrade adds one wright or an eighth of it, so six of each give ten
 * wrights and the full store.
 */
public final class PortUpgrades {
    public enum Kind {
        ENERGY,
        BAYS;

        /** The research that lets a port take more of this kind, level 1 to 3. */
        public ResearchNode node(int level) {
            return switch (this) {
                case ENERGY -> level <= 1 ? ResearchNode.ENERGY_UPGRADE_1 : level == 2 ? ResearchNode.ENERGY_UPGRADE_2 : ResearchNode.ENERGY_UPGRADE_3;
                case BAYS -> level <= 1 ? ResearchNode.BAY_UPGRADE_1 : level == 2 ? ResearchNode.BAY_UPGRADE_2 : ResearchNode.BAY_UPGRADE_3;
            };
        }

        /** Slot index in {@link PortItems}. */
        public int slot() {
            return PortItems.UPGRADES + ordinal();
        }
    }

    public static final int LEVELS = 3;
    /** Upgrades of one kind a port takes at research level 0 to 3. */
    private static final int[] LIMITS = {0, 2, 4, 6};
    /** The most of one kind any port takes. */
    public static final int MAX = LIMITS[LEVELS];
    /** Wrights a port holds with no Wright Bay Upgrade. */
    public static final int BASE_BAYS = 4;
    /** Eighths of the configured store a port has with no Energy Upgrade, and one upgrade adds. */
    private static final int BASE_EIGHTHS = 2;

    private PortUpgrades() {
    }

    /** Upgrades of one kind a port takes once its owner has done research level {@code level}. */
    public static int limit(int level) {
        return LIMITS[Math.max(0, Math.min(LEVELS, level))];
    }

    /** The highest level of this kind the player has researched, 0 when none. */
    public static int level(Player player, Kind kind) {
        int level = 0;
        for (int next = 1; next <= LEVELS; next++) {
            if (!Research.has(player, kind.node(next))) {
                break;
            }
            level = next;
        }
        return level;
    }

    /** How many of this kind the player may fit in one port. */
    public static int limit(Player player, Kind kind) {
        return limit(level(player, kind));
    }

    /** {@link #limit(Player, Kind)} from the research the server sent this client, for tooltips. */
    public static int clientLimit(Kind kind) {
        int level = 0;
        for (int next = 1; next <= LEVELS && Research.knownToClient(kind.node(next)); next++) {
            level = next;
        }
        return limit(level);
    }

    public static Kind kindOf(ItemStack stack) {
        return stack != null && stack.getItem() instanceof PortUpgradeItem upgrade ? upgrade.kind() : null;
    }

    /** Upgrades of this kind in a port's slots. */
    public static int count(NonNullList<ItemStack> items, Kind kind) {
        int slot = kind.slot();
        if (slot >= items.size()) {
            return 0;
        }
        ItemStack stack = items.get(slot);
        return kindOf(stack) == kind ? Math.min(MAX, stack.getCount()) : 0;
    }

    /** Upgrades of this kind fitted in a port item, personal or placed-port. */
    public static int count(ItemStack port, Kind kind) {
        if (port == null || port.isEmpty()) {
            return 0;
        }
        if (!port.has(ModDataComponents.PORT_ITEMS.get())) {
            return legacy(port, kind);
        }
        return count(PortItems.read(port), kind) + legacy(port, kind);
    }

    /** Wrights a port with that many Wright Bay Upgrades holds, within the server-wide limit. */
    public static int bays(int upgrades) {
        return Math.min(Swarm.capacity(), BASE_BAYS + Math.max(0, Math.min(MAX, upgrades)));
    }

    /** Forge Energy a port with that many Energy Upgrades stores: a share of the configured {@code portEnergy}. */
    public static int energy(int upgrades) {
        long full = WrightsConfig.portEnergyCapacity();
        long eighths = BASE_EIGHTHS + Math.max(0, Math.min(MAX, upgrades));
        return (int) Math.max(1_000L, full * eighths / (BASE_EIGHTHS + MAX));
    }

    // ------------------------------------------------------------------ older ports

    /**
     * Wrightports had tiers before they took upgrades. A port still marked with one counts the
     * upgrades its tier stands for until {@link #migrate} puts them in its slots: Mk II as two of
     * each, Mk III as six of each.
     */
    public static int legacy(ItemStack port, Kind kind) {
        Integer tier = port.get(ModDataComponents.PORT_TIER.get());
        return tier == null ? 0 : fromTier(tier, kind, port.getItem() instanceof PersonalWrightportItem);
    }

    /** Upgrades of one kind a port of an old tier is given. A placed Mk I port had six bays, a personal one four. */
    public static int fromTier(int tier, Kind kind, boolean personal) {
        if (tier >= 3) {
            return MAX;
        }
        if (tier == 2) {
            return kind == Kind.BAYS && !personal ? 4 : 2;
        }
        return kind == Kind.BAYS && !personal ? 2 : 0;
    }

    /**
     * Turns an old port item's tier into upgrades in its slots. True when the item changed. An
     * upgrade that does not fit beside what is already in the slot is dropped from the count, never
     * stacked past {@link #MAX}.
     */
    public static boolean migrate(ItemStack port) {
        Integer tier = port == null || port.isEmpty() ? null : port.get(ModDataComponents.PORT_TIER.get());
        if (tier == null) {
            return false;
        }
        boolean personal = port.getItem() instanceof PersonalWrightportItem;
        port.remove(ModDataComponents.PORT_TIER.get());
        NonNullList<ItemStack> items = PortItems.read(port);
        for (Kind kind : Kind.values()) {
            int add = fromTier(tier, kind, personal);
            if (add <= 0) {
                continue;
            }
            int have = count(items, kind);
            items.set(kind.slot(), new ItemStack(PortUpgradeItem.item(kind), Math.min(MAX, have + add)));
        }
        PortItems.write(port, items);
        return true;
    }
}
