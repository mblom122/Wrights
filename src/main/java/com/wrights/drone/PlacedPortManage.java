package com.wrights.drone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;
import com.wrights.util.Messages;

/**
 * Manage a placed wrightport from the controller, without standing at the block.
 * Only the player who placed it can see or change it.
 */
public final class PlacedPortManage {
    private PlacedPortManage() {
    }

    public static void sync(ServerPlayer player) {
        if (player.level().getServer() == null) {
            return;
        }
        WrightLedger ledger = WrightLedger.get(player.level().getServer());
        // Chunk load, port changes and removal maintain the ledger for all players.
        var owned = ledger.listed(player.getUUID());
        var ports = new java.util.ArrayList<BlueprintPayloads.PlacedPort>(Math.min(owned.size(), 512));
        for (int i = 0; i < owned.size() && ports.size() < 512; i++) {
            WrightLedger.Placed placed = owned.get(i);
            ports.add(new BlueprintPayloads.PlacedPort(placed.dimension(), placed.pos(), placed.units(), placed.unowned(), placed.name()));
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.PlacedPorts(ports));
    }

    /** Tells the player where all their placed ports are and how they do. What is not loaded stays so. */
    public static void map(ServerPlayer player) {
        if (player.level().getServer() == null) {
            return;
        }
        var ports = WrightLedger.get(player.level().getServer()).listed(player.getUUID()).stream().limit(com.wrights.network.PortPayloads.MOST).map(placed -> {
            WrightportBlockEntity port = loaded(player.level().getServer(), placed);
            return port == null
                    ? new com.wrights.network.PortPayloads.Spot(placed.dimension(), placed.pos(), placed.name(), placed.units(), placed.bays(), placed.joins(), false, 0, 0)
                    : new com.wrights.network.PortPayloads.Spot(placed.dimension(), placed.pos(), placed.name(), placed.units(), placed.bays(), placed.joins(), true, port.energyStored(), port.energyCapacity());
        }).toList();
        PacketDistributor.sendToPlayer(player, new com.wrights.network.PortPayloads.PortMap(ports));
    }

    @javax.annotation.Nullable
    private static WrightportBlockEntity loaded(net.minecraft.server.MinecraftServer server, WrightLedger.Placed placed) {
        ResourceLocation id = ResourceLocation.tryParse(placed.dimension());
        ServerLevel level = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        var chunk = level == null ? null : level.getChunkSource().getChunkNow(net.minecraft.core.SectionPos.blockToSectionCoord(placed.pos().getX()),
                net.minecraft.core.SectionPos.blockToSectionCoord(placed.pos().getZ()));
        return chunk != null && chunk.getBlockEntity(placed.pos()) instanceof WrightportBlockEntity port ? port : null;
    }

    /**
     * That port of the player's when its screen can be open from afar, or null. It has to be in the part of the world the player's
     * game has, as the screen shows the block there. This never loads a chunk.
     */
    @javax.annotation.Nullable
    public static WrightportBlockEntity inSight(ServerPlayer player, BlockPos pos) {
        return player.getChunkTrackingView().contains(Chunks.at(pos)) ? PortMoves.port(Players.level(player), player.getUUID(), pos) : null;
    }

    /** Opens the screen of that port of the player's from afar, or says why not. */
    public static void open(ServerPlayer player, BlockPos pos) {
        if (!com.wrights.WrightsConfig.allowManage() || player.isSpectator()) {
            return;
        }
        WrightportBlockEntity port = inSight(player, pos);
        if (port == null) {
            Messages.actionBar(player, player.getChunkTrackingView().contains(Chunks.at(pos)) ? "message.wrights.placed_missing" : "menu.wrights.port_map_open_far");
            sync(player);
            return;
        }
        player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, who) -> port.createMenu(id, inventory, who) instanceof com.wrights.menu.WrightportMenu menu ? menu.fromAfar(port) : null, port.title()),
                buffer -> buffer.writeBlockPos(pos));
    }

    /** Lets that port work with the player's other ports, or not. */
    public static void join(ServerPlayer player, String dimension, BlockPos pos, boolean joins) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port != null) {
            port.setJoins(joins);
        }
        map(player);
    }

    public static void swarm(ServerPlayer player, String dimension, BlockPos pos) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            sendSwarm(player, dimension, pos, true, Swarm.EMPTY);
            sync(player);
            return;
        }
        sendSwarm(player, dimension, pos, false, port.swarm());
    }

    /** What is in that port of the player's, or null when it is gone or someone else's. */
    @javax.annotation.Nullable
    static Swarm owned(ServerPlayer player, String dimension, BlockPos pos) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        return port == null ? null : port.swarm();
    }

    public static void edit(ServerPlayer player, String dimension, BlockPos pos, int action, int unit) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            sendSwarm(player, dimension, pos, true, Swarm.EMPTY);
            sync(player);
            return;
        }
        if (port.owner() == null) {
            port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        }
        if (action == HangarOps.SEND) {
            AssemblyTransfers.sendBay(player, CraftDeliveries.Hangar.placed(port.owner(), port.getLevel().dimension(), pos), unit);
            sendSwarm(player, dimension, pos, false, port.swarm());
            sync(player);
            return;
        }
        CraftDeliveries.push(CraftDeliveries.Hangar.placed(port.owner(), port.getLevel().dimension(), pos));
        Swarm next;
        try {
            next = HangarOps.edit(player, port.swarm(), action, unit);
        } finally {
            CraftDeliveries.pop();
        }
        port.setSwarm(next);
        sendSwarm(player, dimension, pos, false, next);
        sync(player);
    }

    public static void batch(ServerPlayer player, String dimension, BlockPos pos, int action, int value, int[] units) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            sendSwarm(player, dimension, pos, true, Swarm.EMPTY);
            sync(player);
            return;
        }
        if (port.owner() == null) {
            port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        }
        Swarm swarm = port.swarm();
        int[] home = HangarOps.isAdd(action) ? units : HangarOps.homeUnits(player, swarm, units);
        if (!HangarOps.isAdd(action) && units != null && units.length > 0 && home.length == 0) {
            Messages.actionBar(player, 0xFFFF5555, "message.wrights.wright_away");
            return;
        }
        CraftDeliveries.push(CraftDeliveries.Hangar.placed(port.owner(), port.getLevel().dimension(), pos));
        Swarm next;
        try {
            next = HangarOps.applyBatch(player, swarm, action, value, home);
        } finally {
            CraftDeliveries.pop();
        }
        if (next == swarm) {
            return;
        }
        port.setSwarm(next);
        sendSwarm(player, dimension, pos, false, next);
        sync(player);
    }

    public static void renameUnit(ServerPlayer player, String dimension, BlockPos pos, int unit, String name) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            sync(player);
            return;
        }
        if (port.owner() == null) {
            port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        }
        Swarm next = HangarOps.rename(player, port.swarm(), unit, name);
        if (next == port.swarm()) {
            return;
        }
        port.setSwarm(next);
        sendSwarm(player, dimension, pos, false, next);
        sync(player);
    }

    /** Any other change to the wrights in that port. */
    static void change(ServerPlayer player, String dimension, BlockPos pos, java.util.function.UnaryOperator<Swarm> change) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            sync(player);
            return;
        }
        Swarm swarm = port.swarm();
        Swarm next = change.apply(swarm);
        if (next == swarm) {
            return;
        }
        port.setSwarm(next);
        sendSwarm(player, dimension, pos, false, next);
        sync(player);
    }

    public static void rename(ServerPlayer player, String dimension, BlockPos pos, String name) {
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            sync(player);
            return;
        }
        if (port.owner() == null) {
            port.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
        }
        port.setLabel(name);
        sync(player);
        com.wrights.network.BlueprintNetwork.syncJobs(player);
    }

    public static void visit(ServerPlayer player, String dimension, BlockPos pos) {
        if (!player.getAbilities().instabuild || player.isSpectator()) {
            Messages.actionBar(player, "message.wrights.visit_survival");
            return;
        }
        ServerLevel level = level(player, dimension, pos);
        if (level == null) {
            Messages.actionBar(player, "message.wrights.visit_blocked");
            return;
        }
        WrightportBlockEntity port = ownedPort(player, dimension, pos);
        if (port == null) {
            Messages.actionBar(player, "message.wrights.placed_missing");
            sync(player);
            return;
        }
        BlockPos spot = standNear(level, pos);
        if (spot == null) {
            Messages.actionBar(player, "message.wrights.visit_blocked");
            return;
        }
        Players.teleport(player, level, spot.getX() + 0.5D, spot.getY(), spot.getZ() + 0.5D, player.getYRot(), player.getXRot());
        Messages.actionBar(player, "message.wrights.visited", spot.getX(), spot.getY(), spot.getZ());
    }

    private static void sendSwarm(ServerPlayer player, String dimension, BlockPos pos, boolean missing, Swarm swarm) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.PlacedSwarm(dimension, pos, missing, swarm));
    }

    private static WrightportBlockEntity ownedPort(ServerPlayer player, String dimension, BlockPos pos) {
        ServerLevel level = level(player, dimension, pos);
        if (level == null || player.level().getServer() == null) {
            return null;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (!(entity instanceof WrightportBlockEntity port)) {
            WrightLedger.get(player.level().getServer()).forget(level.dimension(), pos);
            return null;
        }
        if (port.owner() == null || !port.owner().equals(player.getUUID())) {
            return null;
        }
        return port;
    }

    private static ServerLevel level(ServerPlayer player, String dimension, BlockPos pos) {
        if (player.level().getServer() == null || pos == null || dimension == null || dimension.isEmpty()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        if (id == null) {
            return null;
        }
        ServerLevel level = player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, id));
        if (level == null) {
            return null;
        }
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return null;
        }
        // Remote management may load a known owned port, never an unrecognized chunk.
        if (!level.isLoaded(pos) && !WrightLedger.get(player.level().getServer()).ownedBy(id.toString(), pos, player.getUUID())) {
            return null;
        }
        return level;
    }

    private static BlockPos standNear(ServerLevel level, BlockPos port) {
        BlockPos[] tries = {
                port.above(2),
                port.north(), port.south(), port.east(), port.west(),
                port.north().above(), port.south().above(), port.east().above(), port.west().above()
        };
        for (BlockPos spot : tries) {
            if (level.isLoaded(spot) && com.wrights.job.JobManager.openStand(level, spot)) {
                return spot;
            }
        }
        return null;
    }
}
