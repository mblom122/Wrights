package com.wrights.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import com.wrights.crew.JobType;
import com.wrights.crew.WrightNames;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightTier;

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

    /** The places for modules the player sees on a wright, with what is in them. Swapped in tests. */
    static java.util.function.Function<Swarm.Unit, List<WrightModuleRow.Place>> modules = unit -> {
        Minecraft game = Minecraft.getInstance();
        return game == null ? List.of() : WrightModuleRow.of(game.player, com.wrights.drone.WrightModules.of(unit));
    };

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
