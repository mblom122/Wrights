package com.wrights.job;

import static com.wrights.job.WrightsGameTestsAssembler.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Comes;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyQueue.Order;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.platform.Nbt;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** The Advanced Assembler knows which of its parts and materials came from a storage network: those come through the ring, and an arm fetches the others from the bench. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBenchParts {
    /** On their own, so that the other tests stay in the batches they were in: those that carry share one trip a tick. */
    private static final String BATCH = "bench_parts";

    /** Long enough that it has asked the network and begun, and too short to be done. */
    private static final int BEGUN = 60;

    private WrightsGameTestsBenchParts() {
    }

    private static void begin(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler) {
        for (int i = 0; i < BEGUN && assembler.job() == null; i++) {
            run(assembler, 1);
        }
        helper.assertTrue(assembler.job() != null, "It does not begin");
    }

    private static void same(GameTestHelper helper, int found, int wanted, String what) {
        helper.assertTrue(found == wanted, what + ": " + found + ", not " + wanted);
    }

    /** How many of each part of that tier in the job came from the network, in the order of {@link PartSlot}. */
    private static void brought(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, int tier, String when, Map<PartSlot, Integer> wanted) {
        for (PartSlot part : PartSlot.values()) {
            same(helper, assembler.brought(part.item(tier)), wanted.getOrDefault(part, 0), part + " " + tier + " from the network " + when);
        }
    }

    private static AdvancedAssemblerBlockEntity reload(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, Consumer<CompoundTag> change) {
        var level = helper.getLevel();
        var tag = assembler.saveWithFullMetadata(level.registryAccess());
        change.accept(tag);
        BlockPos pos = assembler.getBlockPos();
        level.removeBlockEntity(pos);
        level.setBlockEntity(BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()));
        return (AdvancedAssemblerBlockEntity) level.getBlockEntity(pos);
    }

    /** By hand and by pipe: nothing uses the ring, not even the bare chassis of a new wright. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void whatLiesInTheAssemblerNeverUsesTheRing(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 1, 1);
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, assembler.getBlockPos(), Direction.UP);
            for (PartSlot part : PartSlot.values()) {
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, new ItemStack(part.item(2), part.perWright()), false).isEmpty(), "The pipe cannot bring " + part);
            }
            helper.assertTrue(assembler.order(2, 1, player) == 1, "Not ordered");
            for (int step = 1; step <= 2; step++) {
                while (assembler.job() == null || assembler.job().target() < step) {
                    run(assembler, 1);
                    helper.assertFalse(assembler.ring(), "It uses the ring while " + assembler.mode());
                }
                brought(helper, assembler, step, "in step " + step, Map.of());
            }
            for (int i = 0; i < whole(); i++) {
                run(assembler, 1);
                helper.assertFalse(assembler.ring(), "It uses the ring while " + assembler.mode());
            }
            helper.assertTrue(assembler.job() == null && assembler.laid().getItem() == ModItems.WRIGHT.get(), "It is not done");
            for (PartSlot part : PartSlot.values()) {
                same(helper, assembler.fromNetwork(part.item(1)), 0, "Old " + part + " from the network");
            }
        });
    }

    /** A second wright comes up out of the bench, and the first is put down there before it. Then only the second rests on the deck. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void theRestingWrightMakesRoom(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 1, 1);
            helper.assertTrue(assembler.order(1, 1, player) == 1, "Not ordered");
            begin(helper, assembler);
            helper.assertTrue(assembler.comes() == Comes.HATCH && assembler.clears().isEmpty(), "The first one comes from " + assembler.comes());
            same(helper, assembler.moveTicks(), AdvancedAssemblerBlockEntity.MOVE_TICKS, "Ticks to come with a clear deck");
            run(assembler, whole());
            helper.assertTrue(assembler.laid().getItem() == ModItems.WRIGHT.get(), "The first one does not rest");
            ItemStack first = assembler.laid();
            put(assembler, WrightItem.stack(WrightsGameTestsChain.whole(3), "Berta", 1));
            load(assembler, 4, 1);
            helper.assertTrue(assembler.order(4, 1, player) == 1, "The second is not ordered");
            begin(helper, assembler);
            helper.assertTrue(assembler.comes() == Comes.HATCH && !assembler.ring(), "One put in comes from " + assembler.comes());
            helper.assertTrue(ItemStack.isSameItemSameComponents(assembler.clears(), first) && assembler.laid().isEmpty(), "The first one makes no room: " + assembler.clears());
            same(helper, assembler.moveTicks(), 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS, "Ticks to come while the first is put down");
            assembler = reload(helper, assembler, tag -> {
            });
            helper.assertTrue(ItemStack.isSameItemSameComponents(assembler.clears(), first) && assembler.comes() == Comes.HATCH, "After a reload it is not being put down");
            run(assembler, whole() + AdvancedAssemblerBlockEntity.MOVE_TICKS);
            helper.assertTrue(assembler.job() == null && assembler.clears().isEmpty() && WrightsGameTestsChain.whole(4).equals(WrightItem.parts(assembler.laid())), "The second does not rest: " + assembler.laid());
            same(helper, assembler.done().size(), 2, "Finished wrights");
            for (int slot = AdvancedAssemblerBlockEntity.OUT; slot < AdvancedAssemblerBlockEntity.GOODS; slot++) {
                if (ItemStack.isSameItemSameComponents(assembler.wrights().getStackInSlot(slot), assembler.laid())) {
                    assembler.wrights().extractItem(slot, 1, false);
                }
            }
            run(assembler, 12);
            helper.assertTrue(assembler.laid().isEmpty() && assembler.done().size() == 1, "The first one is on the deck again");
        });
    }

    /** One that waits for a part is fetched from the deck, or out of the bench when another has rested there since. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void aWaitingWrightIsFetchedFromWhereItLies(GameTestHelper helper) {
        for (boolean another : new boolean[] {false, true}) {
            online(helper, player -> {
                var assembler = assembler(helper, player);
                charge(assembler, FULL);
                load(assembler, 1, 1);
                helper.assertTrue(assembler.order(2, 1, player) == 1, "Not ordered");
                run(assembler, whole());
                helper.assertTrue(assembler.job() == null && !assembler.laid().isEmpty() && assembler.orders().size() == 1, "It does not wait on the deck");
                if (another) {
                    load(assembler, 1, 1);
                    helper.assertTrue(assembler.order(1, 1, player) == 1, "No other ordered");
                    begin(helper, assembler);
                    helper.assertTrue(!assembler.clears().isEmpty(), "The waiting one makes no room");
                    run(assembler, whole() + AdvancedAssemblerBlockEntity.MOVE_TICKS);
                }
                charge(assembler, FULL);
                load(assembler, 2, 1);
                begin(helper, assembler);
                Comes wanted = another ? Comes.HATCH : Comes.DECK;
                helper.assertTrue(assembler.comes() == wanted && assembler.job().target() == 2, "It comes from " + assembler.comes() + ", not " + wanted);
                helper.assertTrue(assembler.clears().isEmpty() != another && assembler.laid().isEmpty(), "Something is still on the deck");
                run(assembler, whole() + AdvancedAssemblerBlockEntity.MOVE_TICKS);
                helper.assertTrue(WrightsGameTestsChain.whole(2).equals(WrightItem.parts(assembler.laid())), "It does not rest there as a Ranger: " + assembler.laid());
            });
        }
    }

    /** The finished one on the deck is ordered up a tier: an arm fetches it from there, and nothing else has to make room. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void aFinishedWrightIsFetchedFromTheDeck(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 1, 1);
            helper.assertTrue(assembler.order(1, 1, player) == 1, "No Scout ordered");
            run(assembler, whole());
            load(assembler, 2, 1);
            helper.assertTrue(!assembler.laid().isEmpty() && assembler.order(2, 1, player) == 1, "No Ranger ordered");
            begin(helper, assembler);
            helper.assertTrue(assembler.comes() == Comes.DECK && assembler.clears().isEmpty() && assembler.laid().isEmpty(), "It comes from " + assembler.comes());
        });
    }

    /** Cancelled in line, one that is down in the bench is only in its slot, and one on the deck stays there. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void cancellingPutsNothingOnTheDeck(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            put(assembler, WrightItem.stack(WrightsGameTestsChain.whole(1), "Berta", 1));
            helper.assertTrue(assembler.order(2, 1, player) == 1, "Not ordered");
            helper.assertTrue(assembler.cancel(assembler.orders().getFirst().id()), "Not cancelled");
            helper.assertTrue(assembler.laid().isEmpty() && assembler.done().size() == 1, "It came up by itself: " + assembler.laid());
        });
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 1, 1);
            helper.assertTrue(assembler.order(2, 1, player) == 1, "Not ordered");
            run(assembler, whole());
            ItemStack waits = assembler.laid();
            helper.assertTrue(!waits.isEmpty() && assembler.cancel(assembler.orders().getFirst().id()), "Not cancelled");
            helper.assertTrue(ItemStack.isSameItemSameComponents(assembler.laid(), waits) && assembler.done().size() == 1, "It is gone from the deck");
        });
    }

    /** A component that lies there is put away before the next one is laid aside. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void aComponentMakesRoomToo(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            feed(helper, assembler, Items.IRON_INGOT, 16);
            Item plating = ModItems.PLATINGS.get(1).get();
            var recipe = AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), plating);
            for (int i = 0; i < 2; i++) {
                helper.assertTrue(assembler.order(recipe, 1) == 1, "Not ordered");
                begin(helper, assembler);
                helper.assertTrue(assembler.laidItem().isEmpty() && assembler.clearsItem().is(plating) == (i == 1), "Put away in job " + i + ": " + assembler.clearsItem());
                run(assembler, whole());
                helper.assertTrue(assembler.laidItem().is(plating) && assembler.clearsItem().isEmpty(), "It is not laid aside in job " + i);
            }
        });
    }

    /** What a storage network brings with its own order came from it, however the others lie. */
    @GameTest(batch = BATCH, template = "test_empty")
    public static void aNetworksOwnOrderComesFromIt(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            feed(helper, assembler, Items.IRON_INGOT, 8);
            Item plating = ModItems.PLATINGS.get(1).get();
            helper.assertTrue(assembler.bring(Map.of(Items.IRON_INGOT, 8), stack -> stack.is(plating), false), "Not taken");
            begin(helper, assembler);
            same(helper, assembler.brought(Items.IRON_INGOT), 8, "Iron that came with the order");
            assembler = reload(helper, assembler, tag -> {
            });
            same(helper, assembler.brought(Items.IRON_INGOT), 8, "Iron that came with the order after a reload");
            run(assembler, whole());
            same(helper, holds(assembler, Items.IRON_INGOT), 8, "The assembler's own iron");
            same(helper, assembler.fromNetwork(Items.IRON_INGOT), 0, "The assembler's own iron from the network");
            helper.assertTrue(assembler.order(AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), plating), 1) == 1, "Not ordered");
            begin(helper, assembler);
            same(helper, assembler.brought(Items.IRON_INGOT), 0, "Iron put in by hand");
        });
    }

    @GameTest(batch = BATCH, template = "test_empty", timeoutTicks = 300)
    public static void ae2PartsAreCounted(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        counted(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(Items.DIRT)), WrightsGameTestsBenchParts::mixed);
    }

    @GameTest(batch = BATCH, template = "test_empty", timeoutTicks = 300)
    public static void refinedStoragePartsAreCounted(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        counted(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(Items.DIRT)), WrightsGameTestsBenchParts::mixed);
    }

    @GameTest(batch = BATCH, template = "test_empty", timeoutTicks = 300)
    public static void ae2PartsAreCountedInEveryStep(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        counted(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(Items.DIRT)), WrightsGameTestsBenchParts::steps);
    }

    @GameTest(batch = BATCH, template = "test_empty", timeoutTicks = 300)
    public static void refinedStoragePartsAreCountedInEveryStep(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        counted(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(Items.DIRT)), WrightsGameTestsBenchParts::steps);
    }

    /** Runs a test at once when the network is up, with the assembler and a way to put things into the network. */
    private static void counted(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network, BiConsumer<Trial, Consumer<ItemStack>> test) {
        var level = helper.getLevel();
        var player = login(helper);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        charge(assembler, FULL);
        helper.runAfterDelay(80, () -> {
            try {
                helper.assertTrue(DigitalNetworks.online(level, link), kind + " is not online");
                test.accept(new Trial(helper, player, assembler), stack -> into(player, link, stack));
            } finally {
                logout(player);
            }
            helper.succeed();
        });
    }

    private record Trial(GameTestHelper helper, ServerPlayer player, AdvancedAssemblerBlockEntity assembler) {
    }

    /** Two rotors of each kind, cancelled, reloaded, taken out, begun again and broken: always as many as really came from the network, and no part more or less. */
    private static void mixed(Trial trial, Consumer<ItemStack> network) {
        var helper = trial.helper;
        var assembler = trial.assembler;
        Item rotor = PartSlot.ROTOR.item(1);
        Item core = PartSlot.CORE.item(1);
        Item head = PartSlot.FABRICATOR.item(1);
        Item chassis = PartSlot.CHASSIS.item(1);
        feed(helper, assembler, rotor, 2);
        feed(helper, assembler, chassis, 1);
        network.accept(new ItemStack(rotor, 2));
        network.accept(new ItemStack(core));
        network.accept(new ItemStack(head));
        helper.assertTrue(assembler.order(1, 1, trial.player) == 1, "Not ordered");
        begin(helper, assembler);
        var both = Map.of(PartSlot.ROTOR, 2, PartSlot.CORE, 1, PartSlot.FABRICATOR, 1);
        brought(helper, assembler, 1, "in the first job", both);
        helper.assertTrue(assembler.mode() == Mode.ARRIVING && !assembler.ring(), "A chassis that lay here comes through the ring");
        same(helper, assembler.fromNetwork(rotor), 0, "Rotors left from the network");
        // The client is told, and it is kept.
        var client = (AdvancedAssemblerBlockEntity) BlockEntity.loadStatic(assembler.getBlockPos(), assembler.getBlockState(), withId(assembler, helper), helper.getLevel().registryAccess());
        brought(helper, client, 1, "on the client", both);
        assembler = reload(helper, assembler, tag -> {
        });
        brought(helper, assembler, 1, "after a reload", both);

        helper.assertTrue(assembler.cancel(assembler.job().id()), "Not cancelled");
        same(helper, holds(assembler, rotor), 4, "Rotors after it was cancelled");
        same(helper, assembler.fromNetwork(rotor), 2, "Rotors from the network after it was cancelled");
        same(helper, assembler.fromNetwork(core), 1, "Cores from the network after it was cancelled");
        same(helper, assembler.fromNetwork(chassis), 0, "Chassis from the network after it was cancelled");
        same(helper, assembler.brought(rotor), 0, "Rotors of no job");

        // Never more than lie there.
        int slot = AdvancedAssemblerBlockEntity.slot(PartSlot.ROTOR, 1);
        assembler.stock().extractItem(slot, 3, false);
        same(helper, assembler.fromNetwork(rotor), 1, "Rotors from the network when one is left");
        feed(helper, assembler, rotor, 3);
        same(helper, assembler.fromNetwork(rotor), 1, "Rotors from the network with three put in");
        assembler = reload(helper, assembler, tag -> {
        });
        same(helper, assembler.fromNetwork(rotor), 1, "Rotors from the network after a reload");
        helper.assertTrue(assembler.order(1, 1, trial.player) == 1, "Not ordered again");
        begin(helper, assembler);
        brought(helper, assembler, 1, "in the second job", Map.of(PartSlot.ROTOR, 1, PartSlot.CORE, 1, PartSlot.FABRICATOR, 1));

        // A save from before knows nothing of it, and loses nothing.
        assembler = reload(helper, assembler, tag -> {
            tag.remove("FromNetwork");
            tag.remove("Brought");
        });
        brought(helper, assembler, 1, "from an old save", Map.of());

        AABB near = new AABB(assembler.getBlockPos()).inflate(3);
        helper.getLevel().destroyBlock(assembler.getBlockPos(), false);
        var lie = helper.getLevel().getEntitiesOfClass(ItemEntity.class, near);
        for (var each : Map.of(rotor, 4, core, 1, head, 1, chassis, 1).entrySet()) {
            same(helper, lie.stream().map(ItemEntity::getItem).filter(stack -> stack.is(each.getKey())).mapToInt(ItemStack::getCount).sum(), each.getValue(), each.getKey() + " when it is broken");
        }
        lie.forEach(ItemEntity::discard);
    }

    private static CompoundTag withId(AdvancedAssemblerBlockEntity assembler, GameTestHelper helper) {
        var tag = assembler.getUpdateTag(helper.getLevel().registryAccess());
        tag.putString("id", Nbt.getString(assembler.saveWithFullMetadata(helper.getLevel().registryAccess()), "id"));
        return tag;
    }

    /** A Vector from nothing, each step from somewhere else; then a component of what the assembler makes itself. */
    private static void steps(Trial trial, Consumer<ItemStack> network) {
        var helper = trial.helper;
        var assembler = trial.assembler;
        Map<Integer, Map<PartSlot, Integer>> wanted = new HashMap<>();
        for (int tier : List.of(1, 3)) {
            wanted.put(tier, new HashMap<>());
            for (PartSlot part : PartSlot.values()) {
                network.accept(new ItemStack(part.item(tier), part.perWright()));
                wanted.get(tier).put(part, part.perWright());
            }
        }
        wanted.put(2, Map.of());
        load(assembler, 2, 1);
        helper.assertTrue(assembler.order(3, 1, trial.player) == 1, "Not ordered");
        begin(helper, assembler);
        helper.assertTrue(assembler.mode() == Mode.ARRIVING && assembler.ring(), "A chassis from the network does not come through the ring");
        for (int tier = 1; tier <= 3; tier++) {
            Order job = assembler.job();
            helper.assertTrue(job != null && job.target() == tier, "Step " + tier + " is not begun: " + job);
            brought(helper, assembler, tier, "in step " + tier, wanted.get(tier));
            for (int i = 0; i < whole() && assembler.job() != null && assembler.job().target() == tier; i++) {
                run(assembler, 1);
            }
        }
        // What came off is of the bench now, wherever it came from first.
        for (int tier = 1; tier <= 2; tier++) {
            int[] back = AssemblyPlan.returns(new Loadout(tier, tier, tier, tier), tier + 1);
            for (PartSlot part : PartSlot.values()) {
                same(helper, holds(assembler, part.item(tier)), back[part.ordinal()], "Old " + part + " " + tier);
                same(helper, assembler.fromNetwork(part.item(tier)), 0, "Old " + part + " " + tier + " from the network");
            }
        }

        Item plating = ModItems.PLATINGS.get(1).get();
        var recipe = AssemblerRecipe.all(helper.getLevel()).stream().filter(each -> each.needs().containsKey(plating)).findFirst().orElseThrow();
        recipe.needs().forEach((item, count) -> {
            if (item != plating) {
                feed(helper, assembler, item, count);
            }
        });
        // All it takes but three.
        var makes = AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), plating);
        feed(helper, assembler, Items.IRON_INGOT, makes.needs().get(Items.IRON_INGOT) - 3);
        network.accept(new ItemStack(Items.IRON_INGOT, 64));
        helper.assertTrue(assembler.order(recipe, 1) == 1, "The component is not ordered");
        begin(helper, assembler);
        helper.assertTrue(assembler.job().component().makes().is(plating), "It does not make the plating first");
        same(helper, assembler.brought(Items.IRON_INGOT), 3, "Iron from the network");
        for (int i = 0; i < 3 * whole() && (assembler.job() == null || assembler.job().component().makes().is(plating)); i++) {
            run(assembler, 1);
        }
        helper.assertTrue(assembler.job() != null && assembler.job().component().makes().is(recipe.makes().getItem()), "It does not go on: " + assembler.job());
        recipe.needs().keySet().forEach(item -> same(helper, assembler.brought(item), 0, item + " from the network"));
    }
}
