package com.wrights.energy;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModDataComponents;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.PortBurn;
import com.wrights.item.PortItems;
import com.wrights.item.PortModuleItem;
import com.wrights.item.PortUpgrades;
import com.wrights.research.Research;

/**
 * Runs the generator modules of every personal wrightport a player carries or wears. Each port
 * runs on its own modules and fills its own buffer, once a second. A port lying in a chest or
 * on the ground makes nothing.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class PortGenerators {
    /** Ticks between two runs. */
    public static final int WINDOW = 20;

    private static final Map<UUID, Track> TRACKS = new HashMap<>();

    private PortGenerators() {
    }

    /** Where the player stood last tick, and how far they have moved since the last run. */
    private static final class Track {
        private ResourceKey<Level> dimension;
        private Vec3 last;
        private double moved;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Track track = TRACKS.computeIfAbsent(player.getUUID(), id -> new Track());
        walk(player, track);
        if (player.tickCount % WINDOW != 0) {
            return;
        }
        double moved = track.moved;
        track.moved = 0.0D;
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        for (WrightportPlaces.Spot spot : WrightportPlaces.list(player)) {
            ItemStack port = WrightportPlaces.stack(player, spot.kind(), spot.index());
            if (!(port.getItem() instanceof PersonalWrightportItem)) {
                continue;
            }
            // A port from when ports had tiers gets the upgrades its tier stood for, in its slots.
            boolean migrated = PortUpgrades.migrate(port);
            // Filling it lights the core at once; this is for a port that was full before the core could start.
            boolean lit = FusionCore.ignite(port);
            if (run(player, port, moved) || migrated || lit) {
                WrightportPlaces.touch(player, spot.kind(), spot.index());
            }
        }
    }

    public static void reset() {
        TRACKS.clear();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        TRACKS.remove(event.getEntity().getUUID());
    }

    /** Adds this tick's movement on foot, in water or in the air. Riding and teleporting count as nothing. */
    private static void walk(ServerPlayer player, Track track) {
        Vec3 now = player.position();
        ResourceKey<Level> dimension = player.level().dimension();
        if (track.last != null && dimension.equals(track.dimension) && !player.isPassenger() && !player.isSpectator()) {
            track.moved += GeneratorMath.stride(now.x - track.last.x, now.y - track.last.y, now.z - track.last.z);
        }
        track.last = now;
        track.dimension = dimension;
    }

    /**
     * One run of this port's modules. True when the stack changed. Fuel goes last, so the free
     * sources fill the buffer first and fuel only covers what is still missing. Every burning
     * tick makes energy, so the charge changing covers the fuel and burn changes as well.
     */
    private static boolean run(ServerPlayer player, ItemStack port, double moved) {
        Set<PortModuleItem.Kind> kinds = PortItems.kinds(port);
        // A module does nothing for a player who has not researched it, however they came by it.
        kinds.removeIf(kind -> !Research.has(player, PortModuleItem.research(kind)));
        if (kinds.isEmpty()) {
            return false;
        }
        int capacity = PortEnergy.itemCapacity(port);
        int stored = PortEnergy.itemStored(port);
        int energy = stored;
        if (kinds.contains(PortModuleItem.Kind.SOLAR)) {
            energy += solar(player, capacity - energy);
        }
        if (kinds.contains(PortModuleItem.Kind.KINETIC)) {
            energy += GeneratorMath.kinetic(moved, WrightsConfig.kineticEnergy(), capacity - energy);
        }
        if (kinds.contains(PortModuleItem.Kind.FUEL)) {
            energy += burn(player, port, capacity - energy);
        }
        if (energy == stored) {
            return false;
        }
        PortEnergy.writeItem(port, energy);
        return true;
    }

    private static int solar(ServerPlayer player, int room) {
        ServerLevel level = player.serverLevel();
        if (room <= 0 || !level.dimensionType().hasSkyLight()) {
            return 0;
        }
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        return GeneratorMath.solar(WrightsConfig.solarEnergy(), WINDOW, level.isDay(), level.canSeeSky(eyes), level.isRaining(), room);
    }

    /** Burns for one run, lighting more fuel from the slot as needed. Returns the Forge Energy made. */
    private static int burn(ServerPlayer player, ItemStack port, int room) {
        PortBurn burn = port.getOrDefault(ModDataComponents.PORT_BURN.get(), PortBurn.NONE);
        NonNullList<ItemStack> items = PortItems.read(port);
        ItemStack fuel = items.get(PortItems.FUEL);
        boolean usable = PortItems.isFuel(fuel);
        int level = com.wrights.power.HotterBurn.level(player);
        int burnTime = usable ? com.wrights.power.HotterBurn.moduleBurnTime(fuel.getBurnTime(RecipeType.SMELTING), level) : 0;
        GeneratorMath.Burned burned = GeneratorMath.burn(
                burn.left(), usable ? fuel.getCount() : 0, burnTime, com.wrights.power.HotterBurn.moduleRate(level), WINDOW, room);
        if (burned.lit() > 0) {
            ItemStack left = fuel.hasCraftingRemainingItem() ? fuel.getCraftingRemainingItem() : ItemStack.EMPTY;
            fuel.shrink(burned.lit());
            if (fuel.isEmpty()) {
                // A lava bucket leaves its bucket in the slot, to be taken out like fuel.
                items.set(PortItems.FUEL, left);
            } else if (!left.isEmpty()) {
                left.setCount(Math.min(left.getMaxStackSize(), left.getCount() * burned.lit()));
                player.getInventory().add(left);
                if (!left.isEmpty()) {
                    player.drop(left, false);
                }
            }
            PortItems.write(port, items);
        }
        int total = burned.lit() > 0 ? burnTime : burn.total();
        if (burned.left() != burn.left() || total != burn.total()) {
            if (burned.left() > 0) {
                port.set(ModDataComponents.PORT_BURN.get(), new PortBurn(burned.left(), total));
            } else {
                port.remove(ModDataComponents.PORT_BURN.get());
            }
        }
        return burned.gain();
    }
}
