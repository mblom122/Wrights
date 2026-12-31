package com.wrights.storage;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import com.wrights.blueprint.BlueprintSessions;
import com.wrights.logistics.ItemAccess;
import com.wrights.schematic.SchematicLibrary;

/**
 * Shared resolve order for wright management and build jobs:
 * player inventory → bound chest → digital extract → autocraft request.
 */
public final class ItemSource {
    private ItemSource() {
    }

    public static DigitalLink linkOf(ServerPlayer player) {
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        DigitalLink live = session.digitalLink();
        if (live != null && live.bound()) {
            return live;
        }
        return SchematicLibrary.get(player.level().getServer()).digital(player.getUUID());
    }

    public static GlobalPos chestOf(ServerPlayer player) {
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        if (session.supplyPos() != null && session.supplyDimension() != null) {
            return GlobalPos.of(session.supplyDimension(), session.supplyPos());
        }
        return SchematicLibrary.get(player.level().getServer()).supply(player.getUUID());
    }

    public static int chestCount(ServerPlayer player, Item item) {
        return chestCount(player, chestOf(player), item);
    }

    public static int chestCount(ServerPlayer player, GlobalPos chest, Item item) {
        ItemAccess container = access(player, chest);
        return container == null ? 0 : stored(container, item);
    }

    public static long digitalCount(ServerPlayer player, Item item) {
        DigitalLink link = linkOf(player);
        ServerLevel level = DigitalNetworks.levelOf(player, link == null ? null : link.pos());
        if (level == null) {
            return 0L;
        }
        return DigitalNetworks.count(level, link, item);
    }

    static int shortfall(int count, int inventory, int chest) {
        return Math.max(0, Math.max(0, count - inventory) - chest);
    }

    public static long jobSupplyCount(ServerPlayer player, ServerLevel level, ItemAccess chest, DigitalLink link, Item item) {
        long total = chest == null ? 0L : chest.count(item);
        return DigitalNetworks.addStock(total, DigitalNetworks.count(level, link, item));
    }

    private static int stored(ItemAccess chest, Item item) {
        return (int) Math.min(Integer.MAX_VALUE, chest.count(item));
    }

    /** The player's bound chest, when they may still open it. */
    public static ItemAccess access(ServerPlayer player, GlobalPos chest) {
        if (chest == null) {
            return null;
        }
        ServerLevel level = player.level().getServer().getLevel(chest.dimension());
        if (level == null || !level.mayInteract(player, chest.pos())) {
            return null;
        }
        return ItemAccess.at(level, chest.pos());
    }
}
