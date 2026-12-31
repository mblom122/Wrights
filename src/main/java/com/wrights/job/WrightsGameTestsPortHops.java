package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.PortHops;
import com.wrights.drone.PortalTrip;
import com.wrights.drone.PortalTrip.Stage;
import com.wrights.drone.WrightHomes;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsWormholes.Strip;
import com.wrights.platform.Nbt;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

import static com.wrights.job.WrightsGameTestsPortal.research;

/** Wrights that go from one place of work to another by the portals of two ports, placed and worn, and what may happen on that way. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPortHops {
    private WrightsGameTestsPortHops() {
    }

    private enum Ports {
        PLACED_TO_PLACED(false, false), PLACED_TO_WORN(false, true), WORN_TO_PLACED(true, false);

        final boolean wornIn;
        final boolean wornOut;

        Ports(boolean wornIn, boolean wornOut) {
            this.wornIn = wornIn;
            this.wornOut = wornOut;
        }
    }

    private static void wear(Strip strip, boolean on) {
        WrightsGameTestsCarryFollow.wear(strip.player, on ? new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()) : ItemStack.EMPTY);
    }

    private static void stand(Strip strip, double x) {
        strip.player.setServerLevel(strip.level);
        strip.player.setHealth(strip.player.getMaxHealth());
        strip.player.setPos(strip.at(x, 0.0D));
        WrightsGameTestsAssembler.listed(strip.player).put(strip.player.getUUID(), strip.player);
    }

    private static void gone(Strip strip, BlockPos pos) {
        strip.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
    }

    /** One of the player's own that is at that place, for its work. */
    private static DroneEntity working(Strip strip, int tier, Vec3 at) {
        var drone = strip.wright(tier, at);
        var tag = drone.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        Nbt.putUUID(tag, "WorksFor", strip.player.getUUID());
        drone.load(tag);
        strip.seen.clear();
        return drone;
    }

    private static boolean crossed(Strip strip) {
        return strip.seen.contains(Stage.ENTER) || strip.seen.contains(Stage.PACK_ENTER);
    }

    /** Whether a portal is open there that belongs to no port. */
    static boolean awayFromPorts(DroneEntity drone) {
        Stage stage = drone.portalStage();
        return stage.slips() || (stage == Stage.ENTER || stage == Stage.ARRIVE) && !(drone.level().getBlockEntity(drone.blockPosition().below()) instanceof WrightportBlockEntity);
    }

    /** Any portal is that of a port: right above a placed one, or behind the player. */
    private static void onlyAtPorts(Strip strip, DroneEntity drone, String who) {
        Stage stage = drone.portalStage();
        if (stage == Stage.ENTER || stage == Stage.ARRIVE) {
            BlockPos port = drone.blockPosition().below();
            strip.check(strip.level.getBlockEntity(port) instanceof WrightportBlockEntity, who + ": a portal away from a port, at " + drone.position());
            strip.check(Math.abs(drone.getY() + PortalTrip.OPEN_Y - port.getY() - PortalTrip.PORTAL_Y) < 1.0E-6D, who + ": the portal is not where that port has it");
        } else if (stage.pack() && drone.packOwner() >= 0) {
            strip.check(drone.position().distanceTo(WrightHomes.doorApproach(strip.player)) < 0.01D, who + ": not behind its player");
        }
        strip.check(!stage.slips(), who + ": it opened a wormhole of its own");
    }

    /** Every tier between all kinds of ports, against the same way flown. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void everyTierGoesFromPortToPort(GameTestHelper helper) {
        var strip = new Strip(helper, 13).chunks(0, 11);
        strip.go(() -> {
            var ledger = ResearchLedger.get(strip.level.getServer());
            StringBuilder table = new StringBuilder("PORTHOP ports, blocks: flown > by ports for tiers 1 to 5");
            for (Ports ports : Ports.values()) {
                for (int way : new int[] {12, 40, 80, 150}) {
                    table.append("\n").append(ports).append(", ").append(way).append(":");
                    Vec3 from = strip.at(5.5D, 2.5D);
                    Vec3 to = from.add(way, 0.0D, 0.0D);
                    BlockPos in = ports.wornIn ? null : strip.port(9);
                    BlockPos out = ports.wornOut ? null : strip.port(way + 9);
                    wear(strip, ports.wornIn || ports.wornOut);
                    stand(strip, ports.wornIn ? 9.5D : way + 9.5D);
                    for (int tier = 1; tier <= 5; tier++) {
                        String who = ports + ", " + way + " blocks, tier " + tier;
                        ledger.forget(strip.player.getUUID(), ResearchNode.WORMHOLE);
                        int flown = strip.out(working(strip, tier, from), to);
                        strip.check(strip.seen.stream().noneMatch(Stage::portal), who + ": without research it went as " + strip.seen);
                        research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
                        strip.watch = one -> onlyAtPorts(strip, one, who);
                        int went = strip.out(working(strip, tier, from), to);
                        strip.watch = one -> { };
                        table.append(" ").append(flown).append(" > ").append(went).append(crossed(strip) ? "" : " (flown)");
                        strip.check(crossed(strip) ? went < flown : went == flown, who + ": " + went + " ticks and not " + flown + ", as " + strip.seen);
                        strip.check(!crossed(strip) || strip.seen.contains(ports.wornIn ? Stage.PACK_ENTER : Stage.ENTER) && strip.seen.contains(ports.wornOut ? Stage.PACK_ARRIVE : Stage.ARRIVE), who + ": wrong portals " + strip.seen);
                        strip.check(way > 12 || !crossed(strip), who + ": a short way is flown");
                        strip.check(way < 80 || tier > 3 || crossed(strip), who + ": it flew all the way");
                        strip.check(way < 40 || tier > 1 || crossed(strip), who + ": it flew all the way");
                        strip.check(way < 150 || crossed(strip), who + ": it flew all the way");
                    }
                    if (in != null) {
                        gone(strip, in);
                    }
                    if (out != null) {
                        gone(strip, out);
                    }
                }
            }
            wear(strip, false);
            WrightsMod.LOGGER.info(table.toString());
        });
    }

    /** Ports of another player, shut in, or alone are not used, and an Apex with its research opens its own over 28 blocks. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void whichPortsAreUsed(GameTestHelper helper) {
        var strip = new Strip(helper, 14).chunks(0, 6);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
            Vec3 from = strip.at(5.5D, 2.5D);
            Vec3 to = from.add(90.0D, 0.0D, 0.0D);
            strip.port(9);
            strip.out(working(strip, 1, from), to);
            strip.check(strip.seen.stream().noneMatch(Stage::portal), "With one port it went as " + strip.seen);
            BlockPos last = strip.port(92);
            var port = (WrightportBlockEntity) strip.level.getBlockEntity(last);
            UUID other = UUID.randomUUID();
            port.assignOwner(other, "Other");
            if (!strip.player.getUUID().equals(port.owner())) {
                strip.out(working(strip, 1, from), to);
                strip.check(strip.seen.stream().noneMatch(Stage::portal), "By another player's port it went as " + strip.seen);
            }
            gone(strip, last);
            // Another player's port, placed as such.
            strip.level.setBlockAndUpdate(last, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
            port = (WrightportBlockEntity) strip.level.getBlockEntity(last);
            port.assignOwner(other, "Other");
            strip.check(other.equals(port.owner()), "It is not the other player's");
            strip.out(working(strip, 1, from), to);
            strip.check(strip.seen.stream().noneMatch(Stage::portal), "By another player's port it went as " + strip.seen);
            gone(strip, last);
            strip.port(92);
            strip.level.setBlockAndUpdate(last.above(2), Blocks.STONE.defaultBlockState());
            strip.out(working(strip, 1, from), to);
            strip.check(strip.seen.stream().noneMatch(Stage::portal), "By a port that is shut in it went as " + strip.seen);
            gone(strip, last.above(2));
            strip.out(working(strip, 1, from), to);
            strip.check(crossed(strip), "By its own ports it went as " + strip.seen);
            // An Apex.
            research(strip.level, strip.player.getUUID(), ResearchNode.APEX_WORMHOLE);
            for (int tier = 1; tier <= 5; tier++) {
                strip.out(working(strip, tier, from), to);
                strip.check(strip.seen.contains(Stage.SLIP_IN) == (tier == 5) && (tier < 5 || !crossed(strip)) && (tier > 3 || crossed(strip)), "With Apex Wormhole, tier " + tier + " went as " + strip.seen);
            }
            strip.out(working(strip, 5, from), from.add(26.0D, 0.0D, 0.0D));
            strip.check(strip.seen.stream().noneMatch(Stage::portal), "An Apex went 26 blocks as " + strip.seen);
        });
    }

    /** What happens on the way. */
    private enum Event {
        NOTHING, FIRST_IS_BROKEN, LAST_IS_BROKEN, LAST_IS_SHUT, FIRST_IS_SHUT, GOAL_MOVES, CALLED_HOME, SENT_ON, IS_SAVED, WALKS, RUNS, TELEPORTS, SLEEPS, OTHER_WORLD, LOGS_OUT, DIES, TAKES_IT_OFF;

        boolean ofPlayer() {
            return ordinal() >= WALKS.ordinal();
        }
    }

    /** Each event in each tick of the way. The wright always comes to its work or home, and never waits for what is gone. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void whateverHappensInEachTick(GameTestHelper helper) {
        var strip = new Strip(helper, 15).chunks(0, 6);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
            Vec3 from = strip.at(5.5D, 2.5D);
            Vec3 goal = from.add(80.0D, 0.0D, 0.0D);
            int flown = PortalTrip.flown(90.0D, 2);
            for (Ports ports : Ports.values()) {
                for (Event event : Event.values()) {
                    if (event.ofPlayer() && !ports.wornIn && !ports.wornOut) {
                        continue;
                    }
                    for (int after = 0; after < 45; after++) {
                        String when = ports + ", " + event + " after " + after;
                        BlockPos in = ports.wornIn ? null : strip.port(9);
                        BlockPos out = ports.wornOut ? null : strip.port(89);
                        wear(strip, ports.wornIn || ports.wornOut);
                        stand(strip, ports.wornIn ? 9.5D : 89.5D);
                        var drone = working(strip, 2, from);
                        drone.setCarried(new ItemStack(Items.COBBLESTONE, 7));
                        Vec3 to = goal;
                        boolean there = false;
                        for (int i = 0; i < after; i++) {
                            if (!drone.launching()) {
                                there = drone.position().distanceToSqr(to) < 0.01D;
                                if (there) {
                                    break;
                                }
                                drone.travel(to, CellPlacement.flyStep(2, drone.distanceToSqr(to)));
                            }
                            strip.tick(drone);
                        }
                        Stage at = drone.portalStage();
                        when += ", in " + at;
                        BlockPos first = in == null ? out : in;
                        BlockPos last = out == null ? in : out;
                        switch (event) {
                            case FIRST_IS_BROKEN -> gone(strip, first);
                            case LAST_IS_BROKEN -> gone(strip, last);
                            case FIRST_IS_SHUT -> strip.level.setBlockAndUpdate(first.above(2), Blocks.STONE.defaultBlockState());
                            case LAST_IS_SHUT -> strip.level.setBlockAndUpdate(last.above(2), Blocks.STONE.defaultBlockState());
                            case GOAL_MOVES -> to = strip.at(40.5D, 5.5D);
                            case IS_SAVED -> drone = strip.reloaded(drone);
                            case TELEPORTS -> strip.player.setPos(strip.at(50.5D, 9.0D));
                            case SLEEPS -> strip.player.setPos(strip.at(9000.5D, 0.0D));
                            case OTHER_WORLD -> strip.player.setServerLevel(strip.level.getServer().getLevel(Level.NETHER));
                            case LOGS_OUT -> WrightsGameTestsAssembler.logout(strip.player);
                            case DIES -> strip.player.setHealth(0.0F);
                            case TAKES_IT_OFF -> wear(strip, false);
                            default -> {
                            }
                        }
                        double pace = event == Event.WALKS ? 0.22D : event == Event.RUNS ? 1.5D : 0.0D;
                        strip.watch = one -> {
                            if (pace > 0.0D && strip.player.getX() < strip.corner.getX() + 100) {
                                strip.player.setPos(strip.player.position().add(pace, 0.0D, 0.0D));
                            }
                        };
                        if (event == Event.CALLED_HOME || event == Event.SENT_ON) {
                            drone.flyHome(strip.player, 0, 1, first);
                            if (event == Event.SENT_ON) {
                                for (int i = 0; i < 5; i++) {
                                    strip.tick(drone);
                                }
                                drone.continueTo(UUID.randomUUID());
                            }
                        }
                        if (event == Event.CALLED_HOME) {
                            int ticks = strip.home(drone);
                            strip.check(ticks <= flown + 120, when + ": home after " + ticks + " as " + strip.seen);
                        } else {
                            int ticks = strip.out(drone, to);
                            strip.check(ticks <= flown + 60, when + ": it took " + ticks + " ticks, and a flight takes " + flown);
                            strip.check(drone.packOwner() < 0 && !drone.isRemoved() && !drone.portalStage().hidden(), when + ": it is still on its way");
                            strip.check(drone.carried().is(Items.COBBLESTONE), when + ": it has " + drone.carried());
                            if (event == Event.NOTHING || event == Event.IS_SAVED) {
                                strip.check(crossed(strip) && !strip.seen.contains(Stage.SLIP_IN), when + ": it went as " + strip.seen);
                            }
                            // It can still go home.
                            stand(strip, 9.5D);
                            BlockPos home = strip.port(20);
                            drone.flyHome(strip.player, 0, 1, home);
                            strip.check(strip.home(drone) <= flown + 120, when + ": it was not home soon");
                            gone(strip, home);
                        }
                        strip.watch = one -> { };
                        for (BlockPos port : new BlockPos[] {in, out}) {
                            if (port != null) {
                                gone(strip, port.above(2));
                                gone(strip, port);
                            }
                        }
                    }
                }
            }
            var items = strip.level.getEntitiesOfClass(ItemEntity.class, new AABB(strip.corner).expandTowards(112, 30, 16).inflate(4));
            strip.check(items.isEmpty(), "Something fell: " + items);
            stand(strip, 9.5D);
            wear(strip, false);
        });
    }

    /** The land between is not loaded. With a port at both ends every tier goes by them, and with one it passes that land without a portal. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void pastLandThatIsNotLoaded(GameTestHelper helper) {
        var strip = new Strip(helper, 16).chunks(0, 1).chunks(14, 15);
        strip.go(() -> {
            strip.check(!strip.level.isLoaded(strip.corner.offset(8 * 16, 0, 8)), "The land between is loaded");
            Vec3 from = strip.at(5.5D, 2.5D);
            Vec3 to = strip.at(15 * 16 + 4.5D, 2.5D);
            strip.port(9);
            for (int step = 0; step < 3; step++) {
                if (step == 1) {
                    research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
                } else if (step == 2) {
                    strip.port(15 * 16 + 1);
                }
                for (int tier = 1; tier <= 5; tier++) {
                    String who = "Tier " + tier + " in step " + step;
                    strip.watch = one -> {
                        strip.check(strip.level.isPositionEntityTicking(one.blockPosition()), who + " hangs where nothing moves: " + one.position());
                        onlyAtPorts(strip, one, who);
                    };
                    int ticks = strip.out(working(strip, tier, from), to);
                    strip.watch = one -> { };
                    int flight = PortalTrip.flown(from.distanceTo(to), tier);
                    strip.check(crossed(strip) == (step == 2) && strip.seen.contains(Stage.AWAY), who + " went as " + strip.seen);
                    strip.check(step == 2 ? ticks < flight : ticks >= Math.min(200, flight * 8 / 10) && strip.seen.stream().noneMatch(Stage::portal), who + " took " + ticks + ", and a flight takes " + flight);
                }
            }
        });
    }

    /** Many go through a port at once. Its own wrights still leave by it and land in it, and wait at most their turn. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aPortIsNeverHeldUp(GameTestHelper helper) {
        var strip = new Strip(helper, 17).chunks(0, 6);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
            Vec3 from = strip.at(5.5D, 2.5D);
            Vec3 to = from.add(80.0D, 0.0D, 0.0D);
            BlockPos first = strip.port(9);
            strip.port(89);
            List<DroneEntity> many = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                many.add(working(strip, 1, from));
            }
            int crossing = 0;
            for (int ticks = 0; ticks < 80; ticks++) {
                for (DroneEntity one : many) {
                    if (!one.launching() && one.position().distanceToSqr(to) > 0.01D) {
                        one.travel(to, CellPlacement.flyStep(1, one.distanceToSqr(to)));
                    }
                    one.tick();
                    crossing += one.portalStage() == Stage.ENTER ? 1 : 0;
                }
                if (ticks % 4 == 0) {
                    var own = strip.wright(1, from);
                    own.departFromBlock(first, to, 0, 1);
                    int left = strip.out(own, to);
                    own.flyHome(strip.player, 0, 1, first);
                    int home = strip.home(own);
                    strip.check(left <= 28 && home <= 32, "In tick " + ticks + " its own wright left in " + left + " and came home in " + home);
                }
            }
            strip.check(crossing >= 12, "They did not go through the port");
            strip.check(many.stream().allMatch(one -> one.position().distanceToSqr(to) < 0.01D), "Not all came there");
        });
    }

    /** It chooses once for each place, and not again each tick. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void itChoosesOnceForEachTrip(GameTestHelper helper) {
        var strip = new Strip(helper, 18).chunks(0, 6);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
            Vec3 from = strip.at(5.5D, 2.5D);
            Vec3 to = from.add(90.0D, 0.0D, 0.0D);
            strip.port(9);
            var drone = working(strip, 1, from);
            for (int i = 0; i < 3; i++) {
                drone.travel(to, CellPlacement.flyStep(1, drone.distanceToSqr(to)));
                strip.tick(drone);
            }
            // A second port now is for the next trip.
            strip.port(92);
            strip.check(PortHops.choose(strip.level, strip.player.getUUID(), drone.position(), to, 1) != null, "The ports are no way to there");
            strip.out(drone, to);
            strip.check(!crossed(strip), "It chose again on its way: " + strip.seen);
            strip.out(drone, from);
            strip.check(crossed(strip), "It did not choose for its next trip: " + strip.seen);
        });
    }

    // ------------------------------------------------------------------ out from its port and home to it

    private static int[] outAndHome(Strip strip, int tier, @javax.annotation.Nullable BlockPos home, Vec3 work, String who, boolean mayCross) {
        var drone = strip.wright(tier, work);
        strip.watch = one -> {
            onlyAtPorts(strip, one, who);
            strip.check(mayCross || !one.portalStage().portal(), who + ": a portal, " + one.portalStage());
        };
        if (home == null) {
            drone.departFromPlayer(strip.player, work, 0, 1);
        } else {
            drone.departFromBlock(home, work, 0, 1);
        }
        int out = strip.out(drone, work);
        boolean leaves = strip.seen.contains(Stage.RISE) || strip.seen.contains(Stage.PACK_OUT);
        strip.check(leaves == (strip.seen.contains(Stage.ARRIVE) || strip.seen.contains(Stage.PACK_ARRIVE)), who + ": it left as " + strip.seen);
        strip.seen.clear();
        drone.flyHome(strip.player, 0, 1, home);
        int back = strip.home(drone);
        strip.watch = one -> { };
        boolean lands = strip.seen.contains(home == null ? Stage.PACK_IN : Stage.DOWN);
        strip.check(lands == crossed(strip), who + ": it came home as " + strip.seen);
        return new int[] {out, back, leaves ? 1 : 0, lands ? 1 : 0};
    }

    /** Each tier leaves its port and comes home: with one port it flies as without the research, with another port near the work it goes by both. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void outAndHomeWithOnePortAndWithTwo(GameTestHelper helper) {
        var strip = new Strip(helper, 19).chunks(0, 11);
        strip.go(() -> {
            var ledger = ResearchLedger.get(strip.level.getServer());
            UUID id = strip.player.getUUID();
            StringBuilder table = new StringBuilder("PORTHOP own port to other, blocks: out and home for tiers 1 to 5, with one port > with two");
            for (Ports ports : Ports.values()) {
                for (int way : new int[] {40, 80, 150}) {
                    table.append("\n").append(ports).append(", ").append(way).append(":");
                    BlockPos home = ports.wornIn ? null : strip.port(5);
                    Vec3 work = strip.at(5.5D + way, 2.5D);
                    for (int tier = 1; tier <= 5; tier++) {
                        String who = ports + ", " + way + " blocks, tier " + tier;
                        wear(strip, ports.wornIn);
                        stand(strip, ports.wornIn ? 5.5D : way + 2.5D);
                        ledger.forget(id, ResearchNode.WORMHOLE);
                        int[] before = outAndHome(strip, tier, home, work, who + " without research", false);
                        research(strip.level, id, ResearchNode.WORMHOLE);
                        int[] one = outAndHome(strip, tier, home, work, who + " with one port", false);
                        strip.check(one[0] == before[0] && one[1] == before[1], who + ": with one port it took " + one[0] + " and " + one[1] + ", and without research " + before[0] + " and " + before[1]);
                        BlockPos other = ports.wornOut ? null : strip.port(way + 2);
                        wear(strip, ports.wornIn || ports.wornOut);
                        int[] two = outAndHome(strip, tier, home, work, who + " with two ports", true);
                        table.append(" ").append(one[0]).append("+").append(one[1]).append(" > ").append(two[0]).append("+").append(two[1]);
                        for (int leg = 0; leg < 2; leg++) {
                            strip.check(two[leg + 2] == 1 ? two[leg] < one[leg] : two[leg] == one[leg], who + (leg == 0 ? " out: " : " home: ") + two[leg] + " and not " + one[leg]);
                            strip.check(two[leg + 2] == 1 || leg == 0 && tier > 3 && way < 150, who + (leg == 0 ? " left" : " came home") + " without the ports");
                        }
                        if (other != null) {
                            gone(strip, other);
                        }
                    }
                    if (home != null) {
                        gone(strip, home);
                    }
                }
            }
            // With its own research an Apex needs no other port, and one that is not whole has nothing of it.
            BlockPos home = strip.port(5);
            wear(strip, false);
            research(strip.level, id, ResearchNode.APEX_WORMHOLE);
            for (int way : new int[] {40, 80, 150}) {
                Vec3 work = strip.at(5.5D + way, 2.5D);
                for (int tier = 1; tier <= 4; tier++) {
                    outAndHome(strip, tier, home, work, "Tier " + tier + " with Apex Wormhole", false);
                }
                var apex = strip.wright(5, work);
                apex.departFromBlock(home, work, 0, 1);
                int out = strip.out(apex, work);
                apex.flyHome(strip.player, 0, 1, home);
                int back = strip.home(apex);
                strip.check(out <= 12 && back <= 20 && strip.seen.containsAll(List.of(Stage.RISE, Stage.ARRIVE, Stage.ENTER, Stage.DOWN)), "An Apex took " + out + " and " + back + " as " + strip.seen);
                table.append("\nApex with its own research, one port, ").append(way).append(": ").append(out).append("+").append(back);
            }
            gone(strip, home);
            WrightsMod.LOGGER.info(table.toString());
        });
    }

    /** Each event in each tick of the way out from its port and home to it, by another port. The wright always comes to its end, once. */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void whateverHappensOnTheWayOutAndHome(GameTestHelper helper) {
        var strip = new Strip(helper, 20).chunks(0, 6);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
            Vec3 goal = strip.at(85.5D, 2.5D);
            Vec3 next = strip.at(40.5D, 5.5D);
            int flown = PortalTrip.flown(90.0D, 2);
            for (Ports ports : Ports.values()) {
                for (Event event : Event.values()) {
                    if (event.ofPlayer() && !ports.wornIn && !ports.wornOut) {
                        continue;
                    }
                    for (boolean home : new boolean[] {false, true}) {
                        for (int after = 0; after < 40; after++) {
                            BlockPos own = ports.wornIn ? null : strip.port(5);
                            BlockPos other = ports.wornOut ? null : strip.port(82);
                            wear(strip, ports.wornIn || ports.wornOut);
                            stand(strip, ports.wornIn ? 5.5D : 82.5D);
                            var drone = strip.wright(2, goal);
                            if (own == null) {
                                drone.departFromPlayer(strip.player, goal, 0, 1);
                            } else {
                                drone.departFromBlock(own, goal, 0, 1);
                            }
                            if (home) {
                                strip.out(drone, goal);
                                strip.seen.clear();
                                drone.strand(UUID.randomUUID(), "Atlas", net.minecraft.core.component.DataComponentPatch.EMPTY);
                                drone.flyHome(strip.player, 0, 1, own);
                            }
                            for (int i = 0; i < after && !drone.isRemoved(); i++) {
                                if (!home && !drone.launching() && drone.position().distanceToSqr(goal) > 0.01D) {
                                    drone.travel(goal, CellPlacement.flyStep(2, drone.distanceToSqr(goal)));
                                }
                                strip.tick(drone);
                            }
                            String when = ports + ", " + event + (home ? " on the way home" : " on the way out") + " after " + after + ", in " + drone.portalStage();
                            Vec3 to = goal;
                            if (!drone.isRemoved()) {
                                BlockPos first = own == null ? other : own;
                                BlockPos last = other == null ? own : other;
                                switch (event) {
                                    case FIRST_IS_BROKEN -> gone(strip, first);
                                    case LAST_IS_BROKEN -> gone(strip, last);
                                    case FIRST_IS_SHUT -> strip.level.setBlockAndUpdate(first.above(2), Blocks.STONE.defaultBlockState());
                                    case LAST_IS_SHUT -> strip.level.setBlockAndUpdate(last.above(2), Blocks.STONE.defaultBlockState());
                                    case GOAL_MOVES -> to = next;
                                    case IS_SAVED -> drone = strip.reloaded(drone);
                                    case TELEPORTS -> strip.player.setPos(strip.at(50.5D, 9.0D));
                                    case SLEEPS -> strip.player.setPos(strip.at(9000.5D, 0.0D));
                                    case OTHER_WORLD -> strip.player.setServerLevel(strip.level.getServer().getLevel(Level.NETHER));
                                    case LOGS_OUT -> WrightsGameTestsAssembler.logout(strip.player);
                                    case DIES -> strip.player.setHealth(0.0F);
                                    case TAKES_IT_OFF -> wear(strip, false);
                                    default -> {
                                    }
                                }
                                double pace = event == Event.WALKS ? 0.22D : event == Event.RUNS ? 1.5D : 0.0D;
                                strip.watch = one -> {
                                    if (pace > 0.0D && strip.player.getX() < strip.corner.getX() + 100) {
                                        strip.player.setPos(strip.player.position().add(pace, 0.0D, 0.0D));
                                    }
                                    strip.check(!awayFromPorts(one) || event == Event.FIRST_IS_BROKEN || event == Event.LAST_IS_BROKEN, when + ": a portal away from a port, " + one.portalStage() + " at " + one.position());
                                };
                                boolean back = home;
                                if (event == Event.CALLED_HOME || event == Event.SENT_ON && !home) {
                                    drone.flyHome(strip.player, 0, 1, own);
                                    back = true;
                                }
                                if (event == Event.SENT_ON) {
                                    for (int i = 0; i < 3 && !drone.isRemoved(); i++) {
                                        strip.tick(drone);
                                    }
                                    if (!drone.isRemoved()) {
                                        drone.forgetStrand();
                                        drone.continueTo(UUID.randomUUID());
                                        strip.check(!drone.returning() && drone.packOwner() < 0, when + ": it is still on its way home");
                                        back = false;
                                    }
                                }
                                if (!drone.isRemoved()) {
                                    int ticks = back ? strip.home(drone) : strip.out(drone, to);
                                    strip.check(ticks <= (back && home && event == Event.SLEEPS ? 900 : flown + 120), when + ": it took " + ticks + " ticks, and a flight takes " + flown);
                                }
                                if ((event == Event.NOTHING || event == Event.IS_SAVED) && after < 5) {
                                    strip.check(home ? crossed(strip) && strip.seen.contains(own == null ? Stage.PACK_IN : Stage.DOWN)
                                            : strip.seen.contains(own == null ? Stage.PACK_OUT : Stage.RISE), when + ": it went as " + strip.seen);
                                }
                                strip.watch = one -> { };
                            }
                            if (home && drone.isRemoved()) {
                                // It was the only one of itself. It is on the ground or in a port, once.
                                int there = 0;
                                for (ItemEntity item : strip.level.getEntitiesOfClass(ItemEntity.class, new AABB(strip.corner).expandTowards(112, 30, 16).inflate(4))) {
                                    there += item.getItem().getItem() instanceof com.wrights.item.WrightItem ? 1 : 0;
                                    item.discard();
                                }
                                for (BlockPos port : new BlockPos[] {own, other}) {
                                    there += port != null && strip.level.getBlockEntity(port) instanceof WrightportBlockEntity one ? one.swarm().units().size() : 0;
                                }
                                there += com.wrights.drone.Wrightports.swarm(strip.player).units().size();
                                strip.check(there == 1 || event == Event.OTHER_WORLD || event == Event.SLEEPS, when + ": it is there " + there + " times");
                            }
                            for (BlockPos port : new BlockPos[] {own, other}) {
                                if (port != null) {
                                    gone(strip, port.above(2));
                                    gone(strip, port);
                                }
                            }
                        }
                    }
                }
            }
            stand(strip, 5.5D);
            wear(strip, false);
        });
    }

    /** One of a lesser tier that was saved under the old rules, on its way between its port and a portal at its work. It comes there and home, and is not stuck. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void savedOnTheOldWayOutAndHome(GameTestHelper helper) {
        var strip = new Strip(helper, 21).chunks(0, 5);
        strip.go(() -> {
            research(strip.level, strip.player.getUUID(), ResearchNode.WORMHOLE);
            Vec3 work = strip.at(50.5D, 2.5D);
            BlockPos port = strip.port(5);
            for (boolean home : new boolean[] {false, true}) {
                for (int after = 0; after < 18; after++) {
                    var drone = working(strip, 1, home ? work : WrightHomes.hatch(port));
                    try {
                        var field = DroneEntity.class.getDeclaredField("trip");
                        field.setAccessible(true);
                        PortalTrip trip = (PortalTrip) field.get(drone);
                        if (home) {
                            drone.flyHome(strip.player, 0, 1, port);
                            trip.goHome(port, work);
                        } else {
                            drone.setHomePort(port);
                            trip.leave(port, work, 0, true);
                        }
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                    for (int i = 0; i < after && !drone.isRemoved(); i++) {
                        strip.tick(drone);
                    }
                    if (drone.isRemoved()) {
                        break;
                    }
                    // The stage is told to the players only in its next tick.
                    drone.tick();
                    if (drone.isRemoved()) {
                        break;
                    }
                    drone = strip.reloaded(drone);
                    if (!home) {
                        strip.check(strip.out(drone, work) <= 80, "Out after " + after + " it took too long");
                        drone.flyHome(strip.player, 0, 1, port);
                    }
                    strip.check(strip.home(drone) <= 160, (home ? "Home" : "Out and home") + " after " + after + " it took too long");
                }
            }
        });
    }
}
