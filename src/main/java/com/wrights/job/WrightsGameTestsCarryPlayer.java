package com.wrights.job;

import static com.wrights.job.WrightsGameTestsCarry.AT;
import static com.wrights.job.WrightsGameTestsCarry.PRICE;
import static com.wrights.job.WrightsGameTestsCarry.TO;
import static com.wrights.job.WrightsGameTestsCarry.done;
import static com.wrights.job.WrightsGameTestsCarry.down;
import static com.wrights.job.WrightsGameTestsCarry.ledger;
import static com.wrights.job.WrightsGameTestsCarry.open;
import static com.wrights.job.WrightsGameTestsCarry.up;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import com.wrights.WrightsMod;
import com.wrights.drone.Wrightports;
import com.wrights.drone.carry.CarryFollow;
import com.wrights.entity.DroneEntity;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.platform.Players;

/** Carry with a player who is really on the server: the game itself saves, kills, respawns and moves them. Only their connection leads nowhere. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCarryPlayer {
    private WrightsGameTestsCarryPlayer() {
    }

    private static PlayerList list(GameTestHelper helper) {
        return helper.getLevel().getServer().getPlayerList();
    }

    /** Logs in, with what was saved for them the last time. */
    static ServerPlayer join(GameTestHelper helper, GameProfile profile) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        list(helper).placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void toTest(GameTestHelper helper, ServerPlayer player) {
        Vec3 at = helper.absoluteVec(AT.getCenter().add(0, 1.5, 0));
        Players.teleport(player, helper.getLevel(), at.x, at.y, at.z, 0, 0);
    }

    private static ServerPlayer carrying(GameTestHelper helper) {
        ServerPlayer player = join(helper, new GameProfile(UUID.randomUUID(), "CarryReal"));
        player.setGameMode(GameType.SURVIVAL);
        toTest(helper, player);
        WrightsGameTestsCarry.equip(helper, player, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        ((Container) WrightsGameTestsHelp.blockEntity(helper, AT)).setItem(3, new ItemStack(Items.DIAMOND, 5));
        open(() -> done(helper, up(helper, player, AT)));
        return player;
    }

    /** The game's own tick of a player, which is what moves the wright. */
    private static void ticks(ServerPlayer player, int count) {
        for (int i = 0; i < count; i++) {
            player.doTick();
        }
    }

    /** Set down with everything in it, and only one of it. */
    private static void setDown(GameTestHelper helper, ServerPlayer player) {
        open(() -> done(helper, down(helper, player)));
        helper.assertBlockPresent(Blocks.CHEST, TO);
        ItemStack inside = ((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(3);
        helper.assertTrue(inside.is(Items.DIAMOND) && inside.getCount() == 5, "in the chest: " + inside);
        helper.assertBlockPresent(Blocks.AIR, AT);
        helper.assertTrue(ledger(helper).of(player.getUUID()).isEmpty(), "still in the list");
    }

    @GameTest(template = "test_empty")
    public static void carryOutlivesARealLogoutAndLogin(GameTestHelper helper) {
        ServerPlayer player = carrying(helper);
        list(helper).remove(player);
        WrightsGameTestsCarryFollow.none(helper, player);
        ServerPlayer again = join(helper, player.getGameProfile());
        try {
            helper.assertTrue(again != player && !Wrightports.worn(again).isEmpty(), "the port was not saved with the player");
            ticks(again, 60);
            WrightsGameTestsCarryFollow.near(helper, again, WrightsGameTestsCarryFollow.one(helper, again));
            helper.assertTrue(CarryFollow.told(again.getUUID()) != null, "their game was not told");
            setDown(helper, again);
        } finally {
            list(helper).remove(again);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryOutlivesARealDeathWithKeepInventory(GameTestHelper helper) {
        die(helper, true);
    }

    @GameTest(template = "test_empty")
    public static void carryOutlivesARealDeath(GameTestHelper helper) {
        die(helper, false);
    }

    private static void die(GameTestHelper helper, boolean keep) {
        ServerPlayer player = carrying(helper);
        ServerPlayer again = player;
        GameRules.BooleanValue rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean before = rule.get();
        // Set back before any other test runs: all of this is one tick.
        rule.set(keep, null);
        try {
            player.kill();
            helper.assertTrue(player.isDeadOrDying(), "still alive");
            ticks(player, 5);
            WrightsGameTestsCarryFollow.none(helper, player);
            var dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(player.blockPosition()).inflate(4),
                    item -> item.getItem().getItem() instanceof PersonalWrightportItem);
            helper.assertTrue(dropped.size() == (keep ? 0 : 1), dropped.size() + " ports on the ground");
            // What the button on the death screen sends.
            player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            again = player.connection.player;
            helper.assertTrue(again != player && again.isAlive(), "not respawned");
            toTest(helper, again);
            helper.assertTrue(Wrightports.worn(again).isEmpty() != keep, "worn after the death: " + Wrightports.worn(again));
            if (!keep) {
                ticks(again, 30);
                WrightsGameTestsCarryFollow.none(helper, again);
                ItemStack port = dropped.getFirst().getItem().copy();
                dropped.getFirst().discard();
                WrightsGameTestsCarryFollow.wear(again, port);
                // Setting a block down needs the controller, which was dropped too.
                again.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.wrights.item.ModItems.CONTROLLER.get()));
            }
            ticks(again, 60);
            WrightsGameTestsCarryFollow.near(helper, again, WrightsGameTestsCarryFollow.one(helper, again));
            setDown(helper, again);
        } finally {
            rule.set(before, null);
            list(helper).remove(again);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryGoesThroughARealChangeOfDimension(GameTestHelper helper) {
        ServerPlayer player = carrying(helper);
        try {
            Vec3 home = player.position();
            ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
            nether.getChunk(0, 0);
            helper.assertTrue(player.changeDimension(new DimensionTransition(nether, new Vec3(8, 70, 8), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) != null
                    && player.level() == nether, "not in the Nether");
            ticks(player, 5);
            DroneEntity there = CarryFollow.wright(player.getUUID());
            helper.assertTrue(there != null && there.level() == nether, "the wright did not come along");
            player.changeDimension(new DimensionTransition(helper.getLevel(), home, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
            toTest(helper, player);
            ticks(player, 60);
            helper.assertTrue(there.isRemoved(), "one is left in the Nether");
            WrightsGameTestsCarryFollow.near(helper, player, WrightsGameTestsCarryFollow.one(helper, player));
            setDown(helper, player);
        } finally {
            list(helper).remove(player);
        }
        helper.succeed();
    }
}
