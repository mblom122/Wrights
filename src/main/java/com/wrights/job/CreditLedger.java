package com.wrights.job;

import com.wrights.platform.Nbt;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every player's job credits, kept with the world. A pool is refilled when it is looked at, for
 * the server time that has passed since, so it also refills while its owner is offline.
 */
public final class CreditLedger extends SavedData {
    public static final String DATA_ID = "wrights_credits";
    public static final SavedData.Factory<CreditLedger> FACTORY = new SavedData.Factory<>(
            CreditLedger::new,
            CreditLedger::load,
            null);

    /** One pool, in hundredths of a credit, and the server time it was last refilled at. */
    private static final class Account {
        private long amount;
        private long carry;
        private long stamp;
    }

    private final Map<UUID, Account> accounts = new HashMap<>();

    public static CreditLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static CreditLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        CreditLedger ledger = new CreditLedger();
        ListTag list = Nbt.getList(tag, "players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = Nbt.getCompound(list, i);
            if (!Nbt.hasUUID(entry, "id")) {
                continue;
            }
            Account account = new Account();
            account.amount = Math.max(0L, Nbt.getLong(entry, "amount"));
            account.carry = Math.max(0L, Nbt.getLong(entry, "carry"));
            account.stamp = Nbt.getLong(entry, "stamp");
            ledger.accounts.put(Nbt.getUUID(entry, "id"), account);
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Account> entry : accounts.entrySet()) {
            CompoundTag saved = new CompoundTag();
            Nbt.putUUID(saved, "id", entry.getKey());
            saved.putLong("amount", entry.getValue().amount);
            saved.putLong("carry", entry.getValue().carry);
            saved.putLong("stamp", entry.getValue().stamp);
            list.add(saved);
        }
        tag.put("players", list);
        return tag;
    }

    /**
     * Hundredths of a credit this player has right now. A player seen for the first time starts
     * with a full pool.
     *
     * @param now         server time in ticks
     * @param pool        hundredths in a full pool
     * @param periodTicks ticks an empty pool takes to refill
     */
    public long amount(UUID player, long now, long pool, long periodTicks) {
        return player == null ? 0L : settle(player, now, pool, periodTicks).amount;
    }

    /** Takes that many hundredths out of the pool, down to empty, and returns what is left. */
    public long spend(UUID player, long cost, long now, long pool, long periodTicks) {
        if (player == null) {
            return 0L;
        }
        Account account = settle(player, now, pool, periodTicks);
        if (cost > 0L && account.amount > 0L) {
            account.amount = CreditMath.spend(account.amount, cost);
            setDirty();
        }
        return account.amount;
    }

    private Account settle(UUID player, long now, long pool, long periodTicks) {
        Account account = accounts.get(player);
        if (account == null) {
            account = new Account();
            account.amount = Math.max(0L, pool);
            account.stamp = now;
            accounts.put(player, account);
            setDirty();
            return account;
        }
        long elapsed = now - account.stamp;
        boolean full = account.amount >= pool;
        if (elapsed != 0L) {
            // Time that ran backwards (a restored world) refills nothing and is not counted again later.
            CreditMath.Refilled refilled = CreditMath.refill(account.amount, account.carry, Math.max(0L, elapsed), pool, periodTicks);
            account.amount = refilled.amount();
            account.carry = refilled.carry();
            account.stamp = now;
            if (!full) {
                setDirty();
            }
        } else if (account.amount > pool) {
            // The server made the pool smaller.
            account.amount = Math.max(0L, pool);
            account.carry = 0L;
            setDirty();
        }
        return account;
    }
}
