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
import com.wrights.platform.Chunks;
import com.wrights.platform.Ids;
import com.wrights.platform.Nbt;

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
    /** Worked out when asked for, and again only after a port of that player came, went or changed its switch. */
    private final Map<Realm, PortNetworks> networks = new HashMap<>();
    /** Goes up when a port came, went or changed its switch, so that what was worked out from the networks can tell it is old. */
    private int version;
    /** The port each wright was last seen in. Only a place to look first, so it is not saved and may be wrong. */
    private final Map<UUID, BlockPos> seen = new HashMap<>();

    /** The ports of one player in one dimension. */
    private record Realm(UUID owner, String dimension) {
    }

    private record PortChunk(String dimension, int x, int z) {
        static PortChunk at(String dimension, BlockPos pos) {
            return new PortChunk(dimension, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        }
    }

    private Port put(String dimension, BlockPos pos, Port value) {
        Port previous = ports.computeIfAbsent(PortChunk.at(dimension, pos), ignored -> new HashMap<>()).put(pos.asLong(), value);
        changed(dimension, previous, value);
        return previous;
    }

    /** Forgets the networks one of these ports belongs to, when they differ in what decides who connects. */
    private void changed(String dimension, Port before, Port after) {
        if (before != null && after != null && java.util.Objects.equals(before.owner, after.owner) && before.joins == after.joins) {
            return;
        }
        version++;
        for (Port port : new Port[] {before, after}) {
            if (port != null && port.owner != null) {
                networks.remove(new Realm(port.owner, dimension));
            }
        }
    }

    /** Which of that player's ports in the dimension work together. Also counts ports in chunks that are not loaded. */
    public PortNetworks networks(UUID owner, ResourceKey<Level> dimension) {
        if (owner == null || dimension == null) {
            return PortNetworks.NONE;
        }
        return networks.computeIfAbsent(new Realm(owner, Ids.of(dimension).toString()), realm -> {
            List<PortNetworks.Port> mine = new ArrayList<>();
            ports.forEach((chunk, entries) -> {
                if (chunk.dimension.equals(realm.dimension)) {
                    entries.forEach((pos, port) -> {
                        if (realm.owner.equals(port.owner)) {
                            mine.add(new PortNetworks.Port(BlockPos.of(pos), port.joins));
                        }
                    });
                }
            });
            return PortNetworks.of(mine);
        });
    }

    public int version() {
        return version;
    }

    /** Whether a port stands there, also when its chunk is not loaded. */
    public boolean knows(ResourceKey<Level> dimension, BlockPos pos) {
        return get(Ids.of(dimension).toString(), pos) != null;
    }

    /** How many wrights live in that port, also when its chunk is not loaded. */
    public int units(ResourceKey<Level> dimension, BlockPos pos) {
        Port port = get(Ids.of(dimension).toString(), pos);
        return port == null ? 0 : port.units;
    }

    /** Whose port stands there, also when its chunk is not loaded. Null when there is none, or it is nobody's. */
    @javax.annotation.Nullable
    public UUID owner(ResourceKey<Level> dimension, BlockPos pos) {
        Port port = get(Ids.of(dimension).toString(), pos);
        return port == null ? null : port.owner;
    }

    @javax.annotation.Nullable
    BlockPos seen(UUID wright) {
        return seen.get(wright);
    }

    void saw(UUID wright, BlockPos port) {
        seen.put(wright, port);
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
        ListTag list = Nbt.getList(tag, "ports", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = Nbt.getCompound(list, i);
            BlockPos pos = Nbt.readBlockPos(entry, "pos").orElse(null);
            ResourceLocation dimension = ResourceLocation.tryParse(Nbt.getString(entry, "dim"));
            if (pos == null || dimension == null) {
                continue;
            }
            UUID owner = Nbt.hasUUID(entry, "owner") ? Nbt.getUUID(entry, "owner") : null;
            String name = entry.contains("name") ? WrightportBlockEntity.cleanLabel(Nbt.getString(entry, "name")) : "";
            ledger.put(dimension.toString(), pos, new Port(owner, Math.max(0, Nbt.getInt(entry, "units")), name, Math.max(0, Nbt.getInt(entry, "bays")), !Nbt.getBoolean(entry, "alone")));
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
        remember(owner, dimension, pos, units, name, 0, true);
    }

    /**
     * @param bays  how many wrights it has room for, 0 when that is not known
     * @param joins whether it works with other ports
     */
    public void remember(@javax.annotation.Nullable UUID owner, ResourceKey<Level> dimension, BlockPos pos, int units, String name, int bays, boolean joins) {
        if (dimension == null || pos == null) {
            return;
        }
        Port next = new Port(owner, Math.max(0, units), name == null ? "" : name, bays, joins);
        Port previous = put(Ids.of(dimension).toString(), pos, next);
        if (!next.equals(previous)) {
            setDirty();
        }
    }

    public void forget(ResourceKey<Level> dimension, BlockPos pos) {
        if (dimension == null || pos == null) {
            return;
        }
        PortChunk key = PortChunk.at(Ids.of(dimension).toString(), pos);
        Map<Long, Port> chunk = ports.get(key);
        Port gone = chunk == null ? null : chunk.remove(pos.asLong());
        if (gone != null) {
            changed(key.dimension, gone, null);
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
                list.add(new Placed(chunk.dimension, BlockPos.of(pos), port.units, false, port.name, port.bays, port.joins));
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
        var key = new PortChunk(Ids.of(dimension).toString(), Chunks.x(chunk.getPos()), Chunks.z(chunk.getPos()));
        Map<Long, Port> live = null;
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof WrightportBlockEntity port && !port.isRemoved()) {
                if (live == null) {
                    live = new HashMap<>();
                }
                live.put(entity.getBlockPos().asLong(), new Port(port.owner(), port.swarm().units().size(), port.label(), port.swarm().slots(), port.joins()));
            }
        }
        Map<Long, Port> before = live == null ? ports.remove(key) : ports.put(key, live);
        if (!java.util.Objects.equals(before, live)) {
            Map<Long, Port> old = before == null ? Map.of() : before;
            Map<Long, Port> now = live == null ? Map.of() : live;
            old.forEach((pos, port) -> changed(key.dimension, port, now.get(pos)));
            now.forEach((pos, port) -> changed(key.dimension, old.get(pos), port));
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
                Nbt.putUUID(saved, "owner", port.owner);
            }
            saved.putString("dim", chunk.dimension);
            saved.put("pos", Nbt.writeBlockPos(BlockPos.of(pos)));
            saved.putInt("units", port.units);
            if (!port.name.isBlank()) {
                saved.putString("name", port.name);
            }
            if (port.bays > 0) {
                saved.putInt("bays", port.bays);
            }
            if (!port.joins) {
                saved.putBoolean("alone", true);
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

    public record Placed(String dimension, BlockPos pos, int units, boolean unowned, String name, int bays, boolean joins) {
    }

    private record Port(UUID owner, int units, String name, int bays, boolean joins) {
    }
}
