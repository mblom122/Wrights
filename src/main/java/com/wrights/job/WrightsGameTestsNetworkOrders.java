package com.wrights.job;

import static com.wrights.job.WrightsGameTestsAssembler.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.PartSlot;
import com.wrights.item.ModItems;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.platform.Sockets;

/** AE2 and Refined Storage start work in an Advanced Assembler, and get what it made. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsNetworkOrders {
    private WrightsGameTestsNetworkOrders() {
    }

    private static Item plating() {
        return ModItems.PLATINGS.get(1).get();
    }

    private static Map<ItemStack, List<ItemStack>> patterns() {
        return Map.of(new ItemStack(plating(), 6), List.of(new ItemStack(Items.IRON_INGOT, 8)),
                new ItemStack(PartSlot.CHASSIS.item(2)), List.of(new ItemStack(plating(), 4), new ItemStack(Items.REDSTONE, 2)));
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void ae2HasKitsMade(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        kits(helper, DigitalLink.Kind.AE2, (level, pos) -> helper.assertTrue(WrightsGameTestsAe2Network.build(level, pos, patterns()), "No AE2 network"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void refinedStorageHasKitsMade(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        kits(helper, DigitalLink.Kind.RS, (level, pos) -> WrightsGameTestsRsNetwork.build(helper, pos, patterns()));
    }

    /**
     * Two kits, of which the network has only the iron and the redstone: two batches of plating and then two kits, each an
     * order of its own. What the assembler has lying is not touched, and a wright's kit is not mistaken for a part of the stock.
     */
    private static void kits(GameTestHelper helper, DigitalLink.Kind kind, BiConsumer<net.minecraft.server.level.ServerLevel, BlockPos> network) {
        var level = helper.getLevel();
        ServerPlayer player = login(helper);
        research(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(level, pos);
        BlockPos at = pos.above(2);
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, ModBlocks.ADVANCED_ASSEMBLER.get().defaultBlockState());
        var assembler = (AdvancedAssemblerBlockEntity) level.getBlockEntity(at);
        assembler.own(player.getUUID());
        charge(assembler, FULL);
        feed(helper, assembler, Items.IRON_INGOT, 5);
        feed(helper, assembler, Items.REDSTONE, 5);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        int[] most = {0};
        boolean[] mixed = {false};
        helper.runAfterDelay(60, () -> {
            into(player, link, new ItemStack(Items.IRON_INGOT, 20));
            into(player, link, new ItemStack(Items.REDSTONE, 10));
        });
        helper.runAfterDelay(70, () -> helper.assertTrue(DigitalNetworks.requestCraft(player, level, link, PartSlot.CHASSIS.item(2), 2), kind + " would not begin"));
        helper.onEachTick(() -> {
            if (assembler.isRemoved() || !assembler.mayUse(player)) {
                return;
            }
            most[0] = Math.max(most[0], assembler.orders().size());
            mixed[0] |= AdvancedAssemblerBlockEntity.count(assembler.supplies(), Items.IRON_INGOT) != 5 || AdvancedAssemblerBlockEntity.count(assembler.supplies(), Items.REDSTONE) != 5
                    || AdvancedAssemblerBlockEntity.count(assembler.supplies(), plating()) != 0 || stock(assembler, PartSlot.CHASSIS, 2) != 0;
            run(assembler, 4);
            // The player's pipe, from below the block to the network.
            IItemHandler below = assembler.pipes(Direction.DOWN);
            for (int slot = 0; slot < below.getSlots(); slot++) {
                ItemStack out = below.extractItem(slot, 64, false);
                if (!out.isEmpty()) {
                    into(player, link, out);
                }
            }
        });
        helper.runAfterDelay(500, () -> {
            Map<Item, Integer> held = new HashMap<>();
            for (Item item : List.of(PartSlot.CHASSIS.item(2), plating(), Items.IRON_INGOT, Items.REDSTONE)) {
                held.put(item, (int) DigitalNetworks.extract(player, level, link, item, 1000));
            }
            logout(player);
            helper.assertTrue(held.equals(Map.of(PartSlot.CHASSIS.item(2), 2, plating(), 4, Items.IRON_INGOT, 4, Items.REDSTONE, 6)),
                    kind + " has " + held + "; job " + assembler.job() + ", in line " + assembler.orders());
            helper.assertTrue(!mixed[0], "What came from " + kind + " was among the assembler's own things");
            helper.assertTrue(assembler.orders().isEmpty() && assembler.job() == null, "Something is left in line");
            helper.succeed();
        });
    }

    /** Only one whole batch of something researched is taken, half the queue at most, and asking does nothing. */
    @GameTest(template = "test_empty")
    public static void onlyWholeOrdersAreTaken(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            Map<Item, Integer> iron = Map.of(Items.IRON_INGOT, 8);
            helper.assertTrue(assembler.bring(iron, made -> true, true) && assembler.orders().isEmpty(), "Asking did something");
            helper.assertFalse(assembler.bring(Map.of(Items.IRON_INGOT, 7), made -> true, false), "It took too little");
            helper.assertFalse(assembler.bring(Map.of(Items.IRON_INGOT, 8, Items.DIRT, 1), made -> true, false), "It took dirt");
            helper.assertFalse(assembler.bring(iron, made -> made.is(Items.DIAMOND), false), "It took a pattern for something else");
            int taken = 0;
            while (assembler.bring(iron, made -> true, false)) {
                taken++;
            }
            helper.assertTrue(taken == AssemblyQueue.NETWORK_MAX, "It took " + taken);
            helper.assertTrue(assembler.order(1, 1) == 1, "No room for the player");
            for (AssemblerRecipe each : AssemblerRecipe.all(helper.getLevel())) {
                var fresh = assembler(helper, player);
                helper.assertTrue(fresh.bring(each.needs(), made -> made.is(each.makes().getItem()), false) && fresh.orders().getFirst().component() == each, "Not taken: " + each);
            }
            var stranger = assembler(helper, null);
            stranger.own(UUID.randomUUID());
            helper.assertFalse(stranger.bring(iron, made -> true, false), "It took what is not researched");
        });
    }

    /** The finished platings wait for the network, though a component in line could use them; a cancelled order gives its iron out again. */
    @GameTest(template = "test_empty")
    public static void whatTheNetworkIsOwedIsNotUsed(GameTestHelper helper) {
        online(helper, player -> {
            var level = helper.getLevel();
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            Map<Item, Integer> iron = Map.of(Items.IRON_INGOT, 8);
            assembler.bring(iron, made -> true, false);
            run(assembler, whole());
            AssemblerRecipe kit = AssemblerRecipe.making(AssemblerRecipe.all(level), PartSlot.CHASSIS.item(2));
            feed(helper, assembler, Items.REDSTONE, 2);
            assembler.order(kit, 1);
            helper.assertTrue(assembler.orders().size() == 2, "It counts on the network's platings: " + assembler.orders());
            BlockPos pos = assembler.getBlockPos();
            var tag = assembler.saveWithFullMetadata(level.registryAccess());
            level.removeBlockEntity(pos);
            level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
            var loaded = (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
            run(loaded, whole());
            helper.assertTrue(AdvancedAssemblerBlockEntity.count(loaded.wrights(), plating()) == 6 && loaded.job() == null, "The network's platings were used");
            // Begun and not begun.
            loaded.bring(iron, made -> true, false);
            loaded.bring(iron, made -> true, false);
            run(loaded, 25);
            helper.assertTrue(loaded.job() != null && loaded.job().network(), "The network's order did not begin");
            loaded.cancel(loaded.job().id());
            loaded.cancel(loaded.orders().getLast().id());
            helper.assertTrue(AdvancedAssemblerBlockEntity.count(loaded.wrights(), Items.IRON_INGOT) == 16 && AdvancedAssemblerBlockEntity.count(loaded.supplies(), Items.IRON_INGOT) == 0,
                    "The iron did not come out");
        });
    }

    /** With the output full it does not begin, and broken it drops what each order holds. */
    @GameTest(template = "test_empty")
    public static void theNetworksThingsAreNeverLost(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
                assembler.wrights().setStackInSlot(slot, new ItemStack(Items.STICK, 64));
            }
            Map<Item, Integer> kit = Map.of(plating(), 4, Items.REDSTONE, 2);
            assembler.bring(kit, made -> true, false);
            run(assembler, whole());
            helper.assertTrue(assembler.job() == null && assembler.orders().size() == 1, "It began with no room for the kit");
            for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
                assembler.wrights().setStackInSlot(slot, ItemStack.EMPTY);
            }
            assembler.bring(kit, made -> true, false);
            assembler.bring(kit, made -> true, false);
            run(assembler, whole() + 40);
            helper.assertTrue(assembler.job() != null && assembler.orders().size() == 1, "One is not done, one begun and one in line");
            BlockPos pos = assembler.getBlockPos();
            var level = helper.getLevel();
            var tag = assembler.saveWithFullMetadata(level.registryAccess());
            level.removeBlockEntity(pos);
            level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
            level.destroyBlock(pos, true);
            Map<String, Integer> found = drops(helper, pos);
            helper.assertTrue(found.equals(Map.of("wrights:advanced_assembler", 1, "wrights:chassis_mk2", 1, "wrights:iron_plating", 8, "minecraft:redstone", 4)), "It dropped " + found);
        });
    }

    /** An Autocrafter gives a delivery to every way in, so on its side there are no slots; when it is gone they are back. */
    @GameTest(template = "test_empty")
    public static void noSlotsBesideAnAutocrafter(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var assembler = assembler(helper, null);
        BlockPos pos = assembler.getBlockPos();
        var west = net.neoforged.neoforge.capabilities.BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, pos, Direction.WEST);
        helper.assertTrue(west.getCapability() != null, "No slots to begin with");
        for (String id : List.of("refinedstorage:autocrafter", "refinedstorage:red_autocrafter")) {
            place(helper, pos.west(), id);
            helper.assertTrue(west.getCapability() == null && Sockets.items(level, pos, Direction.EAST) != null, "Slots beside " + id);
            level.setBlockAndUpdate(pos.west(), Blocks.AIR.defaultBlockState());
            helper.assertTrue(west.getCapability() != null, "The slots did not come back after " + id);
        }
        place(helper, pos.west(), "refinedstorage:autocrafter_manager");
        helper.assertTrue(west.getCapability() != null, "No slots beside another block of that mod");
        helper.succeed();
    }
}
