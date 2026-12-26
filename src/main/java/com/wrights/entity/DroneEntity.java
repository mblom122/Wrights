package com.wrights.entity;

import com.wrights.job.DroneFleet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import com.wrights.WrightsConfig;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.job.BuildJob;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.sound.ModSounds;
import com.wrights.sound.WrightSounds;

public class DroneEntity extends Entity {
    private static final EntityDataAccessor<String> JOB_ID = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> ROTOR = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FABRICATOR = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CORE = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CHASSIS = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> CARRIED = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> CURRENT_BLOCK = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> NEXT_BLOCK = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> WAIT_REASON = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    /** The age whose colour the light under a wright on a survey has, or 0 when it is off. */
    private static final EntityDataAccessor<Integer> BEAM = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);
    public static final int BEAM_LENGTH = 64;
    private static final EntityDataAccessor<Boolean> RETURNING = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);
    /** How far a wright is into the port a player wears: 0 = in front of it, 1 = gone inside. */
    private static final EntityDataAccessor<Float> DOCK_SHRINK = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);

    /** Entity id of the player whose worn port this wright is passing through right now, or -1. */
    private static final EntityDataAccessor<Integer> PACK_OWNER = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);

    /** The {@link PortalTrip.Stage} of its way from or to a placed port. */
    private static final EntityDataAccessor<Integer> PORTAL_STAGE = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);

    /** What a wright that carries a block for its player shows, see {@link com.wrights.drone.carry.CarryLook}; else empty. */
    private static final EntityDataAccessor<CompoundTag> CARRY = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.COMPOUND_TAG);

    /** Not waiting — actively flying to or placing the current block. */
    public static final int WAIT_NONE = 0;
    public static final int WAIT_FLOOR = 1;
    public static final int WAIT_ITEMS = 2;
    public static final int WAIT_CHUNK = 3;
    public static final int WAIT_IDLE = 4;
    public static final int WAIT_HOME = 5;
    public static final int WAIT_SHELTER = 6;
    public static final int WAIT_PAUSED = 7;
    /** Mining: this block waits until the tunnel to it is dug. */
    public static final int WAIT_TUNNEL = 8;

    private boolean stranded;
    /** Cosmetic Manage-add fly-in; not a job crew member. */
    private int returnTicks;
    private int returnLimit;
    /** Ticks to stay at the hatch after spawn so a launch is visible before the cruise. */
    private int launchTicks;
    /** Client only: Fabricator Head closure this tick and last tick, see {@link #grip(float)}. */
    private float grip;
    private float gripO;
    /** Client only: it carried a block for a player last tick. */
    private boolean carried;
    /** Client only: {@link #dockShrink()} at a worn port this tick and last tick, see {@link #portal(float)}. */
    private float portal;
    private float portalO;
    private final PortalTrip trip = new PortalTrip();
    /** The trip out knows how long it takes. */
    private boolean timed = true;
    /** Client only: ticks since the stage of the trip last changed. */
    private int stageTicks;
    /** Client only: the last portal it went through, how long ago it began to open, and where the wright rested then. */
    private PortalTrip.Stage openedFor = PortalTrip.Stage.NONE;
    private int openedTicks;
    @Nullable
    private Vec3 openedAt;
    /** Ticks to pass the force field of a worn port, going home and leaving. */
    public static final int PACK_IN_TICKS = 28;
    public static final int PACK_OUT_TICKS = 24;
    /** Ticks a wright stays, unseen, inside a worn port before it is put away. */
    private static final int PACK_SETTLE_TICKS = 4;
    /** Speed for holding the hover point behind a walking or sprinting wearer. */
    private static final double PACK_FOLLOW_STEP = 0.45D;
    /** The head closes on or lets go of its cargo over five ticks. */
    private static final float GRIP_STEP = 0.2F;
    /**
     * Phases of the return to a worn port: 0 cruise to just outside the door, 1 slow fly into the hatch,
     * 2 hold at the hatch before discard. A placed port has its {@link PortalTrip}.
     */
    private int dockPhase;
    private int dockSettleTicks;
    private static final double APPROACH_ARRIVE_SQR = 0.36D;
    private UUID ownerId;
    private UUID unitId;
    private String unitName = "";
    /** All else its item carried. */
    private net.minecraft.core.component.DataComponentPatch unitExtra = net.minecraft.core.component.DataComponentPatch.EMPTY;
    /** Null = personal wrightport (player back). Set = placed wrightport block. */
    @Nullable
    private BlockPos homePort;
    /** Set while this wright carries items between tagged chests. The haul, not a job, decides where it flies. */
    private UUID haulTrip;
    private boolean surveying;
    /** Server-side haul totals for the cargo icon under the wright (majority / last-picked). */
    private final List<HaulLine> haul = new ArrayList<>();
    private int haulSeq;
    /** Ticks between two sounds of the same wright at work; it can place or dig many blocks in one. */
    private static final int WORK_SOUND_TICKS = 8;
    private int workSoundAt = -WORK_SOUND_TICKS;

    public DroneEntity(EntityType<? extends DroneEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /** Out on a survey. {@link com.wrights.ore.SurveyFleet} decides where it flies. */
    public void setSurveying(boolean surveying) {
        this.surveying = surveying;
    }

    public int beam() {
        return this.entityData.get(BEAM);
    }

    public void setBeam(int age) {
        this.entityData.set(BEAM, age);
    }

    /** The light is seen when the wright itself is above the view. */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        var box = super.getBoundingBoxForCulling();
        if (this.openedAt != null && this.openedTicks < 20) {
            // The portal lies above it, and stays for a moment where it was.
            box = box.inflate(0.6D).expandTowards(0.0D, PortalTrip.PORTAL_Y, 0.0D);
        }
        return beam() > 0 ? box.inflate(2, 0, 2).expandTowards(0, -BEAM_LENGTH, 0) : box;
    }

    public void setHaulTrip(@Nullable UUID trip) {
        this.haulTrip = trip;
    }

    public void setHomePort(@Nullable BlockPos homePort) {
        this.homePort = homePort == null ? null : homePort.immutable();
    }

    @Nullable
    public BlockPos homePort() {
        return homePort;
    }

    /** The dock this wright left was broken. It still flies back, then looks for somewhere to go. */
    public void strand(@Nullable UUID unit, @Nullable String name, net.minecraft.core.component.DataComponentPatch extra) {
        this.stranded = true;
        if (unit != null) {
            this.unitId = unit;
        }
        if (name != null && !name.isBlank()) {
            this.unitName = name;
        }
        if (!extra.isEmpty()) {
            this.unitExtra = extra;
        }
    }

    private com.wrights.drone.Swarm.Unit unit() {
        return new com.wrights.drone.Swarm.Unit(this.unitId, parts(), this.unitName, this.unitExtra);
    }

    public boolean stranded() {
        return this.stranded;
    }

    public boolean returning() {
        return this.entityData.get(RETURNING);
    }

    /** The player this wright works for, set when it is sent home. */
    @Nullable
    public UUID ownerId() {
        return this.ownerId;
    }

    public void forgetStrand() {
        this.stranded = false;
    }

    /**
     * Stay in the air and take the next job. Does not fly home first.
     */
    public void continueTo(UUID jobId) {
        setReturning(false);
        this.trip.again();
        syncStage();
        this.returnTicks = 0;
        this.dockPhase = 0;
        this.dockSettleTicks = 0;
        setDockShrink(0.0F);
        setPackOwner(-1);
        this.launchTicks = 0;
        setJobId(jobId);
        clearCurrentBlock();
        setWorkStatus(ItemStack.EMPTY, ItemStack.EMPTY, WAIT_NONE);
        if (this.unitId != null) {
            com.wrights.job.WrightFlights.releaseReturn(this.unitId);
        }
    }

    /** The port wright this flyer stands for. Set while it is out, so a return cannot be double-booked. */
    public void assignUnit(@Nullable UUID unit) {
        if (unit != null) {
            this.unitId = unit;
        }
    }

    @Nullable
    public UUID unitId() {
        return this.unitId;
    }

    /** Saves a wright whose dock is already gone, when it will not get to fly home. */
    public void recoverIfStranded() {
        if (!this.stranded || !(this.level() instanceof ServerLevel server)) {
            return;
        }
        this.stranded = false;
        ServerPlayer player = this.ownerId == null ? null : server.getServer().getPlayerList().getPlayer(this.ownerId);
        BlockPos where = this.homePort != null ? this.homePort : this.blockPosition();
        BlockPos docked = com.wrights.drone.DockRecovery.recover(server, player, this.ownerId, where, unit());
        if (this.unitId == null) {
            return;
        }
        if (docked != null) {
            com.wrights.job.DroneFleet.noteDocked(server.getServer(), this.unitId, docked);
        } else {
            com.wrights.job.DroneFleet.noteReleased(server.getServer(), this.unitId);
        }
    }

    /** It just placed a block, or dug one out. Heard now and then, beside the block's own sound. */
    public void workSound(boolean digs) {
        if (this.tickCount - this.workSoundAt < WORK_SOUND_TICKS) {
            return;
        }
        this.workSoundAt = this.tickCount;
        WrightSounds.at(this, digs ? ModSounds.WRIGHT_DIG.get() : ModSounds.WRIGHT_PLACE.get(), 0.25F, 0.9F + this.random.nextFloat() * 0.2F);
    }

    /** Last manage-add dock height so consecutive arrivals do not stack on the same Y. */
    private static int lastDockHeight = -1;

    /** Leaves the personal port behind the player, aimed at the work site. */
    public void departFromPlayer(ServerPlayer player, Vec3 work, int lane, int lanes) {
        setHomePort(null);
        Vec3 from = WrightHomes.doorApproach(player);
        launchToward(from, work, lane, lanes, player.getYRot());
        this.launchTicks = PACK_OUT_TICKS;
        setPackOwner(player.getId());
        setDockShrink(1.0F);
        WrightSounds.pack(player, ModSounds.WRIGHT_TAKEOFF.get());
    }

    /** Leaves a placed wrightport and comes home to the same one. */
    public void departFromBlock(BlockPos port, Vec3 work, int lane, int lanes) {
        departFromBlock(port, port, work, lane, lanes);
    }

    /**
     * Leaves a placed wrightport through the portal above it, and comes out of another one at the work site.
     *
     * @param from the port it leaves
     * @param home the port it comes back to, which can be another one
     */
    public void departFromBlock(BlockPos from, BlockPos home, Vec3 work, int lane, int lanes) {
        setHomePort(home);
        if (!(this.level() instanceof ServerLevel server)) {
            return;
        }
        if (!server.isPositionEntityTicking(from) || !server.isPositionEntityTicking(BlockPos.containing(work))) {
            // Where a chunk is loaded but sleeps, the way through the portal would stand still, so it flies as far as it can.
            launchToward(WrightHomes.lip(from), work, lane, lanes, 0.0F);
            beginLaunch();
            WrightSounds.port(server, from, ModSounds.WRIGHTPORT_LAUNCH.get());
            return;
        }
        Vec3 hatch = WrightHomes.hatch(from);
        float yaw = (float) (Mth.atan2(work.z - hatch.z, work.x - hatch.x) * Mth.RAD_TO_DEG) - 90.0F;
        placeAt(hatch, yaw);
        boolean free = WrightHomes.canLaunch(server, from);
        int turn = free ? PortalTrip.turn(GlobalPos.of(server.dimension(), from), server.getGameTime()) : 0;
        this.trip.leave(from, work, turn, free);
        this.timed = false;
        syncStage();
    }

    /** Goes through a portal where it is and out of another one at {@code work}, which is too far away to fly to. */
    public void hop(Vec3 work) {
        this.trip.hop(this.blockPosition(), work, PortalTrip.flight(this.position().distanceTo(work), rotor()));
        this.timed = true;
        syncStage();
    }

    /** Tells a wright that is still {@link #launching} where its work is now, so that it does not come out where others have finished. */
    public void headFor(Vec3 work) {
        if (this.trip.out() && this.level() instanceof ServerLevel server && server.isPositionEntityTicking(BlockPos.containing(work))) {
            this.trip.aim(work);
        }
    }

    private void placeAt(Vec3 at, float yaw) {
        this.moveTo(at.x, at.y, at.z, yaw, 0.0F);
        this.setOldPosAndRot();
    }

    private void syncStage() {
        int stage = this.trip.stage().ordinal();
        if (this.entityData.get(PORTAL_STAGE) != stage) {
            this.entityData.set(PORTAL_STAGE, stage);
        }
    }

    /** Where it is on its way through the portals of a placed port. */
    public PortalTrip.Stage portalStage() {
        return PortalTrip.Stage.values()[Mth.clamp(this.entityData.get(PORTAL_STAGE), 0, PortalTrip.Stage.values().length - 1)];
    }

    /** Client only: ticks since {@link #portalStage} last changed. */
    public int stageTicks() {
        return this.stageTicks;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PORTAL_STAGE.equals(key) && this.level().isClientSide) {
            this.stageTicks = 0;
            if (portalStage().portal()) {
                this.openedFor = portalStage();
                this.openedTicks = 0;
                this.openedAt = this.position();
            }
        }
    }

    public PortalTrip.Stage openedFor() {
        return this.openedFor;
    }

    public int openedTicks() {
        return this.openedTicks;
    }

    @Nullable
    public Vec3 openedAt() {
        return this.openedAt;
    }

    /** Hold at the hatch so the door opens and the wright is seen leaving before it cruises. */
    public void beginLaunch() {
        this.launchTicks = LAUNCH_TICKS;
    }

    private static final int LAUNCH_TICKS = 10;
    /** Blocks of the way it does not have to fly: it would start in front of the port, and stop before the middle of the block. */
    private static final double LEAD = 1.25D;

    /** On its way out. Its work waits until it is there. In a chunk that is loaded but sleeps nothing counts down, so there it leaves at once, or its job would wait for ever. */
    public boolean launching() {
        return (this.launchTicks > 0 || this.trip.leaving()) && !(this.level() instanceof ServerLevel server && !server.isPositionEntityTicking(this.blockPosition()));
    }

    private void launchToward(Vec3 from, Vec3 work, int lane, int lanes, float fallbackYaw) {
        Vec3 toward = work.subtract(from);
        if (toward.lengthSqr() < 1.0E-4D) {
            toward = new Vec3(0.0D, 0.0D, 1.0D);
        }
        toward = toward.normalize();
        Vec3 side = new Vec3(-toward.z, 0.0D, toward.x);
        if (side.lengthSqr() < 1.0E-4D) {
            side = new Vec3(1.0D, 0.0D, 0.0D);
        } else {
            side = side.normalize();
        }
        double spread = lanes <= 1 ? 0.0D : (lane - (lanes - 1) * 0.5D) * 0.45D;
        // Start at the hatch, then a short lift so the exit reads as leaving home — not a pop on site.
        Vec3 start = from.add(0.0D, 0.35D, 0.0D).add(side.scale(spread)).add(toward.scale(0.15D));
        float yaw = (float) (Mth.atan2(toward.z, toward.x) * Mth.RAD_TO_DEG) - 90.0F;
        if (!Float.isFinite(yaw)) {
            yaw = fallbackYaw;
        }
        this.moveTo(start.x, start.y, start.z, yaw, 0.0F);
        this.setYRot(yaw);
        this.xo = start.x;
        this.yo = start.y;
        this.zo = start.z;
        this.xOld = start.x;
        this.yOld = start.y;
        this.zOld = start.z;
    }

    /**
     * Cosmetic fly-in when a wright is added from Manage. Already counted in the hangar —
     * this entity only shows the dock, then discards.
     */
    public void dockIn(ServerPlayer player, @Nullable BlockPos port, int slot, int count) {
        setReturning(true);
        this.returnTicks = 0;
        this.dockPhase = 0;
        this.dockSettleTicks = 0;
        setDockShrink(0.0F);
        setPackOwner(-1);
        this.launchTicks = 0;
        this.ownerId = player.getUUID();
        this.unitId = null;
        this.setJobId(null);
        setWorkStatus(ItemStack.EMPTY, ItemStack.EMPTY, WAIT_HOME);
        setHomePort(port);
        if (port != null) {
            placeAt(WrightHomes.hatch(port), player.getYRot());
            this.trip.land(port, PortalTrip.turn(GlobalPos.of(this.level().dimension(), port), this.level().getGameTime()));
            syncStage();
            this.returnLimit = returnBudget(this.position());
            return;
        }
        Vec3 above = WrightHomes.WornPack.of(player, nextDockHeight()).highSlot(slot, count);
        this.moveTo(above.x, above.y, above.z, player.getYRot(), 0.0F);
        this.setYRot(player.getYRot());
        this.returnLimit = returnBudget(WrightHomes.behindPlayer(player));
    }

    /** Random 30–35 blocks above the dock; never repeats the previous manage-add pick. */
    private int nextDockHeight() {
        int height = 30 + this.getRandom().nextInt(6);
        if (height == lastDockHeight) {
            height = 30 + (height - 30 + 1 + this.getRandom().nextInt(5)) % 6;
        }
        lastDockHeight = height;
        return height;
    }

    /**
     * Match {@link com.wrights.entity.ModEntities} tracking (10 chunks). Inside this, a return always
     * flies from the job — ~100 blocks when you leave range must cruise, not snap above you.
     * Only beyond tracking / practical render range do we snap high above the dock.
     */
    private static final double HOME_SNAP_BLOCKS = 160.0D;

    /** Returns to the personal port (behind the player), or through the portals to a placed wrightport. */
    public void flyHome(ServerPlayer player, int slot, int count, @Nullable BlockPos port) {
        setReturning(true);
        this.returnTicks = 0;
        this.dockPhase = 0;
        this.dockSettleTicks = 0;
        setDockShrink(0.0F);
        setPackOwner(-1);
        this.launchTicks = 0;
        this.ownerId = player.getUUID();
        this.setJobId(null);
        // Keep carried haul for the flight home; only clear the place/mine preview.
        clearCurrentBlock();
        setWorkStatus(ItemStack.EMPTY, ItemStack.EMPTY, WAIT_HOME);
        setHomePort(port);
        Vec3 dock = port != null ? WrightHomes.hatch(port) : WrightHomes.behindPlayer(player);
        double dist = this.position().distanceTo(dock);
        if (port != null) {
            // In teleport mode it is not out of sight longer than it has to be.
            this.trip.goHome(port, this.position(), WrightsConfig.flyHome() ? PortalTrip.flight(dist, this.rotor()) : 0);
            syncStage();
            this.returnLimit = returnBudget(dock);
            if (this.unitId != null && !this.level().isClientSide) {
                com.wrights.job.WrightFlights.holdReturn(this.unitId);
            }
            return;
        }
        this.trip.clear();
        syncStage();
        // Prefer flying from the job. Snap high above the dock only when teleport mode is on, or the
        // run home is outside entity tracking / render range.
        boolean snap = !WrightsConfig.flyHome() || dist > HOME_SNAP_BLOCKS;
        if (snap) {
            Vec3 above = returnAbove(player, slot, count, dist > HOME_SNAP_BLOCKS);
            this.moveTo(above.x, above.y, above.z, player.getYRot(), 0.0F);
            this.setYRot(player.getYRot());
        }
        this.returnLimit = returnBudget(dock);
        if (this.unitId != null && !this.level().isClientSide) {
            com.wrights.job.WrightFlights.holdReturn(this.unitId);
        }
    }

    /**
     * Centered above the worn port. Far snaps use Manage-add height; near teleport-mode uses a short drop.
     */
    private Vec3 returnAbove(ServerPlayer player, int slot, int count, boolean far) {
        double lift = far ? nextDockHeight() : 4.0D;
        return WrightHomes.WornPack.of(player, lift).highSlot(slot, count);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && this.unitId != null && this.level() instanceof ServerLevel) {
            com.wrights.job.WrightFlights.releaseReturn(this.unitId);
        }
        super.remove(reason);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(JOB_ID, "");
        builder.define(ROTOR, com.wrights.drone.WrightTier.SCOUT);
        builder.define(FABRICATOR, com.wrights.drone.WrightTier.SCOUT);
        builder.define(CORE, com.wrights.drone.WrightTier.SCOUT);
        builder.define(CHASSIS, com.wrights.drone.WrightTier.SCOUT);
        builder.define(CARRIED, ItemStack.EMPTY);
        builder.define(CURRENT_BLOCK, ItemStack.EMPTY);
        builder.define(NEXT_BLOCK, ItemStack.EMPTY);
        builder.define(WAIT_REASON, WAIT_NONE);
        builder.define(BEAM, 0);
        builder.define(RETURNING, false);
        builder.define(DOCK_SHRINK, 0.0F);
        builder.define(PACK_OWNER, -1);
        builder.define(CARRY, new CompoundTag());
        builder.define(PORTAL_STAGE, PortalTrip.Stage.NONE.ordinal());
    }

    /** Shows a block carried for this player. {@link com.wrights.drone.carry.CarryFollow} moves it from now on. */
    public void carry(UUID owner, UUID unit, CompoundTag look) {
        this.ownerId = owner;
        this.unitId = unit;
        this.entityData.set(CARRY, look);
    }

    public void letGo() {
        this.entityData.set(CARRY, new CompoundTag());
    }

    public boolean carrying() {
        return !this.entityData.get(CARRY).isEmpty();
    }

    public CompoundTag carryLook() {
        return this.entityData.get(CARRY);
    }

    /** One that carries is made again when its player is back; the block is in the carry list. */
    @Override
    public boolean shouldBeSaved() {
        return !carrying() && super.shouldBeSaved();
    }

    private void setReturning(boolean value) {
        if (this.entityData.get(RETURNING) != value) {
            this.entityData.set(RETURNING, value);
        }
        if (!value) {
            setDockShrink(0.0F);
        }
    }

    private void setDockShrink(float value) {
        float next = Mth.clamp(value, 0.0F, 1.0F);
        if (Math.abs(this.entityData.get(DOCK_SHRINK) - next) > 0.001F) {
            this.entityData.set(DOCK_SHRINK, next);
        }
    }

    private void setPackOwner(int entityId) {
        if (this.entityData.get(PACK_OWNER) != entityId) {
            this.entityData.set(PACK_OWNER, entityId);
        }
    }

    /** Entity id of the player whose worn port this wright is passing through right now, or -1. */
    public int packOwner() {
        return this.entityData.get(PACK_OWNER);
    }

    /** Client only: how far into a worn port this wright is, 0 hovering behind it to 1 gone inside. */
    public float portal(float partialTick) {
        if (this.tickCount == 0) {
            return packOwner() >= 0 ? dockShrink() : 0.0F;
        }
        return Mth.lerp(partialTick, this.portalO, this.portal);
    }

    /** 0 in front of a worn port, 1 when it is inside. */
    public float dockShrink() {
        return this.entityData.get(DOCK_SHRINK);
    }

    /** Client only: how far the Fabricator Head has closed on its cargo, 0 open to 1 holding, for the renderer. */
    public float grip(float partialTick) {
        return Mth.lerp(partialTick, this.gripO, this.grip);
    }

    /** The drop this wright is bringing home. Empty while it is still on the way out. */
    public ItemStack carried() {
        return this.entityData.get(CARRIED);
    }

    /** Replace the haul with one stack (NBT load / clear). */
    public void setCarried(ItemStack stack) {
        this.haul.clear();
        this.haulSeq = 0;
        if (stack == null || stack.isEmpty()) {
            this.entityData.set(CARRIED, ItemStack.EMPTY);
            return;
        }
        this.haul.add(new HaulLine(stack.copyWithCount(1), Math.max(1, stack.getCount()), ++this.haulSeq));
        this.entityData.set(CARRIED, stack.copyWithCount(1));
    }

    /**
     * Fold mined drops into this wright’s haul, then show the type with the highest total.
     * Ties go to the type picked most recently.
     */
    public void takeHaul(Iterable<ItemStack> stacks) {
        if (this.level().isClientSide || stacks == null) {
            return;
        }
        boolean changed = false;
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            HaulLine line = null;
            for (HaulLine entry : this.haul) {
                if (ItemStack.isSameItemSameComponents(entry.sample, stack)) {
                    line = entry;
                    break;
                }
            }
            if (line == null) {
                line = new HaulLine(stack.copyWithCount(1), 0, 0);
                this.haul.add(line);
            }
            line.count += Math.max(1, stack.getCount());
            line.order = ++this.haulSeq;
            changed = true;
        }
        if (changed) {
            refreshHaulDisplay();
        }
    }

    private void refreshHaulDisplay() {
        HaulLine best = null;
        for (HaulLine line : this.haul) {
            if (best == null
                    || line.count > best.count
                    || (line.count == best.count && line.order > best.order)) {
                best = line;
            }
        }
        ItemStack show = best == null ? ItemStack.EMPTY : best.sample.copyWithCount(1);
        if (!ItemStack.isSameItemSameComponents(show, this.entityData.get(CARRIED))) {
            this.entityData.set(CARRIED, show);
        }
    }

    /**
     * Block rendered under the wright.
     * <ul>
     *   <li>Place / Shape / Exchange outbound: {@link #currentBlock()} is the material being placed.</li>
     *   <li>Mine: current stays empty until {@link #takeHaul} fills carried after the break.</li>
     *   <li>Exchange (void off): after the swap, current clears so carried (old block) shows;
     *       void on never hauls, so place material stays.</li>
     *   <li>Homebound: always {@link #carried()}.</li>
     * </ul>
     */
    public ItemStack displayCargo() {
        // Homebound (or WAIT_HOME) always shows haul — never the old place preview.
        if (returning() || waitReason() == WAIT_HOME) {
            return carried();
        }
        ItemStack placing = currentBlock();
        if (!placing.isEmpty()) {
            return placing;
        }
        return carried();
    }

    /** Drop the place/mine preview so {@link #displayCargo()} can show haul. */
    public void clearCurrentBlock() {
        if (!this.entityData.get(CURRENT_BLOCK).isEmpty()) {
            this.entityData.set(CURRENT_BLOCK, ItemStack.EMPTY);
        }
    }

    private static final class HaulLine {
        private final ItemStack sample;
        private int count;
        private int order;

        private HaulLine(ItemStack sample, int count, int order) {
            this.sample = sample;
            this.count = count;
            this.order = order;
        }
    }

    /** Block this wright is placing or waiting on right now. */
    public ItemStack currentBlock() {
        return this.entityData.get(CURRENT_BLOCK);
    }

    /** Next schematic block after the current one in this wright's share. */
    public ItemStack nextBlock() {
        return this.entityData.get(NEXT_BLOCK);
    }

    public int waitReason() {
        return this.entityData.get(WAIT_REASON);
    }

    public void setWorkStatus(ItemStack current, ItemStack next, int waitReason) {
        ItemStack cur = current == null || current.isEmpty() ? ItemStack.EMPTY : current.copyWithCount(1);
        ItemStack nxt = next == null || next.isEmpty() ? ItemStack.EMPTY : next.copyWithCount(1);
        // Only dirty synched data when something actually changed — avoids per-tick client snaps.
        if (waitReason != this.entityData.get(WAIT_REASON)) {
            this.entityData.set(WAIT_REASON, waitReason);
        }
        if (!ItemStack.isSameItemSameComponents(cur, this.entityData.get(CURRENT_BLOCK))) {
            this.entityData.set(CURRENT_BLOCK, cur);
        }
        if (!ItemStack.isSameItemSameComponents(nxt, this.entityData.get(NEXT_BLOCK))) {
            this.entityData.set(NEXT_BLOCK, nxt);
        }
    }

    public void clearWorkStatus() {
        setWorkStatus(ItemStack.EMPTY, ItemStack.EMPTY, WAIT_NONE);
    }

    /** Rotor tier; sets flight speed and which rotors are drawn. */
    public int rotor() {
        return com.wrights.drone.WrightTier.clamp(this.entityData.get(ROTOR));
    }

    /** Fabricator tier; sets operation reach and which fabricator head is drawn. */
    public int fabricator() {
        return com.wrights.drone.WrightTier.clamp(this.entityData.get(FABRICATOR));
    }

    /** Power Core tier; sets energy per block and which core is drawn on the chassis. */
    public int core() {
        return com.wrights.drone.WrightTier.clamp(this.entityData.get(CORE));
    }

    public com.wrights.drone.Loadout parts() {
        return new com.wrights.drone.Loadout(rotor(), fabricator(), core(), this.entityData.get(CHASSIS));
    }

    public void setParts(com.wrights.drone.Loadout parts) {
        this.entityData.set(ROTOR, parts.rotor());
        this.entityData.set(FABRICATOR, parts.fabricator());
        this.entityData.set(CORE, parts.core());
        this.entityData.set(CHASSIS, parts.chassis());
    }

    public Optional<UUID> jobId() {
        String raw = this.entityData.get(JOB_ID);
        if (raw == null || raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public void setJobId(UUID id) {
        this.entityData.set(JOB_ID, id == null ? "" : id.toString());
    }

    private int returnBudget(Vec3 dock) {
        double dist = this.position().distanceTo(dock);
        int ticks = 160 + (int) Math.ceil(dist / 0.15D);
        return Math.min(ticks, 12000);
    }

    /** Cruise toward the door of a worn port; slower near it. */
    private double returnStep(Vec3 target) {
        double distSqr = this.distanceToSqr(target);
        if (distSqr < 25.0D) {
            return 0.42D;
        }
        double step = WrightTier.flyClose(this.rotor());
        if (distSqr > 64.0D) {
            step *= 2.1D;
        }
        return step;
    }

    public void moveToward(Vec3 target, double step) {
        Vec3 current = this.position();
        Vec3 delta = target.subtract(current);
        double distance = delta.length();
        if (distance > 1.0E-4) {
            Vec3 stepDelta = distance > step ? delta.scale(step / distance) : delta;
            current = current.add(stepDelta);
        }
        double dx = target.x - current.x;
        double dz = target.z - current.z;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        this.moveTo(current.x, current.y, current.z, yaw, 0.0F);
        this.setYRot(yaw);
    }

    @Override
    public void tick() {
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level().isClientSide) {
            boolean carries = carrying();
            if (this.carried && !carries && displayCargo().isEmpty()) {
                // Set down. The claw was open already, and a light would close on nothing.
                this.grip = 0.0F;
            }
            this.carried = carries;
            this.gripO = this.grip;
            this.grip = Mth.approach(this.grip, displayCargo().isEmpty() && !carries ? 0.0F : 1.0F, GRIP_STEP);
            float inside = packOwner() >= 0 ? dockShrink() : 0.0F;
            this.portalO = this.tickCount <= 1 ? inside : this.portal;
            this.portal = inside;
            this.stageTicks++;
            this.openedTicks++;
            if (portalStage().atPort() || portalStage().hidden()) {
                if (this.level().getBlockEntity(this.blockPosition()) instanceof WrightportBlockEntity port) {
                    port.openHatch();
                }
            }
            return;
        }
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (this.unitId != null) {
            com.wrights.job.WrightFlights.noteFlyer(this.unitId, this);
        }
        if (carrying()) {
            if (!com.wrights.drone.carry.CarryFollow.keeps(this)) {
                this.discard();
            }
            return;
        }
        if (this.launchTicks > 0) {
            this.launchTicks--;
            if (packOwner() >= 0 && !returning()) {
                setDockShrink(this.launchTicks / (float) PACK_OUT_TICKS);
                if (this.launchTicks == 0) {
                    setPackOwner(-1);
                }
            }
        }
        if (this.trip.out()) {
            travelOut(serverLevel);
        }
        if (returning()) {
            if (this.unitId != null) {
                com.wrights.job.WrightFlights.holdReturn(this.unitId);
            }
            ServerPlayer player = this.ownerId == null ? null : serverLevel.getServer().getPlayerList().getPlayer(this.ownerId);
            if (!this.stranded && (player == null || player.level() != this.level())) {
                this.discard();
                return;
            }
            if (this.homePort != null) {
                travelHome(serverLevel, player);
                return;
            }
            if (player == null || player.level() != this.level()) {
                finishReturn(serverLevel, player, this.blockPosition());
                return;
            }
            // Fresh pack pose each tick so turning / walking keeps the door line locked.
            WrightHomes.WornPack pack = WrightHomes.WornPack.of(player);
            Vec3 hatch = pack.hatch();
            Vec3 approach = pack.door();
            if (this.returnLimit <= 0) {
                this.returnLimit = returnBudget(hatch);
            }
            boolean timedOut = ++this.returnTicks > this.returnLimit;
            BlockPos arrivedAt = this.blockPosition();
            if (timedOut) {
                finishReturn(serverLevel, player, arrivedAt);
                return;
            }
            if (this.dockPhase >= 1) {
                enterPack(serverLevel, player, approach, hatch, arrivedAt);
                return;
            }
            setDockShrink(0.0F);
            if (this.distanceToSqr(approach) <= APPROACH_ARRIVE_SQR) {
                this.dockPhase = 1;
                return;
            }
            this.moveToward(approach, returnStep(approach));
            return;
        }
        if (this.surveying) {
            if (!com.wrights.ore.SurveyFleet.flies(serverLevel.getServer(), this.unitId, this.getUUID())) {
                this.discard();
            }
            return;
        }
        if (this.haulTrip != null) {
            if (!com.wrights.logistics.HaulFleet.flies(serverLevel, this.haulTrip, this.getUUID())) {
                this.discard();
            }
            return;
        }
        Optional<UUID> id = jobId();
        SchematicLibrary library = SchematicLibrary.get(serverLevel.getServer());
        BuildJob job = id.flatMap(library::job).orElse(null);
        if (job == null || !job.ownsDrone(this.getUUID())) {
            this.discard();
        }
    }

    /** From a placed port through the portals to its work. */
    private void travelOut(ServerLevel level) {
        Vec3 far = this.trip.far();
        if (!this.timed) {
            // Not earlier: it gets its parts after it was sent.
            this.timed = true;
            this.trip.takes(LAUNCH_TICKS + PortalTrip.flight(WrightHomes.lip(this.blockPosition()).distanceTo(far) - LEAD, rotor()));
        }
        switch (this.trip.tick()) {
            case RISES -> WrightSounds.port(level, this.blockPosition(), ModSounds.WRIGHTPORT_LAUNCH.get());
            case MOVE -> {
                if (level.isPositionEntityTicking(BlockPos.containing(far))) {
                    placeAt(far, this.getYRot());
                    this.trip.moved();
                } else {
                    this.trip.hold();
                }
            }
            case EMERGE -> this.trip.emerge();
            default -> {
            }
        }
        syncStage();
    }

    /**
     * Back through the portals into a placed port. When something is in the way above it, or it is not loaded or not there, the
     * wright is home without being seen: it is never kept out.
     */
    private void travelHome(ServerLevel level, @Nullable ServerPlayer player) {
        if (!this.trip.home()) {
            // One that was saved before there were portals.
            this.trip.goHome(this.homePort, this.position(), 0);
        }
        if (this.returnLimit <= 0) {
            this.returnLimit = returnBudget(WrightHomes.hatch(this.homePort));
        }
        if (++this.returnTicks > this.returnLimit) {
            finishReturn(level, player, this.homePort);
            return;
        }
        switch (this.trip.tick()) {
            case MOVE -> {
                if (!level.isPositionEntityTicking(this.homePort)) {
                    finishReturn(level, player, this.homePort);
                    return;
                }
                placeAt(WrightHomes.hatch(this.homePort), this.getYRot());
                this.trip.moved();
            }
            case EMERGE -> {
                WrightSounds.port(level, this.homePort, ModSounds.WRIGHTPORT_DOCK.get());
                if (!WrightportBlock.isPort(level, this.homePort) || !WrightHomes.canLaunch(level, this.homePort)) {
                    finishReturn(level, player, this.homePort);
                    return;
                }
                this.trip.emerge();
            }
            case DONE -> {
                finishReturn(level, player, this.homePort);
                return;
            }
            default -> {
            }
        }
        syncStage();
    }

    /**
     * Last leg into a worn port. The wright hovers behind the wearer while {@link #dockShrink()} counts up;
     * clients draw it flying through the ring by that number, so it lines up however the wearer moves.
     */
    private void enterPack(ServerLevel level, ServerPlayer player, Vec3 door, Vec3 hatch, BlockPos arrivedAt) {
        setPackOwner(player.getId());
        if (this.dockPhase == 1) {
            moveToward(door, PACK_FOLLOW_STEP);
            float yaw = (float) (Mth.atan2(hatch.z - door.z, hatch.x - door.x) * Mth.RAD_TO_DEG) - 90.0F;
            this.moveTo(this.getX(), this.getY(), this.getZ(), yaw, 0.0F);
            setDockShrink(dockShrink() + 1.0F / PACK_IN_TICKS);
            if (dockShrink() >= 0.999F) {
                this.dockPhase = 2;
                this.dockSettleTicks = PACK_SETTLE_TICKS;
                WrightSounds.pack(player, ModSounds.WRIGHT_DOCK.get());
            }
            return;
        }
        this.moveTo(hatch.x, hatch.y, hatch.z, this.getYRot(), 0.0F);
        if (--this.dockSettleTicks <= 0) {
            finishReturn(level, player, arrivedAt);
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        // Keep pace with clientTrackingRange(10) so a ~100–160 block cruise home stays drawn.
        return distance < HOME_SNAP_BLOCKS * HOME_SNAP_BLOCKS;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("JobId")) {
            setJobId(tag.getUUID("JobId"));
        }
        if (tag.contains("Parts")) {
            com.wrights.drone.Loadout.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("Parts")).result().ifPresent(this::setParts);
        } else if (tag.contains("Tier")) {
            setParts(com.wrights.drone.Loadout.legacy(tag.getInt("Tier"), tag.contains("Ops") ? tag.getInt("Ops") : tag.getInt("Tier"),
                    com.wrights.drone.WrightTier.BASIC));
        }
        setReturning(tag.getBoolean("Returning"));
        if (tag.hasUUID("Owner")) {
            this.ownerId = tag.getUUID("Owner");
        }
        if (tag.contains("HomePort")) {
            this.homePort = NbtUtils.readBlockPos(tag, "HomePort").orElse(null);
        }
        this.stranded = tag.getBoolean("Stranded");
        if (tag.hasUUID("UnitId")) {
            this.unitId = tag.getUUID("UnitId");
        }
        if (returning() && this.unitId != null && this.level() instanceof ServerLevel) {
            com.wrights.job.WrightFlights.holdReturn(this.unitId);
        }
        this.unitName = tag.getString("UnitName");
        this.unitExtra = com.wrights.drone.Swarm.readExtra(tag, "UnitExtra", this.registryAccess());
        if (tag.contains("Portal")) {
            this.trip.load(tag.getCompound("Portal"));
            syncStage();
        }
        if (tag.contains("Carried")) {
            setCarried(ItemStack.parseOptional(this.registryAccess(), tag.getCompound("Carried")));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        jobId().ifPresent(id -> tag.putUUID("JobId", id));
        com.wrights.drone.Loadout.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, parts()).result().ifPresent(parts -> tag.put("Parts", parts));
        tag.putBoolean("Returning", returning());
        if (this.ownerId != null) {
            tag.putUUID("Owner", this.ownerId);
        }
        if (this.homePort != null) {
            tag.put("HomePort", NbtUtils.writeBlockPos(this.homePort));
        }
        if (this.stranded) {
            tag.putBoolean("Stranded", true);
        }
        if (this.unitId != null) {
            tag.putUUID("UnitId", this.unitId);
        }
        if (this.unitName != null && !this.unitName.isBlank()) {
            tag.putString("UnitName", this.unitName);
        }
        com.wrights.drone.Swarm.writeExtra(tag, "UnitExtra", this.unitExtra, this.registryAccess());
        CompoundTag portal = this.trip.save();
        if (portal != null) {
            tag.put("Portal", portal);
        }
        if (!carried().isEmpty()) {
            tag.put("Carried", carried().save(this.registryAccess()));
        }
    }

    private void finishReturn(ServerLevel level, ServerPlayer player, BlockPos where) {
        if (this.stranded) {
            this.stranded = false;
            BlockPos docked = com.wrights.drone.DockRecovery.recover(level, player, this.ownerId, where, unit());
            if (this.unitId != null) {
                if (docked != null) {
                    com.wrights.job.DroneFleet.noteDocked(level.getServer(), this.unitId, docked);
                } else {
                    com.wrights.job.DroneFleet.noteReleased(level.getServer(), this.unitId);
                }
            }
        }
        this.discard();
    }
}
