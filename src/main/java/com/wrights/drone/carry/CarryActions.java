package com.wrights.drone.carry;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.Wrightports;
import com.wrights.drone.carry.CarryLedger.Change;
import com.wrights.drone.carry.CarryRules.Refusal;
import com.wrights.energy.CarriedEnergy;
import com.wrights.energy.FusionCore;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ControllerItem;
import com.wrights.item.FreeWork;
import com.wrights.item.ModItems;
import com.wrights.job.BuildJob;
import com.wrights.job.CellPlacement;
import com.wrights.job.CrewRoster;
import com.wrights.platform.Levels;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/** Lifting a block and setting it down. The server checks everything itself; the client only says where. */
public final class CarryActions {
    /**
     * @param reason why not, or null
     * @param note something to say although it was done, or null
     */
    public record Result(@Nullable Component reason, @Nullable Component note) {
        static final Result OK = new Result(null, null);

        Result(Component reason) {
            this(reason, null);
        }

        public boolean ok() {
            return reason == null;
        }

        static Result no(String key, Object... args) {
            return new Result(Component.translatable("message.wrights." + key, args));
        }
    }

    private CarryActions() {
    }

    /** Whether Carry is open to this player. It takes a wright that {@link #able can} as well. */
    public static boolean allowed(Player player) {
        return WrightsConfig.carryEnabled() && Research.has(player, ResearchNode.CARRY);
    }

    /** Whether this wright can carry: with a Carry Module, or any whole one while research is off. */
    public static boolean able(Swarm.Unit unit) {
        return unit.parts().complete() && (!WrightsConfig.research() || WrightModules.of(unit).has(ModItems.CARRY_MODULE.get()));
    }

    /** Forge Energy a pick up costs this player now. Carrying and setting down are free. */
    public static int cost(Player player) {
        return FreeWork.of(player) || FusionCore.pays(player) ? 0 : WrightsConfig.carryEnergy();
    }

    public static Result pickUp(ServerPlayer player, BlockPos pos) {
        ServerLevel level = Players.level(player);
        MinecraftServer server = level.getServer();
        CarryLedger ledger = CarryLedger.get(server);
        if (!allowed(player)) {
            return Result.no("carry_locked");
        }
        if (ledger.of(player.getUUID()).isPresent()) {
            return Result.no("carry_already");
        }
        Result there = reaches(player, level, pos, ledger);
        if (!there.ok()) {
            return there;
        }
        BlockState state = level.getBlockState(pos);
        Refusal refusal = CarryRules.check(level, pos, state, player);
        if (refusal != Refusal.NONE) {
            return new Result(refusal.text());
        }
        UUID unit = freeWright(player);
        if (unit == null) {
            if (freeWright(player, false) != null) {
                return Result.no("carry_other_work");
            }
            boolean busy = Wrightports.swarm(player).units().stream().anyMatch(CarryActions::able);
            return Result.no(busy || !WrightsConfig.research() ? "carry_no_wright" : "carry_no_module");
        }
        int cost = cost(player);
        if (cost > 0 && CarriedEnergy.of(player).stored() < cost) {
            return Result.no("carry_no_energy", PortEnergy.fe(cost));
        }
        if (!CellPlacement.allowBreak(player, level, pos, state)) {
            return new Result(Refusal.CLAIMED.text());
        }
        if (!PortEnergy.spend(player, cost)) {
            return Result.no("carry_no_energy", PortEnergy.fe(cost));
        }
        // Before the contents are read: hauls to and from the chest end here.
        CarryMarks.Taken mark = CarryMarks.take(level, pos);
        BlockEntity entity = level.getBlockEntity(pos);
        CompoundTag data;
        try {
            data = entity == null ? null : entity.saveWithFullMetadata(level.registryAccess());
        } catch (RuntimeException broken) {
            // Without its data it would be an empty block afterwards.
            WrightsMod.LOGGER.warn("{} at {} cannot be carried: its data could not be read", state, pos, broken);
            mark.giveBack(level);
            PortEnergy.refund(level, player, null, cost);
            return Result.no("carry_failed");
        }
        // From here the block is in the list, on the disk, before it leaves the world.
        Change change = ledger.lift(player.getUUID(), unit, CarryLedger.spot(level, pos), alone(state), data, mark.data());
        if (change == null || !ledger.write(server)) {
            if (change != null) {
                ledger.undo(change);
            }
            mark.giveBack(level);
            PortEnergy.refund(level, player, null, cost);
            return Result.no("carry_failed");
        }
        CarryWorld.take(level, pos);
        CarryStamps.add(level.getChunkAt(pos), change.number());
        mark.gone(level, pos);
        outOfJobs(level, pos);
        level.gameEvent(player, GameEvent.BLOCK_DESTROY, pos);
        CarryFollow.lifted(player, pos);
        return Result.OK;
    }

    /**
     * Sets the carried block down where a player would place one who clicked that side of a block.
     *
     * @param turns quarter turns clockwise, for a block that has a facing
     */
    public static Result drop(ServerPlayer player, BlockPos against, Direction face, int turns) {
        ServerLevel level = Players.level(player);
        MinecraftServer server = level.getServer();
        CarryLedger ledger = CarryLedger.get(server);
        // Not held to the switches: a block that is carried can always be set down again.
        Optional<CarryEntry> held = ledger.of(player.getUUID());
        if (held.isEmpty()) {
            return Result.no("carry_nothing");
        }
        CarryEntry entry = held.get();
        BlockState carried = entry.block().orElse(null);
        if (carried == null) {
            return Result.no("carry_unknown", entry.blockName());
        }
        Result there = reaches(player, level, against, ledger);
        if (!there.ok()) {
            return there;
        }
        BlockPos pos = target(level, against, face);
        there = reaches(player, level, pos, ledger);
        if (!there.ok()) {
            return there;
        }
        if (!level.getWorldBorder().isWithinBounds(pos) || !CellPlacement.canBuild(player, level, pos)) {
            return new Result(Refusal.CLAIMED.text());
        }
        BlockState state = fitted(level, pos, carried, turns);
        String blocked = blocked(level, pos, state);
        if (blocked != null) {
            return Result.no(blocked);
        }
        Change change = ledger.drop(entry, CarryLedger.spot(level, pos));
        if (!ledger.write(server)) {
            ledger.undo(change);
            return Result.no("carry_failed");
        }
        BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, pos);
        BlockState replaced = level.getBlockState(pos);
        if (!level.setBlock(pos, state, Block.UPDATE_ALL) || !level.getBlockState(pos).is(state.getBlock())) {
            return takeBack(level, ledger, change, before, pos, Result.no("carry_cannot_stand"));
        }
        BlockEvent.EntityPlaceEvent event = new BlockEvent.EntityPlaceEvent(before, replaced, player);
        NeoForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            return takeBack(level, ledger, change, before, pos, new Result(Refusal.CLAIMED.text()));
        }
        if (entry.data() != null && !fill(level, pos, entry.data())) {
            return takeBack(level, ledger, change, before, pos, Result.no("carry_failed"));
        }
        CarryStamps.add(level.getChunkAt(pos), change.number());
        outOfJobs(level, pos);
        level.gameEvent(player, GameEvent.BLOCK_PLACE, pos);
        var sound = state.getSoundType(level, pos, player);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        CarryFollow.setDown(player, pos);
        if (entry.mark() != null && !CarryMarks.put(level, pos, change)) {
            return new Result(null, Component.translatable("message.wrights.carry_tag_lost"));
        }
        return Result.OK;
    }

    /** Where a block goes when a player clicks this side: into grass or water itself, else beside it. */
    public static BlockPos target(net.minecraft.world.level.BlockGetter level, BlockPos against, Direction face) {
        return level.getBlockState(against).canBeReplaced() ? against : against.relative(face);
    }

    /** Why this block cannot stand there, as the end of a message key, or null. Claims are asked by the server alone. */
    @Nullable
    public static String blocked(net.minecraft.world.level.Level level, BlockPos pos, BlockState state) {
        if (level.isOutsideBuildHeight(pos) || !level.getBlockState(pos).canBeReplaced()) {
            return "carry_no_room";
        }
        if (state.isAir() || !state.canSurvive(level, pos)) {
            return "carry_cannot_stand";
        }
        return level.isUnobstructed(state, pos, CollisionContext.empty()) ? null : "carry_in_the_way";
    }

    /** The carried block as it would stand there: turned, shaped by its neighbours, and wet or not. */
    public static BlockState fitted(net.minecraft.world.level.Level level, BlockPos pos, BlockState carried, int turns) {
        BlockState state = carried.rotate(level, pos, Rotation.values()[Math.floorMod(turns, 4)]);
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            state = state.setValue(BlockStateProperties.WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER));
        }
        return Block.updateFromNeighbourShapes(state, level, pos);
    }

    /** The block as it is on its own: half of a double chest is a chest. */
    private static BlockState alone(BlockState state) {
        return state.hasProperty(ChestBlock.TYPE) ? state.setValue(ChestBlock.TYPE, ChestType.SINGLE) : state;
    }

    private static Result reaches(ServerPlayer player, ServerLevel level, BlockPos pos, CarryLedger ledger) {
        if (!ControllerItem.isHeld(player)) {
            return Result.no("need_controller");
        }
        double range = WrightsConfig.MAX_RANGE.getAsInt();
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range || !level.isLoaded(pos)
                || ledger.unsettled(CarryLedger.spot(level, pos).area())) {
            return Result.no("carry_too_far");
        }
        return Result.OK;
    }

    /** A wright of the worn port that can carry and has nothing to do, or null. */
    @Nullable
    static UUID freeWright(ServerPlayer player) {
        return freeWright(player, true);
    }

    /** @param set whether one that is set to other work is left out */
    @Nullable
    private static UUID freeWright(ServerPlayer player, boolean set) {
        var book = com.wrights.crew.CrewBook.get(player.level().getServer());
        for (Swarm.Unit unit : Wrightports.swarm(player).units()) {
            if (able(unit) && !com.wrights.ore.SurveyFleet.out(player.level().getServer(), unit.id()) && CrewRoster.idle(player, unit.id())
                    && (!set || book.takes(player.getUUID(), unit.id(), com.wrights.crew.JobType.HAUL))) {
                return unit.id();
            }
        }
        return null;
    }

    private static boolean fill(ServerLevel level, BlockPos pos, CompoundTag data) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null) {
            return false;
        }
        CompoundTag here = data.copy();
        here.putInt("x", pos.getX());
        here.putInt("y", pos.getY());
        here.putInt("z", pos.getZ());
        try {
            Levels.load(entity, here, level.registryAccess());
        } catch (RuntimeException broken) {
            WrightsMod.LOGGER.warn("The data of a carried block could not be read back at {}", pos, broken);
            return false;
        }
        entity.setChanged();
        BlockState state = level.getBlockState(pos);
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        return true;
    }

    /** A carried block is the player's own: undo of an older job neither takes it from its new place nor pays for it at its old one. */
    private static void outOfJobs(ServerLevel level, BlockPos pos) {
        SchematicLibrary library = SchematicLibrary.get(level.getServer());
        for (BuildJob job : library.jobs()) {
            if (job.dimension().equals(level.dimension()) && job.forgetPlaced(pos)) {
                library.setDirty();
            }
        }
    }

    /** The place as it was, with nothing spilled, and the block still carried. */
    private static Result takeBack(ServerLevel level, CarryLedger ledger, Change change, BlockSnapshot before, BlockPos pos, Result why) {
        CarryWorld.take(level, pos);
        boolean restoring = level.restoringBlockSnapshots;
        level.restoringBlockSnapshots = true;
        try {
            before.restore(Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        } finally {
            level.restoringBlockSnapshots = restoring;
        }
        ledger.undo(change);
        return why;
    }
}
