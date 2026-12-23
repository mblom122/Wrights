package com.wrights.drone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.WrightportBlockItem;

/**
 * Wrights a player has stored. Personal ports are counted from what they carry.
 * Placed ports are remembered here so a port in an unloaded chunk still counts.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class WrightLedger extends SavedData {
    public static final String DATA_ID = "wrights_ports";
    public static final SavedData.Factory<WrightLedger> FACTORY = new SavedData.Factory<>(
            WrightLedger::new,
            WrightLedger::load,
            null);

    // Reconcile only the chunk that loaded, regardless of how many ports exist elsewhere.
    private final Map<PortChunk, Map<Long, Port>> ports = new HashMap<>();

    private record PortChunk(String dimension, int x, int z) {
        static PortChunk at(String dimension, BlockPos pos) {
            return new PortChunk(dimension, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        }
    }

    private Port put(String dimension, BlockPos pos, Port value) {
        return ports.computeIfAbsent(PortChunk.at(dimension, pos), ignored -> new HashMap<>()).put(pos.asLong(), value);
    }

    private Port get(String dimension, BlockPos pos) {
        Map<Long, Port> chunk = ports.get(PortChunk.at(dimension, pos));
        return chunk == null ? null : chunk.get(pos.asLong());
    }

    boolean ownedBy(String dimension, BlockPos pos, UUID owner) {
        Port port = get(dimension, pos);
        return port != null && owner != null && owner.equals(port.owner);
    }

    public static WrightLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_ID);
    }

    public static WrightLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        WrightLedger ledger = new WrightLedger();
        ListTag list = tag.getList("ports", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            BlockPos pos = NbtUtils.readBlockPos(entry, "pos").orElse(null);
            ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("dim"));
            if (pos == null || dimension == null) {
                continue;
            }
            UUID owner = entry.hasUUID("owner") ? entry.getUUID("owner") : null;
            String name = entry.contains("name") ? WrightportBlockEntity.cleanLabel(entry.getString("name")) : "";
            ledger.put(dimension.toString(), pos, new Port(owner, Math.max(0, entry.getInt("units")), name));
        }
        return ledger;
    }

    /** How many more wrights this player may store. */
    public static int room(MinecraftServer server, UUID owner) {
        if (server == null || owner == null) {
            return 0;
        }
        long owned = get(server).blockUnits(owner);
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) {
            owned += carried(player);
        }
        return (int) Math.max(0L, WrightsConfig.maxWrightsOwned() - owned);
    }

    public void remember(@javax.annotation.Nullable UUID owner, ResourceKey<Level> dimension, BlockPos pos, int units, String name) {
        if (dimension == null || pos == null) {
            return;
        }
        Port next = new Port(owner, Math.max(0, units), name == null ? "" : name);
        Port previous = put(dimension.location().toString(), pos, next);
        if (!next.equals(previous)) {
            setDirty();
        }
    }

    public void forget(ResourceKey<Level> dimension, BlockPos pos) {
        if (dimension == null || pos == null) {
            return;
        }
        PortChunk key = PortChunk.at(dimension.location().toString(), pos);
        Map<Long, Port> chunk = ports.get(key);
        if (chunk != null && chunk.remove(pos.asLong()) != null) {
            if (chunk.isEmpty()) {
                ports.remove(key);
            }
            setDirty();
        }
    }

    /** Ports this player placed. Unowned and other players' ports stay out of the list. */
    public List<Placed> listed(UUID owner) {
        List<Placed> list = new ArrayList<>();
        if (owner == null) {
            return list;
        }
        ports.forEach((chunk, entries) -> entries.forEach((pos, port) -> {
            if (owner.equals(port.owner)) {
                list.add(new Placed(chunk.dimension, BlockPos.of(pos), port.units, false, port.name));
            }
        }));
        list.sort((a, b) -> {
            int dim = a.dimension.compareTo(b.dimension);
            if (dim != 0) {
                return dim;
            }
            int y = Integer.compare(a.pos.getY(), b.pos.getY());
            if (y != 0) {
                return y;
            }
            int x = Integer.compare(a.pos.getX(), b.pos.getX());
            return x != 0 ? x : Integer.compare(a.pos.getZ(), b.pos.getZ());
        });
        return list;
    }

    public int blockUnits(UUID owner) {
        long count = 0;
        for (Map<Long, Port> chunk : ports.values()) {
            for (Port port : chunk.values()) {
                if (owner.equals(port.owner)) {
                    count += port.units;
                }
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, count);
    }

    /** Replace just the loaded chunk's records. Unloaded chunks still count towards the cap. */
    public void reconcile(ResourceKey<Level> dimension, LevelChunk chunk) {
        var key = new PortChunk(dimension.location().toString(), chunk.getPos().x, chunk.getPos().z);
        Map<Long, Port> live = null;
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof WrightportBlockEntity port && !port.isRemoved()) {
                if (live == null) {
                    live = new HashMap<>();
                }
                live.put(entity.getBlockPos().asLong(), new Port(port.owner(), port.swarm().units().size(), port.label()));
            }
        }
        if (live == null) {
            if (ports.remove(key) != null) {
                setDirty();
            }
        } else if (!live.equals(ports.put(key, live))) {
            setDirty();
        }
    }

    private static int carried(ServerPlayer player) {
        int count = 0;
        for (WrightportPlaces.Spot spot : WrightportPlaces.list(player)) {
            count += Swarm.from(WrightportPlaces.stack(player, spot.kind(), spot.index())).units().size();
        }
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.getItem() instanceof WrightportBlockItem) {
                count += Swarm.from(stack).units().size() * stack.getCount();
            }
        }
        return count;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        ports.forEach((chunk, entries) -> entries.forEach((pos, port) -> {
            CompoundTag saved = new CompoundTag();
            if (port.owner != null) {
                saved.putUUID("owner", port.owner);
            }
            saved.putString("dim", chunk.dimension);
            saved.put("pos", NbtUtils.writeBlockPos(BlockPos.of(pos)));
            saved.putInt("units", port.units);
            if (!port.name.isBlank()) {
                saved.putString("name", port.name);
            }
            list.add(saved);
        }));
        tag.put("ports", list);
        return tag;
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        get(level.getServer()).reconcile(level.dimension(), chunk);
    }

    public String label(String dimension, BlockPos pos) {
        if (dimension == null || pos == null) {
            return "";
        }
        Port port = get(dimension, pos);
        return port == null || port.name == null ? "" : port.name;
    }

    public record Placed(String dimension, BlockPos pos, int units, boolean unowned, String name) {
    }

    private record Port(UUID owner, int units, String name) {
    }
}
