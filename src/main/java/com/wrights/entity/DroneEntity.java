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
import com.wrights.drone.PortHops;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.Wormholes;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.job.BuildJob;
import com.wrights.platform.Entities;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;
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
    /** How far a wright is into its port: 0 = in front of the worn one or above the placed one, 1 = gone inside. */
    private static final EntityDataAccessor<Float> DOCK_SHRINK = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.FLOAT);

    /** Entity id of the player whose worn port this wright is passing through right now, or -1. */
    private static final EntityDataAccessor<Integer> PACK_OWNER = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.INT);

    /** The {@link PortalTrip.Stage} of its way through the portals. */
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
    /** Client only: the same at a placed port, see {@link #dockScale}. */
    private float dock;
    private float dockO;
    private final PortalTrip trip = new PortalTrip();
    /** Client only: ticks since the stage of the trip last changed. */
    private int stageTicks;
    /** Client only: the last portal it went through, in which tick of the world it began to open, and where the wright rested then. */
    private PortalTrip.Stage openedFor = PortalTrip.Stage.NONE;
    private long openedSince;
    @Nullable
    private Vec3 openedAt;
    @Nullable
    private Vec3 hiddenAt;
    /** Client only: the player behind whose back that portal is, or -1. */
    private int openedBehind = -1;
    /** Ticks to pass the force field of a worn port without a portal, going home and leaving. */
    private static final int PACK_IN_TICKS = 28;
    public static final int PACK_OUT_TICKS = 24;
    /** Ticks a wright stays, unseen, inside a worn port before it is put away. */
    private static final int PACK_SETTLE_TICKS = 4;
    /** The way into a placed port without a portal: down through the roof, and a moment on its floor. */
    private static final double DOCK_ENTER_STEP = 0.18D;
    private static final double HATCH_ARRIVE_SQR = 0.04D;
    private static final int DOCK_SETTLE_TICKS = 20;
    /** Size of a wright inside a placed port. */
    public static final float DOCK_SCALE_END = 0.4F;
    /** Speed for holding the hover point behind a walking or sprinting wearer. */
    private static final double PACK_FOLLOW_STEP = 0.45D;
    /** The head closes on or lets go of its cargo over five ticks. */
    private static final float GRIP_STEP = 0.2F;
    /**
     * Phases of a return without a portal: 0 cruise to just outside the door, 1 slow fly into the hatch,
     * 2 hold at the hatch before discard. With one it has its {@link PortalTrip}.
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
    /** Whose wright it is, while it is out for work. That player's research says how it travels. */
    @Nullable
    private UUID worksFor;
    /** The place it last chose a way to, and the two ports it goes by to there, or null when it flies. Chosen again after a save. */
    @Nullable
    private Vec3 goal;
    @Nullable
    private PortHops.Way way;
    /** Ticks since it chose, ticks it may take to the first port, and ticks until its turn at the portal there, -1 before it has one. */
    private int choseAgo;
    private int wayLeft;
    private int turn = -1;
    /** On a long way: it keeps above the land. Until it is there. */
    private boolean cruises;
    /** Where it comes to while it rises out of a placed port. */
    @Nullable
    private Vec3 risesTo;
    /** Set while this wright carries items between tagged chests. The haul, not a job, decides where it flies. */
    private UUID haulTrip;
    private boolean surveying;
    private boolean tidying;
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

    /** Out to tidy a player's inventory. {@link com.wrights.tidy.TidyFleet} decides where it flies. */
    public void setTidying(boolean tidying) {
        this.tidying = tidying;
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
        if (this.openedAt != null && this.level().getGameTime() - this.openedSince < 20) {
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
        forgetWay();
        if (this.trip.home() && this.trip.crosses()) {
            // From the port it is at now. It chooses its way to the new work there.
            if (this.trip.inside() && this.homePort != null) {
                placeAt(PortHops.outside(this.homePort), this.getYRot());
            }
            this.trip.clear();
        } else {
            this.trip.again();
        }
        syncStage();
        this.returnTicks = 0;
        this.dockPhase = 0;
        this.dockSettleTicks = 0;
        setDockShrink(0.0F);
        setPackOwner(-1);
        this.launchTicks = 0;
        this.risesTo = null;
        this.cruises = true;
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

    /**
     * Leaves the personal port, aimed at the work site. An Apex with its own research goes out through the ring and into a portal
     * behind the player, and comes out of another one at the work site. With the Wormhole research every wright does so when it can
     * come out of a placed port near the work. Else it flies.
     */
    public void departFromPlayer(ServerPlayer player, Vec3 work, int lane, int lanes) {
        setHomePort(null);
        this.worksFor = player.getUUID();
        this.cruises = true;
        Vec3 from = WrightHomes.doorApproach(player);
        if (this.level() instanceof ServerLevel server) {
            boolean own = server.isPositionEntityTicking(BlockPos.containing(from)) && server.isPositionEntityTicking(BlockPos.containing(work)) && opens(server);
            PortHops.End out = own ? null : PortHops.leave(server, this.worksFor, PortHops.WORN, work, rotor());
            if (own || out != null) {
                int turn = PortalTrip.turn(player.getUUID(), server.getGameTime());
                if (own) {
                    this.trip.leavePack(player.blockPosition(), work, turn);
                } else {
                    this.trip.leaveFor(player.blockPosition(), out.spot(server, this.worksFor), true, out.worn(), turn);
                }
                stayBehind(server, player);
                syncStage();
                return;
            }
        }
        straightTo(work);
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
     * Leaves a placed wrightport. An Apex with its own research goes through the portal above it, and comes out of another one at
     * the work site. With the Wormhole research every wright does so when it can come out of another port near the work. Else it rises
     * out of the roof and flies.
     *
     * @param from the port it leaves
     * @param home the port it comes back to, which can be another one
     */
    public void departFromBlock(BlockPos from, BlockPos home, Vec3 work, int lane, int lanes) {
        setHomePort(home);
        if (!(this.level() instanceof ServerLevel server)) {
            return;
        }
        this.worksFor = server.getBlockEntity(from) instanceof WrightportBlockEntity port ? port.owner() : null;
        this.cruises = true;
        boolean awake = server.isPositionEntityTicking(from);
        // Where a chunk is loaded but sleeps, the way through the portal would stand still, so it flies as far as it can.
        boolean own = awake && server.isPositionEntityTicking(BlockPos.containing(work)) && opens(server);
        PortHops.End out = own ? null : PortHops.leave(server, this.worksFor, new PortHops.End(from.immutable()), work, rotor());
        if (!own && out == null) {
            straightTo(work);
            launchToward(WrightHomes.lip(from), work, lane, lanes, 0.0F);
            if (awake) {
                this.risesTo = this.position();
                placeAt(WrightHomes.hatch(from), this.getYRot());
                setDockShrink(1.0F);
            }
            beginLaunch();
            WrightSounds.port(server, from, ModSounds.WRIGHTPORT_LAUNCH.get());
            return;
        }
        Vec3 hatch = WrightHomes.hatch(from);
        float yaw = (float) (Mth.atan2(work.z - hatch.z, work.x - hatch.x) * Mth.RAD_TO_DEG) - 90.0F;
        placeAt(hatch, yaw);
        boolean free = WrightHomes.canLaunch(server, from);
        int turn = free ? PortalTrip.turn(GlobalPos.of(server.dimension(), from), server.getGameTime()) : 0;
        if (own) {
            this.trip.leave(from, work, turn, free);
        } else {
            this.trip.leaveFor(from, out.spot(server, this.worksFor), false, out.worn(), turn);
        }
        syncStage();
    }

    /**
     * One step of the way to there: through a wormhole of its own, by way of two ports, past land that is not loaded, or flying. Called again each tick
     * until it is there, but not while it is {@link #launching}.
     *
     * @param step how far it flies in this tick
     */
    public void travel(Vec3 target, double step) {
        if (this.level() instanceof ServerLevel server && !slip(target) && !cross(server, target) && !pass(server, target, step)) {
            fly(server, target, step);
        }
    }

    /** An Apex whose player has the research goes there through a small wormhole when it is far. Whether it does. */
    public boolean slip(Vec3 target) {
        if (!Wormholes.far(this.position().distanceTo(target)) || this.launchTicks > 0 || this.trip.leaving() || this.trip.home()
                || !(this.level() instanceof ServerLevel server) || !server.isPositionEntityTicking(this.blockPosition())
                || !server.isPositionEntityTicking(BlockPos.containing(target)) || !Wormholes.slips(server, worksFor(), parts())
                || Wormholes.beside(server, this.position(), target) == null) {
            return false;
        }
        this.trip.slip(this.blockPosition(), target);
        syncStage();
        return true;
    }

    /** A place so near the last one is on the same way, and it does not choose again sooner than after so many ticks. */
    private static final double SAME_GOAL_SQR = 16.0D;
    private static final int CHOOSE_TICKS = 10;
    /** So near a player's back it goes into the portal there. The player may be walking. */
    private static final double AT_PACK = 1.0D;

    /** Whether it is an Apex that opens portals wherever it is. All others use only those of the ports. */
    private boolean opens(ServerLevel server) {
        return Wormholes.slips(server, worksFor(), parts());
    }

    /** It has chosen to fly there. */
    private void straightTo(Vec3 goal) {
        forgetWay();
        this.goal = goal;
        this.choseAgo = 0;
    }

    private void forgetWay() {
        this.goal = null;
        this.way = null;
        this.turn = -1;
    }

    /**
     * By way of two ports of its player, when that is clearly quicker: to the first one, in through its portal and out of that of the
     * second. It chooses once for each place it goes to. Whether that was its step in this tick.
     */
    private boolean cross(ServerLevel server, Vec3 target) {
        if (returning() || this.launchTicks > 0 || this.trip.leaving()) {
            return false;
        }
        UUID player = worksFor();
        if (this.goal == null || this.goal.distanceToSqr(target) > SAME_GOAL_SQR && this.choseAgo >= CHOOSE_TICKS) {
            this.goal = target;
            this.choseAgo = 0;
            this.turn = -1;
            setOut(server, player, PortHops.choose(server, player, this.position(), target, rotor()));
        }
        if (this.way == null || !atFirst(server, player)) {
            return this.way != null;
        }
        PortHops.Way now = this.way;
        this.way = null;
        this.turn = -1;
        // Things may have changed on the way to here, and one end or both may be a player who walks.
        if (!now.open(server, player) || !now.quicker(server, player, this.position(), target, rotor())) {
            return false;
        }
        this.cruises = true;
        this.trip.cross(this.blockPosition(), now.out().spot(server, player), now.in().worn(), now.out().worn());
        goesIn(server, now);
        return true;
    }

    private void goesIn(ServerLevel server, PortHops.Way now) {
        portSound(server, now.in().worn(), true);
        stayBehind(server, wearer(server));
        syncStage();
    }

    private void setOut(ServerLevel server, @Nullable UUID player, @Nullable PortHops.Way way) {
        this.way = way;
        if (way != null) {
            Vec3 first = way.in().spot(server, player);
            this.wayLeft = 40 + 2 * PortalTrip.flown(first == null ? 0.0D : first.distanceTo(this.position()), rotor());
            this.cruises = true;
        }
    }

    /** One step to the first of the two ports. Whether it is there and may go in. When it cannot get there it has no {@link #way} any more. */
    private boolean atFirst(ServerLevel server, @Nullable UUID player) {
        Vec3 in = this.way.in().spot(server, player);
        if (in == null || --this.wayLeft < 0) {
            // The port is gone, or its player is too quick.
            this.way = null;
            return false;
        }
        double distance = this.position().distanceTo(in);
        if (distance > (this.way.in().worn() ? AT_PACK : 1.0E-3D) && this.turn < 0) {
            double step = com.wrights.drone.WrightTier.flyClose(rotor()) * (distance > NEAR ? 2.1D : 1.0D);
            if (!pass(server, in, step)) {
                fly(server, in, step);
            }
            return false;
        }
        if (this.turn < 0) {
            this.turn = PortalTrip.turn(this.way.in().key(server, player), server.getGameTime());
        }
        if (this.turn > 0) {
            this.turn--;
            moveToward(in, AT_PACK);
            return false;
        }
        return true;
    }

    @Nullable
    private PortHops.Way wayHome(ServerLevel server) {
        if (!WrightsConfig.flyHome()) {
            return null;
        }
        ServerPlayer player = wearer(server);
        if (this.homePort == null && player == null) {
            return null;
        }
        double away = this.position().distanceTo(this.homePort != null ? WrightHomes.hatch(this.homePort) : WrightHomes.behindPlayer(player));
        // To a player so far away it does not fly the whole way, see flyHome.
        double straight = this.homePort == null && away > HOME_SNAP_BLOCKS ? SNAP_LIFT : away;
        return PortHops.home(server, this.ownerId, new PortHops.End(this.homePort), this.position(), straight, rotor());
    }

    /** Home by way of another port, when that is clearly quicker: to that port, in through its portal and out of that of its own. Whether that was its step in this tick. */
    private boolean homeByPorts(ServerLevel server) {
        if (this.dockPhase > 0 || this.trip.leaving()) {
            return false;
        }
        if (this.goal == null) {
            // It was on its way home when the world was saved.
            this.goal = this.position();
            setOut(server, this.ownerId, wayHome(server));
        }
        if (this.way == null || !atFirst(server, this.ownerId)) {
            return this.way != null;
        }
        PortHops.Way now = this.way;
        this.way = null;
        this.turn = -1;
        if (!now.equals(wayHome(server))) {
            return false;
        }
        this.trip.homeBy(this.homePort, this.position(), now.in().worn());
        goesIn(server, now);
        return true;
    }

    /** Out of the portal of the other port. When that is not there any more, out of the first one again. */
    private void crossOver(ServerLevel server) {
        PortHops.End out = this.trip.toPack() ? PortHops.WORN : PortHops.under(this.trip.far());
        Vec3 at = out.open(server, worksFor()) ? out.spot(server, worksFor()) : null;
        if (at == null) {
            if (this.trip.inside() && this.trip.port() != null) {
                // It has just left that port, and comes out over its roof.
                placeAt(PortHops.outside(this.trip.port()), this.getYRot());
            }
            this.trip.back();
            return;
        }
        placeAt(at, this.getYRot());
        this.trip.moved(PortalTrip.turn(out.key(server, worksFor()), server.getGameTime()));
    }

    /** The sounds of leaving a port and coming home, at a port it only passes. */
    private void portSound(ServerLevel server, boolean worn, boolean in) {
        if (!worn) {
            WrightSounds.port(server, this.blockPosition().below(), in ? ModSounds.WRIGHTPORT_DOCK.get() : ModSounds.WRIGHTPORT_LAUNCH.get());
        } else if (wearer(server) instanceof ServerPlayer player) {
            WrightSounds.pack(player, in ? ModSounds.WRIGHT_DOCK.get() : ModSounds.WRIGHT_TAKEOFF.get());
        }
    }

    @Nullable
    private UUID worksFor() {
        if (this.worksFor == null && this.homePort != null && this.level().isLoaded(this.homePort) && this.level().getBlockEntity(this.homePort) instanceof WrightportBlockEntity port) {
            // It was out already when the world was saved by an older version.
            this.worksFor = port.owner();
        }
        return returning() && this.ownerId != null ? this.ownerId : this.worksFor;
    }

    /** Blocks between two looks for land that is awake. */
    private static final double LOOK = 8.0D;

    /** Never into land where nothing moves: there it would hang still, or be put away with the land. Whether it is dealt with. */
    private boolean pass(ServerLevel server, Vec3 target, double step) {
        Vec3 from = this.position();
        double distance = from.distanceTo(target);
        if (distance < 1.0E-4D) {
            return false;
        }
        Vec3 way = target.subtract(from).scale(1.0D / distance);
        BlockPos next = BlockPos.containing(from.add(way.scale(Math.min(step, distance))));
        if (server.isPositionEntityTicking(next)) {
            return false;
        }
        if (server.isPositionEntityTicking(this.blockPosition())) {
            for (double at = Math.min(step, distance); at < distance + LOOK; at += LOOK) {
                Vec3 there = at >= distance ? target : from.add(way.scale(at));
                if (server.isPositionEntityTicking(BlockPos.containing(there))) {
                    int ticks = PortalTrip.flight(from.distanceTo(there), rotor());
                    this.trip.skip(this.blockPosition(), there, ticks);
                    syncStage();
                    return true;
                }
            }
        }
        if (returning()) {
            // Its port is not awake. Whoever sent it home lets it be home from here.
            return true;
        }
        if (server.isLoaded(next)) {
            return false;
        }
        if (server.isLoaded(BlockPos.containing(target))) {
            // Its place of work is loaded but sleeps, so nobody sees it come.
            placeAt(target, this.getYRot());
        }
        // Else it waits at the edge of what is loaded.
        return true;
    }

    /** So close to its goal it goes straight down to it. */
    private static final double NEAR = 8.0D;
    /** How far ahead it looks for land in its way, and how far above that it flies. */
    private static final int AHEAD = 32;
    private static final double OVER = 1.5D;

    /**
     * Flies in a straight line, and on a long way over hills and houses in place of through them. It comes as far forward as it
     * would otherwise, so nothing in its way can hold it. From below ground or under a roof it goes straight.
     */
    private void fly(ServerLevel server, Vec3 target, double step) {
        Vec3 from = this.position();
        this.moveToward(target, step);
        double dx = target.x - from.x;
        double dz = target.z - from.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < NEAR) {
            this.cruises = false;
            return;
        }
        if (!this.cruises && !returning() && this.haulTrip == null || Math.abs(target.y - from.y) > flat || from.y < land(server, from.x, from.z)) {
            return;
        }
        double top = Double.NEGATIVE_INFINITY;
        for (int ahead = 0; ahead <= AHEAD && ahead <= flat - NEAR / 2.0D; ahead += 4) {
            top = Math.max(top, land(server, from.x + dx / flat * ahead, from.z + dz / flat * ahead));
        }
        double y = Math.min(from.y + Math.max(step, 0.5D), top + OVER);
        if (y > this.getY()) {
            this.setPos(this.getX(), y, this.getZ());
        }
    }

    private static double land(ServerLevel server, double x, double z) {
        int atX = Mth.floor(x);
        int atZ = Mth.floor(z);
        var chunk = server.getChunkSource().getChunkNow(atX >> 4, atZ >> 4);
        return chunk == null ? Double.NEGATIVE_INFINITY : chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, atX, atZ) + 1.0D;
    }

    /** Tells a wright that is still {@link #launching} where its work is now, so that it does not come out where others have finished. */
    public void headFor(Vec3 work) {
        if (this.trip.out() && this.level() instanceof ServerLevel server && server.isPositionEntityTicking(BlockPos.containing(work))) {
            this.trip.aim(work);
        }
    }

    private void placeAt(Vec3 at, float yaw) {
        Entities.put(this, at.x, at.y, at.z, yaw, 0.0F);
        this.setOldPosAndRot();
    }

    private void syncStage() {
        int stage = this.trip.stage().ordinal();
        if (this.entityData.get(PORTAL_STAGE) != stage) {
            this.entityData.set(PORTAL_STAGE, stage);
        }
    }

    /** Where it is on its way through the portals. */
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
        if (PORTAL_STAGE.equals(key) && this.level().isClientSide()) {
            this.stageTicks = 0;
            if (portalStage().portal()) {
                this.openedFor = portalStage();
                this.openedSince = this.level().getGameTime();
                // An Apex may have flown the last block already when this is told. It came out where it was before.
                boolean beside = portalStage() == PortalTrip.Stage.SLIP_OUT && this.hiddenAt != null && this.hiddenAt.distanceToSqr(this.position()) < 4.0D;
                this.openedAt = beside ? this.hiddenAt : this.position();
                this.openedBehind = portalStage().pack() ? packOwner() : -1;
            }
        }
        if (PACK_OWNER.equals(key) && this.level().isClientSide() && packOwner() >= 0 && this.openedFor.pack()) {
            this.openedBehind = packOwner();
        }
    }

    /** Client only: the player behind whose back the last portal is and with whom it moves, or -1 when it stays where it opened. */
    public int openedBehind() {
        return this.openedBehind;
    }

    public PortalTrip.Stage openedFor() {
        return this.openedFor;
    }

    public long openedSince() {
        return this.openedSince;
    }

    @Nullable
    public Vec3 openedAt() {
        return this.openedAt;
    }

    /** Hold at the hatch so the door opens and the wright is seen leaving before it cruises. */
    public void beginLaunch() {
        this.launchTicks = LAUNCH_TICKS;
    }

    public static final int LAUNCH_TICKS = 10;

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
        Entities.put(this, start.x, start.y, start.z, yaw, 0.0F);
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
        this.risesTo = null;
        this.ownerId = player.getUUID();
        this.unitId = null;
        this.setJobId(null);
        setWorkStatus(ItemStack.EMPTY, ItemStack.EMPTY, WAIT_HOME);
        setHomePort(port);
        boolean own = this.level() instanceof ServerLevel server && opens(server);
        if (port != null && !own) {
            Vec3 above = above(port, nextDockHeight(), slot, count);
            placeAt(above, player.getYRot());
            this.returnLimit = returnBudget(WrightHomes.hatch(port));
            return;
        }
        if (port != null) {
            placeAt(WrightHomes.hatch(port), player.getYRot());
            this.trip.land(port, false, PortalTrip.turn(GlobalPos.of(this.level().dimension(), port), this.level().getGameTime()));
            syncStage();
            this.returnLimit = returnBudget(this.position());
            return;
        }
        if (own && this.level() instanceof ServerLevel server) {
            this.trip.land(player.blockPosition(), true, PortalTrip.turn(player.getUUID(), server.getGameTime()));
            stayBehind(server, player);
            syncStage();
            this.returnLimit = returnBudget(this.position());
            return;
        }
        Vec3 above = WrightHomes.WornPack.of(player, nextDockHeight()).highSlot(slot, count);
        Entities.put(this, above.x, above.y, above.z, player.getYRot(), 0.0F);
        this.setYRot(player.getYRot());
        this.returnLimit = returnBudget(WrightHomes.behindPlayer(player));
    }

    /** Over the roof of a placed port. Several stand in a small ring. */
    private static Vec3 above(BlockPos port, double lift, int slot, int count) {
        int n = Math.max(1, count);
        double angle = (Math.PI * 2.0D * slot) / n;
        double radius = n <= 1 ? 0.0D : 0.55D;
        return WrightHomes.hatch(port).add(Math.cos(angle) * radius, lift, Math.sin(angle) * radius);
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

    /** A wright that comes home to a player from farther away is put at most so high above that player. */
    private static final double SNAP_LIFT = 35.0D;

    /**
     * Returns to the personal port (behind the player), or to a placed wrightport. An Apex with its own research goes through a portal
     * where it is. All others fly, by way of another port when that is clearly quicker.
     */
    public void flyHome(ServerPlayer player, int slot, int count, @Nullable BlockPos port) {
        setReturning(true);
        forgetWay();
        this.returnTicks = 0;
        this.dockPhase = 0;
        this.dockSettleTicks = 0;
        setDockShrink(0.0F);
        setPackOwner(-1);
        this.launchTicks = 0;
        this.risesTo = null;
        this.ownerId = player.getUUID();
        this.setJobId(null);
        // Keep carried haul for the flight home; only clear the place/mine preview.
        clearCurrentBlock();
        setWorkStatus(ItemStack.EMPTY, ItemStack.EMPTY, WAIT_HOME);
        setHomePort(port);
        Vec3 dock = port != null ? WrightHomes.hatch(port) : WrightHomes.behindPlayer(player);
        double dist = this.position().distanceTo(dock);
        // One that leaves this port, or is between two, is at a portal already.
        if (this.level() instanceof ServerLevel server && (opens(server) || (this.trip.at(port) || this.trip.crosses()) && new PortHops.End(port).open(server, this.ownerId))) {
            this.trip.goHome(port, this.position());
            stayBehind(server, player);
            syncStage();
            this.returnLimit = returnBudget(dock);
            if (this.unitId != null && !this.level().isClientSide()) {
                com.wrights.job.WrightFlights.holdReturn(this.unitId);
            }
            return;
        }
        this.trip.clear();
        syncStage();
        if (this.level() instanceof ServerLevel server) {
            this.goal = dock;
            setOut(server, this.ownerId, wayHome(server));
        }
        if (port != null) {
            // The whole way, however long it is. In teleport mode only the last part.
            if (!WrightsConfig.flyHome()) {
                placeAt(above(port, 5.0D, slot, count), player.getYRot());
            }
            this.returnLimit = returnBudget(dock);
            if (this.unitId != null && !this.level().isClientSide()) {
                com.wrights.job.WrightFlights.holdReturn(this.unitId);
            }
            return;
        }
        // Prefer flying from the job. Snap high above the dock only when teleport mode is on, or the
        // run home is outside entity tracking / render range.
        boolean snap = !WrightsConfig.flyHome() || dist > HOME_SNAP_BLOCKS && this.way == null;
        if (snap) {
            Vec3 above = returnAbove(player, slot, count, dist > HOME_SNAP_BLOCKS);
            Entities.put(this, above.x, above.y, above.z, player.getYRot(), 0.0F);
            this.setYRot(player.getYRot());
        }
        this.returnLimit = returnBudget(dock);
        if (this.unitId != null && !this.level().isClientSide()) {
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
        if (portalStage().pack()) {
            return portalStage().inside(Math.max(0.0F, this.stageTicks - 1 + partialTick));
        }
        if (this.tickCount == 0) {
            return packOwner() >= 0 ? dockShrink() : 0.0F;
        }
        return Mth.lerp(partialTick, this.portalO, this.portal);
    }

    /** Ticks it takes to pass the force field of a worn port. */
    public int ringTicks() {
        return portalStage().pack() ? portalStage().ring() : returning() ? PACK_IN_TICKS : PACK_OUT_TICKS;
    }

    /** 0 in front of a worn port or above a placed one, 1 when it is inside. */
    public float dockShrink() {
        return this.entityData.get(DOCK_SHRINK);
    }

    /** Client only: its size on the way into or out of a placed port without a portal. Wrights fit a worn port's ring as they are. */
    public float dockScale(float partialTick) {
        if (this.tickCount == 0) {
            return packOwner() >= 0 ? 1.0F : Mth.lerp(dockShrink(), 1.0F, DOCK_SCALE_END);
        }
        return packOwner() >= 0 ? 1.0F : Mth.lerp(Mth.lerp(partialTick, this.dockO, this.dock), 1.0F, DOCK_SCALE_END);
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
        if (this.level().isClientSide() || stacks == null) {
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
        Entities.put(this, current.x, current.y, current.z, yaw, 0.0F);
        this.setYRot(yaw);
    }

    @Override
    public void tick() {
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level().isClientSide()) {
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
            float docked = packOwner() >= 0 ? 0.0F : dockShrink();
            this.dockO = this.tickCount <= 1 ? docked : this.dock;
            this.dock = docked;
            if (portalStage().hidden()) {
                this.hiddenAt = this.position();
            }
            this.stageTicks++;
            if (portalStage().atPort() || portalStage().hidden() || docked > 0.0F) {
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
        this.choseAgo++;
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
            if (this.risesTo != null && !returning()) {
                // Up through the roof, for as long as that takes to open.
                double left = this.launchTicks / (double) LAUNCH_TICKS;
                Vec3 at = this.position().lerp(this.risesTo, 1.0D / (this.launchTicks + 1.0D));
                this.setPos(at.x, at.y, at.z);
                setDockShrink((float) left);
                if (this.launchTicks == 0) {
                    this.risesTo = null;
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
                if (this.trip.home()) {
                    travelHome(serverLevel, player);
                } else if (!homeByPorts(serverLevel)) {
                    flyToPort(serverLevel, player);
                }
                return;
            }
            if (player == null || player.level() != this.level()) {
                finishReturn(serverLevel, player, this.blockPosition());
                return;
            }
            if (this.trip.home()) {
                travelToPack(serverLevel, player);
                return;
            }
            if (homeByPorts(serverLevel)) {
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
            if (this.trip.leaving()) {
                return;
            }
            setDockShrink(0.0F);
            if (this.distanceToSqr(approach) <= APPROACH_ARRIVE_SQR) {
                this.dockPhase = 1;
                return;
            }
            this.travel(approach, returnStep(approach));
            return;
        }
        if (this.surveying) {
            if (!com.wrights.ore.SurveyFleet.flies(serverLevel.getServer(), this.unitId, this.getUUID())) {
                this.discard();
            }
            return;
        }
        if (this.tidying) {
            if (!com.wrights.tidy.TidyFleet.flies(serverLevel.getServer(), this.unitId, this.getUUID())) {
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

    /** On its way through a portal to a place of work or to another port, or past land that sleeps. */
    private void travelOut(ServerLevel level) {
        Vec3 far = this.trip.far();
        switch (this.trip.tick()) {
            case RISES -> {
                if (!this.trip.atPack()) {
                    WrightSounds.port(level, this.blockPosition(), ModSounds.WRIGHTPORT_LAUNCH.get());
                } else if (wearer(level) instanceof ServerPlayer player) {
                    WrightSounds.pack(player, ModSounds.WRIGHT_TAKEOFF.get());
                }
            }
            case MOVE -> {
                if (this.trip.crosses()) {
                    crossOver(level);
                } else if (level.isPositionEntityTicking(BlockPos.containing(far))) {
                    // Beside it, where it is free now. With no free block left it is just there.
                    Vec3 out = this.trip.slips() ? Wormholes.beside(level, this.position(), far) : far;
                    placeAt(out == null ? far : out, this.getYRot());
                    this.trip.moved();
                } else if (this.trip.canStay()) {
                    this.trip.clear();
                } else {
                    this.trip.hold();
                }
            }
            case EMERGE -> {
                if (this.trip.crosses()) {
                    portSound(level, this.trip.toPack(), false);
                }
                this.trip.emerge();
            }
            default -> {
            }
        }
        stayBehind(level, wearer(level));
        syncStage();
    }

    /** The player who wears the port it goes out from or home to, when that player is in this world. */
    @Nullable
    private ServerPlayer wearer(ServerLevel level) {
        UUID id = returning() || this.worksFor == null ? this.ownerId : this.worksFor;
        ServerPlayer player = id == null ? null : level.getServer().getPlayerList().getPlayer(id);
        return player != null && player.level() == level ? player : null;
    }

    /**
     * On its way through the portal behind a player it stays right behind that player, however the player moves. Without one, or
     * where nothing moves around the player, it goes on from where it is.
     */
    private void stayBehind(ServerLevel level, @Nullable ServerPlayer player) {
        boolean behind = this.trip.atPack() && player != null && player.level() == level && level.isPositionEntityTicking(BlockPos.containing(WrightHomes.doorApproach(player)));
        if (behind) {
            WrightHomes.WornPack pack = WrightHomes.WornPack.of(player);
            Vec3 nose = returning() ? pack.outward().reverse() : pack.outward();
            placeAt(pack.door(), (float) (Mth.atan2(nose.z, nose.x) * Mth.RAD_TO_DEG) - 90.0F);
        }
        setPackOwner(behind && this.trip.stage().pack() ? player.getId() : -1);
    }

    /**
     * Home to a placed port without a portal: over its roof, and down into it. As with the portals nothing can keep it out. When the
     * port is not awake or not there, or something stands above it, the wright is home as soon as it has come that far.
     */
    private void flyToPort(ServerLevel level, @Nullable ServerPlayer player) {
        if (this.returnLimit <= 0) {
            this.returnLimit = returnBudget(WrightHomes.hatch(this.homePort));
        }
        if (++this.returnTicks > this.returnLimit) {
            finishReturn(level, player, this.homePort);
            return;
        }
        if (this.trip.leaving()) {
            return;
        }
        Vec3 door = WrightHomes.doorApproach(this.homePort);
        Vec3 hatch = WrightHomes.hatch(this.homePort);
        if (this.dockPhase == 0) {
            if (this.distanceToSqr(door) > APPROACH_ARRIVE_SQR) {
                double step = this.distanceToSqr(door) < 49.0D ? 0.28D : returnStep(door);
                Vec3 before = this.position();
                this.travel(door, step);
                if (!level.isPositionEntityTicking(this.homePort) && !this.trip.leaving() && before.equals(this.position())) {
                    // The land its port lies in is not awake, and it has come to the edge of it.
                    finishReturn(level, player, this.homePort);
                }
                return;
            }
            if (!WrightportBlock.isPort(level, this.homePort) || !WrightHomes.canLaunch(level, this.homePort)) {
                WrightSounds.port(level, this.homePort, ModSounds.WRIGHTPORT_DOCK.get());
                finishReturn(level, player, this.homePort);
                return;
            }
            this.dockPhase = 1;
        }
        if (this.dockPhase == 1) {
            if (this.distanceToSqr(hatch) > HATCH_ARRIVE_SQR) {
                this.moveToward(hatch, DOCK_ENTER_STEP);
                setDockShrink((float) (1.0D - Mth.clamp(this.position().distanceTo(hatch) / door.distanceTo(hatch), 0.0D, 1.0D)));
                return;
            }
            this.dockPhase = 2;
            this.dockSettleTicks = DOCK_SETTLE_TICKS;
            placeAt(hatch, this.getYRot());
            setDockShrink(1.0F);
            WrightSounds.port(level, this.homePort, ModSounds.WRIGHTPORT_DOCK.get());
        }
        if (--this.dockSettleTicks <= 0) {
            finishReturn(level, player, this.homePort);
        }
    }

    /**
     * Back through the portals into a placed port. When something is in the way above it, or it is not loaded or not there, the
     * wright is home without being seen: it is never kept out.
     */
    private void travelHome(ServerLevel level, @Nullable ServerPlayer player) {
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
        stayBehind(level, player);
        syncStage();
    }

    /**
     * Back through the portals into the port the player wears, wherever the player is by now. When that port is not worn any more,
     * or nothing moves around the player, the wright is home without being seen: it is never kept out.
     */
    private void travelToPack(ServerLevel level, ServerPlayer player) {
        if (this.returnLimit <= 0) {
            this.returnLimit = returnBudget(WrightHomes.behindPlayer(player));
        }
        if (++this.returnTicks > this.returnLimit) {
            finishReturn(level, player, this.blockPosition());
            return;
        }
        Vec3 door = WrightHomes.doorApproach(player);
        boolean awake = level.isPositionEntityTicking(BlockPos.containing(door));
        switch (this.trip.tick()) {
            case MOVE -> {
                if (awake) {
                    placeAt(door, this.getYRot());
                    this.trip.moved();
                } else if (this.stranded) {
                    // It is the only one of itself, so it is not laid down where it works. The land around the player wakes soon.
                    this.trip.hold();
                } else {
                    finishReturn(level, player, this.blockPosition());
                    return;
                }
            }
            case EMERGE -> {
                if (!awake || com.wrights.drone.Wrightports.worn(player).isEmpty()) {
                    finishReturn(level, player, this.blockPosition());
                    return;
                }
                this.trip.emerge();
            }
            case DONE -> {
                WrightSounds.pack(player, ModSounds.WRIGHT_DOCK.get());
                finishReturn(level, player, this.blockPosition());
                return;
            }
            default -> {
            }
        }
        stayBehind(level, player);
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
            Entities.put(this, this.getX(), this.getY(), this.getZ(), yaw, 0.0F);
            setDockShrink(dockShrink() + 1.0F / PACK_IN_TICKS);
            if (dockShrink() >= 0.999F) {
                this.dockPhase = 2;
                this.dockSettleTicks = PACK_SETTLE_TICKS;
                WrightSounds.pack(player, ModSounds.WRIGHT_DOCK.get());
            }
            return;
        }
        Entities.put(this, hatch.x, hatch.y, hatch.z, this.getYRot(), 0.0F);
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
        if (Nbt.hasUUID(tag, "JobId")) {
            setJobId(Nbt.getUUID(tag, "JobId"));
        }
        if (tag.contains("Parts")) {
            com.wrights.drone.Loadout.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("Parts")).result().ifPresent(this::setParts);
        } else if (tag.contains("Tier")) {
            setParts(com.wrights.drone.Loadout.legacy(Nbt.getInt(tag, "Tier"), tag.contains("Ops") ? Nbt.getInt(tag, "Ops") : Nbt.getInt(tag, "Tier"),
                    com.wrights.drone.WrightTier.BASIC));
        }
        setReturning(Nbt.getBoolean(tag, "Returning"));
        if (Nbt.hasUUID(tag, "Owner")) {
            this.ownerId = Nbt.getUUID(tag, "Owner");
        }
        if (tag.contains("HomePort")) {
            this.homePort = Nbt.readBlockPos(tag, "HomePort").orElse(null);
        }
        if (Nbt.hasUUID(tag, "WorksFor")) {
            this.worksFor = Nbt.getUUID(tag, "WorksFor");
        }
        this.cruises = Nbt.getBoolean(tag, "Cruises");
        this.stranded = Nbt.getBoolean(tag, "Stranded");
        if (Nbt.hasUUID(tag, "UnitId")) {
            this.unitId = Nbt.getUUID(tag, "UnitId");
        }
        if (returning() && this.unitId != null && this.level() instanceof ServerLevel) {
            com.wrights.job.WrightFlights.holdReturn(this.unitId);
        }
        this.unitName = Nbt.getString(tag, "UnitName");
        this.unitExtra = com.wrights.drone.Swarm.readExtra(tag, "UnitExtra", this.registryAccess());
        if (tag.contains("Portal")) {
            this.trip.load(Nbt.getCompound(tag, "Portal"));
            syncStage();
        }
        if (tag.contains("Carried")) {
            setCarried(Stacks.parseOptional(this.registryAccess(), Nbt.getCompound(tag, "Carried")));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        jobId().ifPresent(id -> Nbt.putUUID(tag, "JobId", id));
        com.wrights.drone.Loadout.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, parts()).result().ifPresent(parts -> tag.put("Parts", parts));
        tag.putBoolean("Returning", returning());
        if (this.ownerId != null) {
            Nbt.putUUID(tag, "Owner", this.ownerId);
        }
        if (this.homePort != null) {
            tag.put("HomePort", Nbt.writeBlockPos(this.homePort));
        }
        if (this.worksFor != null) {
            Nbt.putUUID(tag, "WorksFor", this.worksFor);
        }
        if (this.cruises) {
            tag.putBoolean("Cruises", true);
        }
        if (this.stranded) {
            tag.putBoolean("Stranded", true);
        }
        if (this.unitId != null) {
            Nbt.putUUID(tag, "UnitId", this.unitId);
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
            tag.put("Carried", Stacks.save(carried(), this.registryAccess()));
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
