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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.MineLaunch;
import com.wrights.blueprint.MirrorLaunch;
import com.wrights.blueprint.OreScan;
import com.wrights.item.ControllerModules;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.BlockFilters;
import com.wrights.util.KeptBlocks;

/** No job removes a block that holds something, or one that can never be moved. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsKept {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private WrightsGameTestsKept() {
    }

    /** High over the test's floor, with a player whose jobs are done at once. */
    private static final class Site {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos at;

        Site(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            at = helper.absolutePos(new BlockPos(0, 40, 0));
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Keeper"));
            player.setGameMode(GameType.CREATIVE);
            player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 1.5);
            player.getInventory().items.set(player.getInventory().selected, new ItemStack(ModItems.CONTROLLER.get()));
            BlueprintSessions.get(player).setInstantJobs(true);
        }

        void set(int x, Block block) {
            level.setBlockAndUpdate(at.east(x), block.defaultBlockState());
        }

        boolean is(int x, Block block) {
            return level.getBlockState(at.east(x)).is(block);
        }

        Container container(int x) {
            return (Container) level.getBlockEntity(at.east(x));
        }

        void chest(int x) {
            set(x, Blocks.CHEST);
            container(x).setItem(3, new ItemStack(Items.DIAMOND, 5));
        }

        void sign(int x) {
            set(x, Blocks.OAK_SIGN);
            SignBlockEntity sign = (SignBlockEntity) level.getBlockEntity(at.east(x));
            sign.setText(sign.getFrontText().setMessage(0, Component.literal("Home")), true);
        }

        void port(int x, int energy) {
            set(x, ModBlocks.WRIGHTPORT.get());
            ((WrightportBlockEntity) level.getBlockEntity(at.east(x))).energyStorage().loadAmount(energy);
        }

        void loot(int x) {
            set(x, Blocks.BARREL);
            ((RandomizableContainerBlockEntity) level.getBlockEntity(at.east(x))).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 7L);
        }

        /** Stone, then six blocks that stay, then stone: a full and an empty container, a spawner, special blocks and a sign. */
        void row() {
            set(0, Blocks.STONE);
            chest(1);
            set(2, Blocks.SPAWNER);
            set(3, Blocks.BUDDING_AMETHYST);
            set(4, Blocks.FURNACE);
            set(5, Blocks.REINFORCED_DEEPSLATE);
            sign(6);
            set(7, Blocks.STONE);
        }

        void rowStands() {
            check(container(1) != null && container(1).countItem(Items.DIAMOND) == 5, "The chest or its diamonds are gone");
            check(is(2, Blocks.SPAWNER), "The spawner is gone");
            check(is(3, Blocks.BUDDING_AMETHYST), "The budding amethyst is gone");
            check(is(4, Blocks.FURNACE), "The furnace is gone");
            check(is(5, Blocks.REINFORCED_DEEPSLATE), "The reinforced deepslate is gone");
            check(is(6, Blocks.OAK_SIGN), "The sign is gone");
            check(level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(12)).isEmpty(), "Something fell out");
        }

        BuildJob work() {
            SchematicLibrary library = SchematicLibrary.get(level.getServer());
            BuildJob job = library.jobsFor(player.getUUID()).stream().filter(each -> !each.finished()).findFirst().orElse(null);
            check(job != null, "No job started");
            CellPlacement.placeAll(level, player, library, job, library.schematic(job.schematicId()).orElseThrow());
            return job;
        }

        /** A build of its own over that block, with both options on. */
        BuildJob build(int x, BlockState state, CompoundTag nbt, boolean blocks, boolean data) {
            BlockPos pos = at.east(x);
            BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), level.dimension(), pos, UUID.randomUUID(), 1);
            job.setPasteOptions(false, blocks, blocks, data);
            place(job, x, state, nbt);
            return job;
        }

        void place(BuildJob job, int x, BlockState state, CompoundTag nbt) {
            CellPlacement.placeOne(level, player, job, at.east(x), new Schematic.Entry((short) 0, (short) 0, (short) 0, state, false, nbt, nbt != null), true);
        }

        void undo(BuildJob job, int x) {
            check(job.beginUndo(), "Nothing to undo");
            JobManager.removeOne(level, player, SchematicLibrary.get(level.getServer()), job, null, at.east(x), job.pollRefund(), true);
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }
    }

    private static void quarry(GameTestHelper helper, int style, boolean voiding) {
        Site site = new Site(helper);
        site.row();
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(7), style, voiding ? com.wrights.dig.DigMode.VOID : com.wrights.dig.DigMode.KEEP, 0, false));
        BuildJob job = site.work();
        site.rowStands();
        site.check(site.is(0, Blocks.AIR) && site.is(7, Blocks.AIR), "The stone was not dug");
        site.check(job.left() == 6, "Left " + job.left());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aQuarryLeavesThem(GameTestHelper helper) {
        quarry(helper, BlueprintPayloads.MineArea.QUARRY, false);
    }

    @GameTest(template = "test_empty")
    public static void aQuarryThatVoidsLeavesThem(GameTestHelper helper) {
        quarry(helper, BlueprintPayloads.MineArea.QUARRY, true);
    }

    @GameTest(template = "test_empty")
    public static void aTunnelLeavesThem(GameTestHelper helper) {
        quarry(helper, BlueprintPayloads.MineArea.DIG, true);
    }

    /** What a sign with words hangs on stays, or the sign would fall. A torch and an empty sign hold nothing up. */
    @GameTest(template = "test_empty")
    public static void whatASignHangsOnStays(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int x = 0; x < 5; x++) {
            set(site, x, 0, Blocks.STONE.defaultBlockState());
        }
        set(site, 0, 1, Blocks.OAK_SIGN.defaultBlockState());
        SignBlockEntity sign = (SignBlockEntity) site.level.getBlockEntity(site.at.above());
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("Home")), true);
        set(site, 1, 1, Blocks.TORCH.defaultBlockState());
        set(site, 2, 1, Blocks.OAK_SIGN.defaultBlockState());
        // A chest stands without the block under it.
        set(site, 3, 1, Blocks.CHEST.defaultBlockState());
        ((Container) site.level.getBlockEntity(site.at.offset(3, 1, 0))).setItem(0, new ItemStack(Items.DIAMOND));
        set(site, 5, 0, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(net.minecraft.world.level.block.WallSignBlock.FACING, net.minecraft.core.Direction.EAST));
        sign = (SignBlockEntity) site.level.getBlockEntity(site.at.east(5));
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("Mine")), true);
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(4), BlueprintPayloads.MineArea.QUARRY, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        site.check(site.is(0, Blocks.STONE) && site.level.getBlockState(site.at.above()).is(Blocks.OAK_SIGN), "The sign fell");
        site.check(site.is(4, Blocks.STONE) && site.is(5, Blocks.OAK_WALL_SIGN), "The sign on the wall fell");
        site.check(site.is(1, Blocks.AIR) && site.is(2, Blocks.AIR) && site.is(3, Blocks.AIR), "A torch, an empty sign or a chest kept its block");
        site.check(job.left() == 2, "Left " + job.left());
        helper.succeed();
    }

    private static void set(Site site, int x, int y, BlockState state) {
        site.level.setBlockAndUpdate(site.at.offset(x, y, 0), state);
    }

    @GameTest(template = "test_empty")
    public static void stairsLeaveThem(GameTestHelper helper) {
        Site site = new Site(helper);
        site.player.moveTo(site.at.getX() - 0.5, site.at.getY(), site.at.getZ() + 0.5);
        for (int x = 0; x < 4; x++) {
            for (int y = -4; y < 4; y++) {
                level(site, x, y, Blocks.STONE);
            }
        }
        level(site, 0, 1, Blocks.BUDDING_AMETHYST);
        level(site, 1, 0, Blocks.CHEST);
        MineLaunch.stairs(site.player, new BlueprintPayloads.MineStairs(site.at.west(), 1, 0, 1, 3, 3, false, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        site.check(site.level.getBlockState(site.at.above()).is(Blocks.BUDDING_AMETHYST), "The budding amethyst is gone");
        site.check(site.is(1, Blocks.CHEST), "The chest is gone");
        site.check(job.placed() > 0 && job.left() == 2, "Dug " + job.placed() + ", left " + job.left());
        helper.succeed();
    }

    private static void level(Site site, int x, int y, Block block) {
        site.level.setBlockAndUpdate(site.at.offset(x, y, 0), block.defaultBlockState());
    }

    @GameTest(template = "test_empty")
    public static void theWayToAnOreLeavesThem(GameTestHelper helper) {
        Site site = new Site(helper);
        site.player.moveTo(site.at.getX() - 0.5, site.at.getY(), site.at.getZ() + 0.5);
        for (int x = 0; x < 6; x++) {
            for (int y = 0; y < 3; y++) {
                level(site, x, y, x == 2 ? Blocks.BUDDING_AMETHYST : x == 3 ? Blocks.CHEST : Blocks.STONE);
            }
        }
        site.set(6, Blocks.DIAMOND_ORE);
        OreScan.scan(site.player);
        MineLaunch.ores(site.player, new BlueprintPayloads.MineOres(new long[] {site.at.east(6).asLong()}, true, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        site.check(!site.is(6, Blocks.DIAMOND_ORE), "The ore was not dug");
        site.check(!site.is(1, Blocks.STONE), "No tunnel was dug");
        for (int y = 0; y < 3; y++) {
            site.check(site.level.getBlockState(site.at.offset(2, y, 0)).is(Blocks.BUDDING_AMETHYST), "Budding amethyst is gone");
            site.check(site.level.getBlockState(site.at.offset(3, y, 0)).is(Blocks.CHEST), "A chest is gone");
        }
        site.check(job.left() >= 4, "Left " + job.left());
        helper.succeed();
    }

    /** A Scanning Module from an older world comes out of its controller, and gives back all it was made of, whatever is in the way. */
    @GameTest(template = "test_empty")
    public static void anOldScanningModuleGivesItsMaterialsBack(GameTestHelper helper) {
        Site site = new Site(helper);
        site.player.setGameMode(GameType.SURVIVAL);
        var module = ModItems.SCANNING_MODULE.get();
        var controller = new ItemStack(ModItems.CONTROLLER.get());
        ControllerModules.fit(controller, new ItemStack(module));
        var inventory = site.player.getInventory();
        for (boolean full : new boolean[] {false, true}) {
            for (int modules = 1; modules <= 2; modules++) {
                for (int i = 0; i < inventory.items.size(); i++) {
                    inventory.items.set(i, full ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
                }
                var stack = modules == 1 ? ControllerModules.takeLast(controller.copy()) : new ItemStack(module, modules);
                site.check(stack.is(module), "The module did not come out");
                inventory.items.set(inventory.selected, stack);
                var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
                site.player.gameMode.useItem(site.player, site.level, site.player.getItemInHand(hand), hand);
                var dropped = site.level.getEntitiesOfClass(ItemEntity.class, new AABB(site.player.blockPosition()).inflate(4));
                site.check(inventory.countItem(module) == modules - 1, "Modules left: " + inventory.countItem(module));
                for (ItemStack each : com.wrights.item.ControllerModuleItem.materials()) {
                    int count = inventory.countItem(each.getItem())
                            + dropped.stream().filter(item -> item.getItem().is(each.getItem())).mapToInt(item -> item.getItem().getCount()).sum();
                    site.check(count == each.getCount(), each + ": got " + count + ", full " + full);
                }
                dropped.forEach(ItemEntity::discard);
            }
        }
        helper.succeed();
    }

    /** With research on, Scanning is all that a scan asks for. */
    @GameTest(template = "test_empty")
    public static void scanningAsksOnlyForItsResearch(GameTestHelper helper) {
        Site site = new Site(helper);
        site.player.setGameMode(GameType.SURVIVAL);
        site.set(3, Blocks.DIAMOND_ORE);
        var ledger = com.wrights.research.ResearchLedger.get(site.level.getServer());
        ledger.finish(site.player.getUUID(), com.wrights.research.ResearchNode.MINING);
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        com.wrights.energy.PortEnergy.writeItem(port, com.wrights.energy.PortEnergy.itemCapacity(port));
        site.player.getInventory().items.set(9, port);
        int before = com.wrights.energy.PortEnergy.itemStored(port);
        OreScan.scan(site.player);
        site.check(OreScan.live(site.player, site.level).isEmpty() && com.wrights.energy.PortEnergy.itemStored(port) == before, "It scanned without the research");
        ledger.finish(site.player.getUUID(), com.wrights.research.ResearchNode.SCANNING);
        OreScan.scan(site.player);
        site.check(OreScan.live(site.player, site.level).contains(site.at.east(3)), "The ore was not found");
        site.check(before - com.wrights.energy.PortEnergy.itemStored(port) == com.wrights.WrightsConfig.scanEnergy(), "The scan did not cost what it should");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void mirrorMiningLeavesTheOtherChest(GameTestHelper helper) {
        Site site = new Site(helper);
        site.chest(4);
        site.player.moveTo(site.at.getX() + 2.5, site.at.getY(), site.at.getZ() + 1.5);
        site.set(3, Blocks.BUDDING_AMETHYST);
        for (Block block : List.of(Blocks.CHEST, Blocks.BUDDING_AMETHYST)) {
            int x = block == Blocks.CHEST ? 0 : 1;
            // The plane is between the two, so 0 and 4 are each other's copy, and 1 and 3.
            MirrorLaunch.mine(site.player, new BlueprintPayloads.MirrorMine(site.at.east(x), Block.getId(block.defaultBlockState()), site.at.east(2),
                    Direction.EAST.get3DDataValue(), 0, 1, false, true, false));
            for (BuildJob job : new ArrayList<>(SchematicLibrary.get(site.level.getServer()).jobsFor(site.player.getUUID()))) {
                if (!job.finished()) {
                    site.work();
                }
            }
        }
        site.check(site.is(4, Blocks.CHEST) && site.container(4).countItem(Items.DIAMOND) == 5, "The mirrored chest was emptied");
        site.check(site.is(3, Blocks.BUDDING_AMETHYST), "The mirrored budding amethyst is gone");
        helper.succeed();
    }

    /** Both options on: what holds something stays and is counted, and an empty chest goes. */
    @GameTest(template = "test_empty")
    public static void aBlueprintReplacesOnlyWhatIsEmpty(GameTestHelper helper) {
        Site site = new Site(helper);
        site.chest(0);
        site.sign(1);
        site.port(2, 500);
        site.set(3, Blocks.SPAWNER);
        site.set(4, Blocks.BUDDING_AMETHYST);
        site.loot(5);
        site.set(6, Blocks.CAMPFIRE);
        ((net.minecraft.world.level.block.entity.CampfireBlockEntity) site.level.getBlockEntity(site.at.east(6))).placeFood(site.player, new ItemStack(Items.BEEF), 100);
        List<Block> kept = List.of(Blocks.CHEST, Blocks.OAK_SIGN, ModBlocks.WRIGHTPORT.get(), Blocks.SPAWNER, Blocks.BUDDING_AMETHYST, Blocks.BARREL, Blocks.CAMPFIRE);
        for (int x = 0; x < kept.size(); x++) {
            BuildJob job = site.build(x, STONE, null, true, true);
            site.check(site.is(x, kept.get(x)), kept.get(x) + " was replaced");
            site.check(job.left() == 1 && job.skipped() == 1, kept.get(x) + ": left " + job.left() + ", skipped " + job.skipped());
        }
        site.check(site.container(0).countItem(Items.DIAMOND) == 5, "The chest was emptied");
        site.check(((RandomizableContainerBlockEntity) site.level.getBlockEntity(site.at.east(5))).getLootTable() != null, "Looking opened the loot");
        for (Block block : List.of(Blocks.CHEST, Blocks.FURNACE, Blocks.OAK_SIGN, Blocks.DIRT)) {
            site.set(7, block);
            BuildJob job = site.build(7, STONE, null, true, true);
            site.check(site.is(7, Blocks.STONE) && job.left() == 0, "An empty " + block + " was not replaced");
        }
        site.set(7, Blocks.CHEST);
        site.build(7, STONE, null, true, false);
        site.check(site.is(7, Blocks.CHEST), "The chest needs its own option");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aShapeLeavesThem(GameTestHelper helper) {
        Site site = new Site(helper);
        site.chest(0);
        site.set(1, Blocks.CHEST);
        site.set(2, Blocks.BUDDING_AMETHYST);
        site.set(3, Blocks.DIRT);
        for (int x = 0; x < 4; x++) {
            BlockPos pos = site.at.east(x);
            BuildJob job = BuildJob.shape(site.player.getUUID(), UUID.randomUUID(), site.level.dimension(), pos, pos);
            job.setPasteOptions(false, true, true, false, false, false, false);
            site.place(job, x, STONE, null);
            site.check(job.left() == (x < 3 ? 1 : 0), "Block " + x + " left " + job.left());
        }
        site.check(site.is(0, Blocks.CHEST) && site.container(0).countItem(Items.DIAMOND) == 5 && site.is(1, Blocks.CHEST), "A chest is gone");
        site.check(site.is(2, Blocks.BUDDING_AMETHYST) && site.is(3, Blocks.STONE), "The wrong block was replaced");
        helper.succeed();
    }

    /** Copy, blueprints, Mirror, Swap and shapes all ask these, and a blueprint from before is stopped where it is placed. */
    @GameTest(template = "test_empty")
    public static void specialBlocksAreNeverCopiedOrPlaced(GameTestHelper helper) {
        Site site = new Site(helper);
        for (Block block : List.of(Blocks.BUDDING_AMETHYST, Blocks.REINFORCED_DEEPSLATE, Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.SUSPICIOUS_SAND, Blocks.FROGSPAWN)) {
            BlockState state = block.defaultBlockState();
            site.check(state.is(KeptBlocks.NEVER_DIG), block + " is not in the tag");
            site.check(!BlockFilters.canCopy(site.level, site.at, state, true, true), block + " can be copied");
            site.check(!BlockFilters.canStore(state) && !BlockFilters.canEdit(state) && !BlockFilters.canShapeMaterial(state), block + " can be picked");
            site.check(!BlockFilters.canExchange(site.level, site.at, state), block + " can be swapped");
            BuildJob job = site.build(0, state, null, true, true);
            site.check(site.is(0, Blocks.AIR) && job.skipped() == 1 && !job.hasRefunds(), block + " was placed");
        }
        for (Block block : List.of(Blocks.STONE, Blocks.GLASS, Blocks.ICE, Blocks.CHEST)) {
            site.check(BlockFilters.canCopy(site.level, site.at, block.defaultBlockState(), false, true), block + " can no longer be copied");
        }
        helper.succeed();
    }

    private static BuildJob reload(Site site, CompoundTag saved) {
        return BuildJob.load(saved, site.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), site.level.registryAccess());
    }

    private static CompoundTag filledChest(Site site) {
        site.chest(0);
        CompoundTag nbt = site.level.getBlockEntity(site.at).saveWithoutMetadata(site.level.registryAccess());
        site.container(0).clearContent();
        site.set(0, Blocks.AIR);
        return nbt;
    }

    @GameTest(template = "test_empty")
    public static void undoTakesACopiedChestThatIsAsItWas(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.build(0, Blocks.CHEST.defaultBlockState(), filledChest(site), true, true);
        site.check(site.container(0).countItem(Items.DIAMOND) == 5, "The copy has no diamonds");
        // The game was closed in between.
        job = reload(site, job.save(site.level.registryAccess()));
        site.undo(job, 0);
        site.check(site.is(0, Blocks.AIR) && job.left() == 0, "The untouched copy stayed");
        site.check(site.level.getEntitiesOfClass(ItemEntity.class, new AABB(site.at).inflate(3)).isEmpty(), "Its diamonds fell out");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void undoLeavesAChestSomeoneUsed(GameTestHelper helper) {
        Site site = new Site(helper);
        CompoundTag nbt = filledChest(site);
        for (int change = 0; change < 3; change++) {
            BuildJob job = site.build(0, Blocks.CHEST.defaultBlockState(), change == 2 ? null : nbt, true, true);
            Container chest = site.container(0);
            if (change == 0) {
                chest.setItem(4, chest.removeItemNoUpdate(3));
            } else if (change == 1) {
                chest.clearContent();
            } else {
                chest.setItem(0, new ItemStack(Items.DIRT));
            }
            site.undo(job, 0);
            site.check(site.is(0, Blocks.CHEST) && job.left() == 1 && job.skipped() == 1, "Change " + change + " was undone");
            chest.clearContent();
            site.set(0, Blocks.AIR);
        }
        BuildJob stone = site.build(0, STONE, null, true, true);
        site.undo(stone, 0);
        site.check(site.is(0, Blocks.AIR), "Stone was not undone");
        helper.succeed();
    }

    /** Undo data from before knows nothing about what was in the block. */
    @GameTest(template = "test_empty")
    public static void anOldUndoLeavesWhatHoldsSomething(GameTestHelper helper) {
        Site site = new Site(helper);
        CompoundTag nbt = filledChest(site);
        for (boolean full : new boolean[] {true, false}) {
            BuildJob job = site.build(0, Blocks.CHEST.defaultBlockState(), full ? nbt : null, true, true);
            CompoundTag saved = job.save(site.level.registryAccess());
            saved.getList("refunds", CompoundTag.TAG_COMPOUND).forEach(tag -> ((CompoundTag) tag).remove("data"));
            job = reload(site, saved);
            site.undo(job, 0);
            site.check(site.is(0, full ? Blocks.CHEST : Blocks.AIR), full ? "The full chest is gone" : "The empty chest stayed");
            if (full) {
                site.check(site.container(0).countItem(Items.DIAMOND) == 5, "The chest was emptied");
                site.container(0).clearContent();
                site.set(0, Blocks.AIR);
            }
        }
        helper.succeed();
    }
}
