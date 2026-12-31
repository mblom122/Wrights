package com.wrights.job;

import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import top.theillusivec4.curios.api.CuriosApi;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.Wrightports;
import com.wrights.drone.carry.CarryActions.Result;
import com.wrights.drone.carry.CarryActions;
import com.wrights.drone.carry.CarryLedger;
import com.wrights.drone.carry.CarryRules.Refusal;
import com.wrights.drone.carry.CarryRules;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.item.PortUpgrades;
import com.wrights.platform.Entities;
import com.wrights.platform.Nbt;
import com.wrights.schematic.SchematicLibrary;

/** Carry: what can be lifted, and a block picked up and set down. The list over a stop: WrightsGameTestsCarryLedger. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCarry {
    static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsCarry() {
    }

    private static ServerPlayer player(GameTestHelper helper, GameType mode) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Carry"));
        player.setGameMode(mode);
        Entities.put(player, helper.absoluteVec(AT.getCenter().add(0, 1.5, 0)));
        return player;
    }

    private static void expect(GameTestHelper helper, Refusal expected, ServerPlayer player, String what) {
        BlockPos pos = helper.absolutePos(AT);
        Refusal got = CarryRules.check(helper.getLevel(), pos, helper.getLevel().getBlockState(pos), player);
        helper.assertTrue(got == expected, what + ": expected " + expected + ", got " + got);
    }

    private static void alone(GameTestHelper helper, Refusal expected, BlockState state) {
        Refusal got = CarryRules.block(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, state);
        helper.assertTrue(got == expected, state + ": expected " + expected + ", got " + got);
    }

    @GameTest(template = "test_empty")
    public static void carryKnowsWhatCanBeLifted(GameTestHelper helper) {
        for (Block block : new Block[] {Blocks.BUDDING_AMETHYST, Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.REINFORCED_DEEPSLATE,
                Blocks.CHEST, Blocks.SHULKER_BOX, Blocks.PISTON}) {
            alone(helper, Refusal.NONE, block.defaultBlockState());
        }
        alone(helper, Refusal.AIR, Blocks.AIR.defaultBlockState());
        for (Block block : new Block[] {Blocks.WATER, Blocks.LAVA, Blocks.BUBBLE_COLUMN}) {
            alone(helper, Refusal.FLUID, block.defaultBlockState());
        }
        alone(helper, Refusal.UNBREAKABLE, Blocks.BEDROCK.defaultBlockState());
        for (Block block : new Block[] {Blocks.OAK_DOOR, Blocks.RED_BED, Blocks.TALL_GRASS, Blocks.PISTON_HEAD, Blocks.MOVING_PISTON}) {
            alone(helper, Refusal.MULTI_PART, block.defaultBlockState());
        }
        alone(helper, Refusal.MULTI_PART, Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.EXTENDED, true));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryFollowsItsTag(GameTestHelper helper) {
        ServerPlayer player = player(helper, GameType.SURVIVAL);
        for (Block block : new Block[] {Blocks.END_PORTAL_FRAME, Blocks.COMMAND_BLOCK, Blocks.STRUCTURE_BLOCK, Blocks.JIGSAW, Blocks.BARRIER, Blocks.LIGHT}) {
            helper.setBlock(AT, block);
            expect(helper, Refusal.FORBIDDEN, player, block.toString());
        }
        for (Block block : new Block[] {Blocks.NETHER_PORTAL, Blocks.END_PORTAL, Blocks.END_GATEWAY, Blocks.FIRE}) {
            helper.assertTrue(block.defaultBlockState().is(CarryRules.NEVER_CARRY), block + " is missing from never_carry");
        }
        helper.setBlock(AT, Blocks.BUDDING_AMETHYST);
        expect(helper, Refusal.NONE, player, "budding amethyst");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryLeavesOthersPortsAndClaims(GameTestHelper helper) {
        ServerPlayer owner = player(helper, GameType.SURVIVAL);
        ServerPlayer other = player(helper, GameType.SURVIVAL);
        helper.setBlock(AT, ModBlocks.WRIGHTPORT.get());
        if (!(WrightsGameTestsHelp.blockEntity(helper, AT) instanceof WrightportBlockEntity port)) {
            helper.fail("no port");
            return;
        }
        port.assignOwner(owner.getUUID());
        expect(helper, Refusal.OTHERS_PORT, other, "another player's port");
        helper.setBlock(AT, Blocks.CHEST);
        expect(helper, Refusal.CLAIMED, player(helper, GameType.ADVENTURE), "no right to build");
        expect(helper, Refusal.NONE, other, "a chest");
        helper.succeed();
    }

    // Picking up and setting down. The block stands at AT, its new place is on the stone at FLOOR.

    static final BlockPos FLOOR = new BlockPos(1, 1, 2);
    static final BlockPos TO = FLOOR.above();
    static final int PRICE = 500_000;

    /** In survival, with a controller and a worn port with one wright and this much energy in it. */
    public static ServerPlayer carrier(GameTestHelper helper, int energy) {
        return equip(helper, player(helper, GameType.SURVIVAL), energy);
    }

    static ServerPlayer equip(GameTestHelper helper, ServerPlayer player, int energy) {
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        Swarm.write(port, Swarm.EMPTY.addWright(WrightsGameTestsModules.fitted(1), null).withName(0, "Test"));
        // A port without Energy Upgrades holds 250,000 FE, half of what a pick up costs.
        var fitted = PortItems.read(port);
        fitted.set(PortItems.UPGRADES + PortUpgrades.Kind.ENERGY.ordinal(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), PortUpgrades.MAX));
        PortItems.write(port, fitted);
        PortEnergy.writeItem(port, energy);
        CuriosApi.getCuriosInventory(player).orElseThrow().setEquippedCurio(Wrightports.SLOT, 0, port);
        helper.assertTrue(Wrightports.swarm(player).units().size() == 1, "the port is worn");
        helper.setBlock(FLOOR, Blocks.STONE);
        helper.setBlock(TO, Blocks.AIR);
        helper.setBlock(TO.above(), Blocks.AIR);
        return player;
    }

    public static void done(GameTestHelper helper, Result result) {
        helper.assertTrue(result.ok(), "refused: " + result.reason());
    }

    static void refused(GameTestHelper helper, String key, Result result) {
        helper.assertFalse(result.ok(), "should be refused: " + key);
        helper.assertTrue(result.reason().getContents() instanceof TranslatableContents text && text.getKey().equals("message.wrights." + key),
                "expected " + key + ", got " + result.reason());
    }

    public static Result up(GameTestHelper helper, ServerPlayer player, BlockPos at) {
        return CarryActions.pickUp(player, helper.absolutePos(at));
    }

    public static Result down(GameTestHelper helper, ServerPlayer player) {
        return CarryActions.drop(player, helper.absolutePos(FLOOR), Direction.UP, 0);
    }

    private static int energy(ServerPlayer player) {
        return PortEnergy.itemStored(Wrightports.worn(player));
    }

    static CarryLedger ledger(GameTestHelper helper) {
        return CarryLedger.get(helper.getLevel().getServer());
    }

    static void noItems(GameTestHelper helper) {
        var items = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(4));
        helper.assertTrue(items.isEmpty(), "on the ground: " + items);
    }

    /** Research is on in the test world, so carrying is open for the length of one call only. */
    public static void open(Runnable test) {
        boolean research = WrightsConfig.RESEARCH.getAsBoolean();
        WrightsConfig.RESEARCH.set(false);
        try {
            test.run();
        } finally {
            WrightsConfig.RESEARCH.set(research);
        }
    }

    private static void move(GameTestHelper helper, ServerPlayer player) {
        open(() -> {
            done(helper, up(helper, player, AT));
            helper.assertBlockPresent(Blocks.AIR, AT);
            helper.assertTrue(ledger(helper).of(player.getUUID()).isPresent(), "it is carried");
            noItems(helper);
            done(helper, down(helper, player));
            helper.assertTrue(ledger(helper).of(player.getUUID()).isEmpty(), "it is set down");
            noItems(helper);
        });
    }

    @GameTest(template = "test_empty")
    public static void carryMovesBuddingAmethystAndItGrows(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.BUDDING_AMETHYST);
        move(helper, player);
        helper.assertBlockPresent(Blocks.BUDDING_AMETHYST, TO);
        helper.assertTrue(energy(player) == 0, "paid once, at the pick up");
        BlockPos to = helper.absolutePos(TO);
        for (int i = 0; i < 2_000; i++) {
            helper.getLevel().getBlockState(to).randomTick(helper.getLevel(), to, helper.getLevel().getRandom());
        }
        helper.assertTrue(helper.getBlockState(TO.above()).is(Blocks.AMETHYST_CLUSTER), "crystals grow on it");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryKeepsTheMobOfASpawner(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.SPAWNER);
        ((SpawnerBlockEntity) WrightsGameTestsHelp.blockEntity(helper, AT)).setEntityId(EntityType.BLAZE, helper.getLevel().getRandom());
        move(helper, player);
        var data = WrightsGameTestsHelp.blockEntity(helper, TO).saveWithFullMetadata(helper.getLevel().registryAccess());
        helper.assertTrue(data.toString().contains("minecraft:blaze"), "still a blaze: " + data);
        BlockPos to = helper.absolutePos(TO);
        helper.assertTrue(Nbt.getInt(data, "x") == to.getX() && Nbt.getInt(data, "y") == to.getY() && Nbt.getInt(data, "z") == to.getZ(), "its own place");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryKeepsWhatIsInside(GameTestHelper helper) {
        for (Block block : new Block[] {Blocks.CHEST, Blocks.BARREL, Blocks.SHULKER_BOX}) {
            ServerPlayer player = carrier(helper, PRICE);
            helper.setBlock(TO, Blocks.AIR);
            helper.setBlock(AT, block);
            Container from = (Container) WrightsGameTestsHelp.blockEntity(helper, AT);
            for (int slot = 0; slot < 27; slot++) {
                from.setItem(slot, new ItemStack(Items.DIAMOND, slot + 1));
            }
            move(helper, player);
            helper.assertTrue(from.isEmpty() || ((BlockEntity) from).isRemoved(), "the old one is gone");
            Container to = (Container) WrightsGameTestsHelp.blockEntity(helper, TO);
            for (int slot = 0; slot < 27; slot++) {
                ItemStack stack = to.getItem(slot);
                helper.assertTrue(stack.is(Items.DIAMOND) && stack.getCount() == slot + 1, block + " slot " + slot + ": " + stack);
            }
            to.clearContent();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void carryKeepsAFurnaceGoing(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.FURNACE);
        FurnaceBlockEntity furnace = (FurnaceBlockEntity) WrightsGameTestsHelp.blockEntity(helper, AT);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON, 3));
        furnace.setItem(1, new ItemStack(Items.COAL, 2));
        helper.runAfterDelay(50, () -> {
            int before = Nbt.getInt(data(helper, AT), WrightsGameTestsHelp.COOKED);
            helper.assertTrue(before > 0, "it smelts");
            move(helper, player);
            helper.assertTrue(Nbt.getInt(data(helper, TO), WrightsGameTestsHelp.COOKED) == before, "as far as it was");
            helper.assertTrue(helper.getBlockState(TO).getValue(BlockStateProperties.LIT), "still lit");
            helper.runAfterDelay(20, () -> {
                helper.assertTrue(Nbt.getInt(data(helper, TO), WrightsGameTestsHelp.COOKED) > before, "and goes on");
                helper.succeed();
            });
        });
    }

    private static CompoundTag data(GameTestHelper helper, BlockPos at) {
        return WrightsGameTestsHelp.blockEntity(helper, at).saveWithFullMetadata(helper.getLevel().registryAccess());
    }

    @GameTest(template = "test_empty")
    public static void carryTakesHalfOfADoubleChest(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        BlockPos other = AT.relative(ChestBlock.getConnectedDirection(chest.setValue(ChestBlock.TYPE, ChestType.LEFT)));
        helper.setBlock(AT, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        helper.setBlock(other, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        ((Container) WrightsGameTestsHelp.blockEntity(helper, AT)).setItem(0, new ItemStack(Items.DIAMOND));
        ((Container) WrightsGameTestsHelp.blockEntity(helper, other)).setItem(0, new ItemStack(Items.EMERALD));
        move(helper, player);
        helper.assertTrue(helper.getBlockState(other).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "the half that stays is single");
        helper.assertTrue(helper.getBlockState(TO).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "the half that went is single");
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, other)).getItem(0).is(Items.EMERALD), "each keeps its own");
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(0).is(Items.DIAMOND), "each keeps its own");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryNeedsEnergyAndLeavesEverythingWithout(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE - 1);
        helper.setBlock(AT, Blocks.SPAWNER);
        open(() -> refused(helper, "carry_no_energy", up(helper, player, AT)));
        helper.assertBlockPresent(Blocks.SPAWNER, AT);
        helper.assertTrue(energy(player) == PRICE - 1, "nothing is paid");
        helper.assertTrue(ledger(helper).of(player.getUUID()).isEmpty(), "nothing is carried");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryTakesOneBlockAtATime(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, 2 * PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        helper.setBlock(AT.above(), Blocks.CHEST);
        open(() -> {
            done(helper, up(helper, player, AT));
            refused(helper, "carry_already", up(helper, player, AT.above()));
            ServerPlayer other = carrier(helper, PRICE);
            refused(helper, "carry_refused_air", up(helper, other, AT));
        });
        helper.assertBlockPresent(Blocks.CHEST, AT.above());
        helper.assertTrue(energy(player) == PRICE, "paid once");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryAsksForWhatItNeeds(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        refused(helper, "carry_locked", up(helper, player, AT));
        open(() -> {
            refused(helper, "carry_nothing", down(helper, player));
            WrightsConfig.CARRY_ENABLED.set(false);
            try {
                refused(helper, "carry_locked", up(helper, player, AT));
            } finally {
                WrightsConfig.CARRY_ENABLED.set(true);
            }
            ItemStack controller = player.getMainHandItem();
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            refused(helper, "need_controller", up(helper, player, AT));
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, controller);
            refused(helper, "carry_too_far", CarryActions.pickUp(player, helper.absolutePos(AT).above(200)));
            var book = com.wrights.crew.CrewBook.get(player.level().getServer());
            var worn = Wrightports.swarm(player).units();
            worn.forEach(unit -> book.work(player.getUUID(), unit.id(), java.util.Set.of(com.wrights.crew.JobType.QUARRY)));
            refused(helper, "carry_other_work", up(helper, player, AT));
            worn.forEach(unit -> book.work(player.getUUID(), unit.id(), java.util.Set.of()));
            Wrightports.replaceWorn(player, Swarm.EMPTY);
            refused(helper, "carry_no_wright", up(helper, player, AT));
        });
        helper.assertBlockPresent(Blocks.CHEST, AT);
        helper.succeed();
    }

    /** Another mod says no to this player: through the events every claim mod listens to. */
    /** In creative mode as in survival. With research off any whole wright will do. */
    @GameTest(template = "test_empty")
    public static void carryNeedsAWrightWithTheModule(GameTestHelper helper) {
        for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            ServerPlayer player = carrier(helper, 2 * PRICE);
            player.setGameMode(mode);
            helper.setBlock(AT, Blocks.CHEST);
            if (mode == GameType.SURVIVAL) {
                refused(helper, "carry_locked", up(helper, player, AT));
                com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), com.wrights.research.ResearchNode.CARRY);
            }
            Swarm without = Wrightports.swarm(player).withModules(0, com.wrights.drone.WrightModules.NONE);
            Wrightports.replaceWorn(player, without);
            refused(helper, "carry_no_module", up(helper, player, AT));
            // The one that has it goes, not the first.
            Wrightports.replaceWorn(player, Swarm.EMPTY.addUnit(Loadout.SCOUT, "Other").addWright(WrightsGameTestsModules.fitted(1), null));
            done(helper, up(helper, player, AT));
            helper.assertTrue(ledger(helper).carries(Wrightports.swarm(player).units().getLast().id()), mode + ": the wrong wright went");
            done(helper, down(helper, player));
            helper.setBlock(TO, Blocks.AIR);
            helper.setBlock(AT, Blocks.CHEST);
            Wrightports.replaceWorn(player, without);
            open(() -> done(helper, up(helper, player, AT)));
            done(helper, down(helper, player));
            helper.setBlock(TO, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryAsksClaimsAtBothEnds(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        ((Container) WrightsGameTestsHelp.blockEntity(helper, AT)).setItem(3, new ItemStack(Items.DIAMOND, 9));
        Consumer<BlockEvent.BreakEvent> noBreak = event -> event.setCanceled(event.isCanceled() || event.getPlayer() == player);
        Consumer<BlockEvent.EntityPlaceEvent> noPlace = event -> event.setCanceled(event.isCanceled() || event.getEntity() == player);
        open(() -> {
            NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, noBreak);
            try {
                refused(helper, "carry_refused_claimed", up(helper, player, AT));
            } finally {
                NeoForge.EVENT_BUS.unregister(noBreak);
            }
            helper.assertBlockPresent(Blocks.CHEST, AT);
            helper.assertTrue(energy(player) == PRICE, "nothing is paid");
            done(helper, up(helper, player, AT));
            helper.setBlock(TO, Blocks.WATER);
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, noPlace);
            try {
                refused(helper, "carry_refused_claimed", down(helper, player));
            } finally {
                NeoForge.EVENT_BUS.unregister(noPlace);
            }
            helper.assertBlockPresent(Blocks.WATER, TO);
            noItems(helper);
            helper.assertTrue(ledger(helper).of(player.getUUID()).isPresent(), "still carried");
            done(helper, down(helper, player));
        });
        helper.assertTrue(((Container) WrightsGameTestsHelp.blockEntity(helper, TO)).getItem(3).getCount() == 9, "with what is in it");
        helper.assertTrue(helper.getBlockState(TO).getValue(BlockStateProperties.WATERLOGGED), "in the water it was set down in");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void carryKeepsTheBlockWhenThePlaceIsTaken(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        open(() -> {
            done(helper, up(helper, player, AT));
            helper.setBlock(TO, Blocks.STONE);
            refused(helper, "carry_no_room", down(helper, player));
            helper.setBlock(TO, Blocks.AIR);
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, TO);
            refused(helper, "carry_in_the_way", down(helper, player));
            pig.discard();
            helper.assertTrue(ledger(helper).of(player.getUUID()).isPresent(), "still carried");
            done(helper, CarryActions.drop(player, helper.absolutePos(FLOOR), Direction.UP, 1));
        });
        helper.assertTrue(helper.getBlockState(TO).getValue(ChestBlock.FACING) == Direction.EAST, "turned once from north");
        helper.succeed();
    }

    /** An older job of the player that built this block there, in place of another one or of nothing. */
    private static BuildJob built(GameTestHelper helper, ServerPlayer player, BlockPos at, BlockState state, BlockState instead) {
        BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(at), UUID.randomUUID(), 1);
        job.recordPlaced((short) 0, (short) 0, (short) 0, state, true, BuildJob.Refund.NO_EXTRAS, instead, null);
        SchematicLibrary.get(helper.getLevel().getServer()).addJob(job);
        return job;
    }

    private static void undo(GameTestHelper helper, ServerPlayer player, BuildJob job) {
        SchematicLibrary library = SchematicLibrary.get(helper.getLevel().getServer());
        job.beginUndo();
        while (job.hasRefunds()) {
            BlockPos pos = job.lastRefundPos();
            if (!JobManager.removeOne(helper.getLevel(), player, library, job, null, pos, job.pollRefund(), true)) {
                break;
            }
        }
        library.removeJob(job);
    }

    /** A block that was carried there is the player's own, whatever a job once built in that place. */
    @GameTest(template = "test_empty")
    public static void undoLeavesABlockThatWasCarriedThere(GameTestHelper helper) {
        for (Block block : new Block[] {Blocks.BUDDING_AMETHYST, Blocks.CHEST, Blocks.STONE}) {
            for (BlockState instead : new BlockState[] {null, Blocks.DIRT.defaultBlockState()}) {
                ServerPlayer player = carrier(helper, PRICE);
                player.getInventory().add(new ItemStack(Items.DIRT));
                helper.setBlock(AT, block);
                BuildJob job = built(helper, player, TO, block.defaultBlockState(), instead);
                move(helper, player);
                undo(helper, player, job);
                helper.assertBlockPresent(block, TO);
                helper.assertTrue(player.getInventory().countItem(block.asItem()) == 0, "undo gave a second " + block);
                noItems(helper);
            }
        }
        helper.succeed();
    }

    /** The job's block went away with the wright, so there is nothing left for the job to take back or pay out. */
    @GameTest(template = "test_empty")
    public static void undoBringsNoCopyOfABlockThatWasCarriedAway(GameTestHelper helper) {
        for (Block block : new Block[] {Blocks.BUDDING_AMETHYST, Blocks.CHEST, Blocks.STONE}) {
            for (boolean another : new boolean[] {false, true}) {
                ServerPlayer player = carrier(helper, PRICE);
                player.getInventory().add(new ItemStack(Items.DIRT));
                helper.setBlock(AT, block);
                BuildJob job = built(helper, player, AT, block.defaultBlockState(), Blocks.DIRT.defaultBlockState());
                move(helper, player);
                if (another) {
                    helper.setBlock(AT, block);
                }
                undo(helper, player, job);
                helper.assertBlockPresent(another ? block : Blocks.AIR, AT);
                helper.assertBlockPresent(block, TO);
                helper.assertTrue(player.getInventory().countItem(block.asItem()) == 0, "undo gave a second " + block);
                noItems(helper);
            }
        }
        helper.succeed();
    }

    /** Only that one place is taken out of the job: the rest of it can still be undone. */
    @GameTest(template = "test_empty")
    public static void undoStillTakesTheRestOfTheJob(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        helper.setBlock(AT.above(), Blocks.STONE);
        BuildJob job = built(helper, player, AT, Blocks.CHEST.defaultBlockState(), null);
        job.recordPlaced((short) 0, (short) 1, (short) 0, Blocks.STONE.defaultBlockState(), true);
        move(helper, player);
        undo(helper, player, job);
        helper.assertBlockPresent(Blocks.AIR, AT.above());
        helper.assertBlockPresent(Blocks.CHEST, TO);
        helper.succeed();
    }

    /** What the chunk says goes with it, and a disk write ends the memory of it. Ticks are not timed here, so a slow disk takes thousands. */
    @GameTest(template = "test_empty", timeoutTicks = 100000)
    public static void carryForgetsTheBlockOnceItIsOnTheDisk(GameTestHelper helper) {
        ServerPlayer player = carrier(helper, PRICE);
        helper.setBlock(AT, Blocks.CHEST);
        move(helper, player);
        helper.assertTrue(ledger(helper).entries().stream().anyMatch(entry -> entry.owner().equals(player.getUUID())), "remembered until it is on the disk");
        helper.getLevel().getChunkSource().save(true);
        helper.succeedWhen(() -> {
            helper.assertTrue(ledger(helper).entries().stream().noneMatch(entry -> entry.owner().equals(player.getUUID())), "still remembered");
        });
    }
}
