package com.wrights.logistics;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.storage.ItemSource;

/**
 * The digital storage network of a placed port's owner, when the owner lets hauling use it. Wrights fly to the
 * network block the owner bound, and put in and take out there. Nothing is counted or kept here: every answer is
 * asked of the network at that moment, and what it does not take stays with the wright.
 */
public final class DigitalStore {
    /** How many of an item the network is asked about at a time. More than any wright carries. */
    private static final int PROBE = 1024;

    private DigitalStore() {
    }

    /** A network that hauls can use right now. */
    public record Spot(GlobalPos port, DigitalLink link, DigitalMember member, ServerPlayer actor, ServerLevel level) {
        /** Where the wrights fly to: the bound network block. */
        public GlobalPos pos() {
            return link.pos();
        }

        /** The network as the chest it stands in for. It is never kept in the ledger. */
        public ChestTag tag() {
            return new ChestTag(link.pos(), null, actor.getUUID(), port, ChestRole.STORAGE, member.filter(), member.priority(), "", false);
        }

        /** How many of the item the network holds. */
        public long count(Item item) {
            return DigitalNetworks.count(level, link, item);
        }

        /** How many of the item the network would take now, asked without putting anything in. */
        public long room(Item item) {
            return DigitalNetworks.insertable(actor, level, link, new ItemStack(item).copyWithCount(PROBE));
        }

        /** Takes up to {@code count} out. What comes back is out of the network and must be kept. */
        public List<ItemStack> take(Item item, int count) {
            return DigitalNetworks.extractStacks(actor, level, link, item, count);
        }

        /** Puts the stack in as far as the network takes it, and shrinks it by that much. */
        public void put(ItemStack stack) {
            long stored = DigitalNetworks.insert(actor, level, link, stack.copy());
            stack.shrink((int) Math.clamp(stored, 0L, stack.getCount()));
        }
    }

    /** The network {@code owner} bound with the controller, switched on for hauling or not. */
    public static DigitalLink link(MinecraftServer server, @Nullable UUID owner) {
        if (owner == null) {
            return DigitalLink.NONE;
        }
        ServerPlayer online = server.getPlayerList().getPlayer(owner);
        DigitalLink link = online != null ? ItemSource.linkOf(online) : SchematicLibrary.get(server).digital(owner);
        return link == null ? DigitalLink.NONE : link;
    }

    /** True when wrights of this level can reach the bound block and its network answers. */
    public static boolean reachable(ServerLevel level, DigitalLink link) {
        return link.bound() && link.pos().dimension().equals(level.dimension()) && level.isLoaded(link.pos().pos())
                && level.isPositionEntityTicking(link.pos().pos()) && DigitalNetworks.online(level, link);
    }

    /** The network of the port at {@code port}, or null when it is off, unbound, out of reach or not answering. */
    @Nullable
    public static Spot of(MinecraftServer server, StorageLedger ledger, ServerLevel level, @Nullable GlobalPos port) {
        if (port == null || !port.dimension().equals(level.dimension())) {
            return null;
        }
        DigitalMember member = ledger.digital(port);
        if (!member.on() || !level.isLoaded(port.pos()) || !(level.getBlockEntity(port.pos()) instanceof WrightportBlockEntity home)
                || !member.onFor(home.owner())) {
            return null;
        }
        DigitalLink link = link(server, home.owner());
        if (!reachable(level, link)) {
            return null;
        }
        return new Spot(port, link, member, actor(server, level, home), level);
    }

    /** {@link #of} when {@code pos} is the block that network is bound at, else null. */
    @Nullable
    public static Spot at(MinecraftServer server, StorageLedger ledger, ServerLevel level, GlobalPos port, GlobalPos pos) {
        Spot spot = ledger.tag(pos) != null ? null : of(server, ledger, level, port);
        return spot != null && spot.pos().equals(pos) ? spot : null;
    }

    /** The owner when they are here, else someone who stands in for them, so the network is used in their name while they are away. */
    private static ServerPlayer actor(MinecraftServer server, ServerLevel level, WrightportBlockEntity home) {
        ServerPlayer online = server.getPlayerList().getPlayer(home.owner());
        if (online != null) {
            return online;
        }
        String name = home.ownerName().isBlank() ? "[Wrights]" : home.ownerName();
        return FakePlayerFactory.get(level, new GameProfile(home.owner(), name));
    }
}
