package com.wrights.job;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.PortalTrip.Stage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.Wrightports;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.job.WrightsGameTestsDryPort.Work;
import com.wrights.job.WrightsGameTestsDryPort.Yard;
import com.wrights.job.WrightsGameTestsWormholes.Strip;
import com.wrights.research.ResearchNode;

import static com.wrights.job.WrightsGameTestsDryPort.run;
import static com.wrights.job.WrightsGameTestsPortal.flyers;
import static com.wrights.job.WrightsGameTestsPortal.research;

/** The portals an Apex with its own research uses at a Personal Wrightport, while its player moves, leaves, dies, or takes the port off. No wright is lost, there twice or left hanging. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsWornWormhole {
    /** Ticks a trip may take from any moment on, whatever happened. */
    private static final int SOON = 40;

    private WrightsGameTestsWornWormhole() {
    }

    /** What the player does while the wright is on its way. */
    private enum Event {
        NOTHING, RUNS, TELEPORTS, TELEPORTS_TO_LAND_THAT_SLEEPS, OTHER_WORLD, LOGS_OUT, DIES, TAKES_IT_OFF, SWAPS_IT, IS_SAVED;

        /** The port it left is not worn any more, or the player is not here. */
        boolean gone() {
            return this == OTHER_WORLD || this == LOGS_OUT || this == TAKES_IT_OFF || this == TELEPORTS_TO_LAND_THAT_SLEEPS;
        }
    }

    private static ItemStack port(Swarm swarm) {
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        Swarm.write(port, swarm);
        return port;
    }

    private static void ready(Strip strip, ServerLevel level, Vec3 stand) {
        strip.player.setServerLevel(level);
        strip.player.setHealth(strip.player.getMaxHealth());
        strip.player.setPos(stand);
        WrightsGameTestsAssembler.listed(strip.player).put(strip.player.getUUID(), strip.player);
        WrightsGameTestsCarryFollow.wear(strip.player, port(Swarm.EMPTY));
    }

    private static void happens(Strip strip, Event event) {
        switch (event) {
            case TELEPORTS -> strip.player.setPos(strip.at(60.5D, 9.0D));
            case TELEPORTS_TO_LAND_THAT_SLEEPS -> strip.player.setPos(strip.at(9000.5D, 0.0D));
            case OTHER_WORLD -> strip.player.setServerLevel(strip.level.getServer().getLevel(Level.NETHER));
            case LOGS_OUT -> WrightsGameTestsAssembler.logout(strip.player);
            case DIES -> strip.player.setHealth(0.0F);
            case TAKES_IT_OFF -> WrightsGameTestsCarryFollow.wear(strip.player, ItemStack.EMPTY);
            case SWAPS_IT -> WrightsGameTestsCarryFollow.wear(strip.player, port(Swarm.EMPTY));
            default -> {
            }
        }
    }

    /** At a player's back, never before the eyes, and right behind it in every tick. */
    private static void behind(Strip strip, DroneEntity drone, String when) {
        if (!drone.isRemoved() && drone.portalStage().pack() && drone.packOwner() >= 0) {
            Vec3 way = drone.position().subtract(strip.player.position());
            strip.check(way.dot(WrightHomes.packOutward(strip.player)) > 0.5D && drone.position().distanceTo(WrightHomes.doorApproach(strip.player)) < 0.01D,
                    when + ": it is at " + way + " from its player");
            strip.check(way.y + PortalTrip.PACK_Y < strip.player.getEyeHeight(net.minecraft.world.entity.Pose.STANDING), when + ": the portal is as high as the eyes");
        }
    }

    /** Each event in each tick of the way out and home. The wright always comes to its end, and soon. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void whateverThePlayerDoesInEachTick(GameTestHelper helper) {
        var strip = new Strip(helper, 9).chunks(0, 5);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
            Vec3 stand = strip.at(8.5D, 0.0D);
            Vec3 work = strip.at(40.5D, 3.5D);
            for (Event event : Event.values()) {
                for (boolean home : new boolean[] {false, true}) {
                    for (int after = 0; after < 26; after++) {
                        String when = event + (home ? " on the way home" : " on the way out") + " after " + after;
                        ready(strip, strip.level, stand);
                        strip.player.setYRot(after * 40.0F);
                        strip.player.yBodyRot = after * 40.0F;
                        var drone = strip.wright(5, work);
                        drone.departFromPlayer(strip.player, work, 0, 1);
                        if (home) {
                            strip.out(drone, work);
                            strip.seen.clear();
                            drone.flyHome(strip.player, 0, 1, null);
                        }
                        for (int i = 0; i < after && !drone.isRemoved(); i++) {
                            strip.tick(drone);
                            behind(strip, drone, when);
                        }
                        if (drone.isRemoved()) {
                            break;
                        }
                        Stage at = drone.portalStage();
                        happens(strip, event);
                        if (event == Event.IS_SAVED) {
                            drone = strip.reloaded(drone);
                        }
                        strip.watch = one -> {
                            if (event == Event.RUNS) {
                                strip.player.setPos(strip.player.position().add(0.6D, 0.1D, 0.0D));
                                strip.player.yBodyRot += 20.0F;
                                strip.player.setYRot(strip.player.yBodyRot);
                            } else {
                                behind(strip, one, when);
                            }
                        };
                        int ticks = home ? strip.home(drone) : strip.out(drone, work);
                        strip.watch = one -> { };
                        strip.check(ticks <= SOON, when + ", in " + at + ", it took " + ticks + " ticks");
                        strip.check(!home || at == Stage.PACK_IN || strip.seen.contains(Stage.PACK_IN) != event.gone(), when + ", in " + at + ", it came home as " + strip.seen);
                        if (!home) {
                            strip.check(strip.seen.contains(Stage.ARRIVE), when + " it went out as " + strip.seen);
                            // Sent home from there, also when nobody is there.
                            drone.flyHome(strip.player, 0, 1, null);
                            strip.check(strip.home(drone) <= SOON, when + " it was not home soon");
                        }
                    }
                }
            }
            strip.check(items(strip).isEmpty(), "Something fell: " + items(strip));
            ready(strip, strip.level, stand);
            WrightsGameTestsCarryFollow.wear(strip.player, ItemStack.EMPTY);
        });
    }

    private static List<ItemEntity> items(Strip strip) {
        return strip.level.getEntitiesOfClass(ItemEntity.class, new AABB(strip.corner).expandTowards(96, 30, 16).inflate(4));
    }

    /** One whose port is taken off or swapped while it is out is the only one of itself. It is there once afterwards, whatever the player does. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aWrightWhosePortIsGoneIsThereOnce(GameTestHelper helper) {
        var strip = new Strip(helper, 10).chunks(0, 5);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
            Vec3 stand = strip.at(8.5D, 0.0D);
            Vec3 work = strip.at(40.5D, 3.5D);
            for (Event event : Event.values()) {
                for (int after = 0; after < 22; after++) {
                    String when = event + " after " + after;
                    ready(strip, strip.level, stand);
                    var drone = strip.wright(5, work);
                    drone.departFromPlayer(strip.player, work, 0, 1);
                    strip.out(drone, work);
                    drone.strand(UUID.randomUUID(), "Atlas", net.minecraft.core.component.DataComponentPatch.EMPTY);
                    drone.flyHome(strip.player, 0, 1, null);
                    for (int i = 0; i < after && !drone.isRemoved(); i++) {
                        strip.tick(drone);
                    }
                    if (!drone.isRemoved()) {
                        happens(strip, event);
                        if (event == Event.IS_SAVED) {
                            drone = strip.reloaded(drone);
                        }
                        strip.check(strip.home(drone) <= 700, when + " it was not home");
                    }
                    var there = items(strip);
                    strip.check(there.size() == 1 && there.getFirst().getItem().getItem() instanceof WrightItem && there.getFirst().getItem().getCount() == 1, when + " there is " + there);
                    there.forEach(ItemEntity::discard);
                }
            }
            ready(strip, strip.level, stand);
            WrightsGameTestsCarryFollow.wear(strip.player, ItemStack.EMPTY);
        });
    }

    /** Called home on the way out, and sent out again on the way home, in each tick. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void turnedAroundInEachTick(GameTestHelper helper) {
        var strip = new Strip(helper, 11).chunks(0, 5);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
            Vec3 stand = strip.at(8.5D, 0.0D);
            Vec3 work = strip.at(40.5D, 3.5D);
            BlockPos block = strip.port(30);
            for (boolean home : new boolean[] {false, true}) {
                for (boolean other : new boolean[] {false, true}) {
                    for (int after = 0; after < 26; after++) {
                        String when = (home ? "Sent out" : "Called home") + (other ? " to the other port" : "") + " after " + after;
                        ready(strip, strip.level, stand);
                        var drone = strip.wright(5, work);
                        drone.departFromPlayer(strip.player, work, 0, 1);
                        if (home) {
                            strip.out(drone, work);
                            drone.flyHome(strip.player, 0, 1, other ? block : null);
                        }
                        for (int i = 0; i < after && !drone.isRemoved(); i++) {
                            strip.tick(drone);
                        }
                        if (drone.isRemoved()) {
                            break;
                        }
                        strip.seen.clear();
                        if (home) {
                            drone.continueTo(UUID.randomUUID());
                            strip.check(strip.out(drone, work) <= SOON * 2, when + " it took too long");
                            strip.check(drone.packOwner() < 0 && !drone.returning(), when + " it is still behind its player");
                        } else {
                            drone.flyHome(strip.player, 0, 1, other ? block : null);
                            int ticks = strip.home(drone);
                            strip.check(ticks <= SOON && strip.seen.contains(other ? Stage.DOWN : Stage.PACK_IN), when + " it took " + ticks + " as " + strip.seen);
                        }
                    }
                }
            }
            WrightsGameTestsCarryFollow.wear(strip.player, ItemStack.EMPTY);
        });
    }

    // ------------------------------------------------------------------ whole jobs

    /** What the player does during the job, again and again for a while. */
    private enum Habit {
        STANDS, WALKS, TELEPORTS, LOGS_OUT, TAKES_IT_OFF
    }

    /** Jobs of every kind with the Apex wrights of a worn port, while the player is restless. All blocks and wrights are there at the end. */
    @GameTest(template = "test_empty", batch = "wormhole4", timeoutTicks = 6000)
    public static void jobsFromAWornPort(GameTestHelper helper) {
        Habit[] habits = Habit.values();
        List<Yard> yards = new ArrayList<>();
        for (Work work : Work.values()) {
            for (int i = 0; i < habits.length; i++) {
                yards.add(new Yard(helper.getLevel(), 7300 + yards.size() * 4, 7800, work));
            }
        }
        Map<Yard, ItemStack> worn = new HashMap<>();
        Map<Yard, List<UUID>> before = new HashMap<>();
        Map<Yard, EnumSet<Stage>> seen = new HashMap<>();
        run(helper, yards, 3000, 2, (yard, i) -> {
            int tier = 5;
            Swarm swarm = Swarm.EMPTY.addUnit(new Loadout(tier, tier, tier, tier), "Atlas").addUnit(new Loadout(tier, tier, tier, tier), "Boreas");
            ItemStack port = port(swarm);
            var fitted = com.wrights.item.PortItems.read(port);
            fitted.set(com.wrights.item.PortItems.UPGRADES + com.wrights.item.PortUpgrades.Kind.ENERGY.ordinal(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), com.wrights.item.PortUpgrades.MAX));
            com.wrights.item.PortItems.write(port, fitted);
            com.wrights.energy.PortEnergy.writeItem(port, 1_000_000);
            WrightsGameTestsCarryFollow.wear(yard.player, port);
            worn.put(yard, port);
            before.put(yard, swarm.units().stream().map(Swarm.Unit::id).sorted().toList());
            seen.put(yard, EnumSet.noneOf(Stage.class));
            research(yard.level, yard.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
            // Its player carries what is to be built.
            ItemStack stones = yard.chest().removeItemNoUpdate(0);
            yard.player.getInventory().add(stones);
            WrightsGameTestsAssembler.listed(yard.player).put(yard.player.getUUID(), yard.player);
        }, (yard, now) -> {
            Habit habit = habits[yards.indexOf(yard) % habits.length];
            boolean away = now < 900 && now / 25 % 4 == 3;
            Vec3 stand = new Vec3(yard.corner.getX() + 8, yard.corner.getY(), yard.corner.getZ() + 5);
            switch (habit) {
                case WALKS -> {
                    yard.player.setPos(stand.add(Math.sin(now * 0.1D) * 5.0D, 0.0D, 0.0D));
                    yard.player.setYRot(now * 9.0F);
                    yard.player.yBodyRot = now * 9.0F;
                }
                case TELEPORTS -> yard.player.setPos(away ? stand.add(500.0D, 0.0D, 0.0D) : stand);
                case TAKES_IT_OFF -> {
                    if (Wrightports.worn(yard.player).isEmpty() != away) {
                        if (away) {
                            worn.put(yard, Wrightports.worn(yard.player).copy());
                        }
                        WrightsGameTestsCarryFollow.wear(yard.player, away ? ItemStack.EMPTY : worn.get(yard));
                    }
                }
                default -> {
                }
            }
            if (habit == Habit.LOGS_OUT && away) {
                WrightsGameTestsAssembler.logout(yard.player);
            } else {
                WrightsGameTestsAssembler.listed(yard.player).put(yard.player.getUUID(), yard.player);
            }
            flyers(yard).forEach(drone -> seen.get(yard).add(drone.portalStage()));
        }, (yard, i) -> {
            var wrights = Wrightports.swarm(yard.player).units().stream().map(Swarm.Unit::id).sorted().toList();
            int stones = yard.wall() + WrightsGameTestsPortal.drops(yard.level, yard.corner).stream().mapToInt(item -> WrightsGameTestsPortal.stones(item.getItem())).sum()
                    + yard.chest().countItem(Items.STONE) + yard.chest().countItem(Items.COBBLESTONE) + yard.player.getInventory().countItem(Items.STONE) + yard.player.getInventory().countItem(Items.COBBLESTONE);
            var out = flyers(yard);
            WrightsGameTestsAssembler.logout(yard.player);
            String wrong = !seen.get(yard).containsAll(List.of(Stage.PACK_OUT, Stage.ARRIVE)) ? "it travelled as " + seen.get(yard)
                    : seen.get(yard).contains(Stage.SLIP_IN) || seen.get(yard).contains(Stage.RISE) ? "wrong portals " + seen.get(yard)
                    : !yard.job.finished() || yard.changed() != WrightsGameTestsDryPort.BLOCKS ? "not done"
                    : stones != (yard.work == Work.DIG ? 64 + WrightsGameTestsDryPort.BLOCKS : 64) ? stones + " stones"
                    : !out.isEmpty() ? "still out: " + out
                    : !wrights.equals(before.get(yard)) ? "had " + before.get(yard) + " and has " + wrights : null;
            return wrong == null ? null : habits[i % habits.length] + ": " + wrong;
        });
    }

    /** An Apex put in the port by hand comes to it by portal too when it has its research, others from above, and only the picture of it: nothing is added. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aWrightPutInComesByPortal(GameTestHelper helper) {
        var strip = new Strip(helper, 12).chunks(0, 1);
        strip.go(() -> {
            Vec3 stand = strip.at(8.5D, 0.0D);
            for (boolean portal : new boolean[] {false, true}) {
                research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
                if (portal) {
                    research(strip.level, strip.player.getUUID(), ResearchNode.APEX_WORMHOLE);
                }
                ready(strip, strip.level, stand);
                var drone = strip.wright(5, stand);
                drone.dockIn(strip.player, null, 0, 1);
                int ticks = strip.home(drone);
                strip.check(strip.seen.contains(Stage.PACK_IN) == portal && (!portal || ticks <= SOON), "It came as " + strip.seen + " in " + ticks);
            }
            strip.check(Wrightports.swarm(strip.player).units().isEmpty() && items(strip).isEmpty(), "It is there twice");
            WrightsGameTestsCarryFollow.wear(strip.player, ItemStack.EMPTY);
        });
    }
}
