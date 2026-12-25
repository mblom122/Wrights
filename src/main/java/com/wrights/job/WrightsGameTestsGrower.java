package com.wrights.job;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.CrystalDisplay;
import com.wrights.block.CrystalGrowerBlock;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.CrystalGrowth.State;
import com.wrights.block.GrowerPrice;
import com.wrights.block.GrowerPrice.Mode;
import com.wrights.block.ModBlocks;
import com.wrights.block.PortPower;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.menu.CrystalGrowerMenu;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The Crystal Grower: growing, power, clicks, hoppers, saving and breaking. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsGrower {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsGrower() {
    }

    /** A player in survival whose windows open without a connection. */
    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Grower")) {
            @Override
            public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider menu, java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extra) {
                containerMenu = menu.createMenu(1, getInventory(), this);
                return java.util.OptionalInt.of(1);
            }

            @Override
            public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider menu) {
                return openMenu(menu, (java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf>) null);
            }
        };
        player.moveTo(helper.absoluteVec(AT.getCenter().add(0, 1.5, 0)));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    private static CrystalGrowerBlockEntity grower(GameTestHelper helper, BlockPos at, ServerPlayer owner) {
        helper.setBlock(at, Blocks.AIR);
        helper.setBlock(at, ModBlocks.CRYSTAL_GROWER.get());
        CrystalGrowerBlockEntity grower = helper.getBlockEntity(at);
        if (owner != null) {
            grower.claim(owner);
        }
        return grower;
    }

    /** One whose owner may make crystals. */
    private static CrystalGrowerBlockEntity grower(GameTestHelper helper) {
        return grower(helper, AT, player(helper, ResearchNode.CORE_TEMPEST));
    }

    private static void fill(CrystalGrowerBlockEntity grower, int crystals) {
        for (int slot = 0; slot < CrystalGrowth.RESULT; slot++) {
            var part = CrystalGrowth.INGREDIENTS.get(slot);
            grower.crystal().items().setStackInSlot(slot, new ItemStack(part.item().get(), part.count() * crystals));
        }
    }

    private static void tick(CrystalGrowerBlockEntity grower) {
        CrystalGrowerBlockEntity.serverTick(grower.getLevel(), grower.getBlockPos(), grower.getBlockState(), grower);
    }

    /** With all the power it can use. */
    private static void work(CrystalGrowerBlockEntity grower, int ticks) {
        for (int i = 0; i < ticks; i++) {
            grower.power().set(WrightsConfig.crystalGrowerCapacity());
            tick(grower);
        }
    }

    /** Runs with one of the two prices, whatever mods the test has. */
    private static void at(Mode price, Runnable test) {
        WrightsConfig.GROWER_PRICE.set(price);
        try {
            test.run();
        } finally {
            WrightsConfig.GROWER_PRICE.set(Mode.AUTO);
        }
    }

    /** With the standard five minutes for a crystal, whatever the settings of the test server say. */
    private static void standardTime(Runnable test) {
        int before = WrightsConfig.CRYSTAL_GROW_SECONDS.get();
        WrightsConfig.CRYSTAL_GROW_SECONDS.set(WrightsConfig.CRYSTAL_GROW_SECONDS.getDefault());
        try {
            test.run();
        } finally {
            WrightsConfig.CRYSTAL_GROW_SECONDS.set(before);
        }
    }

    private static int total() {
        return WrightsConfig.crystalGrowTicks();
    }

    private static int grown(CrystalGrowerBlockEntity grower) {
        return grower.saveWithoutMetadata(grower.getLevel().registryAccess()).getCompound("Crystal").getInt("Grown");
    }

    /** Ingredients for that many crystals, and that many finished ones. */
    private static void holds(GameTestHelper helper, CrystalGrowerBlockEntity grower, int crystals, int finished, String when) {
        var items = grower.crystal().items();
        for (int slot = 0; slot < CrystalGrowth.RESULT; slot++) {
            int wanted = CrystalGrowth.INGREDIENTS.get(slot).count() * crystals;
            helper.assertTrue(items.getStackInSlot(slot).getCount() == wanted, when + ": expected " + wanted + ", got " + items.getStackInSlot(slot));
        }
        helper.assertTrue(items.getStackInSlot(CrystalGrowth.RESULT).getCount() == finished, when + ": expected " + finished + " crystals, got " + items.getStackInSlot(CrystalGrowth.RESULT));
    }

    /** All of one ingredient that a number of crystals takes. */
    private static ItemStack part(int slot, int crystals) {
        var part = CrystalGrowth.INGREDIENTS.get(slot);
        return new ItemStack(part.item().get(), part.count() * crystals);
    }

    private static int diamonds(CrystalGrowerBlockEntity grower) {
        var stack = grower.crystal().items().getStackInSlot(CrystalGrowth.LEFTOVER);
        return stack.is(Items.DIAMOND) ? stack.getCount() : 0;
    }

    private static void state(GameTestHelper helper, CrystalGrowerBlockEntity grower, State expected) {
        helper.assertTrue(grower.crystal().state() == expected, "Expected " + expected + ", got " + grower.crystal().state());
    }

    private static CrystalGrowth client(CrystalGrowerBlockEntity grower) {
        var registries = grower.getLevel().registryAccess();
        var copy = new CrystalGrowerBlockEntity(grower.getBlockPos(), grower.getBlockState());
        copy.handleUpdateTag(grower.getUpdateTag(registries), registries);
        return copy.crystal();
    }

    private static int glow(GameTestHelper helper) {
        return helper.getBlockState(AT).getValue(CrystalGrowerBlock.GLOW);
    }

    // ------------------------------------------------------------------ power

    @GameTest(template = "test_empty")
    public static void oneCrystalCostsSixMillionOrAFifthOfIt(GameTestHelper helper) {
        standardTime(() -> oneCrystalCostsSixMillionOrAFifthOfItNow(helper));
    }

    private static void oneCrystalCostsSixMillionOrAFifthOfItNow(GameTestHelper helper) {
        costs(helper, Mode.FULL, 1000, 6_000_000);
        costs(helper, Mode.LOW, 200, 1_200_000);
        helper.succeed();
    }

    private static void costs(GameTestHelper helper, Mode mode, int perTick, int all) {
        at(mode, () -> {
            helper.assertTrue(total() == 6000 && GrowerPrice.perTick() == perTick, mode + " costs " + GrowerPrice.perTick());
            var grower = grower(helper);
            fill(grower, 2);
            long given = 0;
            for (int i = 0; i < 6000; i++) {
                holds(helper, grower, 2, 0, mode + " after " + i + " ticks");
                grower.power().set(grower.power().getEnergyStored() + perTick);
                given += perTick;
                tick(grower);
            }
            holds(helper, grower, 1, 1, mode + " after 6,000 ticks");
            helper.assertTrue(given == all && grower.power().getEnergyStored() == 0 && grown(grower) == 0, "Left over " + grower.power().getEnergyStored());
        });
    }

    /** The tests run with Mekanism and AE2. Neither makes power. */
    @GameTest(template = "test_empty")
    public static void thePriceFollowsTheModsOnTheServer(GameTestHelper helper) {
        var standard = WrightsConfig.crystalGrowerPowerMods();
        helper.assertTrue(GrowerPrice.perTick() == 200, "Without a mod that makes power it costs " + GrowerPrice.perTick());
        WrightsConfig.GROWER_POWER_MODS.set(java.util.List.of("not_there", "minecraft"));
        try {
            helper.assertTrue(GrowerPrice.perTick() == 1000, "With one it costs " + GrowerPrice.perTick());
            at(Mode.LOW, () -> helper.assertTrue(GrowerPrice.perTick() == 200, "LOW does not win over the mods"));
        } finally {
            WrightsConfig.GROWER_POWER_MODS.set(standard);
        }
        at(Mode.FULL, () -> helper.assertTrue(GrowerPrice.perTick() == 1000, "FULL does not win over the mods"));
        helper.assertTrue(GrowerPrice.perTick() == 200, "The price did not come back");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aCrystalKeepsItsProgressWhenThePriceChanges(GameTestHelper helper) {
        standardTime(() -> aCrystalKeepsItsProgressWhenThePriceChangesNow(helper));
    }

    private static void aCrystalKeepsItsProgressWhenThePriceChangesNow(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 1);
        grower.power().set(1_000_000);
        at(Mode.FULL, () -> {
            for (int i = 0; i < 500; i++) {
                tick(grower);
            }
        });
        helper.assertTrue(grown(grower) == 500 && grower.power().getEnergyStored() == 500_000, "At the full price it grew " + grown(grower));
        at(Mode.LOW, () -> {
            for (int i = 0; i < 2500; i++) {
                tick(grower);
            }
        });
        helper.assertTrue(grown(grower) == 3000 && grower.power().getEnergyStored() == 0, "At the low price it came to " + grown(grower));
        at(Mode.FULL, () -> {
            tick(grower);
            helper.assertTrue(grown(grower) == 3000, "Half a crystal became " + grown(grower));
            work(grower, 3000);
        });
        holds(helper, grower, 0, 1, "After 6,000 ticks at both prices");
        helper.succeed();
    }

    /** Counted in ticks, not in time: a port with both generators makes 50 FE each tick. */
    @GameTest(template = "test_empty")
    public static void aPortAloneGrowsACrystalInTwentyMinutes(GameTestHelper helper) {
        standardTime(() -> aPortAloneGrowsACrystalInTwentyMinutesNow(helper));
    }

    private static void aPortAloneGrowsACrystalInTwentyMinutesNow(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.CORE_TEMPEST);
        var grower = grower(helper, AT, owner);
        var port = port(helper, AT.east(), owner.getUUID(), 0);
        int half = port.energyCapacity() / 2;
        port.energyStorage().loadAmount(half - 4000);
        fill(grower, 1);
        // The whole loop is one tick of the game, and so much may come in during each.
        WrightsConfig.GROWER_MAX_INPUT.set(1_000_000_000);
        try {
            at(Mode.LOW, () -> {
                int made = 0;
                int ticks = 0;
                int first = 0;
                while (grower.crystal().items().getStackInSlot(CrystalGrowth.RESULT).isEmpty() && ticks < 30_000) {
                    if (++ticks % 8 == 0) {
                        port.refundEnergy(400);
                        made += 400;
                    }
                    tick(grower);
                    if (first == 0 && grown(grower) > 0) {
                        first = ticks;
                    }
                    if (first == 0) {
                        state(helper, grower, State.NO_POWER);
                        helper.assertTrue(ticks < 2 || grower.ports() == PortPower.Ports.LOW, "While the port charges it is " + grower.ports());
                    }
                }
                helper.assertTrue(first == 88, "The port is over half after 88 ticks, but it began after " + first);
                helper.assertTrue(made == 4000 + 1_200_000, "It took " + made + " FE");
                helper.assertTrue(ticks - 80 >= 23_990 && ticks - 80 <= 24_010, "It took " + (ticks - 80) + " ticks");
                helper.assertTrue(port.energyStored() == half, "The port has " + port.energyStored());
            });
        } finally {
            WrightsConfig.GROWER_MAX_INPUT.set(10_000);
        }
        clear(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void withoutPowerItWaitsAndGoesOnFromTheSamePlace(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 1);
        tick(grower);
        state(helper, grower, State.NO_POWER);
        helper.assertTrue(glow(helper) == CrystalGrowerBlock.DARK && grown(grower) == 0, "It started without power");
        grower.power().set(250_000);
        at(Mode.FULL, () -> {
            for (int i = 0; i < 400; i++) {
                tick(grower);
            }
        });
        helper.assertTrue(grown(grower) == 250 && grower.power().getEnergyStored() == 0, "It grew " + grown(grower) + " ticks");
        state(helper, grower, State.NO_POWER);
        helper.assertTrue(!client(grower).shown().growing() && client(grower).shownStage(9000) == 0, "Clients let it grow on");
        work(grower, total() - 250 - 1);
        holds(helper, grower, 1, 0, "One tick before the end");
        work(grower, 1);
        holds(helper, grower, 0, 1, "At the end");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aWeakSupplyGrowsItSlowlyWithoutFlicker(GameTestHelper helper) {
        at(Mode.FULL, () -> {
            var grower = grower(helper);
            fill(grower, 1);
            grower.power().set(1000);
            int[] sent = {0};
            for (int i = 0; i < 800; i++) {
                grower.power().set(grower.power().getEnergyStored() + 250);
                sent[0] += grower.crystal().tick() ? 1 : 0;
                state(helper, grower, State.GROWING);
            }
            helper.assertTrue(grown(grower) >= 200 && grown(grower) <= 202, "A quarter of the power grew " + grown(grower) + " of 800 ticks");
            helper.assertTrue(sent[0] <= 32, "Clients were told " + sent[0] + " times in 800 ticks");
            grower.power().set(999);
            for (int i = 0; i < 39; i++) {
                tick(grower);
            }
            helper.assertTrue(grower.power().getEnergyStored() == 999, "Less than a tick's worth was used up");
        });
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itUsesNothingWhileItHasNothingToDo(GameTestHelper helper) {
        var grower = grower(helper);
        grower.power().set(50_000);
        for (int i = 0; i < 100; i++) {
            tick(grower);
        }
        fill(grower, 1);
        grower.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 64));
        for (int i = 0; i < 100; i++) {
            tick(grower);
        }
        state(helper, grower, State.FULL);
        helper.assertTrue(grower.power().getEnergyStored() == 50_000, "It used " + (50_000 - grower.power().getEnergyStored()));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void zeroInTheConfigGrowsWithoutPower(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 1);
        WrightsConfig.GROWER_FE_PER_TICK.set(0);
        try {
            for (int i = 0; i < total(); i++) {
                tick(grower);
            }
            helper.assertTrue(!grower.power().canReceive(), "It takes power it has no use for");
        } finally {
            WrightsConfig.GROWER_FE_PER_TICK.set(1_000);
        }
        holds(helper, grower, 0, 1, "With no power need");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void cablesFillItFromEverySideAndTakeNothingOut(GameTestHelper helper) {
        for (Direction side : Direction.values()) {
            var grower = grower(helper);
            var cable = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(AT), side);
            helper.assertTrue(cable != null && cable.canReceive() && !cable.canExtract(), "No socket at " + side);
            helper.assertTrue(cable.receiveEnergy(50_000, true) == 10_000 && cable.getEnergyStored() == 0, "A trial run filled it");
            helper.assertTrue(cable.receiveEnergy(6_000, false) == 6_000 && cable.receiveEnergy(6_000, false) == 4_000
                    && cable.receiveEnergy(6_000, false) == 0, "More than 10,000 in one tick from " + side);
            helper.assertTrue(cable.extractEnergy(1_000, false) == 0 && grower.power().getEnergyStored() == 10_000, "Something came out at " + side);
        }
        var full = grower(helper);
        full.power().set(999_000);
        helper.assertTrue(full.power().receiveEnergy(10_000, false) == 1_000 && full.power().getEnergyStored() == 1_000_000, "It went over the top");
        helper.succeed();
    }

    // ------------------------------------------------------------------ power from a Wrightport

    private static WrightportBlockEntity port(GameTestHelper helper, BlockPos lower, UUID owner, int energy) {
        var pos = helper.absolutePos(lower);
        var state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos, state);
        helper.getLevel().setBlockAndUpdate(pos.above(), state.setValue(WrightportBlock.HALF, DoubleBlockHalf.UPPER));
        var port = (WrightportBlockEntity) helper.getLevel().getBlockEntity(pos);
        port.assignOwner(owner, "Grower");
        port.energyStorage().loadAmount(energy);
        return port;
    }

    private static void clear(GameTestHelper helper) {
        for (var pos : BlockPos.betweenClosed(0, 1, 0, 2, 4, 2)) {
            helper.setBlock(pos, Blocks.AIR);
        }
    }

    @GameTest(template = "test_empty")
    public static void aPortBesideItGivesPowerDownToHalf(GameTestHelper helper) {
        var at = AT.above(2);
        // Every side, and both halves of the port.
        for (BlockPos lower : new BlockPos[] {at.north(), at.south(), at.east(), at.west(), at.above(), at.north().below(), at.south().below(), at.east().below(), at.west().below(), at.below(2)}) {
            clear(helper);
            var owner = player(helper, ResearchNode.CORE_TEMPEST);
            var grower = grower(helper, at, owner);
            var port = port(helper, lower, owner.getUUID(), Integer.MAX_VALUE);
            int full = port.energyStored();
            int half = port.energyCapacity() / 2;
            // Only a real tick lets more in, so the machine is drained by hand between two of them.
            CrystalGrowerBlockEntity.serverTick(grower.getLevel(), grower.getBlockPos(), grower.getBlockState(), grower);
            int first = grower.power().getEnergyStored();
            helper.assertTrue(first == 10_000 && port.energyStored() == full - first && grower.ports() == PortPower.Ports.POWERING, "At " + lower + " it got " + first + " FE");
            port.energyStorage().loadAmount(half + 300);
            grower = grower(helper, at, owner);
            tick(grower);
            tick(grower);
            helper.assertTrue(port.energyStored() == half && grower.power().getEnergyStored() == 300, "At " + lower + " the port is left with " + port.energyStored());
            for (int i = 0; i < 40; i++) {
                tick(grower);
            }
            helper.assertTrue(port.energyStored() == half && grower.ports() == PortPower.Ports.LOW, "A port at half is " + grower.ports());
        }
        clear(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aStrangersPortGivesNothing(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.CORE_TEMPEST);
        var grower = grower(helper, AT, owner);
        var port = port(helper, AT.east(), UUID.randomUUID(), Integer.MAX_VALUE);
        int full = port.energyStored();
        fill(grower, 1);
        for (int i = 0; i < 50; i++) {
            tick(grower);
        }
        helper.assertTrue(port.energyStored() == full && grower.power().getEnergyStored() == 0 && grower.ports() == PortPower.Ports.NONE, "A stranger's port gave power");
        state(helper, grower, State.NO_POWER);
        // Nor does a grower nobody owns take any.
        var nobodys = grower(helper, AT, null);
        tick(nobodys);
        helper.assertTrue(port.energyStored() == full && nobodys.power().getEnergyStored() == 0, "A grower without an owner took power");
        clear(helper);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullGrowerTakesNothingMore(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.CORE_TEMPEST);
        var grower = grower(helper, AT, owner);
        var port = port(helper, AT.east(), owner.getUUID(), Integer.MAX_VALUE);
        int full = port.energyStored();
        grower.power().set(WrightsConfig.crystalGrowerCapacity());
        tick(grower);
        helper.assertTrue(port.energyStored() == full && grower.ports() == PortPower.Ports.POWERING, "A full grower took " + (full - port.energyStored()));
        clear(helper);
        helper.succeed();
    }

    /** Over real ticks, because so much may come in during each. */
    @GameTest(template = "test_empty", timeoutTicks = 460)
    public static void aPortsSmallGeneratorsGrowItSlowly(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.CORE_TEMPEST);
        var grower = grower(helper, AT, owner);
        var port = port(helper, AT.east(), owner.getUUID(), 0);
        int half = port.energyCapacity() / 2;
        port.energyStorage().loadAmount(half);
        fill(grower, 1);
        for (int i = 1; i <= 400; i++) {
            int now = i;
            helper.runAtTickTime(i, () -> {
                // 50 FE a tick, as a sunny port with both generators makes it: every eighth tick.
                if (now % 8 == 0) {
                    port.refundEnergy(400);
                }
                if (now > 45) {
                    state(helper, grower, State.GROWING);
                    helper.assertTrue(grower.ports() == PortPower.Ports.POWERING, "It lost the port at tick " + now);
                }
            });
        }
        helper.runAtTickTime(410, () -> {
            helper.assertTrue(grown(grower) == 100 && grower.power().getEnergyStored() == 0, "20,000 FE grew " + grown(grower) + " ticks");
            helper.assertTrue(port.energyStored() == half, "The port has " + port.energyStored());
            clear(helper);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ growing and its lights

    @GameTest(template = "test_empty")
    public static void theLightsAndTheComparatorFollowTheStages(GameTestHelper helper) {
        standardTime(() -> theLightsAndTheComparatorFollowTheStagesNow(helper));
    }

    private static void theLightsAndTheComparatorFollowTheStagesNow(GameTestHelper helper) {
        var grower = grower(helper);
        var pos = helper.absolutePos(AT);
        int[] at = {0, 1, 1500, 3000, 4500, 6000};
        int[] signal = {0, 1, 5, 9, 13, 15};
        int done = 0;
        for (int i = 0; i < at.length; i++) {
            if (i == 1) {
                fill(grower, 1);
            }
            work(grower, at[i] - done);
            done = at[i];
            var state = helper.getLevel().getBlockState(pos);
            helper.assertTrue(state.getAnalogOutputSignal(helper.getLevel(), pos) == signal[i], "At tick " + at[i] + " it gives " + state.getAnalogOutputSignal(helper.getLevel(), pos));
            helper.assertTrue(client(grower).shownStage(0) == i - 1, "At tick " + at[i] + " it shows stage " + client(grower).shownStage(0));
            helper.assertTrue(glow(helper) == (i == 0 ? 0 : i == 5 ? CrystalGrowerBlock.DONE : CrystalGrowerBlock.WORKS), "Lights " + glow(helper) + " at tick " + at[i]);
        }
        int bright = helper.getLevel().getBlockState(pos).getLightEmission(helper.getLevel(), pos);
        helper.assertTrue(bright == 11, "A finished crystal gives light " + bright);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void clientsAreToldOnlyWhenItChanges(GameTestHelper helper) {
        var grower = grower(helper);
        work(grower, 1);
        fill(grower, 1);
        work(grower, 1);
        for (int i = 2; i < total(); i++) {
            grower.power().set(1_000_000);
            helper.assertTrue(!grower.crystal().tick(), "Sent again at tick " + i);
        }
        grower.power().set(1_000_000);
        helper.assertTrue(grower.crystal().tick() && client(grower).shownStage(0) == CrystalDisplay.FINISHED, "The finished crystal was not sent");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void twoSideBySideGrowEachTheirOwn(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.CORE_TEMPEST);
        var one = grower(helper, AT, owner);
        var other = grower(helper, AT.east(), owner);
        fill(one, 1);
        fill(other, 1);
        work(one, total());
        work(other, total() / 2);
        holds(helper, one, 0, 1, "The first");
        holds(helper, other, 1, 0, "The second");
        helper.assertTrue(grown(other) == total() / 2, "The second is at " + grown(other));
        helper.succeed();
    }

    // ------------------------------------------------------------------ research and crafting

    @GameTest(template = "test_empty")
    public static void theCrystalsResearchOpensTheGrower(GameTestHelper helper) {
        var item = new ItemStack(ModBlocks.CRYSTAL_GROWER.get());
        for (ResearchNode node : ResearchNode.values()) {
            boolean may = node == ResearchNode.ADVANCED_ASSEMBLER || node == ResearchNode.CARRY || node == ResearchNode.GEMS_LENS || node == ResearchNode.DEEP_LENS || WrightsGameTestsParts.tierNodes(4, 5).contains(node);
            var player = player(helper, node);
            helper.assertTrue(ResearchCrafting.lockedFor(player, item, null) == null == may, "With only " + node);
            var grower = grower(helper, AT, player);
            fill(grower, 1);
            work(grower, 3);
            state(helper, grower, may ? State.GROWING : State.LOCKED);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theRecipeMakesIt(GameTestHelper helper) {
        var gold = new ItemStack(ModItems.PLATINGS.get(2).get());
        var diamond = new ItemStack(Items.DIAMOND);
        var grid = CraftingInput.of(3, 3, java.util.List.of(gold, ItemStack.EMPTY, gold.copy(), diamond, new ItemStack(Items.AMETHYST_BLOCK), diamond.copy(),
                diamond.copy(), new ItemStack(Items.REDSTONE_BLOCK), diamond.copy()));
        var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(recipe.isPresent() && recipe.get().value().assemble(grid, helper.getLevel().registryAccess()).is(ModBlocks.CRYSTAL_GROWER.get().asItem()), "No Crystal Grower");
        helper.succeed();
    }

    // ------------------------------------------------------------------ clicks

    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack hand) {
        player.containerMenu = player.inventoryMenu;
        player.setItemInHand(InteractionHand.MAIN_HAND, hand);
        BlockPos pos = helper.absolutePos(AT);
        player.gameMode.useItemOn(player, helper.getLevel(), hand, InteractionHand.MAIN_HAND, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    @GameTest(template = "test_empty")
    public static void clicksPutInTakeOutAndOpen(GameTestHelper helper) {
        var player = player(helper, ResearchNode.CORE_TEMPEST);
        // Placed by a machine: the first click makes it the player's.
        var grower = grower(helper, AT, null);
        click(helper, player, new ItemStack(Items.AMETHYST_SHARD, part(0, 1).getCount() + 6));
        helper.assertTrue(grower.crystal().items().getStackInSlot(0).getCount() == part(0, 1).getCount(), "Shards in the hand");
        helper.assertTrue(player.getMainHandItem().getCount() == 6 && player.getUUID().equals(grower.owner()), "The hand has " + player.getMainHandItem());
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "Putting in opened the window");
        click(helper, player, new ItemStack(Items.AMETHYST_SHARD, 6));
        helper.assertTrue(player.containerMenu instanceof CrystalGrowerMenu && player.getMainHandItem().getCount() == 6, "Enough shards should open the window");
        click(helper, player, new ItemStack(Items.DIAMOND));
        helper.assertTrue(player.getMainHandItem().getCount() == 1 && diamonds(grower) == 0, "It took a diamond");
        click(helper, player, part(1, 1));
        holds(helper, grower, 1, 0, "Everything in");
        click(helper, player, ItemStack.EMPTY);
        helper.assertTrue(player.containerMenu instanceof CrystalGrowerMenu, "An empty hand should open the window while it grows");
        work(grower, total());
        click(helper, player, new ItemStack(Items.STICK));
        helper.assertTrue(player.containerMenu instanceof CrystalGrowerMenu, "A stick should open the window");
        holds(helper, grower, 0, 1, "After a stick");
        click(helper, player, ItemStack.EMPTY);
        helper.assertTrue(player.getMainHandItem().is(ModItems.RESONANCE_CRYSTAL.get()) && player.containerMenu == player.inventoryMenu, "The crystal is not in the hand");
        holds(helper, grower, 0, 0, "Taken");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theWindowShowsTheEnergyAndMovesThings(GameTestHelper helper) {
        var player = player(helper, ResearchNode.CORE_TEMPEST);
        var grower = grower(helper, AT, player);
        var menu = new CrystalGrowerMenu(1, player.getInventory(), grower);
        for (int energy : new int[] {0, 999, 32_767, 32_768, 65_536, 777_777, 1_000_000}) {
            grower.power().set(energy);
            helper.assertTrue(menu.energy() == energy, "Shows " + menu.energy() + " and not " + energy);
        }
        player.getInventory().setItem(9, part(1, 1));
        menu.quickMoveStack(player, CrystalGrowerMenu.PLAYER_INV_START);
        helper.assertTrue(grower.crystal().items().getStackInSlot(1).getCount() == part(1, 1).getCount(), "Shift-click in");
        menu.quickMoveStack(player, 1);
        holds(helper, grower, 0, 0, "Shift-click out");
        helper.assertTrue(player.getInventory().countItem(ModItems.SWARM_THREAD.get()) == part(1, 1).getCount(), "Swarm Thread was lost");
        player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 3));
        menu.quickMoveStack(player, CrystalGrowerMenu.PLAYER_INV_START);
        helper.assertTrue(diamonds(grower) == 0 && player.getInventory().countItem(Items.DIAMOND) == 3, "Shift-click put diamonds in");
        helper.succeed();
    }

    // ------------------------------------------------------------------ hoppers, saving, breaking

    @GameTest(template = "test_empty")
    public static void pipesPutInIngredientsAndTakeOutCrystals(GameTestHelper helper) {
        for (Direction side : Direction.values()) {
            var grower = grower(helper);
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
            for (ItemStack stack : new ItemStack[] {part(1, 1), part(0, 1)}) {
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, stack, false).isEmpty(), side + " refused " + stack);
            }
            for (Item other : new Item[] {ModItems.RESONANCE_CRYSTAL.get(), Items.COBBLESTONE, Items.DIAMOND, ModItems.sample(1)}) {
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, new ItemStack(other), false).getCount() == 1, side + " took " + other);
            }
            grower.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 2));
            int out = 0;
            for (int slot = 0; slot < pipe.getSlots(); slot++) {
                out += pipe.extractItem(slot, 64, false).getCount();
            }
            helper.assertTrue(out == 2, side + " gave " + out);
            holds(helper, grower, 1, 0, "Emptied from " + side);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void hoppersFillAndEmptyIt(GameTestHelper helper) {
        BlockPos middle = AT.above();
        helper.setBlock(AT, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        var grower = grower(helper, middle, player(helper, ResearchNode.CORE_TEMPEST));
        grower.power().set(1_000_000);
        grower.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get()));
        helper.setBlock(middle.west(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
        HopperBlockEntity in = helper.getBlockEntity(middle.west());
        in.setItem(0, part(1, 1));
        in.setItem(1, part(0, 1));
        HopperBlockEntity under = helper.getBlockEntity(AT);
        helper.succeedWhen(() -> {
            holds(helper, grower, 1, 0, "Filled by a hopper");
            helper.assertTrue(under.getItem(0).is(ModItems.RESONANCE_CRYSTAL.get()) && under.getItem(1).isEmpty(), "The hopper under it has " + under.getItem(0));
            helper.assertTrue(grown(grower) > 0, "It does not grow by itself");
        });
    }

    @GameTest(template = "test_empty")
    public static void everythingIsSaved(GameTestHelper helper) {
        standardTime(() -> everythingIsSavedNow(helper));
    }

    private static void everythingIsSavedNow(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 2);
        work(grower, total() + 1234);
        grower.power().set(345_678);
        var registries = helper.getLevel().registryAccess();
        var back = new CrystalGrowerBlockEntity(grower.getBlockPos(), grower.getBlockState());
        back.setLevel(helper.getLevel());
        back.loadWithComponents(grower.saveWithoutMetadata(registries), registries);
        holds(helper, back, 1, 1, "After loading");
        helper.assertTrue(grown(back) == 1234 && back.power().getEnergyStored() == 345_678 && grower.owner().equals(back.owner()),
                "Loaded " + grown(back) + " ticks and " + back.power().getEnergyStored() + " FE");
        helper.succeed();
    }

    /** One saved while a crystal still took a diamond: shards, diamonds, Swarm Thread and crystals, in that order. */
    private static CrystalGrowerBlockEntity old(GameTestHelper helper, ServerPlayer owner, int shards, int diamonds, int thread, int crystals, int grown) {
        var grower = grower(helper, AT, owner);
        var registries = helper.getLevel().registryAccess();
        var slots = new net.neoforged.neoforge.items.ItemStackHandler(4);
        slots.setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, shards));
        slots.setStackInSlot(1, new ItemStack(Items.DIAMOND, diamonds));
        slots.setStackInSlot(2, new ItemStack(ModItems.SWARM_THREAD.get(), thread));
        slots.setStackInSlot(3, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), crystals));
        var tag = grower.saveWithoutMetadata(registries);
        var crystal = new net.minecraft.nbt.CompoundTag();
        crystal.put("Items", slots.serializeNBT(registries));
        crystal.putInt("Grown", grown);
        tag.put("Crystal", crystal);
        grower.loadWithComponents(tag, registries);
        return grower;
    }

    @GameTest(template = "test_empty")
    public static void anOldOneGoesOnAndKeepsItsDiamonds(GameTestHelper helper) {
        standardTime(() -> anOldOneGoesOnAndKeepsItsDiamondsNow(helper));
    }

    private static void anOldOneGoesOnAndKeepsItsDiamondsNow(GameTestHelper helper) {
        var player = player(helper, ResearchNode.CORE_TEMPEST);
        int shards = part(0, 1).getCount();
        int thread = part(1, 1).getCount();
        var grower = old(helper, player, shards, 5, thread, 2, 3000);
        holds(helper, grower, 1, 2, "After loading");
        helper.assertTrue(grown(grower) == 3000 && diamonds(grower) == 5, "Loaded " + grown(grower) + " ticks and " + diamonds(grower) + " diamonds");
        // Saved the new way and loaded again.
        var registries = helper.getLevel().registryAccess();
        grower.loadWithComponents(grower.saveWithoutMetadata(registries), registries);
        work(grower, total() - 3000);
        holds(helper, grower, 0, 3, "Finished");
        helper.assertTrue(diamonds(grower) == 5, "The crystal used diamonds: " + diamonds(grower));

        var menu = new CrystalGrowerMenu(1, player.getInventory(), grower);
        var slot = menu.crystalSlot(CrystalGrowth.LEFTOVER);
        helper.assertTrue(menu.leftover() && slot.isActive() && !slot.mayPlace(new ItemStack(Items.DIAMOND)), "The slot for old diamonds");
        // By hand, one with a click and the rest with Shift.
        menu.clicked(CrystalGrowth.LEFTOVER, 1, net.minecraft.world.inventory.ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().is(Items.DIAMOND) && menu.getCarried().getCount() == 3 && diamonds(grower) == 2, "A click took " + menu.getCarried());
        menu.quickMoveStack(player, CrystalGrowth.LEFTOVER);
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 2 && !menu.leftover() && !slot.isActive(), "Shift-click left " + diamonds(grower));

        // By pipe, from every side, and by breaking it.
        for (Direction side : Direction.values()) {
            var other = old(helper, player, 0, 7, 0, 0, 0);
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
            int out = 0;
            for (int i = 0; i < pipe.getSlots(); i++) {
                var got = pipe.extractItem(i, 64, false);
                out += got.is(Items.DIAMOND) ? got.getCount() : 0;
            }
            helper.assertTrue(out == 7 && diamonds(other) == 0, "A pipe on " + side + " got " + out);
        }
        old(helper, player, 0, 6, 0, 0, 0);
        helper.destroyBlock(AT);
        int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(2.0), item -> item.getItem().is(Items.DIAMOND))
                .stream().mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(dropped == 6, "Broken, it dropped " + dropped + " diamonds");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBrokenOneDropsEverythingOnce(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 3);
        work(grower, total() + total() / 2);
        helper.destroyBlock(AT);
        var box = new AABB(helper.absolutePos(AT)).inflate(2.0);
        Object[][] expected = {{Items.AMETHYST_SHARD, part(0, 2).getCount()}, {ModItems.SWARM_THREAD.get(), part(1, 2).getCount()}, {ModItems.RESONANCE_CRYSTAL.get(), 1}};
        for (Object[] each : expected) {
            int found = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box, item -> item.getItem().is((Item) each[0])).stream().mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertTrue(found == (int) each[1], "Dropped " + found + " " + each[0] + " and not " + each[1]);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void itFacesWhoPlacesItAndDropsItself(GameTestHelper helper) {
        grower(helper);
        var pos = helper.absolutePos(AT);
        var state = helper.getLevel().getBlockState(pos);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            var turned = state.setValue(CrystalGrowerBlock.FACING, facing);
            helper.assertTrue(turned.rotate(helper.getLevel(), pos, net.minecraft.world.level.block.Rotation.CLOCKWISE_90).getValue(CrystalGrowerBlock.FACING) == facing.getClockWise(), "It does not turn");
        }
        var drops = net.minecraft.world.level.block.Block.getDrops(state, helper.getLevel(), pos, helper.getBlockEntity(AT), null, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(drops.size() == 1 && drops.getFirst().is(ModBlocks.CRYSTAL_GROWER.get().asItem()), "Dropped " + drops);
        helper.assertTrue(state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE), "A pickaxe is no help");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theNextCrystalStartsByItself(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 2);
        work(grower, total() * 2 - 1);
        holds(helper, grower, 1, 1, "During the second");
        work(grower, 1);
        holds(helper, grower, 0, 2, "After two");
        work(grower, total());
        holds(helper, grower, 0, 2, "With nothing left");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void takingAnIngredientOutStartsOverAndUsesNothing(GameTestHelper helper) {
        for (int slot = 0; slot < CrystalGrowth.RESULT; slot++) {
            var grower = grower(helper);
            fill(grower, 1);
            work(grower, total() / 2);
            helper.assertTrue(grown(grower) == total() / 2, "Half way it is at " + grown(grower));
            // Out and in again between two ticks counts too.
            var taken = grower.crystal().items().extractItem(slot, 1, false);
            helper.assertTrue(grown(grower) == 0, "Slot " + slot + " did not start it over");
            grower.crystal().items().insertItem(slot, taken, false);
            work(grower, total() - 1);
            holds(helper, grower, 1, 0, "It went on from the middle");
            work(grower, 1);
            holds(helper, grower, 0, 1, "After a full time");
        }
        var plenty = grower(helper);
        fill(plenty, 2);
        work(plenty, total() / 2);
        plenty.crystal().items().extractItem(0, part(0, 1).getCount(), false);
        helper.assertTrue(grown(plenty) == total() / 2, "It started over with enough left");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullOutputSlotPausesIt(GameTestHelper helper) {
        var grower = grower(helper);
        fill(grower, 1);
        work(grower, total() / 2);
        grower.crystal().items().setStackInSlot(CrystalGrowth.RESULT, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 64));
        work(grower, total());
        holds(helper, grower, 1, 64, "While it is full");
        helper.assertTrue(grown(grower) == total() / 2, "A pause lost progress");
        grower.crystal().items().extractItem(CrystalGrowth.RESULT, 1, false);
        work(grower, total() - total() / 2);
        holds(helper, grower, 0, 64, "After one was taken out");
        helper.succeed();
    }
}
