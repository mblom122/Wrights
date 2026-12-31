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
import com.wrights.item.ControllerItem;
import com.wrights.item.FreeWork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.ore.OreKinds;
import com.wrights.ore.OreSight;
import com.wrights.platform.Ids;
import com.wrights.platform.Levels;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.sound.ModSounds;
import com.wrights.util.Messages;

/**
 * Looking for ores on the server. A pulse costs a lump of Forge Energy and marks the ores in range: Ore Ping
 * those close by, without telling which is which, and the scanner more of them, with a name for each ore the
 * player has a lens for. The marks are a temporary map: they last a few minutes, lose a block when it is
 * mined, and are forgotten when the player leaves. Find ores reads them from here.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class OreScan {
    /** Ticks between two pulses from one player. */
    private static final long COOLDOWN_TICKS = 40L;

    /** The ways to look, the best first. */
    public enum Look {
        SCANNER(ResearchNode.SCANNING), PING(ResearchNode.ORE_PING);

        private final ResearchNode node;

        Look(ResearchNode node) {
            this.node = node;
        }

        public int radius() {
            return this == PING ? WrightsConfig.pingRadius() : WrightsConfig.scanRadius();
        }

        private int energy() {
            return this == PING ? WrightsConfig.pingEnergy() : WrightsConfig.scanEnergy();
        }
    }

    /** The best way of looking this player has researched, or null. The client may ask too. */
    public static Look look(net.minecraft.world.entity.player.Player player) {
        for (Look look : Look.values()) {
            if (Research.has(player, look.node)) {
                return look;
            }
        }
        return null;
    }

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
    public static void onTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        OreSight.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            OreSight.forget(player);
        }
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
        Look look = look(player);
        return FreeWork.of(player) || com.wrights.energy.FusionCore.pays(player) ? 0 : (look == null ? Look.PING : look).energy();
    }

    /** Sends out a pulse. Returns what the client was told, or null when there was no pulse. */
    public static BlueprintPayloads.OreMarks scan(ServerPlayer player) {
        if (player == null || !ControllerItem.isHeld(player) || WrightsConfig.refuse(player, WrightsConfig.allowScan())
                || look(player) == null && Research.refuse(player, ResearchNode.ORE_PING)) {
            return null;
        }
        ServerLevel level = Players.level(player);
        long now = level.getGameTime();
        Long last = LAST_SCAN.get(player.getUUID());
        if (last != null && now >= last && now - last < COOLDOWN_TICKS) {
            Messages.actionBar(player, "message.wrights.scan_wait");
            return null;
        }
        int cost = cost(player);
        if (!PortEnergy.spend(player, cost)) {
            Messages.actionBar(player, "message.wrights.scan_no_energy", PortEnergy.fe(cost));
            return null;
        }
        LAST_SCAN.put(player.getUUID(), now);
        Look look = look(player);
        int radius = look.radius();
        // Only what was picked is looked for, so no other ore can take the place of one that was.
        List<String> picks = look == Look.PING ? List.of() : OreSight.picked(player);
        BlockPos origin = player.blockPosition();
        List<BlockPos> found = find(level, origin, radius, picks.isEmpty() ? OreScan::ore : state -> ore(state) && picks.contains(OreKinds.of(state)));
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        if (found.size() > BlueprintPayloads.OreMarks.MAX) {
            found = new ArrayList<>(found.subList(0, BlueprintPayloads.OreMarks.MAX));
        }
        LongLinkedOpenHashSet cells = new LongLinkedOpenHashSet(Math.max(16, found.size()));
        long[] packed = new long[found.size()];
        int sight = look == Look.PING ? 0 : OreSight.level(player);
        List<String> kinds = new ArrayList<>();
        int[] which = new int[found.size()];
        for (int i = 0; i < found.size(); i++) {
            packed[i] = found.get(i).asLong();
            cells.add(packed[i]);
            String kind = OreKinds.of(level.getBlockState(found.get(i)));
            if (OreSight.names(sight, kind)) {
                if (!kinds.contains(kind)) {
                    kinds.add(kind);
                }
                which[i] = kinds.indexOf(kind) + 1;
            }
        }
        int ticks = WrightsConfig.scanMarkTicks();
        if (cells.isEmpty()) {
            MARKS.remove(player.getUUID());
        } else {
            MARKS.put(player.getUUID(), new Marks(level.dimension(), cells, now + ticks));
        }
        var marks = new BlueprintPayloads.OreMarks(Ids.of(level.dimension()).toString(), origin, ticks, packed, List.copyOf(kinds), which);
        PacketDistributor.sendToPlayer(player, marks);
        level.playSound(null, origin, ModSounds.BLUEPRINT_ORE_SCAN.get(), SoundSource.PLAYERS, 0.7F, 1.0F);
        if (cells.isEmpty()) {
            Messages.actionBar(player, picks.isEmpty() ? "message.wrights.scan_empty" : "message.wrights.scan_empty_picked", radius);
        } else {
            Messages.actionBar(player, "message.wrights.scan_found", cells.size(), radius);
        }
        return marks;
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

    /** Every block that is wanted within the sphere, in chunks that are loaded. Sections with none in them are skipped whole. */
    private static List<BlockPos> find(ServerLevel level, BlockPos origin, int radius, java.util.function.Predicate<BlockState> wanted) {
        List<BlockPos> found = new ArrayList<>();
        int minY = Math.max(Levels.bottom(level), origin.getY() - radius);
        int maxY = Math.min(Levels.top(level) - 1, origin.getY() + radius);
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
                    if (section.hasOnlyAir() || !section.maybeHas(wanted)) {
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
                                if (wanted.test(section.getBlockState(localX, localY, localZ))) {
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
