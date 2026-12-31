package com.wrights.drone;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.util.Messages;

/** The hangar that is being edited, and putting wrights in one from afar. Also tells a player what their network will make. */
public final class CraftDeliveries {
    private static final ThreadLocal<Hangar> ACTIVE = new ThreadLocal<>();

    private CraftDeliveries() {
    }

    public static void reset() {
        ACTIVE.remove();
    }

    public static void push(Hangar hangar) {
        ACTIVE.set(hangar);
    }

    public static void pop() {
        ACTIVE.remove();
    }

    /** Hangar currently being edited from Manage (personal or placed). */
    @Nullable
    public static Hangar active() {
        return ACTIVE.get();
    }

    /** The network accepted a plan. {@code planned} may be less than {@code requested}. */
    public static void accepted(ServerPlayer player, Item item, long planned, long requested) {
        if (player == null || planned <= 0L) {
            return;
        }
        ItemStack named = new ItemStack(item);
        if (planned < requested) {
            Messages.actionBar(player, "message.wrights.digital_craft_partial", planned, requested, named.getHoverName());
        } else {
            Messages.actionBar(player, "message.wrights.digital_crafted", planned, named.getHoverName());
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DigitalUse(List.of(
                new BlueprintPayloads.DigitalUseLine(Item.getId(item), 0, (int) Math.min(Integer.MAX_VALUE, planned)))));
    }

    /** What is in that port now, or null when it is gone, not loaded or someone else's. */
    @Nullable
    static Swarm swarmAt(ServerPlayer player, Hangar hangar) {
        if (hangar.placed()) {
            WrightportBlockEntity port = portAt(player, hangar);
            return port == null ? null : port.swarm();
        }
        ItemStack stack = WrightportPlaces.stack(player, hangar.kind, hangar.index);
        return stack.getItem() instanceof PersonalWrightportItem ? Swarm.from(stack) : null;
    }

    @Nullable
    private static WrightportBlockEntity portAt(ServerPlayer player, Hangar hangar) {
        ServerLevel level = player.level().getServer().getLevel(hangar.dimension);
        return level != null && level.isLoaded(hangar.pos) && level.getBlockEntity(hangar.pos) instanceof WrightportBlockEntity port
                && java.util.Objects.equals(hangar.owner, port.owner()) ? port : null;
    }

    /** Puts a wright in the port with all it carries, and with the id it had unless one there has it. False when there is no room. */
    static boolean dockAt(ServerPlayer player, Hangar hangar, ItemStack wright, UUID id) {
        Swarm swarm = swarmAt(player, hangar);
        if (swarm == null || room(player, hangar.owner, swarm) <= 0) {
            return false;
        }
        write(player, hangar, swarm.addWright(wright, id));
        return true;
    }

    /** Changes what is in a port that {@link #swarmAt} found. */
    static void write(ServerPlayer player, Hangar hangar, Swarm swarm) {
        if (hangar.placed()) {
            WrightportBlockEntity port = portAt(player, hangar);
            if (port != null) {
                port.setSwarm(swarm);
                PlacedPortManage.swarm(player, Ids.of(hangar.dimension).toString(), hangar.pos);
            }
        } else {
            WrightportPlaces.write(player, hangar.kind, hangar.index, swarm);
            ManageLock.hold(player, hangar.kind, hangar.index);
        }
    }

    private static int room(ServerPlayer player, UUID owner, Swarm swarm) {
        int portRoom = swarm.room();
        if (portRoom <= 0) {
            return 0;
        }
        int capRoom = WrightLedger.room(Players.level(player).getServer(), owner);
        if (capRoom <= 0) {
            return 0;
        }
        return Math.min(portRoom, capRoom);
    }

    public record Hangar(UUID owner, int kind, int index, ResourceKey<Level> dimension, BlockPos pos) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Hangar> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeUUID(value.owner);
                    buf.writeBoolean(value.placed());
                    if (value.placed()) {
                        buf.writeResourceKey(value.dimension);
                        buf.writeBlockPos(value.pos);
                    } else {
                        buf.writeVarInt(value.kind);
                        buf.writeVarInt(value.index);
                    }
                },
                buf -> {
                    UUID owner = buf.readUUID();
                    return buf.readBoolean() ? placed(owner, buf.readResourceKey(Registries.DIMENSION), buf.readBlockPos())
                            : personal(owner, buf.readVarInt(), buf.readVarInt());
                });

        /** The same port, as that player's. */
        public Hangar of(UUID player) {
            return new Hangar(player, kind, index, dimension, pos);
        }

        public static Hangar personal(UUID owner, int kind, int index) {
            return new Hangar(owner, kind, index, null, null);
        }

        public static Hangar placed(UUID owner, ResourceKey<Level> dimension, BlockPos pos) {
            return new Hangar(owner, -1, -1, dimension, pos);
        }

        public boolean placed() {
            return pos != null && dimension != null;
        }
    }

}
