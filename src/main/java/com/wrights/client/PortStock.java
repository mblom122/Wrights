package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.energy.WrightPower;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.Research;
import com.wrights.research.ResearchLevels;
import com.wrights.research.ResearchNode;

/** What the client knows about the wrights of a port, and about those that can be put into it. For both port screens. */
final class PortStock {
    /** What this player has researched. */
    static final ResearchLevels RESEARCH = node -> {
        Minecraft game = Minecraft.getInstance();
        return game == null ? 0 : Research.level(game.player, node);
    };

    private PortStock() {
    }

    /** Those in their bays, and then those at the assembler. */
    static List<HangarView.Wright> wrights(Swarm swarm, Hangar home) {
        List<HangarView.Wright> out = new ArrayList<>();
        for (Swarm.Unit unit : swarm.units()) {
            out.add(new HangarView.Wright(unit.id(), unit.name(), unit.parts(), status(unit, home), null, places(unit, home)));
        }
        AssemblyTransfers.AwayList away = AwayWrights.of(home);
        if (away != null) {
            int whole = Math.max(1, AssemblyPlan.advancedTicks(RESEARCH.test(ResearchNode.ASSEMBLER_HYPER)));
            for (AssemblyTransfers.Away one : away.wrights()) {
                // The list is up to a second old, so a wright may be home already.
                if (out.stream().noneMatch(wright -> wright.id().equals(one.id()))) {
                    Swarm.Unit unit = new Swarm.Unit(one.id(), WrightItem.parts(one.wright()), WrightItem.nameOf(one.wright()), WrightItem.extra(one.wright()));
                    out.add(new HangarView.Wright(one.id(), unit.name(), unit.parts(), WrightStatus.UPGRADING,
                            new HangarView.Trip(one.target(), one.stage(), Math.clamp(1F - one.ticksLeft() / (float) whole, 0F, 1F)), places(unit, home)));
                }
            }
        }
        return out;
    }

    private static WrightStatus status(Swarm.Unit unit, Hangar home) {
        WrightStatus status = WrightStatus.of(unit.id(), unit.parts().complete());
        var player = Minecraft.getInstance().player;
        if (status != WrightStatus.READY || player == null) {
            return status;
        }
        var port = home.placed() && player.level().dimension().equals(home.dimension()) && player.level().getBlockEntity(home.pos()) instanceof WrightportBlockEntity at ? at : null;
        boolean lacks = (!home.placed() || port != null) && WrightPower.lacks(player, port, unit);
        return SteadyPower.lacks(unit.id(), lacks) ? WrightStatus.NO_POWER : status;
    }

    private static List<WrightModuleRow.Place> places(Swarm.Unit unit, Hangar home) {
        return WrightModuleRow.of(Minecraft.getInstance().player, WrightModules.of(unit), (slot, now) -> ModuleHave.of(home, slot, now));
    }

    static PortView upgrade(HangarView.Wright wright) {
        return PortView.of(wright.parts(), RESEARCH, wright.trip() != null ? null : UpgradeNeeds.of(new Swarm.Unit(wright.id(), wright.parts(), wright.name())));
    }

    static AddWrights.Stock now() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return new AddWrights.Stock(0, 0, false, false);
        }
        ItemStack held = player.containerMenu.getCarried();
        int bag = held.getItem() instanceof WrightItem ? held.getCount() : 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            bag += stack.getItem() instanceof WrightItem ? stack.getCount() : 0;
        }
        int id = Item.getId(ModItems.WRIGHT.get());
        long storage = !WrightsClientState.digitalOnline ? 0 : WrightsClientState.digitalLines.stream().filter(line -> line.itemId() == id)
                .mapToLong(BlueprintPayloads.DigitalInfoLine::stock).findFirst().orElse(0);
        return new AddWrights.Stock(bag, (int) Math.clamp(storage, 0, Integer.MAX_VALUE), Research.has(player, ResearchNode.ADVANCED_ASSEMBLER), player.getAbilities().instabuild);
    }
}
