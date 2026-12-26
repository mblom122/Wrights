package com.wrights.drone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;

/** Where a wright lives: worn personal port, or a placed wrightport block. */
public final class WrightHomes {
    public static final int BLOCK_RANGE = 48;

    private WrightHomes() {
    }

    public record FreeWright(Swarm.Unit unit, @Nullable BlockPos homePort) {
        public boolean personal() {
            return homePort == null;
        }
    }

    /**
     * Outward normal of the worn pack door — away from the spine, same side as the iris.
     * Uses the wearer's yaw through {@link Vec3#directionFromRotation} (same basis as
     * {@link LivingEntity#getLookAngle()}), then flips to the back. Prefer body yaw when it is
     * close to look yaw so the door tracks the Curios pack; otherwise look yaw so a turned head
     * does not send returns to the wrong compass side.
     */
    public static Vec3 packOutward(LivingEntity entity) {
        float lookYaw = entity.getYRot();
        float bodyYaw = entity.yBodyRot;
        float yaw = lookYaw;
        float delta = Math.abs(net.minecraft.util.Mth.wrapDegrees(bodyYaw - lookYaw));
        // Body drives the pack mesh; use it while it still faces roughly where the player looks.
        if (delta < 35.0F) {
            yaw = bodyYaw;
        }
        Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
        double x = forward.x;
        double z = forward.z;
        double len = Math.sqrt(x * x + z * z);
        if (len < 1.0E-6D) {
            return new Vec3(0.0D, 0.0D, -1.0D);
        }
        // Door / iris face opposite forward (the pack backside).
        return new Vec3(-x / len, 0.0D, -z / len);
    }

    /**
     * Live worn-pack dock pose. Recompute whenever the wearer moves or turns — hatch sits behind
     * the force field, door hovers straight out from the ring, high is above the door for
     * manage-add / far snaps. The client flies the wright through the ring itself (DroneRenderer).
     * Depths are doubles in blocks along {@link #packOutward}.
     */
    public record WornPack(Vec3 hatch, Vec3 door, Vec3 high, Vec3 outward, Vec3 right) {
        /** Horizontal blocks from feet-center along outward. */
        public static final double HATCH_DEPTH = 0.20D;
        public static final double DOOR_DEPTH = 0.80D;
        /** Heights above feet that put a wright level with the middle of the ring. */
        public static final double HATCH_Y = 0.90D;
        public static final double DOOR_Y = 0.90D;

        public static WornPack of(LivingEntity entity, double lift) {
            Vec3 outward = packOutward(entity);
            // Right-handed: outward × up = right along the pack face.
            Vec3 right = new Vec3(-outward.z, 0.0D, outward.x);
            Vec3 feet = entity.position();
            Vec3 hatch = feet.add(outward.scale(HATCH_DEPTH)).add(0.0D, HATCH_Y, 0.0D);
            Vec3 door = feet.add(outward.scale(DOOR_DEPTH)).add(0.0D, DOOR_Y, 0.0D);
            Vec3 high = new Vec3(door.x, feet.y + lift, door.z);
            return new WornPack(hatch, door, high, outward, right);
        }

        public static WornPack of(LivingEntity entity) {
            return of(entity, DOOR_Y);
        }

        /** Slot ring in the pack door plane (not world XZ), so diagonals stay on the pack. */
        public Vec3 highSlot(int slot, int count) {
            return offset(high, slot, count, 0.45D);
        }

        public Vec3 doorSlot(int slot, int count) {
            return offset(door, slot, count, 0.35D);
        }

        private Vec3 offset(Vec3 center, int slot, int count, double radius) {
            int n = Math.max(1, count);
            if (n <= 1 || radius <= 1.0E-6D) {
                return center;
            }
            double angle = (Math.PI * 2.0D * slot) / n;
            return center.add(right.scale(Math.cos(angle) * radius))
                    .add(outward.scale(Math.sin(angle) * radius * 0.15D));
        }
    }

    /** Into the worn pack bay (inside the iris). */
    public static Vec3 behindPlayer(ServerPlayer player) {
        return WornPack.of(player).hatch();
    }

    /** Just outside / above the worn pack door. */
    public static Vec3 doorApproach(ServerPlayer player) {
        return WornPack.of(player).door();
    }

    /** High point on the personal door line for manage-add / far home snaps. */
    public static Vec3 highApproach(ServerPlayer player, double lift) {
        return WornPack.of(player, lift).high();
    }

    /**
     * Whether wrights can leave that placed port: nothing is in the way up to the portal above it. True for one that is not
     * loaded, or is no port any more, and for the port a player wears. Asked when a wright is about to leave and when the port
     * is looked at, by the server and by the player's screens.
     */
    public static boolean canLaunch(@Nullable Level level, @Nullable BlockPos port) {
        if (level == null || port == null || !level.isLoaded(port) || !(level.getBlockState(port).getBlock() instanceof WrightportBlock)) {
            return true;
        }
        for (int up = 1; up <= PortalTrip.ABOVE; up++) {
            BlockPos at = port.above(up);
            var state = level.getBlockState(at);
            boolean top = up == 1 && WrightportBlock.isUpper(state);
            if (!top && !state.getCollisionShape(level, at).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Down the dock's shaft, under the roof iris, where a returning wright disappears. */
    public static Vec3 hatch(BlockPos port) {
        return Vec3.atBottomCenterOf(port).add(0.0D, 0.55D, 0.0D);
    }

    /** Just above the iris and the antenna tips, where a departing wright clears the top. */
    public static Vec3 lip(BlockPos port) {
        return Vec3.atBottomCenterOf(port).add(0.0D, 1.35D, 0.0D);
    }

    /**
     * Just outside / above the placed hangar door before dropping into {@link #hatch}.
     * Slightly above the lip so the approach reads as lining up with the roof iris.
     */
    public static Vec3 doorApproach(BlockPos port) {
        return lip(port).add(0.0D, 0.55D, 0.0D);
    }

    /** A placed port can send wrights only for the player who owns it. Ports from before owners existed do not. */
    private static boolean ownedBy(WrightportBlockEntity port, Player player) {
        return player != null && ownedBy(port, player.getUUID());
    }

    private static boolean ownedBy(WrightportBlockEntity port, UUID owner) {
        return owner != null && owner.equals(port.owner());
    }

    /** Chunks of reach around a placed wrightport, so the area is 7 by 7 chunks with the port in the middle. */
    public static final int PORT_CHUNKS = 3;

    public static boolean playerCovers(net.minecraft.world.entity.player.Player player, ResourceKey<Level> dimension, BlockPos site) {
        return playerCovers(player, dimension, site, site);
    }

    /** True when the player is within range of the closest point on the build, not only one corner. */
    public static boolean playerCovers(net.minecraft.world.entity.player.Player player, ResourceKey<Level> dimension, BlockPos min, BlockPos max) {
        if (player == null || min == null || dimension == null || !player.level().dimension().equals(dimension)) {
            return false;
        }
        BlockPos high = max == null ? min : max;
        double x0 = Math.min(min.getX(), high.getX());
        double y0 = Math.min(min.getY(), high.getY());
        double z0 = Math.min(min.getZ(), high.getZ());
        double x1 = Math.max(min.getX(), high.getX()) + 1.0D;
        double y1 = Math.max(min.getY(), high.getY()) + 1.0D;
        double z1 = Math.max(min.getZ(), high.getZ()) + 1.0D;
        double x = Math.max(x0, Math.min(player.getX(), x1));
        double y = Math.max(y0, Math.min(player.getY() + 0.5D, y1));
        double z = Math.max(z0, Math.min(player.getZ(), z1));
        double range = WrightsConfig.MAX_RANGE.getAsInt();
        return player.distanceToSqr(x, y, z) <= range * range;
    }

    /** A placed port covers a build when that build sits in its 7 by 7 chunk square. */
    public static boolean portCovers(ResourceKey<Level> portDimension, BlockPos port, ResourceKey<Level> jobDimension, BlockPos site) {
        if (port == null || site == null || portDimension == null || !portDimension.equals(jobDimension)) {
            return false;
        }
        int dx = Math.abs(SectionPos.blockToSectionCoord(port.getX()) - SectionPos.blockToSectionCoord(site.getX()));
        int dz = Math.abs(SectionPos.blockToSectionCoord(port.getZ()) - SectionPos.blockToSectionCoord(site.getZ()));
        return dx <= PORT_CHUNKS && dz <= PORT_CHUNKS;
    }

    /** A placed port covers a build when its chunk square meets any part of that build. */
    public static boolean portCoversArea(ResourceKey<Level> portDimension, BlockPos port, ResourceKey<Level> jobDimension, BlockPos min, BlockPos max) {
        if (port == null || min == null || portDimension == null || !portDimension.equals(jobDimension)) {
            return false;
        }
        BlockPos high = max == null ? min : max;
        int portX = SectionPos.blockToSectionCoord(port.getX());
        int portZ = SectionPos.blockToSectionCoord(port.getZ());
        int minX = SectionPos.blockToSectionCoord(Math.min(min.getX(), high.getX()));
        int maxX = SectionPos.blockToSectionCoord(Math.max(min.getX(), high.getX()));
        int minZ = SectionPos.blockToSectionCoord(Math.min(min.getZ(), high.getZ()));
        int maxZ = SectionPos.blockToSectionCoord(Math.max(min.getZ(), high.getZ()));
        int dx = portX < minX ? minX - portX : portX > maxX ? portX - maxX : 0;
        int dz = portZ < minZ ? minZ - portZ : portZ > maxZ ? portZ - maxZ : 0;
        return dx <= PORT_CHUNKS && dz <= PORT_CHUNKS;
    }

    /**
     * What can reach a build. Personal wrights only count as reachable while the player is near the site.
     * A placed port counts while its 7 by 7 chunk square, or that of a port it works with, contains the site.
     */
    public record Reach(boolean playerNear, int personal, int personalFree, int ports, int portWrights, int portFree) {
    }

    public static Reach reach(ServerPlayer player, ServerLevel level, BlockPos site, Predicate<UUID> free) {
        return reach(player, level, site, site, playerCovers(player, level == null ? null : level.dimension(), site), free);
    }

    public static Reach reach(ServerPlayer player, ServerLevel level, BlockPos min, BlockPos max, boolean playerNear, Predicate<UUID> free) {
        boolean near = playerNear;
        BlockPos site = min;
        int personal = 0;
        int personalFree = 0;
        if (player != null) {
            for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
                personal++;
                if (unit.parts().complete() && free.test(unit.id()) && !ManageLock.blocks(player, unit.id())) {
                    personalFree++;
                }
            }
        }
        int ports = 0;
        int portWrights = 0;
        int portFree = 0;
        if (level != null && site != null && player != null) {
            for (WrightportBlockEntity port : PortMoves.reaching(level, player.getUUID(), min, max == null ? min : max)) {
                ports++;
                boolean own = portCoversArea(level.dimension(), port.getBlockPos(), level.dimension(), min, max == null ? min : max);
                for (Swarm.Unit unit : port.swarm().units()) {
                    if (!own && kept(level, player.getUUID(), unit.id())) {
                        continue;
                    }
                    portWrights++;
                    if (unit.parts().complete() && free.test(unit.id())) {
                        portFree++;
                    }
                }
            }
        }
        return new Reach(near, personal, personalFree, ports, portWrights, portFree);
    }

    /** The player's loaded wrightport nearest the build, however far away it is, or null. With {@code inRangeOnly} only one that covers it by itself. */
    @Nullable
    public static BlockPos closestPort(ServerLevel level, BlockPos site, UUID owner, boolean inRangeOnly) {
        if (level == null || site == null || owner == null) {
            return null;
        }
        return PortMoves.loaded(level, owner).stream().map(WrightportBlockEntity::getBlockPos)
                .filter(pos -> !inRangeOnly || portCovers(level.dimension(), pos, level.dimension(), site))
                .min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(site))).map(BlockPos::immutable).orElse(null);
    }

    /**
     * The dock this wright left is no longer a place it can return to.
     * A personal wright counts once it is no longer in the worn port.
     * A block wright counts once that block is loaded and is not a wrightport.
     */
    public static boolean dockGone(ServerLevel level, ServerPlayer player, @Nullable BlockPos home, UUID unit) {
        if (unit == null) {
            return false;
        }
        if (home == null) {
            if (player == null) {
                return false;
            }
            return !Wrightports.swarm(player).contains(unit);
        }
        if (level == null || !level.isLoaded(home)) {
            return false;
        }
        return !(level.getBlockEntity(home) instanceof WrightportBlockEntity);
    }

    /**
     * Where a wright goes whose own port is gone: a loaded port of the same player with a free place, that covers the work or
     * worked together with the lost one. Those that cover it come first, then those it can leave again with power, then the nearest.
     *
     * @param lost     where its port stood, or null when that port worked alone
     * @param reserved places already promised to other wrights this pass
     */
    @Nullable
    public static BlockPos openPort(ServerLevel level, BlockPos min, BlockPos max, @Nullable BlockPos lost, @Nullable UUID owner, @Nullable Map<BlockPos, Integer> reserved) {
        if (level == null || min == null || owner == null) {
            return null;
        }
        PortNetworks networks = WrightLedger.get(level.getServer()).networks(owner, level.dimension());
        java.util.Set<BlockPos> with = new java.util.HashSet<>();
        if (lost != null) {
            with.addAll(networks.network(lost));
            networks.around(lost).forEach(pos -> with.addAll(networks.network(pos)));
        }
        Predicate<WrightportBlockEntity> covers = port -> portCoversArea(level.dimension(), port.getBlockPos(), level.dimension(), min, max);
        return PortMoves.loaded(level, owner).stream()
                .filter(port -> port.swarm().room() > (reserved == null ? 0 : reserved.getOrDefault(port.getBlockPos(), 0)))
                .filter(port -> with.contains(port.getBlockPos()) || covers.test(port))
                .min(java.util.Comparator.comparing((WrightportBlockEntity port) -> !covers.test(port))
                        .thenComparing(port -> port.energyStored() <= 0 || !canLaunch(level, port.getBlockPos()))
                        .thenComparingDouble(port -> PortMoves.away(port.getBlockPos(), min, max)))
                .map(port -> port.getBlockPos().immutable()).orElse(null);
    }

    /**
     * Free wrights that can reach {@code site}. Personal ones count only while you are in range.
     * Block ones count while the 7 by 7 chunk square of their port, or of one it works with, contains the site, the nearest port first.
     */
    public static List<FreeWright> freeFor(ServerPlayer player, ServerLevel level, BlockPos site, boolean playerFirst, Predicate<UUID> free, int limit) {
        boolean near = player != null && level != null && playerCovers(player, level.dimension(), site);
        return freeFor(player, level, site, site, near, playerFirst, free, limit);
    }

    public static List<FreeWright> freeFor(ServerPlayer player, ServerLevel level, BlockPos min, BlockPos max, boolean playerNear, boolean playerFirst, Predicate<UUID> free, int limit) {
        List<FreeWright> personal = new ArrayList<>();
        List<FreeWright> blocks = new ArrayList<>();
        BlockPos site = min;
        if (limit <= 0 || player == null || level == null || site == null) {
            return personal;
        }
        if (playerNear) {
            for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
                if (!unit.parts().complete() || !free.test(unit.id()) || ManageLock.blocks(player, unit.id())) {
                    continue;
                }
                personal.add(new FreeWright(unit, null));
            }
        }
        BlockPos high = max == null ? site : max;
        for (WrightportBlockEntity port : PortMoves.reaching(level, player.getUUID(), site, high)) {
            boolean own = portCoversArea(level.dimension(), port.getBlockPos(), level.dimension(), site, high);
            for (Swarm.Unit unit : port.swarm().units()) {
                if (unit.parts().complete() && free.test(unit.id()) && (own || !kept(level, player.getUUID(), unit.id()))) {
                    blocks.add(new FreeWright(unit, port.getBlockPos().immutable()));
                }
            }
        }
        List<FreeWright> ordered = new ArrayList<>();
        if (playerFirst) {
            ordered.addAll(personal);
            ordered.addAll(blocks);
        } else {
            ordered.addAll(blocks);
            ordered.addAll(personal);
        }
        if (ordered.size() > limit) {
            return new ArrayList<>(ordered.subList(0, limit));
        }
        return ordered;
    }

    /** Whether the player has set that wright to stay at its port. It then works only where that port itself reaches, and no other port may borrow it. */
    private static boolean kept(ServerLevel level, UUID owner, UUID unit) {
        return com.wrights.crew.CrewBook.get(level.getServer()).stays(owner, unit);
    }

    /** Whether that wright stays at a placed port that does not reach the area by itself. */
    public static boolean keptFrom(ServerLevel level, UUID owner, @Nullable BlockPos port, UUID unit, BlockPos min, BlockPos max) {
        return port != null && kept(level, owner, unit) && !portCoversArea(level.dimension(), port, level.dimension(), min, max);
    }

    /** True when that wright is still stored in the home it left from. An unloaded port chunk counts as still there. */
    public static boolean stillThere(ServerLevel level, ServerPlayer player, @Nullable BlockPos home, UUID id) {
        if (id == null) {
            return false;
        }
        if (home == null) {
            for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
                if (unit.id().equals(id)) {
                    return true;
                }
            }
            return false;
        }
        if (level == null || !level.isLoaded(home)) {
            return true;
        }
        BlockEntity entity = level.getBlockEntity(home);
        if (!(entity instanceof WrightportBlockEntity port)) {
            // The dock was removed while this wright is still out. Keep it on the job until it comes back.
            return true;
        }
        if (!ownedBy(port, player)) {
            return false;
        }
        for (Swarm.Unit unit : port.swarm().units()) {
            if (unit.id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static FreeWright locate(ServerLevel level, ServerPlayer player, UUID id, BlockPos[] area) {
        if (id == null || player == null) {
            return null;
        }
        Swarm.Unit worn = Wrightports.swarm(player).unit(id);
        if (worn != null) {
            return new FreeWright(worn, null);
        }
        if (level != null) {
            FreeWright found = PortMoves.find(level, player.getUUID(), id);
            if (found != null && found.unit().parts().complete() && PortMoves.covers(level, player.getUUID(), found.homePort(), area[0], area[1])) {
                return found;
            }
        }
        return level == player.level() ? findNearby(player, id) : null;
    }

    /** A placed port and what is in it. */
    public record Port(BlockPos pos, net.minecraft.network.chat.Component name, Swarm swarm) {
    }

    /**
     * The wrights of a player's worn port and of the ports near them, the energy in those ports, and the placed ones by themselves.
     *
     * @param unpowered those with no power to work with
     */
    public record Nearby(List<Swarm.Unit> units, long energy, long capacity, List<Port> ports, java.util.Set<UUID> unpowered) {
        /** -1 without a port. */
        public int energyPercent() {
            return capacity <= 0 ? -1 : (int) Math.min(100, energy * 100 / capacity);
        }
    }

    public static Nearby nearby(Player player) {
        List<Swarm.Unit> units = new ArrayList<>(Wrightports.swarm(player).units());
        java.util.Set<UUID> unpowered = new java.util.HashSet<>();
        units.stream().filter(unit -> com.wrights.energy.WrightPower.lacks(player, null, unit)).forEach(unit -> unpowered.add(unit.id()));
        net.minecraft.world.item.ItemStack worn = Wrightports.worn(player);
        long energy = worn.isEmpty() ? 0 : com.wrights.energy.PortEnergy.itemStored(worn);
        long capacity = worn.isEmpty() ? 0 : com.wrights.energy.PortEnergy.itemCapacity(worn);
        List<Port> ports = new ArrayList<>();
        BlockPos center = player.blockPosition();
        int chunks = SectionPos.blockToSectionCoord(BLOCK_RANGE) + 1;
        for (int x = -chunks; x <= chunks; x++) {
            for (int z = -chunks; z <= chunks; z++) {
                int chunkX = SectionPos.blockToSectionCoord(center.getX()) + x;
                int chunkZ = SectionPos.blockToSectionCoord(center.getZ()) + z;
                if (!player.level().hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                for (BlockEntity entity : player.level().getChunk(chunkX, chunkZ).getBlockEntities().values()) {
                    BlockPos pos = entity.getBlockPos();
                    // The same box as countUnits.
                    if (entity instanceof WrightportBlockEntity port && ownedBy(port, player) && Math.abs(pos.getX() - center.getX()) <= BLOCK_RANGE
                            && Math.abs(pos.getY() - center.getY()) <= 8 && Math.abs(pos.getZ() - center.getZ()) <= BLOCK_RANGE) {
                        List<Swarm.Unit> inside = port.swarm().units();
                        units.addAll(inside);
                        inside.stream().filter(unit -> com.wrights.energy.WrightPower.lacks(player, port, unit)).forEach(unit -> unpowered.add(unit.id()));
                        ports.add(new Port(pos, port.title(), port.swarm()));
                        energy += port.energyStored();
                        capacity += port.energyCapacity();
                    }
                }
            }
        }
        ports.sort(java.util.Comparator.comparingDouble(port -> port.pos().distSqr(center)));
        return new Nearby(List.copyOf(units), energy, capacity, List.copyOf(ports), java.util.Set.copyOf(unpowered));
    }

    /** Wrights in the worn port and in placed wrightports within {@link #BLOCK_RANGE}, kept when {@code include} says so. */
    public static int countUnits(Player player, Predicate<Swarm.Unit> include) {
        int count = 0;
        if (player == null) {
            return 0;
        }
        for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
            if (include.test(unit)) {
                count++;
            }
        }
        Level level = player.level();
        BlockPos center = player.blockPosition();
        int minX = center.getX() - BLOCK_RANGE;
        int maxX = center.getX() + BLOCK_RANGE;
        int minY = center.getY() - 8;
        int maxY = center.getY() + 8;
        int minZ = center.getZ() - BLOCK_RANGE;
        int maxZ = center.getZ() + BLOCK_RANGE;
        int minChunkX = SectionPos.blockToSectionCoord(minX);
        int maxChunkX = SectionPos.blockToSectionCoord(maxX);
        int minChunkZ = SectionPos.blockToSectionCoord(minZ);
        int maxChunkZ = SectionPos.blockToSectionCoord(maxZ);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!level.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof WrightportBlockEntity port) || !ownedBy(port, player)) {
                        continue;
                    }
                    BlockPos pos = entity.getBlockPos();
                    if (pos.getX() < minX || pos.getX() > maxX || pos.getY() < minY || pos.getY() > maxY || pos.getZ() < minZ || pos.getZ() > maxZ) {
                        continue;
                    }
                    for (Swarm.Unit unit : port.swarm().units()) {
                        if (include.test(unit)) {
                            count++;
                        }
                    }
                }
            }
        }
        return count;
    }

    /** Highest fabricator tier among whole units that pass {@code include}. Apex when none are visible. */
    public static int bestFabricator(Player player, Predicate<UUID> include) {
        int best = -1;
        if (player == null) {
            return WrightTier.APEX;
        }
        for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
            if (unit.parts().complete() && include.test(unit.id())) {
                best = Math.max(best, WrightTier.clamp(unit.fabricator()));
            }
        }
        Level level = player.level();
        BlockPos center = player.blockPosition();
        int minX = center.getX() - BLOCK_RANGE;
        int maxX = center.getX() + BLOCK_RANGE;
        int minY = center.getY() - 8;
        int maxY = center.getY() + 8;
        int minZ = center.getZ() - BLOCK_RANGE;
        int maxZ = center.getZ() + BLOCK_RANGE;
        int minChunkX = SectionPos.blockToSectionCoord(minX);
        int maxChunkX = SectionPos.blockToSectionCoord(maxX);
        int minChunkZ = SectionPos.blockToSectionCoord(minZ);
        int maxChunkZ = SectionPos.blockToSectionCoord(maxZ);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!level.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof WrightportBlockEntity port) || !ownedBy(port, player)) {
                        continue;
                    }
                    BlockPos pos = entity.getBlockPos();
                    if (pos.getX() < minX || pos.getX() > maxX || pos.getY() < minY || pos.getY() > maxY || pos.getZ() < minZ || pos.getZ() > maxZ) {
                        continue;
                    }
                    for (Swarm.Unit unit : port.swarm().units()) {
                        if (unit.parts().complete() && include.test(unit.id())) {
                            best = Math.max(best, WrightTier.clamp(unit.fabricator()));
                        }
                    }
                }
            }
        }
        return best < 0 ? WrightTier.APEX : best;
    }

    /**
     * Keep the original 48-block horizontal and 8-block vertical search box. Only inspect
     * block entities in chunks already available on the main thread. Looking up every
     * block position in this box used to synchronously load chunks near the player.
     */
    private static List<WrightportBlockEntity> nearbyPorts(ServerPlayer player) {
        List<WrightportBlockEntity> ports = new ArrayList<>();
        BlockPos center = player.blockPosition();
        var chunks = player.serverLevel().getChunkSource();
        int maxX = SectionPos.blockToSectionCoord(center.getX() + BLOCK_RANGE);
        int maxZ = SectionPos.blockToSectionCoord(center.getZ() + BLOCK_RANGE);
        for (int x = SectionPos.blockToSectionCoord(center.getX() - BLOCK_RANGE); x <= maxX; x++) {
            for (int z = SectionPos.blockToSectionCoord(center.getZ() - BLOCK_RANGE); z <= maxZ; z++) {
                LevelChunk chunk = chunks.getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof WrightportBlockEntity port) || port.isRemoved() || !ownedBy(port, player)) {
                        continue;
                    }
                    BlockPos pos = port.getBlockPos();
                    if (Math.abs(pos.getX() - center.getX()) <= BLOCK_RANGE
                            && Math.abs(pos.getY() - center.getY()) <= 8
                            && Math.abs(pos.getZ() - center.getZ()) <= BLOCK_RANGE) {
                        ports.add(port);
                    }
                }
            }
        }
        // Match BlockPos.betweenClosed iteration when multiple ports can supply a unit.
        ports.sort(java.util.Comparator.comparingInt((WrightportBlockEntity p) -> p.getBlockPos().getZ())
                .thenComparingInt(p -> p.getBlockPos().getY()).thenComparingInt(p -> p.getBlockPos().getX()));
        return ports;
    }

    public static List<FreeWright> freeNear(ServerPlayer player, Predicate<UUID> free, int limit) {
        List<FreeWright> out = new ArrayList<>();
        if (limit <= 0) {
            return out;
        }
        for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
            if (unit.parts().complete() && free.test(unit.id()) && !ManageLock.blocks(player, unit.id())) {
                out.add(new FreeWright(unit, null));
                if (out.size() >= limit) {
                    return out;
                }
            }
        }
        for (WrightportBlockEntity port : nearbyPorts(player)) {
            for (Swarm.Unit unit : port.swarm().units()) {
                if (unit.parts().complete() && free.test(unit.id())) {
                    out.add(new FreeWright(unit, port.getBlockPos()));
                    if (out.size() >= limit) {
                        return out;
                    }
                }
            }
        }
        return out;
    }

    public static boolean hasAny(ServerPlayer player) {
        return !Wrightports.swarm(player).units().isEmpty()
                || nearbyPorts(player).stream().anyMatch(port -> !port.swarm().units().isEmpty());
    }

    @Nullable
    private static FreeWright findNearby(ServerPlayer player, UUID unitId) {
        for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
            if (unit.id().equals(unitId)) {
                return new FreeWright(unit, null);
            }
        }
        for (WrightportBlockEntity port : nearbyPorts(player)) {
            for (Swarm.Unit unit : port.swarm().units()) {
                if (unit.id().equals(unitId)) {
                    return new FreeWright(unit, port.getBlockPos());
                }
            }
        }
        return null;
    }

    /** That wright of the player's, worn or in any placed port that is loaded, in every dimension. */
    @Nullable
    public static Swarm.Unit findUnit(ServerPlayer player, UUID unitId) {
        FreeWright found = find(player, unitId);
        return found == null ? null : found.unit();
    }

    /** The placed port that wright lives in, in the player's dimension. Null when the player wears it, and when it is nowhere to be found. */
    @Nullable
    public static BlockPos homeOf(ServerPlayer player, UUID unitId) {
        FreeWright found = Wrightports.swarm(player).unit(unitId) != null ? null : PortMoves.find(player.serverLevel(), player.getUUID(), unitId);
        return found == null ? null : found.homePort();
    }

    @Nullable
    private static FreeWright find(ServerPlayer player, UUID unitId) {
        Swarm.Unit worn = unitId == null ? null : Wrightports.swarm(player).unit(unitId);
        if (worn != null || unitId == null) {
            return worn == null ? null : new FreeWright(worn, null);
        }
        FreeWright here = PortMoves.find(player.serverLevel(), player.getUUID(), unitId);
        if (here != null) {
            return here;
        }
        for (ServerLevel level : player.server.getAllLevels()) {
            FreeWright there = level == player.serverLevel() ? null : PortMoves.find(level, player.getUUID(), unitId);
            if (there != null) {
                return there;
            }
        }
        return null;
    }
}
