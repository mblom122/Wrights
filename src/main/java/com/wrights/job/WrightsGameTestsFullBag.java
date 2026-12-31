package com.wrights.job;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.HangarOps;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.ModuleStore;
import com.wrights.drone.PlacedPortManage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightportPlaces;
import com.wrights.energy.PortGenerators;
import com.wrights.item.PortUpgrades;
import com.wrights.item.BlueprintFolderItem;
import com.wrights.item.BlueprintFolders;
import com.wrights.item.BlueprintItem;
import com.wrights.item.BlueprintSlips;
import com.wrights.item.ModItems;
import com.wrights.item.PortItems;
import com.wrights.item.WrightItem;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.StorageNets;
import com.wrights.menu.PersonalHangarMenu;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.platform.Entities;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** In Creative the game empties a stack that finds no room in the bag. Nothing of ours may be lost that way. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsFullBag {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    /** Where the worn-like port lies: in the bag. */
    private static final int PORT = 8;
    private static final int FREE = 30;

    private WrightsGameTestsFullBag() {
    }

    private interface Check {
        void run(ServerPlayer player, int free);
    }

    /** With no room at all and with one free slot, in Creative and in Survival. */
    private static void bags(GameTestHelper helper, Check check) {
        online(helper, player -> {
            for (GameType mode : List.of(GameType.CREATIVE, GameType.SURVIVAL)) {
                for (int free = 0; free < 2; free++) {
                    player.getInventory().clearContent();
                    player.setGameMode(mode);
                    var at = helper.absoluteVec(AT.getCenter());
                    Entities.put(player, at.x, at.y, at.z);
                    ground(player, stack -> true).forEach(ItemEntity::discard);
                    check.run(player, free);
                }
            }
            player.getInventory().clearContent();
            ground(player, stack -> true).forEach(ItemEntity::discard);
        });
    }

    /** Dirt in every slot that is empty, but for {@code free} of them. */
    private static void fill(ServerPlayer player, int free) {
        for (int slot = 0; slot < Players.items(player.getInventory()).size(); slot++) {
            if (player.getInventory().getItem(slot).isEmpty() && (free == 0 || slot != FREE)) {
                player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
            }
        }
    }

    private static List<ItemEntity> ground(ServerPlayer player, Predicate<ItemStack> kind) {
        return player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2), each -> kind.test(each.getItem()));
    }

    private static int bag(ServerPlayer player, Predicate<ItemStack> kind) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            count += kind.test(player.getInventory().getItem(slot)) ? player.getInventory().getItem(slot).getCount() : 0;
        }
        return count;
    }

    private static int dropped(ServerPlayer player, Predicate<ItemStack> kind) {
        return ground(player, kind).stream().mapToInt(each -> each.getItem().getCount()).sum();
    }

    private static String where(ServerPlayer player, int free) {
        return (player.getAbilities().instabuild ? "Creative" : "Survival") + ", " + free + " free: ";
    }

    // ------------------------------------------------------------------ wrights out of a port

    private static Swarm two() {
        ItemStack wright = WrightItem.tierStack(1);
        WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_1.get())).write(wright);
        return Swarm.EMPTY.addWright(wright.copy(), null).addWright(wright.copy(), null).withName(0, "Ann").withName(1, "Bob");
    }

    /** Two wrights in a port in the bag, and how many are left in it: those with room came out, the others stay. */
    private static void takes(GameTestHelper helper, int most, boolean allOrNone, Consumer<ServerPlayer> take) {
        bags(helper, (player, free) -> {
            ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(port, two());
            player.getInventory().setItem(PORT, port);
            fill(player, free);
            take.accept(player);
            Predicate<ItemStack> wright = stack -> stack.getItem() instanceof WrightItem && WrightModules.of(stack).has(ModuleSlot.MINING)
                    && (stack.getHoverName().getString().contains("Ann") || stack.getHoverName().getString().contains("Bob"));
            int out = bag(player, wright);
            int left = Swarm.from(player.getInventory().getItem(PORT)).units().size();
            int expected = allOrNone && free < most ? 0 : Math.min(free, most);
            helper.assertTrue(out == expected && left == 2 - expected && dropped(player, wright) == 0,
                    where(player, free) + out + " wrights with name and module in the bag, " + left + " in the port, " + dropped(player, wright) + " on the ground");
        });
    }

    @GameTest(template = "test_empty")
    public static void aWrightWithNoRoomStaysInThePort(GameTestHelper helper) {
        takes(helper, 1, true, player -> HangarOps.editPort(player, WrightportPlaces.MAIN, PORT, HangarOps.TAKE, 0));
    }

    @GameTest(template = "test_empty")
    public static void takeAllTakesWhatThereIsRoomFor(GameTestHelper helper) {
        takes(helper, 2, false, player -> HangarOps.editPort(player, WrightportPlaces.MAIN, PORT, HangarOps.EXTRACT, HangarOps.ALL));
    }

    @GameTest(template = "test_empty")
    public static void takeMarkedTakesAllOrNone(GameTestHelper helper) {
        takes(helper, 2, true, player -> HangarOps.batchPort(player, WrightportPlaces.MAIN, PORT, HangarOps.TAKE_MARKED, 0, new int[] {0, 1}));
    }

    @GameTest(template = "test_empty")
    public static void aWrightWithNoRoomStaysInAPlacedPort(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            var port = port(helper, player);
            port.setSwarm(two());
            fill(player, free);
            PlacedPortManage.edit(player, Ids.of(helper.getLevel().dimension()).toString(), port.getBlockPos(), HangarOps.EXTRACT, HangarOps.ALL);
            int out = bag(player, stack -> stack.getItem() instanceof WrightItem);
            helper.assertTrue(out == free && port.swarm().units().size() == 2 - free, where(player, free) + out + " in the bag, " + port.swarm().units().size() + " in the port");
        });
    }

    // ------------------------------------------------------------------ out of the slots of a port

    private static void shiftClick(GameTestHelper helper, int slot, ItemStack fitted) {
        bags(helper, (player, free) -> {
            ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            var items = PortItems.read(port);
            items.set(slot, fitted.copy());
            PortItems.write(port, items);
            player.getInventory().setItem(PORT, port);
            fill(player, free);
            player.containerMenu = new PersonalHangarMenu(1, player.getInventory(), WrightportPlaces.MAIN, PORT);
            PortItems.click(player, WrightportPlaces.MAIN, PORT, slot, 0, true);
            player.containerMenu = player.inventoryMenu;
            Predicate<ItemStack> kind = stack -> stack.is(fitted.getItem());
            int left = PortItems.read(player.getInventory().getItem(PORT)).get(slot).getCount();
            int out = fitted.getCount() - left;
            helper.assertTrue(out > 0 && bag(player, kind) == (free == 0 ? 0 : out) && dropped(player, kind) == (free == 0 ? out : 0),
                    where(player, free) + out + " came out, " + bag(player, kind) + " in the bag, " + dropped(player, kind) + " on the ground");
        });
    }

    @GameTest(template = "test_empty")
    public static void aPortModuleWithNoRoomFallsAtTheFeet(GameTestHelper helper) {
        shiftClick(helper, 0, new ItemStack(ModItems.FUEL_MODULE.get()));
    }

    @GameTest(template = "test_empty")
    public static void portFuelWithNoRoomFallsAtTheFeet(GameTestHelper helper) {
        shiftClick(helper, PortItems.FUEL, new ItemStack(Items.COAL, 20));
    }

    @GameTest(template = "test_empty")
    public static void portUpgradesWithNoRoomFallAtTheFeet(GameTestHelper helper) {
        shiftClick(helper, PortItems.UPGRADES + PortUpgrades.Kind.ENERGY.ordinal(), new ItemStack(ModItems.ENERGY_UPGRADE.get(), 4));
    }

    // ------------------------------------------------------------------ blueprints on paper

    @GameTest(template = "test_empty")
    public static void aWrittenBlueprintWithNoRoomFallsAtTheFeet(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            var library = SchematicLibrary.get(player.level().getServer());
            BlockPos at = helper.absolutePos(AT);
            Schematic schematic = new Schematic(UUID.randomUUID(), "Bag " + UUID.randomUUID().toString().substring(0, 8), 1, 1, 1,
                    List.of(new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false)), at, at, Ids.of(helper.getLevel().dimension()).toString());
            library.putSchematic(schematic);
            player.getInventory().setItem(0, new ItemStack(ModItems.BLUEPRINT.get(), 5));
            fill(player, free);
            BlueprintSlips.write(player, 0, schematic.id());
            library.removeSchematic(schematic.id());
            written(helper, player, free, stack -> stack.getItem() instanceof BlueprintItem && BlueprintItem.hasData(stack));
        });
    }

    @GameTest(template = "test_empty")
    public static void aWrittenFolderWithNoRoomFallsAtTheFeet(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            var shelf = SchematicLibrary.get(player.level().getServer()).shelf();
            UUID folder = UUID.randomUUID();
            shelf.createFolder(folder, null, "Bag " + folder.toString().substring(0, 8), Map.of());
            player.getInventory().setItem(0, new ItemStack(ModItems.BLUEPRINT_FOLDER.get(), 5));
            fill(player, free);
            BlueprintFolders.write(player, 0, folder);
            shelf.deleteFolder(folder, Map.of());
            written(helper, player, free, stack -> stack.getItem() instanceof BlueprintFolderItem && BlueprintFolderItem.hasData(stack));
        });
    }

    private static void written(GameTestHelper helper, ServerPlayer player, int free, Predicate<ItemStack> written) {
        helper.assertTrue(player.getInventory().getItem(0).getCount() == 4 && bag(player, written) == free && dropped(player, written) == 1 - free,
                where(player, free) + player.getInventory().getItem(0).getCount() + " blank, " + bag(player, written) + " written in the bag, " + dropped(player, written) + " on the ground");
    }

    // ------------------------------------------------------------------ jobs

    private static BuildJob job(GameTestHelper helper, ServerPlayer player) {
        return BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(AT), UUID.randomUUID(), 1);
    }

    @GameTest(template = "test_empty")
    public static void whatAnUndoPaysBackFallsAtTheFeet(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            fill(player, free);
            JobSupply.giveBack(helper.getLevel(), player, job(helper, player), null, Items.STONE);
            Predicate<ItemStack> kind = stack -> stack.is(Items.STONE);
            helper.assertTrue(bag(player, kind) == free && dropped(player, kind) == 1 - free,
                    where(player, free) + bag(player, kind) + " in the bag, " + dropped(player, kind) + " on the ground");
        });
    }

    @GameTest(template = "test_empty")
    public static void shardsWithNoRoomStayWithTheJob(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            fill(player, free);
            BuildJob job = job(helper, player);
            HarvestJobs.store(helper.getLevel(), player, job, null, List.of(new ItemStack(Items.AMETHYST_SHARD, 40), new ItemStack(Items.AMETHYST_SHARD, 40)));
            Predicate<ItemStack> kind = stack -> stack.is(Items.AMETHYST_SHARD);
            int held = job.harvestHeld().stream().mapToInt(ItemStack::getCount).sum();
            helper.assertTrue(bag(player, kind) == 64 * free && held == 80 - 64 * free && dropped(player, kind) == 0,
                    where(player, free) + bag(player, kind) + " in the bag, " + held + " with the job, " + dropped(player, kind) + " on the ground");
        });
    }

    // ------------------------------------------------------------------ the empty bucket of a fuel that comes in stacks

    @GameTest(template = "test_empty")
    public static void theEmptyBucketFallsAtTheFeet(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            ItemStack lava = new ItemStack(Items.LAVA_BUCKET);
            lava.set(DataComponents.MAX_STACK_SIZE, 16);
            lava.setCount(3);
            var items = PortItems.read(port);
            items.set(0, new ItemStack(ModItems.FUEL_MODULE.get()));
            items.set(PortItems.FUEL, lava);
            PortItems.write(port, items);
            player.getInventory().setItem(PORT, port);
            fill(player, free);
            for (int i = 0; i < 40; i++) {
                player.tickCount++;
                PortGenerators.onPlayerTick(new PlayerTickEvent.Post(player));
            }
            int burned = 3 - PortItems.read(player.getInventory().getItem(PORT)).get(PortItems.FUEL).getCount();
            Predicate<ItemStack> kind = stack -> stack.is(Items.BUCKET);
            helper.assertTrue(burned > 0 && bag(player, kind) == burned * free && dropped(player, kind) == burned * (1 - free),
                    where(player, free) + burned + " burned, " + bag(player, kind) + " buckets in the bag, " + dropped(player, kind) + " on the ground");
        });
    }

    // ------------------------------------------------------------------ a module out of a tagged chest

    /** The port has no chest bound, only one with a tag. With a full bag the old module goes where the new one came from. */
    @GameTest(template = "test_empty")
    public static void aModuleSwapsWithATaggedChest(GameTestHelper helper) {
        bags(helper, (player, free) -> {
            BlockPos at = helper.absolutePos(new BlockPos(2, 1, 0));
            helper.getLevel().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            Container chest = (Container) helper.getLevel().getBlockEntity(at);
            ItemStack old = new ItemStack(ModItems.FORTUNE_MODULE_1.get());
            ItemStack better = new ItemStack(ModItems.FORTUNE_MODULE_3.get());
            chest.setItem(4, better.copyWithCount(2));
            var port = port(helper, player);
            ItemStack wright = WrightItem.tierStack(1);
            WrightModules.NONE.with(ModuleSlot.MINING, old.copy()).write(wright);
            port.setSwarm(Swarm.EMPTY.addWright(wright, null));
            player.getInventory().setItem(0, new ItemStack(ModItems.CONTROLLER.get()));
            var tagged = StorageNets.tag(player, helper.getLevel(), at, ChestRole.STORAGE, ChestFilter.any());
            helper.assertTrue(tagged.ok(), "Not tagged: " + tagged.outcome());
            fill(player, free);
            Hangar home = home(helper, player, port);
            UUID unit = port.swarm().units().getFirst().id();
            boolean put = ModuleStore.put(player, home, unit, ModuleSlot.MINING, better);
            Predicate<ItemStack> kind = stack -> stack.is(old.getItem());
            boolean in = WrightModules.of(port.swarm().units().getFirst()).in(ModuleSlot.MINING).is(better.getItem());
            helper.assertTrue(put && in && chest.countItem(better.getItem()) == 1 && bag(player, kind) == free && chest.countItem(old.getItem()) == 1 - free,
                    where(player, free) + "put " + put + ", old ones in the bag " + bag(player, kind) + " and in the chest " + chest.countItem(old.getItem()));
            // No room there either: nothing happens.
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            chest.setItem(4, old.copyWithCount(2));
            fill(player, 0);
            boolean again = ModuleStore.put(player, home, unit, ModuleSlot.MINING, old);
            if (free == 0) {
                helper.assertTrue(!again && WrightModules.of(port.swarm().units().getFirst()).in(ModuleSlot.MINING).is(better.getItem()) && chest.countItem(old.getItem()) == 2,
                        where(player, free) + "swapped with no room");
            }
            StorageNets.untag(player, helper.getLevel(), at, true);
        });
    }
}
