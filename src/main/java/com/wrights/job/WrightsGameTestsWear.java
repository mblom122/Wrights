package com.wrights.job;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.Wrightports;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;

/** A right-click with a Personal Wrightport in the hand: wearing it, swapping it, and when it does something else. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsWear {
    private WrightsGameTestsWear() {
    }

    /** Notes which hangar it was asked to open, as it has no client to show one. */
    private static final class Wearer extends FakePlayer {
        private int opened;

        private Wearer(GameTestHelper helper, GameType mode) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Wearer"));
            setGameMode(mode);
            com.wrights.platform.Entities.put(this, helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        }

        @Override
        public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider menu, java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> data) {
            opened++;
            return java.util.OptionalInt.empty();
        }
    }

    private static ItemStack port(String wright, int energy) {
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        Swarm.write(port, Swarm.EMPTY.addUnit(Loadout.SCOUT, wright));
        PortEnergy.writeItem(port, energy);
        return port;
    }

    private static InteractionResult click(ServerPlayer player, InteractionHand hand) {
        return player.gameMode.useItem(player, player.level(), player.getItemInHand(hand), hand);
    }

    private static int ports(ServerPlayer player) {
        return WrightportPlaces.list(player).size();
    }

    @GameTest(template = "test_empty")
    public static void aRightClickWearsItFromEitherHand(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            for (InteractionHand hand : InteractionHand.values()) {
                Wearer player = new Wearer(helper, mode);
                ItemStack port = port("Ada", 1234);
                ItemStack same = port.copy();
                player.setItemInHand(hand, port);
                click(player, hand);
                String when = mode + ", " + hand;
                helper.assertTrue(ItemStack.matches(Wrightports.worn(player), same), when + ": worn is " + Wrightports.worn(player));
                helper.assertTrue(player.getItemInHand(hand).isEmpty() && ports(player) == 1, when + ": there are " + ports(player));
                helper.assertTrue(player.opened == 0, when + ": it opened too");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theOneThatIsWornGoesToTheHand(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            Wearer player = new Wearer(helper, mode);
            ItemStack first = port("Ada", 1000);
            ItemStack second = port("Bob", 2000);
            ItemStack firstWas = first.copy();
            ItemStack secondWas = second.copy();
            player.setItemInHand(InteractionHand.MAIN_HAND, first);
            click(player, InteractionHand.MAIN_HAND);
            player.setItemInHand(InteractionHand.MAIN_HAND, second);
            com.wrights.platform.Players.unpause(player, second.getItem());
            click(player, InteractionHand.MAIN_HAND);
            helper.assertTrue(ItemStack.matches(Wrightports.worn(player), secondWas) && ItemStack.matches(player.getMainHandItem(), firstWas) && ports(player) == 2, mode + ": not swapped");
            // The button is still down.
            click(player, InteractionHand.MAIN_HAND);
            helper.assertTrue(ItemStack.matches(Wrightports.worn(player), secondWas) && ports(player) == 2, mode + ": swapped back at once");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void shiftAndRightClickOpensIt(GameTestHelper helper) {
        Wearer player = new Wearer(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, port("Ada", 0));
        player.setShiftKeyDown(true);
        click(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(player.opened == 1 && Wrightports.worn(player).isEmpty() && ports(player) == 1, "Opened " + player.opened + " times");
        helper.succeed();
    }

    /** The block gets the click first, as with any item. */
    @GameTest(template = "test_empty")
    public static void aBlockThatIsUsedLeavesItInTheHand(GameTestHelper helper) {
        Wearer player = new Wearer(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, port("Ada", 0));
        BlockPos at = new BlockPos(1, 1, 2);
        for (var block : List.of(Blocks.CHEST, Blocks.LEVER)) {
            helper.setBlock(at.below(), Blocks.STONE);
            helper.setBlock(at, block == Blocks.LEVER ? block.defaultBlockState().setValue(LeverBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                    : block.defaultBlockState());
            BlockPos pos = helper.absolutePos(at);
            var result = player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
            // Only after a click that no block took does the game ask the item.
            helper.assertTrue(result.consumesAction(), block + " did not take the click: " + result);
            helper.assertTrue(player.getMainHandItem().is(ModItems.PERSONAL_WRIGHTPORT.get()) && Wrightports.worn(player).isEmpty(), block + ": it was put on");
        }
        helper.assertTrue(helper.getBlockState(at).getValue(LeverBlock.POWERED), "The lever did not move");
        helper.setBlock(at, Blocks.AIR);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void otherThingsInTheHandStayThere(GameTestHelper helper) {
        Wearer player = new Wearer(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 3));
        helper.assertTrue(Wrightports.wear(player, InteractionHand.MAIN_HAND) == Wrightports.Wear.NO_SLOT && player.getMainHandItem().getCount() == 3, "Stone was put on");
        helper.succeed();
    }
}
