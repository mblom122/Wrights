package com.wrights.logistics;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.network.OwnedPayloads;
import com.wrights.storage.ItemSource;

/**
 * Everything a player has stored: their chests with rules, the chest they bound and their digital storage, each thing
 * counted once. The lists to pick an item from are put in order by it. The chests are not opened for this: what they
 * held when they were last looked at is near enough for an order.
 */
public final class OwnedCounts {
    /** One player is not answered from a new count more often than this. */
    static final int FRESH_TICKS = 20;
    private static final Map<UUID, Count> COUNTS = new HashMap<>();

    private record Count(long at, List<StorageBoard.Total> totals) {
    }

    private OwnedCounts() {
    }

    static void reset() {
        COUNTS.clear();
    }

    static void forget(ServerPlayer player) {
        COUNTS.remove(player.getUUID());
    }

    /** Answers a list that was opened. */
    public static void ask(ServerPlayer player) {
        long now = player.level().getServer().overworld().getGameTime();
        Count count = COUNTS.get(player.getUUID());
        if (count == null || now < count.at() || now - count.at() >= FRESH_TICKS) {
            count = new Count(now, count(player));
            COUNTS.put(player.getUUID(), count);
        }
        PacketDistributor.sendToPlayer(player, new OwnedPayloads.Stored(count.totals()));
    }

    /** What the player has stored now, the most first. Not what they carry. */
    public static List<StorageBoard.Total> count(ServerPlayer player) {
        DigitalItems.Held digital = DigitalItems.held(player);
        Map<ResourceLocation, Long> counts = new LinkedHashMap<>();
        digital.totals().forEach(total -> counts.merge(total.item(), total.count(), Long::sum));
        StorageLedger ledger = StorageLedger.get(player.level().getServer());
        List<ChestTag> mine = ledger.ownedBy(player.getUUID());
        for (ChestTag chest : mine) {
            if (!digital.inside().contains(chest.pos())) {
                StorageIndex.of(chest.pos()).counts().forEach((item, many) -> counts.merge(BuiltInRegistries.ITEM.getKey(item), (long) many, Long::sum));
            }
        }
        bound(player, mine, counts);
        return StorageBoard.totals(counts);
    }

    /** The chest the player bound, when it has no rules of its own, for then it is counted already. */
    private static void bound(ServerPlayer player, List<ChestTag> mine, Map<ResourceLocation, Long> counts) {
        GlobalPos at = ItemSource.chestOf(player);
        ServerLevel level = at == null ? null : player.level().getServer().getLevel(at.dimension());
        // A list that opens does not load a chest far off.
        if (level == null || !level.isLoaded(at.pos()) || mine.stream().anyMatch(chest -> chest.pos().equals(at)
                || chest.pos().dimension().equals(at.dimension()) && at.pos().equals(chest.other()))
                || DigitalItems.reaches(player, at)) {
            return;
        }
        ItemAccess access = ItemSource.access(player, at);
        for (int slot = 0; access != null && slot < access.slots(); slot++) {
            ItemStack stack = access.stack(slot);
            if (!stack.isEmpty()) {
                counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), (long) stack.getCount(), Long::sum);
            }
        }
    }
}
