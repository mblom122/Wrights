package com.wrights.blueprint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ControllerModules;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.sound.ModSounds;
import com.wrights.util.Messages;

/**
 * The Scanning module on the server. A pulse costs a lump of Forge Energy and marks every ore
 * in range. The marks are a temporary map: they last a few minutes, lose a block when it is
 * mined, and are forgotten when the player leaves. Find ores reads them from here.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreScan {
    /** Ticks between two pulses from one player. */
    private static final long COOLDOWN_TICKS = 40L;

    /** What one player's last scan found, nearest first. */
    private record Marks(ResourceKey<Level> dimension, LongLinkedOpenHashSet cells, long expires) {
    }

    private static final Map<UUID, Marks> MARKS = new HashMap<>();
    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();

    private OreScan() {
    }

    public static void reset() {
        MARKS.clear();
        LAST_SCAN.clear();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MARKS.remove(event.getEntity().getUUID());
        LAST_SCAN.remove(event.getEntity().getUUID());
    }

    /** Any block a pack tags as an ore, so modded ores are found too. */
    public static boolean ore(BlockState state) {
        return state.is(Tags.Blocks.ORES);
    }

    /** Forge Energy a pulse costs this player now. Nothing in creative mode or with a running Fusion Core. */
    public static int cost(net.minecraft.world.entity.player.Player player) {
        return FreeWork.of(player) || com.wrights.energy.FusionCore.pays(player) ? 0 : WrightsConfig.scanEnergy();
    }

    public static void scan(ServerPlayer player) {
        if (player == null || WrightsConfig.refuse(player, WrightsConfig.allowScan())
                || com.wrights.research.Research.refuse(player, com.wrights.research.ResearchNode.SCANNING)) {
            return;
        }
        if (!ControllerModules.scanner(player)) {
            Messages.actionBar(player, "message.wrights.scan_no_module");
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Long last = LAST_SCAN.get(player.getUUID());
        if (last != null && now >= last && now - last < COOLDOWN_TICKS) {
            Messages.actionBar(player, "message.wrights.scan_wait");
            return;
        }
        int cost = cost(player);
        if (!PortEnergy.spend(player, cost)) {
            Messages.actionBar(player, "message.wrights.scan_no_energy", PortEnergy.fe(cost));
            return;
        }
        LAST_SCAN.put(player.getUUID(), now);
        int radius = WrightsConfig.scanRadius();
        BlockPos origin = player.blockPosition();
        List<BlockPos> found = find(level, origin, radius);
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        if (found.size() > BlueprintPayloads.OreMarks.MAX) {
            found = new ArrayList<>(found.subList(0, BlueprintPayloads.OreMarks.MAX));
        }
        LongLinkedOpenHashSet cells = new LongLinkedOpenHashSet(Math.max(16, found.size()));
        long[] packed = new long[found.size()];
        for (int i = 0; i < found.size(); i++) {
            packed[i] = found.get(i).asLong();
            cells.add(packed[i]);
        }
        int ticks = WrightsConfig.scanMarkTicks();
        if (cells.isEmpty()) {
            MARKS.remove(player.getUUID());
        } else {
            MARKS.put(player.getUUID(), new Marks(level.dimension(), cells, now + ticks));
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.OreMarks(
                level.dimension().location().toString(), origin, ticks, packed));
        level.playSound(null, origin, ModSounds.BLUEPRINT_ORE_SCAN.get(), SoundSource.PLAYERS, 0.7F, 1.0F);
        if (cells.isEmpty()) {
            Messages.actionBar(player, "message.wrights.scan_empty", radius);
        } else {
            Messages.actionBar(player, "message.wrights.scan_found", cells.size(), radius);
        }
    }

    /**
     * The marks that still stand: not timed out, in this dimension, and still an ore block.
     * Blocks that were mined since the scan are dropped from the map here.
     */
    public static List<BlockPos> live(ServerPlayer player, ServerLevel level) {
        List<BlockPos> live = new ArrayList<>();
        Marks marks = MARKS.get(player.getUUID());
        if (marks == null) {
            return live;
        }
        if (level.getGameTime() >= marks.expires()) {
            MARKS.remove(player.getUUID());
            return live;
        }
        if (!marks.dimension().equals(level.dimension())) {
            return live;
        }
        LongIterator cells = marks.cells().iterator();
        while (cells.hasNext()) {
            BlockPos pos = BlockPos.of(cells.nextLong());
            if (level.isLoaded(pos) && !ore(level.getBlockState(pos))) {
                cells.remove();
                continue;
            }
            live.add(pos);
        }
        if (marks.cells().isEmpty()) {
            MARKS.remove(player.getUUID());
        }
        return live;
    }

    /** Every ore block within the sphere, in chunks that are loaded. Sections with no ore in them are skipped whole. */
    private static List<BlockPos> find(ServerLevel level, BlockPos origin, int radius) {
        List<BlockPos> found = new ArrayList<>();
        int minY = Math.max(level.getMinBuildHeight(), origin.getY() - radius);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, origin.getY() + radius);
        long reach = (long) radius * radius;
        for (int chunkX = (origin.getX() - radius) >> 4; chunkX <= (origin.getX() + radius) >> 4; chunkX++) {
            for (int chunkZ = (origin.getZ() - radius) >> 4; chunkZ <= (origin.getZ() + radius) >> 4; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (int sectionY = SectionPos.blockToSectionCoord(minY); sectionY <= SectionPos.blockToSectionCoord(maxY); sectionY++) {
                    int index = chunk.getSectionIndexFromSectionY(sectionY);
                    if (index < 0 || index >= chunk.getSectionsCount()) {
                        continue;
                    }
                    LevelChunkSection section = chunk.getSection(index);
                    if (section.hasOnlyAir() || !section.maybeHas(OreScan::ore)) {
                        continue;
                    }
                    for (int localY = 0; localY < 16; localY++) {
                        int y = (sectionY << 4) + localY;
                        if (y < minY || y > maxY) {
                            continue;
                        }
                        long dy = y - origin.getY();
                        for (int localZ = 0; localZ < 16; localZ++) {
                            long dz = (chunkZ << 4) + localZ - origin.getZ();
                            for (int localX = 0; localX < 16; localX++) {
                                long dx = (chunkX << 4) + localX - origin.getX();
                                if (dx * dx + dy * dy + dz * dz > reach) {
                                    continue;
                                }
                                if (ore(section.getBlockState(localX, localY, localZ))) {
                                    found.add(new BlockPos((chunkX << 4) + localX, y, (chunkZ << 4) + localZ));
                                }
                            }
                        }
                    }
                }
            }
        }
        return found;
    }
}
