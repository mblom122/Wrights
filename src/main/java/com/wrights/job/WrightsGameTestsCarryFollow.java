package com.wrights.job;

import static com.wrights.job.WrightsGameTestsCarry.AT;
import static com.wrights.job.WrightsGameTestsCarry.PRICE;
import static com.wrights.job.WrightsGameTestsCarry.TO;
import static com.wrights.job.WrightsGameTestsCarry.done;
import static com.wrights.job.WrightsGameTestsCarry.down;
import static com.wrights.job.WrightsGameTestsCarry.ledger;
import static com.wrights.job.WrightsGameTestsCarry.open;
import static com.wrights.job.WrightsGameTestsCarry.up;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import top.theillusivec4.curios.api.CuriosApi;

import com.wrights.WrightsMod;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.CraftDeliveries;
import com.wrights.drone.HangarOps;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightActions;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.Wrightports;
import com.wrights.drone.carry.CarryFollow;
import com.wrights.drone.carry.CarryLook;
import com.wrights.entity.DroneEntity;
import com.wrights.item.ModItems;
import com.wrights.platform.Chunks;
import com.wrights.platform.Entities;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;

/** Carry: the wright that shows the block stays with its player, whatever happens to either. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCarryFollow {
    private WrightsGameTestsCarryFollow() {
    }

    /** Remembers what is said to it. */
    private static final class Listener extends FakePlayer {
        private final List<String> heard = new ArrayList<>();

        private Listener(ServerLevel level, UUID id) {
            super(level, new GameProfile(id, "Carry"));
            setGameMode(GameType.SURVIVAL);
            // Newer versions of the game let a new player look a little to one side, by chance.
            setYRot(0F);
        }

        @Override
        //? if >=26.1 {
        /*public void sendSystemMessage(Component text, boolean actionBar) {
        *///?} else {
        public void displayClientMessage(Component text, boolean actionBar) {
        //?}
            if (text.getContents() instanceof TranslatableContents key) {
                heard.add(key.getKey());
            }
        }

        private long waiting() {
            return heard.stream().filter("message.wrights.carry_waiting"::equals).count();
        }
    }

    private static Listener player(GameTestHelper helper, UUID id) {
        Listener player = new Listener(helper.getLevel(), id);
        Entities.put(player, helper.absoluteVec(AT.getCenter().add(0, 1.5, 0)));
        return player;
    }

    /** Has lifted this block from AT. */
    private static Listener carrying(GameTestHelper helper, Block block) {
        Listener player = player(helper, UUID.randomUUID());
        WrightsGameTestsCarry.equip(helper, player, PRICE);
        helper.setBlock(AT, block);
        open(() -> done(helper, up(helper, player, AT)));
        return player;
    }

    private static void ticks(ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) {
            CarryFollow.tick(player);
        }
    }

    /** Every wright in any dimension that shows a block of this player. */
    static List<DroneEntity> shown(ServerPlayer player) {
        List<DroneEntity> found = new ArrayList<>();
        for (ServerLevel level : player.level().getServer().getAllLevels()) {
            found.addAll(level.getEntities(EntityTypeTest.forClass(DroneEntity.class), drone -> drone.carrying() && player.getUUID().equals(drone.ownerId())));
        }
        return found;
    }

    static DroneEntity one(GameTestHelper helper, ServerPlayer player) {
        DroneEntity drone = CarryFollow.wright(player.getUUID());
        helper.assertTrue(drone != null, "no wright shows the block");
        helper.assertTrue(drone.level() == player.level(), "it is in " + drone.level().dimension());
        helper.assertTrue(shown(player).equals(List.of(drone)), "shown by " + shown(player));
        return drone;
    }

    static void none(GameTestHelper helper, ServerPlayer player) {
        helper.assertTrue(CarryFollow.wright(player.getUUID()) == null && shown(player).isEmpty(), "still shown");
        helper.assertTrue(ledger(helper).of(player.getUUID()).isPresent(), "the block is lost");
    }

    static void near(GameTestHelper helper, ServerPlayer player, DroneEntity drone) {
        double away = drone.position().distanceTo(player.position());
        helper.assertTrue(away < 4.5, "it is " + away + " blocks away");
    }

    private static UUID wright(ServerPlayer player) {
        return Wrightports.swarm(player).units().getFirst().id();
    }

    static void wear(ServerPlayer player, ItemStack port) {
        CuriosApi.getCuriosInventory(player).orElseThrow().setEquippedCurio(Wrightports.SLOT, 0, port);
    }

    @GameTest(template = "test_empty")
    public static void carryWrightComesAlong(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.SPAWNER);
        DroneEntity drone = one(helper, player);
        helper.assertTrue(drone.position().distanceTo(helper.absoluteVec(AT.getCenter().add(0, 1, 0))) < 0.1, "it starts over the place the block stood");
        helper.assertTrue(CarryLook.state(drone.carryLook()).orElseThrow().is(Blocks.SPAWNER), "it shows " + drone.carryLook());
        helper.assertTrue(drone.unitId().equals(wright(player)), "it is the wright from the port");
        ticks(player, 60);
        near(helper, player, drone);
        // Ten blocks on: it comes after, not all at once.
        Entities.put(player, player.position().add(0, 10, 0));
        double before = drone.position().distanceTo(player.position());
        ticks(player, 1);
        double after = drone.position().distanceTo(player.position());
        helper.assertTrue(after < before && after > before - 3, "from " + before + " to " + after);
        ticks(player, 60);
        near(helper, player, one(helper, player));
        helper.assertFalse(drone.shouldBeSaved(), "it is never saved");
        open(() -> done(helper, down(helper, player)));
        helper.assertTrue(shown(player).isEmpty() && CarryFollow.wright(player.getUUID()) == null, "it has let go");
        helper.assertTrue(drone.returning() && !drone.isRemoved() && drone.shouldBeSaved(), "and flies home");
        helper.assertBlockPresent(Blocks.SPAWNER, TO);
        drone.discard();
        helper.succeed();
    }

    /** Degrees between where the player looks and where the wright is, seen from the player. */
    private static double off(ServerPlayer player, DroneEntity drone) {
        Vec3 way = drone.position().subtract(player.position());
        double yaw = Math.toDegrees(Math.atan2(-way.x, way.z));
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - player.getYRot()));
    }

    private static void turn(ServerPlayer player, float yaw) {
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
    }

    /** Behind and to one side, close by, whichever way the player looks, and never through the player's head. */
    @GameTest(template = "test_empty")
    public static void carryWrightKeepsOutOfTheView(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        Entities.put(player, player.position().add(0, 30, 0));
        ticks(player, 80);
        DroneEntity drone = one(helper, player);
        for (float yaw : new float[] {0, 25, 90, -90, 100, -80, 135}) {
            turn(player, yaw);
            for (int i = 0; i < 25; i++) {
                ticks(player, 1);
                double beside = drone.position().subtract(player.position()).horizontalDistance();
                helper.assertTrue(beside > 2.5, "it passes " + beside + " from the player, " + i + " ticks after the turn to " + yaw + ", at " + drone.position().subtract(player.position()));
                helper.assertTrue(i < 5 || off(player, drone) > 85, "after " + i + " ticks it is " + off(player, drone) + " degrees from the view at " + yaw);
            }
            near(helper, player, drone);
            helper.assertTrue(off(player, drone) > 110, "it stays " + off(player, drone) + " degrees from the view");
            helper.assertTrue(drone.getY() > player.getEyeY(), "it is below the eyes");
        }
        // A small look to the side does not move it.
        ticks(player, 40);
        Vec3 still = drone.position();
        turn(player, 145);
        ticks(player, 5);
        helper.assertTrue(drone.position().distanceTo(still) < 1.8, "it moved " + drone.position().distanceTo(still));
        // Sprinting: 0.28 blocks a tick.
        turn(player, 0);
        ticks(player, 40);
        for (int i = 0; i < 60; i++) {
            Entities.put(player, player.getX(), player.getY(), player.getZ() + 0.28, 0, 0);
            ticks(player, 1);
        }
        helper.assertTrue(drone.position().distanceTo(player.position()) < 5.5, "running leaves it " + drone.position().distanceTo(player.position()) + " behind");
        end(player);
        helper.succeed();
    }

    /** In a tunnel, a shaft and beside a wall it finds a place in the open. */
    @GameTest(template = "test_empty")
    public static void carryWrightStaysOutOfWalls(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        BlockPos middle = helper.absolutePos(AT).above(20);
        ServerLevel level = helper.getLevel();
        for (String room : List.of("tunnel", "shaft", "wall")) {
            for (BlockPos at : BlockPos.betweenClosed(middle.offset(-5, -1, -5), middle.offset(5, 5, 5))) {
                BlockPos d = at.subtract(middle);
                boolean open = switch (room) {
                    case "tunnel" -> d.getX() == 0 && (d.getY() == 0 || d.getY() == 1);
                    case "shaft" -> d.getX() == 0 && d.getZ() == 0 && d.getY() >= 0;
                    default -> d.getX() >= 0 && d.getY() >= 0;
                };
                level.setBlock(at, open ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            Entities.put(player, middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5, 0, 0);
            turn(player, 0);
            ticks(player, 1);
            DroneEntity drone = one(helper, player);
            for (int i = 0; i < 80; i++) {
                ticks(player, 1);
                helper.assertTrue(i < 40 || level.getBlockState(BlockPos.containing(drone.position())).isAir(), room + ": it is in the stone at " + drone.position().subtract(player.position()));
            }
            double away = drone.position().distanceTo(player.getEyePosition());
            helper.assertTrue(away > 1.9, room + ": it is " + away + " from the eyes");
            helper.assertTrue(room.equals("shaft") || off(player, drone) > 100, room + ": it is in the view");
        }
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-5, -1, -5), middle.offset(5, 5, 5))) {
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        end(player);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryShowsNothingOfWhatIsInAChest(GameTestHelper helper) {
        Listener player = player(helper, UUID.randomUUID());
        WrightsGameTestsCarry.equip(helper, player, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        ((Container) WrightsGameTestsHelp.blockEntity(helper, AT)).setItem(0, new ItemStack(Items.DIAMOND));
        open(() -> done(helper, up(helper, player, AT)));
        String look = one(helper, player).carryLook().toString();
        helper.assertTrue(look.contains("minecraft:chest") && !look.contains("diamond"), look);
        end(player);
        helper.succeed();
    }

    /** Far away in the same world, where nothing is loaded yet. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void carryWrightKeepsUpWithATeleport(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        Entities.put(player, player.position().add(1_000, 0, 0));
        ticks(player, 1);
        near(helper, player, CarryFollow.wright(player.getUUID()));
        // As a real player does. A wright counts as shown once the place is loaded.
        var chunk = player.chunkPosition();
        helper.getLevel().setChunkForced(Chunks.x(chunk), Chunks.z(chunk), true);
        WrightsGameTestsLand.awaken(helper.getLevel(), () -> helper.getLevel().isPositionEntityTicking(player.blockPosition()));
        helper.onEachTick(() -> {
            if (ledger(helper).of(player.getUUID()).isPresent()) {
                CarryFollow.tick(player);
            }
        });
        helper.succeedWhen(() -> {
            near(helper, player, one(helper, player));
            helper.getLevel().setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false);
        });
    }

    @GameTest(template = "test_empty")
    public static void carryWrightGoesToTheNetherAndBack(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        Vec3 home = player.position();
        player.setServerLevel(helper.getLevel().getServer().getLevel(Level.NETHER));
        Entities.put(player, 8, 70, 8);
        // Nothing is loaded there without a real player, and only loaded entities can be counted.
        Players.level(player).getChunk(0, 0);
        ticks(player, 1);
        DroneEntity there = CarryFollow.wright(player.getUUID());
        helper.assertTrue(there != null && there.level() == player.level(), "it is not in the Nether");
        helper.assertTrue(helper.getLevel().getEntities(EntityTypeTest.forClass(DroneEntity.class),
                drone -> drone.carrying() && player.getUUID().equals(drone.ownerId())).isEmpty(), "one is left behind");
        player.setServerLevel(helper.getLevel());
        Entities.put(player, home);
        ticks(player, 1);
        near(helper, player, one(helper, player));
        helper.assertTrue(there.isRemoved(), "one is left in the Nether");
        open(() -> done(helper, down(helper, player)));
        helper.assertBlockPresent(Blocks.CHEST, TO);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryWrightIsThereAgainAfterALogin(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
        none(helper, player);
        Listener again = player(helper, player.getUUID());
        wear(again, Wrightports.worn(player));
        ticks(again, 1);
        near(helper, again, one(helper, again));
        helper.assertTrue(again.waiting() == 0, "nothing to wait for");
        end(again);
        helper.succeed();
    }

    /** With keepInventory the port is still worn after the death; without, the block waits until a wright is back. */
    @GameTest(template = "test_empty")
    public static void carryOutlivesItsPlayer(GameTestHelper helper) {
        for (boolean keep : new boolean[] {true, false}) {
            Listener player = carrying(helper, Blocks.CHEST);
            ItemStack port = Wrightports.worn(player);
            UUID unit = wright(player);
            player.setHealth(0);
            if (!keep) {
                wear(player, ItemStack.EMPTY);
            }
            ticks(player, 5);
            none(helper, player);
            helper.assertTrue(player.waiting() == 0, "the dead are not told");
            helper.assertTrue(ledger(helper).carries(unit) == keep, "a wright in a dropped port is free");
            Listener again = player(helper, player.getUUID());
            again.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, player.getMainHandItem());
            if (keep) {
                wear(again, port);
            } else {
                ticks(again, 100);
                none(helper, again);
                helper.assertTrue(again.waiting() == 1, "told " + again.waiting() + " times");
                wear(again, port);
                ticks(again, 20);
            }
            ticks(again, 1);
            near(helper, again, one(helper, again));
            open(() -> done(helper, down(helper, again)));
            helper.assertBlockPresent(Blocks.CHEST, TO);
            helper.setBlock(TO, Blocks.AIR);
        }
        helper.succeed();
    }

    /** The port with the wright is put away; one from the port that is worn next takes over. */
    @GameTest(template = "test_empty")
    public static void carryGoesOverToAnotherWright(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        UUID first = wright(player);
        ItemStack put = Wrightports.worn(player).copy();
        wear(player, ItemStack.EMPTY);
        ticks(player, 30);
        none(helper, player);
        helper.assertTrue(player.waiting() == 1, "told " + player.waiting() + " times");
        helper.assertFalse(ledger(helper).carries(first), "the wright in the chest is free");
        ItemStack other = put.copy();
        Swarm.write(other, Swarm.EMPTY.addWright(WrightsGameTestsModules.fitted(1), null));
        wear(player, other);
        ticks(player, 20);
        DroneEntity drone = one(helper, player);
        helper.assertTrue(drone.unitId().equals(wright(player)) && !drone.unitId().equals(first), "carried by " + drone.unitId());
        end(player);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryingWrightTakesNoJob(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        UUID unit = wright(player);
        SchematicLibrary library = SchematicLibrary.get(helper.getLevel().getServer());
        BlockPos site = helper.absolutePos(TO);
        BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), site, UUID.randomUUID(), 1);
        library.addJob(job);
        try {
            helper.assertTrue(CrewRoster.claimedByOther(player, library, job.id(), unit), "a job may have it");
            helper.assertTrue(WrightHomes.freeFor(player, helper.getLevel(), site, true, id -> !CrewRoster.claimedByOther(player, library, job.id(), id), 5).isEmpty(), "it is free");
            CrewRoster.setJobDrones(player, job.id(), unit, true);
            CrewRoster.moveDrone(player, unit, job.id());
            helper.assertFalse(job.crewUnits().contains(unit), "it is on the crew");
            open(() -> done(helper, down(helper, player)));
        } finally {
            library.removeJob(job);
        }
        WrightFlights.releaseReturn(unit);
        helper.assertTrue(CrewRoster.idle(player, unit), "free again afterwards");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryingWrightStaysAsItIs(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        Swarm before = Wrightports.swarm(player);
        var spot = WrightportPlaces.find(player, Wrightports.worn(player));
        for (int action : new int[] {HangarOps.TAKE, HangarOps.REMOVE, HangarOps.UP, HangarOps.DOWN}) {
            HangarOps.editPort(player, spot.kind(), spot.index(), action, 0);
        }
        HangarOps.editPort(player, spot.kind(), spot.index(), HangarOps.EXTRACT, HangarOps.ALL);
        HangarOps.batchPort(player, spot.kind(), spot.index(), HangarOps.TAKE_MARKED, 0, new int[] {0});
        HangarOps.renamePort(player, spot.kind(), spot.index(), 0, "Someone else");
        var sent = AssemblyTransfers.send(player, CraftDeliveries.Hangar.personal(player.getUUID(), spot.kind(), spot.index()), before.units().getFirst().id());
        var home = CraftDeliveries.Hangar.personal(player.getUUID(), spot.kind(), spot.index());
        WrightActions.takeModule(player, home, before.units().getFirst().id(), ModuleSlot.WORK);
        helper.assertTrue(sent == AssemblyTransfers.Send.AWAY, "sent off: " + sent);
        Swarm after = Wrightports.swarm(player);
        helper.assertTrue(after.equals(before) && after.units().getFirst().name().equals("Test"), "changed to " + after);
        helper.assertTrue(WrightFlights.wrightSpots(player).stream().anyMatch(each -> each.unit().equals(before.units().getFirst().id())), "the hangar shows it as out");
        end(player);
        helper.succeed();
    }

    /** The worn port is where the wright that is out comes home to. */
    @GameTest(template = "test_empty")
    public static void aPortWithAWrightOutIsNotSwapped(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        ItemStack worn = Wrightports.worn(player);
        ItemStack before = player.getMainHandItem();
        ItemStack other = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, other);
        helper.assertTrue(Wrightports.wear(player, net.minecraft.world.InteractionHand.MAIN_HAND) == Wrightports.Wear.WRIGHTS_OUT
                && Wrightports.worn(player) == worn && player.getMainHandItem() == other, "swapped away the port of a wright that is out");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, before);
        end(player);
        helper.succeed();
    }

    /** A wright whose player is gone without a word goes away by itself, and so does one that nobody knows. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void carryWrightDoesNotStayBehind(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.CHEST);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(shown(player).stream().noneMatch(Entity::isAlive), "it stayed");
            helper.assertTrue(ledger(helper).of(player.getUUID()).isPresent(), "the block is kept");
            helper.succeed();
        });
    }

    /** Leaves no wright in the test world. */
    private static void end(ServerPlayer player) {
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
    }

    /** The controller shows Drop from what the player's own game was told, also while no wright is there. */
    @GameTest(template = "test_empty")
    public static void carryIsToldToThePlayersGame(GameTestHelper helper) {
        Listener player = carrying(helper, Blocks.SPAWNER);
        UUID block = ledger(helper).of(player.getUUID()).orElseThrow().id();
        helper.assertTrue(block.equals(CarryFollow.told(player.getUUID())), "told at once");
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(player));
        helper.assertTrue(CarryFollow.told(player.getUUID()) == null, "a new visit is told again");
        wear(player, ItemStack.EMPTY);
        ticks(player, 1);
        helper.assertTrue(block.equals(CarryFollow.told(player.getUUID())), "told without a wright");
        open(() -> done(helper, down(helper, player)));
        helper.assertTrue(CarryFollow.told(player.getUUID()) == null, "told that it is down");
        helper.succeed();
    }
}
