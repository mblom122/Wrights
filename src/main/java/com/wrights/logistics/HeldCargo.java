package com.wrights.logistics;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import com.wrights.block.WrightportBlockEntity;

/**
 * What a wright carried and no chest would take waits at its port: in the ledger, never on the ground. While an
 * item waits there, its net starts no other haul of that item, so it cannot pile up; the planner carries it out
 * first when a chest takes it; the owner gets it when they stand by the port and have room, or take it from the
 * Storage page; and it falls where the port stood only when the port itself is taken away, as a chest's contents do.
 */
public final class HeldCargo {
    /**
     * A port that holds this many stacks starts no new haul at all until some of it is gone. What is already in
     * the air may still come in on top, so the most a port ever holds is this and one load for each of its wrights.
     */
    public static final int BOUND_STACKS = 27;
    /** How near its port the owner stands to be handed what waits there. */
    public static final double REACH = 3.0D;
    private static final int OFFER_EVERY = 20;
    private static final UUID NOBODY = new UUID(0L, 0L);

    private HeldCargo() {
    }

    /** True when this haul fetches what waits at its own port. */
    public static boolean from(HaulTrip trip) {
        return trip.source().equals(trip.port());
    }

    /** The port as the place a haul fetches from. It is never kept in the ledger. */
    static ChestTag tag(GlobalPos port, @Nullable UUID owner) {
        return new ChestTag(port, null, owner == null ? NOBODY : owner, port, ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
    }

    public static boolean full(StorageLedger ledger, GlobalPos port) {
        return ledger.heldStacks(port) >= BOUND_STACKS;
    }

    /**
     * Gives the player what waits at the port, as far as their inventory has room. The rest stays where it is.
     *
     * @return how many items the player got
     */
    public static int give(StorageLedger ledger, GlobalPos port, ServerPlayer player) {
        int given = 0;
        for (ItemStack stack : ledger.takeAllHeld(port)) {
            while (!stack.isEmpty()) {
                ItemStack part = stack.split(stack.getMaxStackSize());
                int before = part.getCount();
                player.getInventory().add(part);
                given += before - part.getCount();
                if (!part.isEmpty()) {
                    // No more room for this kind: it and the rest of it stay at the port.
                    ledger.hold(port, part);
                    ledger.hold(port, stack);
                }
            }
        }
        if (given > 0) {
            HaulPlanner.wake(NetKey.placed(port));
        }
        return given;
    }

    /** Hands each owner who stands by their port what waits there. Called once a tick; it looks once a second. */
    public static void tick(MinecraftServer server) {
        StorageLedger ledger = StorageLedger.get(server);
        if (ledger.heldPorts().isEmpty() || server.getTickCount() % OFFER_EVERY != 0) {
            return;
        }
        for (GlobalPos port : List.copyOf(ledger.heldPorts())) {
            ServerLevel level = server.getLevel(port.dimension());
            if (level == null || !level.isLoaded(port.pos()) || !(level.getBlockEntity(port.pos()) instanceof WrightportBlockEntity home) || home.owner() == null) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(home.owner());
            if (near(owner, level, port.pos())) {
                give(ledger, port, owner);
            }
        }
    }

    public static boolean near(@Nullable ServerPlayer player, ServerLevel level, BlockPos port) {
        return player != null && player.level() == level && !player.isSpectator() && player.isAlive()
                && player.distanceToSqr(Vec3.atCenterOf(port)) <= REACH * REACH;
    }

    /** The port is taken away: what waited at it falls where it stood, as what lies in a broken chest does. */
    public static void spill(ServerLevel level, BlockPos pos) {
        StorageLedger ledger = StorageLedger.get(level.getServer());
        for (ItemStack stack : ledger.takeAllHeld(GlobalPos.of(level.dimension(), pos))) {
            while (!stack.isEmpty()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack.split(stack.getMaxStackSize()));
            }
        }
    }
}
