package com.wrights.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.wrights.crew.JobType;
import com.wrights.crew.WrightNames;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;
import com.wrights.drone.WrightportPlaces;

/** The wrights the player can choose between: those in the ports nearby, and chosen ones that are elsewhere. */
final class CrewWrights {
    /** @param parts null when it is not nearby, and only its name is known */
    record Member(UUID id, Component name, @Nullable Loadout parts) {
        boolean here() {
            return parts != null;
        }

        int tier() {
            return parts == null ? 0 : WrightTier.clamp(parts.rotor());
        }
    }

    /** Swapped in tests, where there is no game. */
    static Supplier<List<Swarm.Unit>> nearby = () -> {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? List.of() : WrightHomes.nearby(game.player).units();
    };

    /** Your own ports near you, the closest first. Swapped in tests. */
    static Supplier<List<WrightHomes.Port>> ports = () -> {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? List.of() : WrightHomes.nearby(game.player).ports();
    };

    /** Those of them that have no power to work with. Swapped in tests. */
    static Supplier<java.util.Set<UUID>> unpowered = () -> {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.player == null ? java.util.Set.of() : SteadyPower.of(WrightHomes.nearby(game.player));
    };

    /** The places for modules the player sees on a wright, with what is in them. Swapped in tests. */
    static java.util.function.Function<Swarm.Unit, List<WrightModuleRow.Place>> modules = unit -> {
        Minecraft game = Minecraft.getInstance();
        return game == null ? List.of() : WrightModuleRow.of(game.player, com.wrights.drone.WrightModules.of(unit));
    };

    /** How many the player has for that place on a wright, or -1 until it is known. */
    interface Have {
        long of(UUID wright, @Nullable BlockPos port, ModuleSlot slot);
    }

    /** Swapped in tests. */
    static Have have = (wright, port, slot) -> {
        Hangar home = home(wright, port);
        List<ModulePick.Have> found = home == null ? null : ModuleHave.of(home, slot, ItemStack.EMPTY);
        return found == null ? -1 : found.stream().mapToLong(ModulePick.Have::total).sum();
    };

    /** The port a wright lives in. @param port where that stands, or null for one the player carries */
    @Nullable
    static Hangar home(UUID wright, @Nullable BlockPos port) {
        Minecraft game = Minecraft.getInstance();
        if (game == null || game.player == null) {
            return null;
        }
        UUID player = game.player.getUUID();
        if (port != null) {
            return Hangar.placed(player, game.player.level().dimension(), port);
        }
        return WrightportPlaces.list(game.player).stream()
                .filter(spot -> Swarm.from(WrightportPlaces.stack(game.player, spot.kind(), spot.index())).units().stream().anyMatch(unit -> unit.id().equals(wright)))
                .findFirst().map(spot -> Hangar.personal(player, spot.kind(), spot.index())).orElse(null);
    }

    private CrewWrights() {
    }

    static List<Member> all(Collection<UUID> also) {
        List<Member> all = new ArrayList<>();
        List<Swarm.Unit> units = nearby.get();
        for (int i = 0; i < units.size(); i++) {
            Swarm.Unit unit = units.get(i);
            all.add(new Member(unit.id(), called(unit, i + 1), unit.parts()));
        }
        for (UUID id : also) {
            if (all.stream().noneMatch(member -> member.id.equals(id))) {
                String name = WrightNames.of(id);
                all.add(new Member(id, name.isEmpty() ? Component.translatable("menu.wrights.crew_unknown") : Component.literal(name), null));
            }
        }
        return all;
    }

    private static Component called(Swarm.Unit unit, int number) {
        String given = unit.name().isBlank() ? WrightNames.of(unit.id()) : unit.name();
        return given.isEmpty() ? unit.title(number) : Component.literal(given);
    }

    /** The picture for a kind of job. */
    static String icon(JobType type) {
        return switch (type) {
            case BUILD -> "wall";
            case QUARRY -> "pit";
            case TUNNEL -> "tunnel";
            case ORES -> "ore";
            case SURVEY -> "path";
            case HARVEST -> "crystal";
            case COPY -> "copy";
            case SWAP -> "swap";
            case HAUL -> "box";
        };
    }

    static Component name(JobType type) {
        return Component.translatable("menu.wrights.crew_job_" + type.id());
    }

    static Component question(JobType type) {
        return Component.translatable("menu.wrights.crew_who_" + type.id());
    }
}
