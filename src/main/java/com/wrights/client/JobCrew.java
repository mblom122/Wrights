package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import com.wrights.entity.DroneEntity;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.drone.Wrightports;
import com.wrights.job.BuildJob;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobLine;

/** The player's wrights, and which job each one works on. */
final class JobCrew {
    /**
     * @param tier 0 when it is not known
     * @param job  what it works on, or null when it is free
     */
    record Wright(UUID id, Component name, int tier, @Nullable JobLine job) {
        @Nullable
        Component tierName() {
            return tier <= 0 ? null : Component.translatable(WrightTier.nameKey(tier));
        }
    }

    private JobCrew() {
    }

    static List<Wright> all() {
        List<Wright> wrights = new ArrayList<>();
        List<Swarm.Unit> units = worn.get().units();
        for (int i = 0; i < units.size(); i++) {
            Swarm.Unit unit = units.get(i);
            wrights.add(new Wright(unit.id(), unit.title(i + 1), WrightTier.clamp(unit.rotor()), jobOf(unit.id())));
        }
        return wrights;
    }

    /** Those on this job, also the ones from a port in the world. */
    static List<Wright> on(JobLine job) {
        List<Wright> mine = all();
        return job.crew().stream().map(id -> mine.stream().filter(wright -> wright.id.equals(id)).findFirst()
                .orElseGet(() -> new Wright(id, Component.translatable("screen.wrights.drone_missing"), 0, job))).toList();
    }

    /** The wrights the player has. A test puts in its own. */
    static java.util.function.Supplier<Swarm> worn = JobCrew::swarm;

    private static Swarm swarm() {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? Swarm.EMPTY : Wrightports.swarm(game.player);
    }

    @Nullable
    static JobLine jobOf(UUID wright) {
        return WrightsClientState.jobs.stream().filter(job -> !job.finished() && !job.saving() && job.crew().contains(wright)).findFirst().orElse(null);
    }

    /** What a wright does on its job. */
    static Component doing(JobLine job, UUID wright) {
        BlueprintPayloads.CrewHand hand = job.crewHand(wright);
        if (hand == null) {
            BlueprintPayloads.WrightSpot spot = WrightsClientState.wrightSpot(wright);
            return Component.translatable(spot != null && spot.state() == 1 ? "screen.wrights.roster_flying" : spot != null && spot.state() == 2 ? "screen.wrights.roster_missing" : "screen.wrights.drone_status_unknown");
        }
        Component state = state(hand, job.hold());
        boolean held = hand.out() && (job.hold() == BuildJob.HOLD_PLAYER_RANGE || job.hold() == BuildJob.HOLD_DIMENSION || job.hold() == BuildJob.HOLD_PORT_RANGE
                || hand.waitReason() == DroneEntity.WAIT_PAUSED);
        ItemStack block = hand.block() == null ? ItemStack.EMPTY : hand.block();
        return held || block.isEmpty() ? state : Component.translatable("screen.wrights.drone_status_block", state, block.getHoverName());
    }

    /** Where it is and where it goes, for the tooltip. */
    @Nullable
    static Component where(JobLine job, UUID wright) {
        BlueprintPayloads.CrewHand hand = job.crewHand(wright);
        if (hand == null) {
            BlueprintPayloads.WrightSpot spot = WrightsClientState.wrightSpot(wright);
            return spot == null || spot.pos() == null ? null : Component.translatable("menu.wrights.crew_at", at(spot.pos()));
        }
        var text = Component.translatable("screen.wrights.drone_status_where",
                Component.translatable(hand.out() ? "screen.wrights.drone_status_flying" : "screen.wrights.drone_status_docked"), at(hand.at()), hand.lane() + 1, Math.max(1, hand.lanes()));
        return hand.target() == null || hand.target().equals(BlockPos.ZERO) ? text : text.append("\n").append(Component.translatable("menu.wrights.crew_next", at(hand.target())));
    }

    static String at(@Nullable BlockPos pos) {
        return pos == null || pos.equals(BlockPos.ZERO) ? "-" : pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static Component state(BlueprintPayloads.CrewHand hand, int hold) {
        if (!hand.out()) {
            return Component.translatable(hand.idle() || hand.waitReason() == DroneEntity.WAIT_IDLE ? "screen.wrights.drone_status_idle_docked" : "screen.wrights.drone_status_docked");
        }
        return Component.translatable(switch (hold) {
            case BuildJob.HOLD_PLAYER_RANGE -> "screen.wrights.drone_status_player_range";
            case BuildJob.HOLD_DIMENSION -> "screen.wrights.drone_status_dimension";
            case BuildJob.HOLD_PORT_RANGE -> "screen.wrights.drone_status_port_range";
            default -> switch (hand.waitReason()) {
                case DroneEntity.WAIT_FLOOR -> "hud.wrights.info_wright_wait_floor";
                case DroneEntity.WAIT_TUNNEL -> "hud.wrights.info_wright_wait_tunnel";
                case DroneEntity.WAIT_ITEMS -> "hud.wrights.info_wright_wait_items";
                case DroneEntity.WAIT_CHUNK -> "hud.wrights.info_wright_wait_chunk";
                case DroneEntity.WAIT_IDLE -> "hud.wrights.info_wright_idle";
                case DroneEntity.WAIT_HOME -> "hud.wrights.info_wright_home";
                case DroneEntity.WAIT_SHELTER -> "hud.wrights.info_wright_shelter";
                case DroneEntity.WAIT_PAUSED -> "hud.wrights.info_wright_paused";
                default -> "screen.wrights.drone_status_working";
            };
        });
    }

    /** Same reach as on the server: the player is near enough to the closest point of the job. */
    static boolean reaches(JobLine job) {
        Minecraft game = Minecraft.getInstance();
        ResourceLocation dimension = ResourceLocation.tryParse(job.dimension());
        if (game == null || game.player == null || dimension == null) {
            return false;
        }
        BlockPos min = job.origin();
        BlockPos far = min.offset(Math.max(0, job.sizeX() - 1), Math.max(0, job.sizeY() - 1), Math.max(0, job.sizeZ() - 1));
        BlockPos anchor = job.anchor() == null ? min : job.anchor();
        return WrightHomes.playerCovers(game.player, ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.min(BlockPos.min(min, far), anchor), BlockPos.max(BlockPos.max(min, far), anchor));
    }

    /** Creative players can go to a job or a wright at once. */
    static boolean visits() {
        Minecraft game = Minecraft.getInstance();
        return game != null && game.player != null && game.player.getAbilities().instabuild && !game.player.isSpectator();
    }
}
