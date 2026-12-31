package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.LabDisplay;
import com.wrights.block.ModBlocks;
import com.wrights.block.PortPower;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModItems;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.platform.Levels;
import com.wrights.power.BeamLinkBlock;
import com.wrights.power.BeamLinkBlockEntity;
import com.wrights.power.BeamMode;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The power labs use for projects after the Scout age. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsLabPower {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final ResearchNode[] EACH_AGE = {ResearchNode.MINING, ResearchNode.CORE_RANGER, ResearchNode.CORE_VECTOR, ResearchNode.CORE_TEMPEST, ResearchNode.CORE_APEX};
    private static final int[] PRICE = {0, 20, 80, 300, 1_000};

    private WrightsGameTestsLabPower() {
    }

    private static List<Block> both() {
        return List.of(ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get());
    }

    private static ResearchLedger ledger(GameTestHelper helper) {
        return ResearchLedger.get(helper.getLevel().getServer());
    }

    private static ServerPlayer player(GameTestHelper helper) {
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Researcher"));
    }

    private static ResearchLabBlockEntity lab(GameTestHelper helper, BlockPos at, Block block, UUID owner) {
        helper.setBlock(at, Blocks.AIR);
        helper.setBlock(at, block);
        ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, at);
        lab.assignOwner(owner, "Researcher");
        return lab;
    }

    /** Lets the player start that project, and puts the labs on it. */
    private static void on(GameTestHelper helper, ResearchLabBlockEntity lab, ResearchNode node) {
        needs(helper, lab.owner(), node);
        if (ledger(helper).age(lab.owner()) < node.age()) {
            ledger(helper).setAge(lab.owner(), node.age());
        }
        lab.pick(node);
        helper.assertTrue(lab.target() == node, "Could not pick " + node);
    }

    private static void needs(GameTestHelper helper, UUID owner, ResearchNode node) {
        for (ResearchNode need : node.needs()) {
            needs(helper, owner, need);
            ledger(helper).finish(owner, need);
        }
    }

    private static void samples(ResearchLabBlockEntity lab, int age, int count) {
        lab.samples().setStackInSlot(age - 1, new ItemStack(ModItems.sample(age), count));
    }

    private static void tick(ResearchLabBlockEntity lab, int ticks) {
        for (int i = 0; i < ticks; i++) {
            ResearchLabBlockEntity.serverTick(lab.getLevel(), lab.getBlockPos(), lab.getBlockState(), lab);
        }
    }

    private static int points(GameTestHelper helper, ResearchLabBlockEntity lab, ResearchNode node) {
        return ledger(helper).points(lab.owner(), node, Research.cost(node, 1));
    }

    private static int sample() {
        return WrightsConfig.researchSampleTicks();
    }

    private static LabDisplay shown(ResearchLabBlockEntity lab) {
        var registries = lab.getLevel().registryAccess();
        var client = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
        client.handleUpdateTag(lab.getUpdateTag(registries), registries);
        return client.shown();
    }

    private static void clear(GameTestHelper helper) {
        for (var pos : BlockPos.betweenClosed(0, 1, 0, 2, 4, 2)) {
            helper.setBlock(pos, Blocks.AIR);
        }
        helper.getEntities(net.minecraft.world.entity.EntityType.ITEM).forEach(ItemEntity::discard);
    }

    // ------------------------------------------------------------------ what it costs

    @GameTest(template = "test_empty")
    public static void aSampleCostsByTheAgeOfTheProject(GameTestHelper helper) {
        for (Block block : both()) {
            for (int age = 1; age <= 5; age++) {
                helper.assertTrue(WrightsConfig.researchPerTick(age) == PRICE[age - 1], "Age " + age + " costs " + WrightsConfig.researchPerTick(age));
                var lab = lab(helper, AT, block, player(helper).getUUID());
                if (age > lab.highestAge()) {
                    continue;
                }
                ResearchNode node = EACH_AGE[age - 1];
                on(helper, lab, node);
                samples(lab, age, 1);
                long paid = 0;
                for (int i = 0; i < sample() * 2; i++) {
                    lab.power().set(5_000);
                    tick(lab, 1);
                    paid += 5_000 - lab.power().getEnergyStored();
                }
                helper.assertTrue(points(helper, lab, node) == 1 && paid == (long) PRICE[age - 1] * sample(), block + " paid " + paid + " for a sample of age " + age);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void labsTogetherEachPayTheWholePrice(GameTestHelper helper) {
        for (int count : new int[] {2, 4}) {
            clear(helper);
            UUID owner = player(helper).getUUID();
            List<ResearchLabBlockEntity> labs = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                var lab = lab(helper, AT.above(i), ModBlocks.RESEARCH_LAB.get(), owner);
                samples(lab, 3, 5);
                lab.power().set(100_000);
                labs.add(lab);
            }
            on(helper, labs.getFirst(), ResearchNode.CORE_VECTOR);
            for (int i = 0; i < 100; i++) {
                labs.forEach(lab -> tick(lab, 1));
            }
            for (var lab : labs) {
                helper.assertTrue(lab.power().getEnergyStored() == 100_000 - 8_000, "One of " + count + " has " + lab.power().getEnergyStored() + " left");
            }
        }
        clear(helper);
        helper.succeed();
    }

    /** Scout projects are free, so a new player gets on without power. The first Ranger project is where a Basic Research Lab asks for it. */
    @GameTest(template = "test_empty")
    public static void aBasicLabNeedsPowerFirstInTheRangerAge(GameTestHelper helper) {
        for (Block block : both()) {
            var lab = lab(helper, AT, block, player(helper).getUUID());
            on(helper, lab, ResearchNode.MINING);
            samples(lab, 1, 3);
            tick(lab, sample());
            helper.assertTrue(points(helper, lab, ResearchNode.MINING) == 1 && shown(lab).project() == ResearchNode.MINING, block + " did not do a Scout project without power");
            samples(lab, 1, 0);
            tick(lab, sample() * 2);
            samples(lab, 2, 3);
            on(helper, lab, ResearchNode.CORE_RANGER);
            tick(lab, sample());
            helper.assertTrue(points(helper, lab, ResearchNode.CORE_RANGER) == 0 && lab.sampleCount() == 3, block + " did a Ranger project without power");
            var shown = shown(lab);
            helper.assertTrue(shown.dark() && shown.project() == null && shown.waiting() == ResearchNode.CORE_RANGER, "It shows " + shown);
            lab.power().set(20 * sample());
            tick(lab, sample());
            helper.assertTrue(points(helper, lab, ResearchNode.CORE_RANGER) == 1 && lab.power().getEnergyStored() == 0 && lab.sampleCount() == 2, "With power it did not go on");
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ power that goes and comes back

    @GameTest(template = "test_empty")
    public static void aLabStandsStillWithoutPowerAndGoesOnWhereItWas(GameTestHelper helper) {
        var lab = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), player(helper).getUUID());
        on(helper, lab, ResearchNode.CORE_VECTOR);
        samples(lab, 3, 4);
        lab.power().set(80 * 100 + 79);
        tick(lab, 100);
        helper.assertTrue(shown(lab).project() == ResearchNode.CORE_VECTOR && !shown(lab).dark(), "It does not work: " + shown(lab));
        tick(lab, 500);
        helper.assertTrue(shown(lab).project() == null && shown(lab).dark() && lab.sampleCount() == 4 && lab.power().getEnergyStored() == 79,
                "Without power: " + shown(lab) + ", " + lab.sampleCount() + " samples, " + lab.power().getEnergyStored() + " FE");
        lab.power().set(80 * (sample() - 100));
        tick(lab, sample() - 101);
        helper.assertTrue(points(helper, lab, ResearchNode.CORE_VECTOR) == 0, "It was done too soon");
        tick(lab, 1);
        helper.assertTrue(points(helper, lab, ResearchNode.CORE_VECTOR) == 1 && lab.sampleCount() == 3 && lab.power().getEnergyStored() == 0, "It did not go on where it was");
        helper.succeed();
    }

    /** One sample is missing. The lab that began it loses its power, and the other finishes it. */
    @GameTest(template = "test_empty")
    public static void theLabWithPowerFinishesTheLastSample(GameTestHelper helper) {
        clear(helper);
        UUID owner = player(helper).getUUID();
        var poor = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), owner);
        var good = lab(helper, AT.above(), ModBlocks.BASIC_RESEARCH_LAB.get(), owner);
        on(helper, poor, ResearchNode.CORE_RANGER);
        for (int i = 1; i < Research.cost(ResearchNode.CORE_RANGER, 1); i++) {
            ledger(helper).add(owner, ResearchNode.CORE_RANGER, Research.cost(ResearchNode.CORE_RANGER, 1));
        }
        samples(poor, 2, 2);
        samples(good, 2, 2);
        poor.power().set(20 * 50);
        good.power().set(100_000);
        for (int i = 0; i < 50; i++) {
            tick(poor, 1);
            tick(good, 1);
        }
        helper.assertTrue(good.power().getEnergyStored() == 100_000, "The other paid while it had nothing to do");
        for (int i = 0; i <= sample(); i++) {
            tick(poor, 1);
            tick(good, 1);
        }
        helper.assertTrue(ledger(helper).has(owner, ResearchNode.CORE_RANGER) && poor.sampleCount() == 2 && good.sampleCount() == 1,
                "Left are " + poor.sampleCount() + " and " + good.sampleCount());
        int left = good.power().getEnergyStored();
        poor.power().set(100_000);
        for (int i = 0; i < sample(); i++) {
            tick(poor, 1);
            tick(good, 1);
        }
        helper.assertTrue(poor.sampleCount() == 2 && good.sampleCount() == 1 && poor.power().getEnergyStored() == 100_000 && good.power().getEnergyStored() == left,
                "They went on after the project was done");
        clear(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ saving

    @GameTest(template = "test_empty")
    public static void itIsSavedInTheMiddleOfASample(GameTestHelper helper) {
        for (Block block : both()) {
            var lab = lab(helper, AT, block, player(helper).getUUID());
            on(helper, lab, ResearchNode.CORE_RANGER);
            samples(lab, 2, 2);
            lab.power().set(20 * 120);
            tick(lab, 100);
            var registries = helper.getLevel().registryAccess();
            CompoundTag tag = lab.saveWithoutMetadata(registries);
            var back = new ResearchLabBlockEntity(lab.getBlockPos(), lab.getBlockState());
            Levels.load(back, tag, registries);
            helper.getLevel().setBlockEntity(back);
            helper.assertTrue(back.power().getEnergyStored() == 400 && back.sampleCount() == 2, "It came back with " + back.power().getEnergyStored() + " FE");
            tick(back, 200);
            helper.assertTrue(shown(back).dark() && back.sampleCount() == 2 && back.power().getEnergyStored() == 0, "It did not stop when the saved power was used");
            back.power().set(20 * (sample() - 120));
            tick(back, sample() - 120);
            helper.assertTrue(points(helper, back, ResearchNode.CORE_RANGER) == 1 && back.sampleCount() == 1, "The time in the sample was not saved");
        }
        helper.succeed();
    }

    /** One saved before labs needed power, in the middle of a Ranger sample. */
    @GameTest(template = "test_empty")
    public static void anOldLabLoadsWithoutPowerAndLosesNothing(GameTestHelper helper) {
        var lab = lab(helper, AT, ModBlocks.BASIC_RESEARCH_LAB.get(), player(helper).getUUID());
        on(helper, lab, ResearchNode.CORE_RANGER);
        samples(lab, 2, 5);
        lab.power().set(20 * 100);
        tick(lab, 100);
        var registries = helper.getLevel().registryAccess();
        CompoundTag tag = lab.saveWithoutMetadata(registries);
        helper.assertTrue(tag.contains("Energy"), "The charge is not saved");
        tag.remove("Energy");
        Levels.load(lab, tag, registries);
        tick(lab, 50);
        helper.assertTrue(lab.power().getEnergyStored() == 0 && lab.sampleCount() == 5 && shown(lab).dark(), "The old lab: " + shown(lab));
        lab.power().set(20 * (sample() - 100));
        tick(lab, sample() - 100);
        helper.assertTrue(points(helper, lab, ResearchNode.CORE_RANGER) == 1 && lab.sampleCount() == 4, "It lost the time it had put in");
        helper.succeed();
    }

    /** Broken without power, it still gives back the sample it had begun. Its charge is lost, as a Crystal Grower's is. */
    @GameTest(template = "test_empty")
    public static void aBrokenLabWithoutPowerDropsAllItsSamples(GameTestHelper helper) {
        clear(helper);
        var lab = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), player(helper).getUUID());
        on(helper, lab, ResearchNode.CORE_RANGER);
        samples(lab, 2, 3);
        lab.power().set(20 * 10);
        tick(lab, 60);
        helper.getLevel().destroyBlock(lab.getBlockPos(), true);
        int dropped = helper.getEntities(net.minecraft.world.entity.EntityType.ITEM).stream().filter(item -> item.getItem().is(ModItems.sample(2))).mapToInt(item -> item.getItem().getCount()).sum();
        helper.assertTrue(dropped == 3, "It dropped " + dropped);
        clear(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ settings and owners

    @GameTest(template = "test_empty")
    public static void withPowerSwitchedOffLabsWorkForNothing(GameTestHelper helper) {
        List<Runnable> off = List.of(() -> WrightsConfig.ENERGY.set(false), () -> WrightsConfig.RESEARCH_FE_PER_TICK.set(List.of(0, 0, 0, 0, 0)));
        for (Runnable change : off) {
            var player = player(helper);
            var lab = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), player.getUUID());
            on(helper, lab, ResearchNode.CORE_RANGER);
            samples(lab, 2, 2);
            var menu = new ResearchLabMenu(1, player.getInventory(), lab);
            helper.assertTrue(menu.usesPower() && lab.power().canReceive(), "It needs none as standard");
            change.run();
            try {
                tick(lab, sample());
                helper.assertTrue(points(helper, lab, ResearchNode.CORE_RANGER) == 1 && !menu.usesPower() && !menu.paysPower() && !lab.power().canReceive()
                        && lab.power().receiveEnergy(100, false) == 0, "It still needs power");
            } finally {
                WrightsConfig.ENERGY.set(true);
                WrightsConfig.RESEARCH_FE_PER_TICK.set(WrightsConfig.RESEARCH_FE_PER_TICK.getDefault());
            }
        }
        // Only the ages a lab can do count for it.
        WrightsConfig.RESEARCH_FE_PER_TICK.set(List.of(0, 0, 80, 300, 1_000));
        try {
            var basic = lab(helper, AT, ModBlocks.BASIC_RESEARCH_LAB.get(), player(helper).getUUID());
            helper.assertTrue(!basic.power().canReceive(), "A basic lab takes power it can never use");
        } finally {
            WrightsConfig.RESEARCH_FE_PER_TICK.set(WrightsConfig.RESEARCH_FE_PER_TICK.getDefault());
        }
        WrightsConfig.RESEARCH.set(false);
        try {
            var lab = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), player(helper).getUUID());
            tick(lab, 5);
            helper.assertTrue(!lab.power().canReceive() && !shown(lab).dark(), "With research off it asks for power");
        } finally {
            WrightsConfig.RESEARCH.set(true);
        }
        helper.succeed();
    }

    /** As with all other work: Creative is free, also when the owner looks on as a spectator from there. Survival and an owner who left pay. */
    @GameTest(template = "test_empty")
    public static void aCreativeOwnerPaysNothing(GameTestHelper helper) {
        for (GameType start : List.of(GameType.CREATIVE, GameType.SURVIVAL)) {
            boolean free = start == GameType.CREATIVE;
            var guest = WrightsGameTestsSpectator.Guest.join(helper, start);
            var lab = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), guest.player().getUUID());
            try {
                on(helper, lab, ResearchNode.CORE_RANGER);
                samples(lab, 2, 5);
                var menu = new ResearchLabMenu(1, guest.player().getInventory(), lab);
                tick(lab, 5);
                helper.assertTrue(shown(lab).dark() != free && menu.usesPower() != free, start + " without power: " + shown(lab));
                guest.player().setGameMode(GameType.SPECTATOR);
                tick(lab, 5);
                helper.assertTrue(shown(lab).dark() != free, "Spectator from " + start + " without power: " + shown(lab));
                lab.power().set(1_000);
                tick(lab, 10);
                helper.assertTrue(lab.power().getEnergyStored() == (free ? 1_000 : 800), "Spectator from " + start + " has " + lab.power().getEnergyStored() + " left");
            } finally {
                guest.leave();
            }
            lab.power().set(1_000);
            tick(lab, 10);
            helper.assertTrue(lab.power().getEnergyStored() == 800, "An owner who left, from " + start + ", has " + lab.power().getEnergyStored() + " left");
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ where the power comes from

    /** What cables of any mod see. */
    @GameTest(template = "test_empty")
    public static void powerGoesInFromEverySideAndNeverOut(GameTestHelper helper) {
        for (Block block : both()) {
            for (Direction side : Direction.values()) {
                var lab = lab(helper, AT, block, player(helper).getUUID());
                var cable = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(AT), side);
                helper.assertTrue(cable != null && cable.canReceive() && !cable.canExtract() && cable.getMaxEnergyStored() == 200_000, "No socket at " + side);
                helper.assertTrue(cable.receiveEnergy(50_000, true) == 10_000 && cable.getEnergyStored() == 0, "A trial run filled it");
                helper.assertTrue(cable.receiveEnergy(6_000, false) == 6_000 && cable.receiveEnergy(6_000, false) == 4_000 && cable.receiveEnergy(1, false) == 0,
                        "More than 10,000 in one tick from " + side);
                helper.assertTrue(cable.extractEnergy(1_000, false) == 0 && lab.power().getEnergyStored() == 10_000, "Something came out at " + side);
            }
            var full = lab(helper, AT, block, player(helper).getUUID());
            full.power().set(199_000);
            helper.assertTrue(full.power().receiveEnergy(10_000, false) == 1_000 && full.power().getEnergyStored() == 200_000, "It went over the top");
        }
        helper.succeed();
    }

    private static CoalGeneratorBlockEntity generator(GameTestHelper helper, BlockPos at, int energy) {
        helper.setBlock(at, ModBlocks.COAL_GENERATOR.get());
        CoalGeneratorBlockEntity generator = WrightsGameTestsHelp.blockEntity(helper, at);
        generator.buffer().add(energy);
        return generator;
    }

    private static void tick(CoalGeneratorBlockEntity generator) {
        CoalGeneratorBlockEntity.serverTick(generator.getLevel(), generator.getBlockPos(), generator.getBlockState(), generator);
    }

    @GameTest(template = "test_empty")
    public static void aCoalGeneratorPowersALabBesideItAndThroughACable(GameTestHelper helper) {
        for (Block block : both()) {
            clear(helper);
            var lab = lab(helper, AT, block, player(helper).getUUID());
            var beside = generator(helper, AT.east(), 2_000);
            tick(beside);
            helper.assertTrue(lab.power().getEnergyStored() == 2_000 && beside.buffer().getEnergyStored() == 0, "Beside it the lab got " + lab.power().getEnergyStored());
            clear(helper);
            lab = lab(helper, new BlockPos(0, 1, 1), block, player(helper).getUUID());
            var far = generator(helper, new BlockPos(2, 1, 1), 2_000);
            var pos = helper.absolutePos(AT);
            helper.getLevel().setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(ModBlocks.ENERGY_CABLE.get().defaultBlockState(), helper.getLevel(), pos));
            tick(far);
            helper.assertTrue(lab.power().getEnergyStored() == 2_000, "Through a cable the lab got " + lab.power().getEnergyStored());
        }
        clear(helper);
        helper.succeed();
    }

    /** A real generator with one coal, over real ticks, runs a Ranger project. */
    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void oneBurningGeneratorIsEnoughForTheRangerAge(GameTestHelper helper) {
        clear(helper);
        var lab = lab(helper, AT, ModBlocks.BASIC_RESEARCH_LAB.get(), player(helper).getUUID());
        on(helper, lab, ResearchNode.CORE_RANGER);
        samples(lab, 2, 5);
        generator(helper, AT.east(), 0).fuel().setStackInSlot(0, new ItemStack(Items.COAL));
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(shown(lab).project() == ResearchNode.CORE_RANGER && lab.power().getEnergyStored() > 500, "It has " + lab.power().getEnergyStored() + " FE: " + shown(lab));
            clear(helper);
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aBeamLinkPowersALab(GameTestHelper helper) {
        clear(helper);
        var owner = player(helper);
        ledger(helper).finish(owner.getUUID(), ResearchNode.BEAM_LINKS);
        generator(helper, new BlockPos(0, 1, 1), 50_000);
        var lab = lab(helper, new BlockPos(2, 1, 1), ModBlocks.RESEARCH_LAB.get(), owner.getUUID());
        var send = link(helper, new BlockPos(0, 1, 0), BeamMode.SEND, owner);
        var receive = link(helper, new BlockPos(2, 1, 0), BeamMode.RECEIVE, owner);
        send.connect(receive.getBlockPos());
        BeamLinkBlockEntity.serverTick(send.getLevel(), send.getBlockPos(), send.getBlockState(), send);
        helper.assertTrue(lab.power().getEnergyStored() == 10_000, "The lab got " + lab.power().getEnergyStored());
        clear(helper);
        helper.succeed();
    }

    private static BeamLinkBlockEntity link(GameTestHelper helper, BlockPos at, BeamMode mode, ServerPlayer owner) {
        helper.setBlock(at, ModBlocks.BEAM_LINK.get().defaultBlockState().setValue(BeamLinkBlock.FACING, Direction.NORTH).setValue(BeamLinkBlock.MODE, mode));
        BeamLinkBlockEntity link = WrightsGameTestsHelp.blockEntity(helper, at);
        link.claim(owner);
        return link;
    }

    private static WrightportBlockEntity port(GameTestHelper helper, BlockPos lower, UUID owner, int energy) {
        var pos = helper.absolutePos(lower);
        var state = ModBlocks.WRIGHTPORT.get().defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos, state);
        helper.getLevel().setBlockAndUpdate(pos.above(), state.setValue(WrightportBlock.HALF, DoubleBlockHalf.UPPER));
        var port = (WrightportBlockEntity) helper.getLevel().getBlockEntity(pos);
        port.assignOwner(owner, "Researcher");
        port.energyStorage().loadAmount(energy);
        return port;
    }

    @GameTest(template = "test_empty")
    public static void aPortBesideALabGivesOnlyWhatIsAboveHalf(GameTestHelper helper) {
        for (Block block : both()) {
            clear(helper);
            var player = player(helper);
            var lab = lab(helper, AT, block, player.getUUID());
            var menu = new ResearchLabMenu(1, player.getInventory(), lab);
            var port = port(helper, AT.east(), player.getUUID(), 0);
            int half = port.energyCapacity() / 2;
            port.energyStorage().loadAmount(half + 300);
            tick(lab, 3);
            helper.assertTrue(port.energyStored() == half && lab.power().getEnergyStored() == 300 && menu.ports() == PortPower.Ports.POWERING, "The port is left with " + port.energyStored());
            tick(lab, 50);
            helper.assertTrue(port.energyStored() == half && menu.ports() == PortPower.Ports.LOW, "A port at half: " + menu.ports());
            port.energyStorage().loadAmount(half - 100);
            tick(lab, 5);
            helper.assertTrue(port.energyStored() == half - 100 && lab.power().getEnergyStored() == 300, "It took from a port under half");
            port.assignOwner(UUID.randomUUID(), "Stranger");
            port.energyStorage().loadAmount(Integer.MAX_VALUE);
            int full = port.energyStored();
            tick(lab, 5);
            helper.assertTrue(port.energyStored() == full && menu.ports() == PortPower.Ports.NONE, "A stranger's port gave power");
        }
        clear(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ what the screen is told

    @GameTest(template = "test_empty")
    public static void theScreenIsToldOfThePower(GameTestHelper helper) {
        clear(helper);
        var player = player(helper);
        var one = lab(helper, AT, ModBlocks.RESEARCH_LAB.get(), player.getUUID());
        var two = lab(helper, AT.above(), ModBlocks.RESEARCH_LAB.get(), player.getUUID());
        var menu = new ResearchLabMenu(1, player.getInventory(), one);
        on(helper, one, ResearchNode.CORE_TEMPEST);
        samples(one, 4, 5);
        samples(two, 4, 5);
        one.power().set(299);
        tick(one, 1);
        tick(two, 1);
        helper.assertTrue(menu.energy() == 299 && menu.dark() && menu.on() == ResearchNode.CORE_TEMPEST && menu.labs() == 0
                && menu.waits() == com.wrights.research.LabTeam.Wait.POWER, "Both without power: " + menu.energy() + " " + menu.dark() + " " + menu.on() + " " + menu.waits());
        two.power().set(100_000);
        tick(one, 1);
        tick(two, 1);
        helper.assertTrue(menu.dark() && menu.labs() == 1 && menu.waits() == com.wrights.research.LabTeam.Wait.NOTHING, "Only this one without power: " + menu.waits());
        one.power().set(123_456);
        helper.assertTrue(menu.energy() == 123_456, "It reads " + menu.energy());
        tick(one, 1);
        helper.assertTrue(!menu.dark() && menu.labs() == 2 && menu.on() == ResearchNode.CORE_TEMPEST, "With power: " + menu.labs());
        for (int i = 0; i < ResearchLabBlockEntity.DATA_COUNT; i++) {
            int value = one.data().get(i);
            helper.assertTrue(value == (short) value, "Number " + i + " does not fit in what is sent: " + value);
        }
        clear(helper);
        helper.succeed();
    }

    // ------------------------------------------------------------------ nobody gets stuck

    /** From things of the plain game only, with no research at all, in the first age. */
    @GameTest(template = "test_empty")
    public static void aNewPlayerCanMakePower(GameTestHelper helper) {
        var player = player(helper);
        helper.assertTrue(ledger(helper).age(player.getUUID()) == 1 && ledger(helper).mask(player.getUUID()).isEmpty(), "Not a new player");
        ItemStack plating = made(helper, player, 1, Items.COPPER_INGOT, Items.COPPER_INGOT);
        Item p = plating.getItem(), i = Items.IRON_INGOT;
        ItemStack generator = made(helper, player, 3, p, i, p, p, Items.FURNACE, p, i, Items.REDSTONE, i);
        ItemStack cable = made(helper, player, 3, p, Items.REDSTONE, p);
        helper.assertTrue(plating.is(ModItems.PLATINGS.getFirst().get()) && generator.is(ModBlocks.COAL_GENERATOR.get().asItem()) && cable.is(ModBlocks.ENERGY_CABLE.get().asItem()),
                "Made " + plating + ", " + generator + ", " + cable);
        helper.succeed();
    }

    private static ItemStack made(GameTestHelper helper, ServerPlayer player, int width, Item... items) {
        var grid = CraftingInput.of(width, items.length / width, java.util.Arrays.stream(items).map(ItemStack::new).toList());
        ItemStack out = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel())
                .map(recipe -> recipe.value().assemble(grid, helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
        helper.assertTrue(!out.isEmpty(), "No recipe for " + List.of(items));
        helper.assertTrue(ResearchCrafting.lockedFor(player, out, null) == null, out + " is locked behind " + ResearchCrafting.lockedFor(player, out, null));
        return out;
    }
}
