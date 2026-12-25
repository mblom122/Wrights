package com.wrights.job;

import static com.wrights.job.WrightsGameTestsAssembler.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.block.AdvancedAssemblerBlockEntity.Place;
import com.wrights.block.AdvancedAssemblerBlockEntity.Wait;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyQueue;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.AdvancedAssemblerMenu;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/** One order for any tier: the Advanced Assembler takes a wright through every step up to it, and the wright stays on the bench. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChain {
    private static final int OUT = AdvancedAssemblerBlockEntity.OUT;
    private static final int MOVE = AdvancedAssemblerBlockEntity.MOVE_TICKS;

    private WrightsGameTestsChain() {
    }

    static Loadout whole(int tier) {
        return new Loadout(tier, tier, tier, tier);
    }

    private static int energy(int first, int last) {
        int sum = 0;
        for (int tier = first; tier <= last; tier++) {
            sum += WrightsConfig.assemblerEnergy(tier);
        }
        return sum;
    }

    private static void only(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler, int tier, String what) {
        helper.assertTrue(assembler.job() == null && assembler.orders().isEmpty() && assembler.done().size() == 1 && assembler.done().getFirst().getCount() == 1
                && WrightItem.parts(assembler.done().getFirst()).equals(whole(tier)), what + ": done " + assembler.done() + ", job " + assembler.job() + ", in line " + assembler.orders());
    }

    /** What lies in the block and on the ground is counted in the same way: wrights by their tier, other things by their id. */
    private static Map<String, Integer> all(AdvancedAssemblerBlockEntity assembler) {
        Map<String, Integer> out = new HashMap<>();
        for (var items : List.of(assembler.stock(), assembler.supplies(), assembler.wrights())) {
            for (int slot = 0; slot < items.getSlots(); slot++) {
                ItemStack stack = items.getStackInSlot(slot);
                if (!stack.isEmpty()) {
                    out.merge(stack.getItem() instanceof WrightItem ? "wright " + WrightItem.parts(stack).chassis() : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                            stack.getCount(), Integer::sum);
                }
            }
        }
        return out;
    }

    /** What there is when a new wright has come to {@code tier}, with parts for one of each tier up to Apex put in at the start. */
    private static Map<String, Integer> after(int tier) {
        Map<String, Integer> out = new HashMap<>();
        for (int each = 1; each <= 5; each++) {
            for (PartSlot part : PartSlot.values()) {
                // The parts of the tiers below have been on the wright and come off again.
                int count = each > tier ? part.perWright() : each < tier ? AssemblyPlan.returns(whole(each), each + 1)[part.ordinal()] : 0;
                if (count > 0) {
                    out.put(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(part.item(each)).toString(), count);
                }
            }
        }
        if (tier > 0) {
            out.put("wright " + tier, 1);
        }
        return out;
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

    // ------------------------------------------------------------------ which wright it starts from

    /** A Scout is built, Ranger is chosen, and nobody has to carry the Scout from one slot to another. */
    @GameTest(template = "test_empty")
    public static void theScoutItJustBuiltBecomesARanger(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 1, 1);
            load(assembler, 2, 1);
            helper.assertTrue(assembler.order(1, 1, player) == 1, "No Scout ordered");
            run(assembler, WrightsGameTestsAssembler.whole());
            only(helper, assembler, 1, "No Scout");
            helper.assertTrue(assembler.order(2, 1, player) == 1, "The Scout among the finished ones was not found");
            helper.assertTrue(assembler.wrights().getStackInSlot(OUT).isEmpty() && assembler.orders().getFirst().wright() != null, "It is not the finished Scout that was taken");
            run(assembler, WrightsGameTestsAssembler.whole());
            only(helper, assembler, 2, "No Ranger");
        });
    }

    @GameTest(template = "test_empty")
    public static void aScoutInTheInventoryBecomesARanger(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 1);
            player.getInventory().setItem(20, WrightItem.stack(Loadout.SCOUT, "Berta", 2));
            player.getInventory().setItem(40, WrightItem.stack(whole(1), "Hand", 1));
            var menu = assembler.createMenu(1, player.getInventory(), player);
            helper.assertTrue(menu.clickMenuButton(player, AdvancedAssemblerMenu.order(2, 1)), "The Scout in the inventory was not found");
            helper.assertTrue(player.getInventory().getItem(20).getCount() == 1 && !player.getInventory().getItem(40).isEmpty(), "Not one was taken from the inventory");
            run(assembler, WrightsGameTestsAssembler.whole());
            only(helper, assembler, 2, "No Ranger");
            helper.assertTrue("Berta".equals(WrightItem.nameOf(assembler.done().getFirst())), "It lost its name");
        });
    }

    /** The slot first, then the highest whole one that is finished, then the inventory, then a new one. Never one that is as good already. */
    @GameTest(template = "test_empty")
    public static void theBestWrightBelowIsChosen(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var bag = player.getInventory();
            var wrights = assembler.wrights();
            java.util.function.IntFunction<String> start = tier -> {
                var found = AdvancedAssemblerBlockEntity.start(wrights, bag, tier);
                return found.place() + (found.wright().isEmpty() ? "" : " " + WrightItem.parts(found.wright()).chassis());
            };
            helper.assertTrue(start.apply(5).equals("NEW"), start.apply(5));
            bag.setItem(3, WrightItem.tierStack(2));
            bag.setItem(12, WrightItem.tierStack(4));
            bag.setItem(13, WrightItem.tierStack(5));
            helper.assertTrue(start.apply(5).equals("INVENTORY 4") && start.apply(4).equals("INVENTORY 2") && start.apply(2).equals("NEW"), "Inventory: " + start.apply(5) + ", " + start.apply(4) + ", " + start.apply(2));
            wrights.setStackInSlot(OUT, WrightItem.tierStack(1));
            wrights.setStackInSlot(OUT + 1, WrightItem.tierStack(3));
            // Not whole: it has the core of a Scout.
            wrights.setStackInSlot(OUT + 2, WrightItem.stack(new Loadout(4, 4, 1, 4), "Mixed", 1));
            helper.assertTrue(start.apply(5).equals("FINISHED 3") && start.apply(3).equals("FINISHED 1") && start.apply(1).equals("NEW"), "Finished: " + start.apply(5) + ", " + start.apply(3) + ", " + start.apply(1));
            wrights.setStackInSlot(0, WrightItem.tierStack(2));
            helper.assertTrue(start.apply(5).equals("SLOT 2") && start.apply(3).equals("SLOT 2") && start.apply(2).equals("FINISHED 1"), "Slot: " + start.apply(5) + ", " + start.apply(3) + ", " + start.apply(2));
            // One that is not finished is made whole first, also a Scout.
            wrights.setStackInSlot(0, WrightItem.stack(new Loadout(1, Loadout.EMPTY, 1, 1), "Half", 1));
            helper.assertTrue(start.apply(1).equals("SLOT 1") && start.apply(5).equals("SLOT 1"), "Half: " + start.apply(1));
        });
    }

    /** With more than one, each is chosen anew: the Vector, then the Scout, then new ones. */
    @GameTest(template = "test_empty")
    public static void eachOfSeveralIsChosenAnew(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            assembler.wrights().setStackInSlot(OUT, WrightItem.tierStack(1));
            assembler.wrights().setStackInSlot(OUT + 1, WrightItem.tierStack(3));
            player.getInventory().setItem(0, WrightItem.tierStack(2));
            helper.assertTrue(assembler.order(4, 4, player) == 4, "Not all were taken");
            List<Integer> from = assembler.orders().stream().map(order -> order.wright() == null ? 0 : WrightItem.parts(order.wright()).chassis()).toList();
            helper.assertTrue(from.equals(List.of(3, 1, 2, 0)), "Started from " + from);
            helper.assertTrue(assembler.orders().stream().allMatch(order -> order.goal() == 4) && player.getInventory().isEmpty() && assembler.done().isEmpty(), "Something was not moved");
        });
    }

    // ------------------------------------------------------------------ all the way

    @GameTest(template = "test_empty")
    public static void anApexFromNothingWithOneOrder(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            for (int tier = 1; tier <= 5; tier++) {
                load(assembler, tier, 1);
            }
            helper.assertTrue(assembler.order(5, 1, player) == 1, "Not ordered");
            UUID id = assembler.orders().getFirst().id();
            List<Integer> steps = new ArrayList<>();
            int arrivals = 0;
            int leavings = 0;
            Mode before = Mode.IDLE;
            for (int tick = 0; tick < 2 * MOVE + 5 * assemblerTicks() + 5; tick++) {
                run(assembler, 1);
                if (assembler.job() != null) {
                    helper.assertTrue(assembler.job().id().equals(id) && assembler.job().goal() == 5, "Another order: " + assembler.job());
                    if (steps.isEmpty() || steps.getLast() != assembler.job().target()) {
                        steps.add(assembler.job().target());
                    }
                }
                arrivals += assembler.mode() == Mode.ARRIVING && before != Mode.ARRIVING ? 1 : 0;
                leavings += assembler.mode() == Mode.LEAVING && before != Mode.LEAVING ? 1 : 0;
                before = assembler.mode();
            }
            helper.assertTrue(steps.equals(List.of(1, 2, 3, 4, 5)), "Its steps were " + steps);
            helper.assertTrue(arrivals == 1 && leavings == 1, "It came " + arrivals + " times and left " + leavings + " times");
            only(helper, assembler, 5, "No Apex");
            helper.assertTrue(all(assembler).equals(after(5)), "Left are " + all(assembler) + ", not " + after(5));
            helper.assertTrue(assembler.energy().getEnergyStored() == FULL - energy(1, 5), "Wrong energy");
        });
    }

    /** With its name and its modules, from the inventory. */
    @GameTest(template = "test_empty")
    public static void anApexFromANamedVectorWithModules(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 4, 1);
            load(assembler, 5, 1);
            ItemStack vector = WrightItem.stack(whole(3), "Berta", 1);
            // Whatever else a wright carries is in its components.
            vector.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(net.minecraft.network.chat.Component.literal("mine"))));
            var expected = vector.copy();
            WrightItem.writeParts(expected, whole(5));
            player.getInventory().setItem(7, vector);
            helper.assertTrue(assembler.order(5, 1, player) == 1 && player.getInventory().isEmpty(), "Not ordered");
            run(assembler, 2 * MOVE + 2 * assemblerTicks() + 5);
            only(helper, assembler, 5, "No Apex");
            helper.assertTrue(ItemStack.isSameItemSameComponents(assembler.done().getFirst(), expected), "It is not the same wright: " + assembler.done().getFirst().getComponentsPatch());
            helper.assertTrue(assembler.energy().getEnergyStored() == FULL - energy(4, 5), "Wrong energy");
        });
    }

    /** An unfinished one is made whole, and goes on from there. */
    @GameTest(template = "test_empty")
    public static void anUnfinishedWrightGoesAllTheWay(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 1);
            load(assembler, 3, 1);
            put(assembler, WrightItem.stack(new Loadout(2, 2, Loadout.EMPTY, 2), "Half", 1));
            helper.assertTrue(assembler.order(3, 1, player) == 1 && assembler.orders().getFirst().target() == 2, "It is not made whole first");
            run(assembler, 2 * MOVE + 2 * assemblerTicks() + 5);
            only(helper, assembler, 3, "No Vector");
            // Three rotors, a kit and a head were in the stock for nothing, and all of the Ranger came off.
            helper.assertTrue(stock(assembler, PartSlot.CORE, 2) == 1 && stock(assembler, PartSlot.ROTOR, 2) == 8 && stock(assembler, PartSlot.FABRICATOR, 2) == 2, "Wrong parts left: " + all(assembler));
        });
    }

    /** The parts of the fourth step are not there. It waits on the bench, does the next order meanwhile, and goes on when they come. */
    @GameTest(template = "test_empty")
    public static void itWaitsForTheFourthStepAndGoesOn(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            for (int tier : new int[] {1, 2, 3, 5}) {
                load(assembler, tier, 1);
            }
            helper.assertTrue(assembler.order(5, 1, player) == 1, "Not ordered");
            run(assembler, 2 * MOVE + 3 * assemblerTicks() + 5);
            helper.assertTrue(assembler.job() == null && assembler.orders().size() == 1, "It does not wait");
            var order = assembler.orders().getFirst();
            helper.assertTrue(WrightItem.parts(order.wright()).equals(whole(3)) && order.target() == 4 && order.goal() == 5 && assembler.waits(order) == Wait.PARTS, "It waits as " + order);
            helper.assertTrue(assembler.done().isEmpty() && WrightItem.parts(assembler.laid()).equals(whole(3)), "The Vector does not rest on the bench: " + assembler.laid());
            // Another one behind it is not held up.
            load(assembler, 1, 1);
            helper.assertTrue(assembler.order(1, 1, player) == 1, "No Scout ordered");
            run(assembler, WrightsGameTestsAssembler.whole() + MOVE);
            helper.assertTrue(assembler.done().size() == 1 && assembler.orders().getFirst().equals(order), "The Scout was held up");
            load(assembler, 4, 1);
            run(assembler, 3 * MOVE + 2 * assemblerTicks() + 5);
            helper.assertTrue(assembler.job() == null && assembler.done().size() == 2 && assembler.done().stream().anyMatch(each -> WrightItem.parts(each).equals(whole(5))), "No Apex: " + assembler.done());
        });
    }

    /** Raw things, and Scout parts for two: what comes off at one step is made into what the next but one needs. */
    @GameTest(template = "test_empty")
    public static void itMakesThePartsBetweenTheSteps(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            load(assembler, 1, 2);
            helper.assertTrue(assembler.order(5, 1, player) == 1, "Not ordered");
            List<AssemblerRecipe> all = AssemblerRecipe.all(helper.getLevel());
            for (int i = 0; i < 80 && assembler.done().isEmpty(); i++) {
                for (int slot = 0; slot < AdvancedAssemblerBlockEntity.SUPPLIES; slot++) {
                    Item item = assembler.supplies().belongs(slot);
                    if (item != null && AssemblerRecipe.making(all, item) == null) {
                        assembler.supplies().setStackInSlot(slot, new ItemStack(item, item.getDefaultMaxStackSize()));
                    }
                }
                charge(assembler, FULL);
                run(assembler, WrightsGameTestsAssembler.whole());
                helper.assertTrue(assembler.orders().size() <= 1, "It fills the queue");
            }
            helper.assertTrue(assembler.done().size() == 1 && WrightItem.parts(assembler.done().getFirst()).equals(whole(5)),
                    "No Apex; job " + assembler.job() + ", in line " + assembler.orders() + ", lacks " + assembler.plan().lacks() + ", there are " + all(assembler));
        });
    }

    /** The Ranger's rotors are not made into Vector rotors while the Ranger still lacks its core. */
    @GameTest(template = "test_empty")
    public static void aLaterStepTakesNothingFromAnEarlierOne(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 1);
            assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.CORE, 2), ItemStack.EMPTY);
            Map.of(ModItems.PLATINGS.get(2).get(), 8, Items.REDSTONE, 32, ModItems.LIFT_COIL.get(), 16, ModItems.PLATINGS.get(1).get(), 16).forEach((item, count) -> feed(helper, assembler, item, count));
            assembler.wrights().setStackInSlot(OUT, WrightItem.tierStack(1));
            helper.assertTrue(assembler.order(3, 1, player) == 1, "Not ordered");
            for (int i = 0; i < 4; i++) {
                run(assembler, WrightsGameTestsAssembler.whole());
            }
            helper.assertTrue(assembler.job() == null && stock(assembler, PartSlot.ROTOR, 2) == 4 && stock(assembler, PartSlot.ROTOR, 3) == 0, "The Ranger lost its rotors: " + all(assembler));
            feed(helper, assembler, PartSlot.CORE.item(2), 1);
            run(assembler, 3 * WrightsGameTestsAssembler.whole());
            helper.assertTrue(assembler.orders().size() == 1 && assembler.orders().getFirst().target() == 3 && stock(assembler, PartSlot.ROTOR, 3) == 4, "It did not go on: " + assembler.orders() + all(assembler));
        });
    }

    // ------------------------------------------------------------------ nothing is lost, nothing is doubled

    /** In the middle of every step the wright comes back as it is then, with the parts and the energy of that step. */
    @GameTest(template = "test_empty")
    public static void cancelInEveryStep(GameTestHelper helper) {
        online(helper, player -> {
            for (int step = 1; step <= 5; step++) {
                for (int at : new int[] {1, assemblerTicks() / 2, assemblerTicks() - 1}) {
                    var assembler = working(helper, player, step, at);
                    helper.assertTrue(assembler.cancel(assembler.job().id()), "Not cancelled in step " + step);
                    helper.assertTrue(assembler.job() == null && assembler.orders().isEmpty() && assembler.mode() == Mode.IDLE, "Something is left in line");
                    helper.assertTrue(all(assembler).equals(after(step - 1)), "Step " + step + " at " + at + " gave back " + all(assembler) + ", not " + after(step - 1));
                    helper.assertTrue(assembler.energy().getEnergyStored() == FULL - energy(1, step - 1), "Wrong energy in step " + step);
                    run(assembler, 50);
                    helper.assertTrue(assembler.job() == null, "It goes on after it was cancelled");
                }
            }
        });
    }

    @GameTest(template = "test_empty")
    public static void breakInEveryStep(GameTestHelper helper) {
        online(helper, player -> {
            for (int step = 1; step <= 5; step++) {
                var assembler = working(helper, player, step, assemblerTicks() / 2);
                BlockPos pos = assembler.getBlockPos();
                helper.getLevel().destroyBlock(pos, true);
                Map<String, Integer> found = drops(helper, pos);
                Map<String, Integer> expected = after(step - 1);
                expected.put("wrights:advanced_assembler", 1);
                helper.assertTrue(found.equals(expected), "Broken in step " + step + " it dropped " + found + ", not " + expected);
            }
        });
    }

    /** An assembler with parts for all, that has worked that long on that step of an Apex. */
    private static AdvancedAssemblerBlockEntity working(GameTestHelper helper, ServerPlayer player, int step, int ticks) {
        var assembler = assembler(helper, player);
        charge(assembler, FULL);
        for (int tier = 1; tier <= 5; tier++) {
            load(assembler, tier, 1);
        }
        helper.assertTrue(assembler.order(5, 1, player) == 1, "Not ordered");
        run(assembler, 1 + MOVE + (step - 1) * assemblerTicks() + ticks);
        helper.assertTrue(assembler.mode() == Mode.WORKING && assembler.job().target() == step && assembler.job().goal() == 5, "Not in step " + step + " but " + assembler.job());
        return assembler;
    }

    /** Between two steps, while it waits for parts: the wright is given back, or falls out. */
    @GameTest(template = "test_empty")
    public static void cancelAndBreakWhileItWaits(GameTestHelper helper) {
        online(helper, player -> {
            for (boolean breaks : new boolean[] {false, true}) {
                for (int late : new int[] {MOVE / 2, MOVE + 5}) {
                    var assembler = assembler(helper, player);
                    charge(assembler, FULL);
                    load(assembler, 1, 1);
                    helper.assertTrue(assembler.order(3, 1, player) == 1, "Not ordered");
                    run(assembler, 1 + MOVE + assemblerTicks() + late);
                    BlockPos pos = assembler.getBlockPos();
                    // What the one before it dropped.
                    drops(helper, pos);
                    if (breaks) {
                        helper.getLevel().destroyBlock(pos, true);
                        helper.assertTrue(drops(helper, pos).equals(Map.of("wrights:advanced_assembler", 1, "wright 1", 1)), "Dropped something else");
                        continue;
                    }
                    var job = assembler.job();
                    helper.assertTrue(assembler.cancel(job != null ? job.id() : assembler.orders().getFirst().id()), "Not cancelled after " + late);
                    run(assembler, 2 * MOVE);
                    only(helper, assembler, 1, "The Scout did not come back");
                    helper.assertTrue(assembler.energy().getEnergyStored() == FULL - energy(1, 1), "Wrong energy");
                }
            }
        });
    }

    @GameTest(template = "test_empty")
    public static void reloadInEveryStepGoesOn(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            for (int tier = 1; tier <= 5; tier++) {
                load(assembler, tier, 1);
            }
            helper.assertTrue(assembler.order(5, 1, player) == 1, "Not ordered");
            for (int i = 0; i < 2 * MOVE + 5 * assemblerTicks() + 5; i += 13) {
                run(assembler, 13);
                assembler = reload(helper, assembler, tag -> {
                });
            }
            only(helper, assembler, 5, "No Apex");
            helper.assertTrue(all(assembler).equals(after(5)) && assembler.energy().getEnergyStored() == FULL - energy(1, 5), "Left are " + all(assembler));
        });
    }

    /** A save from before has no goals and only six slots for wrights and finished things together. */
    @GameTest(template = "test_empty")
    public static void anOldSaveKeepsEverything(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 2);
            put(assembler, WrightItem.tierStack(1).copyWithCount(3));
            assembler.order(2, 2, player);
            run(assembler, 50);
            var old = reload(helper, assembler, tag -> {
                tag.getCompound("Job").remove("Goal");
                tag.getList("Queue", Tag.TAG_COMPOUND).forEach(each -> ((CompoundTag) each).remove("Goal"));
                var items = new net.neoforged.neoforge.items.ItemStackHandler(6);
                items.setStackInSlot(0, WrightItem.tierStack(1));
                items.setStackInSlot(1, new ItemStack(ModItems.CARRY_MODULE.get(), 2));
                items.setStackInSlot(2, WrightItem.tierStack(4));
                items.setStackInSlot(3, new ItemStack(ModItems.LIFT_COIL.get(), 60));
                items.setStackInSlot(4, WrightItem.stack(whole(1), "Berta", 5));
                items.setStackInSlot(5, new ItemStack(Items.STICK, 64));
                tag.put("Wrights", items.serializeNBT(helper.getLevel().registryAccess()));
            });
            helper.assertTrue(old.job().target() == 2 && old.job().goal() == 2 && old.orders().getFirst().goal() == 2, "An old order has another goal: " + old.job());
            Map<String, Integer> found = all(old);
            Map<String, Integer> expected = Map.of("wright 1", 6, "wright 4", 1, "wrights:carry_module", 2, "wrights:lift_coil", 60, "minecraft:stick", 64);
            expected.forEach((what, count) -> helper.assertTrue(count.equals(found.get(what)), what + " is now " + found.get(what) + ", not " + count));
            apart(helper, old);
            run(old, 2 * WrightsGameTestsAssembler.whole());
            helper.assertTrue(old.job() == null && all(old).get("wright 2") == 2, "The old orders were not finished: " + all(old));
            apart(helper, old);
            // Below, a pipe still gets all that is finished.
            var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, old.getBlockPos(), Direction.DOWN);
            Map<Item, Integer> out = new HashMap<>();
            for (int slot = 0; slot < pipe.getSlots(); slot++) {
                ItemStack got = pipe.extractItem(slot, 64, false);
                out.merge(got.getItem(), got.getCount(), Integer::sum);
            }
            helper.assertTrue(out.get(ModItems.WRIGHT.get()) == 5 + 1 + 2 && out.get(ModItems.CARRY_MODULE.get()) == 2 && out.get(Items.STICK) == 64, "The pipe got " + out);
        });
    }

    /** Wrights lie on the first tab and other finished things on the second. */
    private static void apart(GameTestHelper helper, AdvancedAssemblerBlockEntity assembler) {
        for (int slot = OUT; slot < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS; slot++) {
            ItemStack stack = assembler.wrights().getStackInSlot(slot);
            helper.assertTrue(stack.isEmpty() || stack.getItem() instanceof WrightItem == slot < AdvancedAssemblerBlockEntity.GOODS, stack + " lies in slot " + slot);
        }
    }

    // ------------------------------------------------------------------ room, line and who

    /** No room for the last one: it waits on the bench as the tier below, and is done when there is room. */
    @GameTest(template = "test_empty")
    public static void fullFinishedSlotsHoldUpTheLastStepOnly(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 1);
            load(assembler, 3, 1);
            put(assembler, WrightItem.tierStack(1));
            for (int slot = OUT; slot < AdvancedAssemblerBlockEntity.GOODS; slot++) {
                assembler.wrights().setStackInSlot(slot, WrightItem.stack(whole(5), "Full " + slot, 1));
            }
            helper.assertTrue(assembler.order(3, 1, player) == 1, "Not ordered");
            run(assembler, 3 * MOVE + 2 * assemblerTicks());
            helper.assertTrue(assembler.job() == null && assembler.orders().size() == 1 && assembler.orders().getFirst().target() == 3 && assembler.waits(assembler.orders().getFirst()) == Wait.ROOM,
                    "It does not wait for room: " + assembler.job() + assembler.orders());
            assembler.wrights().setStackInSlot(OUT, ItemStack.EMPTY);
            run(assembler, WrightsGameTestsAssembler.whole());
            helper.assertTrue(assembler.job() == null && assembler.orders().isEmpty() && WrightItem.parts(assembler.wrights().getStackInSlot(OUT)).equals(whole(3)), "No Vector");
        });
    }

    /** The wright being worked on keeps its place in a full line for when it has to wait. */
    @GameTest(template = "test_empty")
    public static void aFullLineHasRoomForTheOneThatWaits(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 1, 1);
            helper.assertTrue(assembler.order(2, AssemblyQueue.MAX, player) == AssemblyQueue.MAX && assembler.full(), "The line does not take " + AssemblyQueue.MAX);
            run(assembler, 1 + MOVE);
            helper.assertTrue(assembler.job() != null && assembler.full() && assembler.order(1, 1, player) == 0, "It takes one more while the first may come back");
            run(assembler, 2 * MOVE + assemblerTicks());
            helper.assertTrue(assembler.orders().size() == AssemblyQueue.MAX && assembler.orders().getFirst().target() == 2 && assembler.orders().getFirst().wright() != null,
                    "The Scout did not come first in line: " + assembler.orders());
            load(assembler, 2, 1);
            run(assembler, 5);
            helper.assertTrue(assembler.job() != null && !assembler.full() && assembler.order(1, 1, player) == 1, "In its last step it still keeps a place");
        });
    }

    @GameTest(template = "test_empty")
    public static void twoInLineAreDoneOneAfterTheOther(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            for (int tier = 1; tier <= 3; tier++) {
                load(assembler, tier, 2);
            }
            helper.assertTrue(assembler.order(3, 2, player) == 2, "Not ordered");
            UUID first = assembler.orders().getFirst().id();
            run(assembler, 2 * MOVE + 3 * assemblerTicks());
            helper.assertTrue(assembler.job() != null && assembler.job().id().equals(first) && assembler.orders().size() == 1, "The first was not done in one go");
            // The first one is put down before the second comes.
            run(assembler, 3 * MOVE + 3 * assemblerTicks() + 10);
            helper.assertTrue(assembler.done().size() == 1 && assembler.done().getFirst().getCount() == 2 && WrightItem.parts(assembler.done().getFirst()).equals(whole(3)), "Not two Vectors: " + assembler.done());
        });
    }

    @GameTest(template = "test_empty")
    public static void everyStepNeedsItsResearch(GameTestHelper helper) {
        var player = fake(helper);
        var assembler = assembler(helper, null);
        assembler.own(player.getUUID());
        for (int tier : new int[] {2, 4}) {
            for (PartSlot part : PartSlot.values()) {
                ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), Research.partNode(part, tier));
            }
        }
        helper.assertTrue(assembler.missingResearch(2, player) == null && assembler.missingResearch(3, player) != null && assembler.missingResearch(4, player) != null, "Vector is not needed for a Tempest");
        helper.assertTrue(assembler.order(4, 1, player) == 0 && assembler.orders().isEmpty(), "Ordered with no research for the step between");
        player.getInventory().setItem(0, WrightItem.tierStack(3));
        helper.assertTrue(assembler.missingResearch(4, player) == null && assembler.order(4, 1, player) == 1, "A Vector does not need the steps it has behind it");
        player.getInventory().clearContent();
        helper.succeed();
    }

    /** In Creative it is as in Survival; a Spectator orders nothing and keeps their wright. */
    @GameTest(template = "test_empty")
    public static void creativeAndSpectator(GameTestHelper helper) {
        online(helper, player -> {
            for (GameType type : new GameType[] {GameType.SPECTATOR, GameType.CREATIVE}) {
                player.setGameMode(type);
                var assembler = assembler(helper, player);
                charge(assembler, FULL);
                load(assembler, 2, 1);
                load(assembler, 3, 1);
                player.getInventory().setItem(5, WrightItem.tierStack(1));
                var menu = assembler.createMenu(1, player.getInventory(), player);
                boolean ordered = menu.clickMenuButton(player, AdvancedAssemblerMenu.order(3, 1));
                boolean spectates = type == GameType.SPECTATOR;
                helper.assertTrue(ordered != spectates && player.getInventory().getItem(5).isEmpty() != spectates, type + " ordered " + ordered);
                run(assembler, 2 * MOVE + 2 * assemblerTicks() + 5);
                helper.assertTrue(spectates ? assembler.done().isEmpty() : WrightItem.parts(assembler.done().getFirst()).equals(whole(3)), type + " got " + assembler.done());
            }
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
        });
    }

    // ------------------------------------------------------------------ the bench and the ring

    /** One that is built or upgraded here never uses the ring, and rests on the bench until it is taken. Only the bare chassis of a new one comes as a part. */
    @GameTest(template = "test_empty")
    public static void aLocalWrightRestsOnTheBench(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 1);
            put(assembler, WrightItem.stack(whole(1), "Berta", 1));
            helper.assertTrue(assembler.order(2, 1, player) == 1 && assembler.laid().isEmpty(), "Not ordered");
            for (int i = 0; i < 2 * MOVE + assemblerTicks() + 1; i++) {
                run(assembler, 1);
                helper.assertFalse(assembler.ring(), "It uses the ring while " + assembler.mode());
            }
            run(assembler, 5);
            ItemStack made = assembler.wrights().getStackInSlot(OUT);
            helper.assertTrue(ItemStack.isSameItemSameComponents(assembler.laid(), made), "It does not rest on the bench: " + assembler.laid());
            // The client is told, and it is there after a reload.
            var tag = assembler.getUpdateTag(helper.getLevel().registryAccess());
            helper.assertTrue(tag.contains("Laid"), "The client is not told");
            assembler = reload(helper, assembler, each -> {
            });
            helper.assertTrue(ItemStack.isSameItemSameComponents(assembler.laid(), made), "It is gone after a reload");
            assembler.wrights().extractItem(OUT, 1, false);
            run(assembler, 12);
            helper.assertTrue(assembler.laid().isEmpty(), "It still lies there when it has been taken out");
        });
    }

    @GameTest(template = "test_empty")
    public static void aComponentIsLaidAside(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            feed(helper, assembler, Items.IRON_INGOT, 8);
            var recipe = AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), ModItems.PLATINGS.get(1).get());
            helper.assertTrue(assembler.order(recipe, 1) == 1, "Not ordered");
            for (int i = 0; i < WrightsGameTestsAssembler.whole(); i++) {
                run(assembler, 1);
                helper.assertFalse(assembler.ring(), "A plating goes through the ring");
            }
            helper.assertTrue(assembler.laidItem().is(ModItems.PLATINGS.get(1).get()), "It is not laid aside");
        });
    }

    /** One that was sent from its port comes and goes through the ring, one tier at a time. */
    @GameTest(template = "test_empty")
    public static void aSentWrightStillFliesHomeThroughTheRing(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Berta"));
            helper.assertTrue(AssemblyTransfers.sendBay(player, home(helper, player, port), 0) == AssemblyTransfers.Send.SENT, "Not sent");
            helper.assertTrue(assembler.orders().getFirst().goal() == 2, "It goes further than one tier");
            charge(assembler, FULL);
            load(assembler, 2, 1);
            load(assembler, 3, 1);
            List<Mode> ring = new ArrayList<>();
            for (int i = 0; i < WrightsGameTestsAssembler.whole(); i++) {
                run(assembler, 1);
                if (assembler.ring() && !ring.contains(assembler.mode())) {
                    ring.add(assembler.mode());
                }
            }
            helper.assertTrue(ring.equals(List.of(Mode.ARRIVING, Mode.LEAVING)), "It used the ring while " + ring);
            helper.assertTrue(port.swarm().units().size() == 1 && port.swarm().units().getFirst().parts().equals(whole(2)) && assembler.laid().isEmpty() && assembler.done().isEmpty(), "It is not home as a Ranger");
        });
    }

    // ------------------------------------------------------------------ the screen's slots

    /** From the first tab a click takes a finished wright; from the second, Shift-click puts one in to be upgraded. */
    @GameTest(template = "test_empty")
    public static void finishedWrightsAreTakenFromTheirOwnSlots(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            assembler.wrights().setStackInSlot(OUT, WrightItem.stack(whole(3), "Berta", 1));
            assembler.wrights().setStackInSlot(AdvancedAssemblerBlockEntity.GOODS, new ItemStack(ModItems.CARRY_MODULE.get()));
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, player.getInventory(), player);
            int slot = AdvancedAssemblerMenu.wrightSlot(OUT);
            helper.assertTrue(menu.slots.get(slot).getItem().getItem() instanceof WrightItem && !menu.slots.get(slot).mayPlace(WrightItem.tierStack(1)), "Not the finished slot");
            menu.quickMoveStack(player, slot);
            helper.assertTrue(assembler.wrights().getStackInSlot(OUT).isEmpty() && player.getInventory().countItem(ModItems.WRIGHT.get()) == 1, "Not taken");
            for (var each : menu.slots) {
                if (each.container == player.getInventory() && each.getItem().getItem() instanceof WrightItem) {
                    menu.quickMoveStack(player, each.index);
                }
            }
            helper.assertTrue("Berta".equals(WrightItem.nameOf(assembler.wrights().getStackInSlot(0))), "Not put in to be upgraded");
        });
    }

    /** Put all in goes by the rules of Shift-click, but leaves the hotbar and the wrights. */
    @GameTest(template = "test_empty")
    public static void putAllInMovesWhatBelongsThere(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var bag = player.getInventory();
            var material = new ItemStack(assembler.supplies().belongs(0), 7);
            bag.setItem(0, new ItemStack(PartSlot.CORE.item(2), 2));
            bag.setItem(9, new ItemStack(PartSlot.CORE.item(2), 3));
            bag.setItem(10, material.copy());
            bag.setItem(11, new ItemStack(Items.STICK, 5));
            bag.setItem(12, WrightItem.stack(whole(2), "Berta", 1));
            bag.setItem(35, new ItemStack(PartSlot.ROTOR.item(3), 4));
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, bag, player);
            helper.assertTrue(menu.canPutAllIn() && menu.clickMenuButton(player, AdvancedAssemblerMenu.putAllIn()), "Nothing was put in");
            helper.assertTrue(menu.inStock(PartSlot.CORE, 2) == 3 && menu.inStock(PartSlot.ROTOR, 3) == 4 && menu.inStock(material.getItem()) == 7, "Not all of it is in the assembler");
            helper.assertTrue(bag.getItem(9).isEmpty() && bag.getItem(10).isEmpty() && bag.getItem(35).isEmpty(), "It is in the inventory too");
            helper.assertTrue(bag.getItem(0).getCount() == 2, "It took from the hotbar");
            helper.assertTrue(bag.getItem(11).getCount() == 5 && "Berta".equals(WrightItem.nameOf(bag.getItem(12))) && assembler.wrights().getStackInSlot(0).isEmpty(), "It took what it should leave");
            helper.assertFalse(menu.canPutAllIn() || menu.clickMenuButton(player, AdvancedAssemblerMenu.putAllIn()), "There is more to put in");
        });
    }

    /** What there is no room for stays with the player. */
    @GameTest(template = "test_empty")
    public static void putAllInLosesNothingWhenItIsFull(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            Item core = PartSlot.CORE.item(2);
            int most = new ItemStack(core).getMaxStackSize();
            assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.CORE, 2), new ItemStack(core, most - 1));
            player.getInventory().setItem(20, new ItemStack(core, 3));
            player.getInventory().setItem(21, new ItemStack(core, 2));
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, player.getInventory(), player);
            menu.clickMenuButton(player, AdvancedAssemblerMenu.putAllIn());
            helper.assertTrue(menu.inStock(core) == most && player.getInventory().countItem(core) == 4, "In it " + menu.inStock(core) + ", left " + player.getInventory().countItem(core));
        });
    }

    /** Every slot almost full, in Creative too: what fits goes in, the rest stays, and the number of each item is as before. */
    @GameTest(template = "test_empty")
    public static void putAllInKeepsTheCountWhenItIsNearlyFull(GameTestHelper helper) {
        online(helper, player -> {
            for (var mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                player.setGameMode(mode);
                var assembler = assembler(helper, player);
                var bag = player.getInventory();
                bag.clearContent();
                Item material = assembler.supplies().belongs(0);
                Item other = assembler.supplies().belongs(1);
                Item rotor = PartSlot.ROTOR.item(3);
                int most = new ItemStack(material).getMaxStackSize();
                int full = new ItemStack(rotor).getMaxStackSize();
                assembler.supplies().setStackInSlot(0, new ItemStack(material, most - 2));
                assembler.supplies().setStackInSlot(1, new ItemStack(other, new ItemStack(other).getMaxStackSize()));
                assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(PartSlot.ROTOR, 3), new ItemStack(rotor, full - 1));
                for (int slot = 0; slot < 36; slot++) {
                    bag.setItem(slot, new ItemStack(slot % 3 == 0 ? material : slot % 3 == 1 ? other : rotor, 5));
                }
                // One with a name is another thing than the material, and would lose its name in there.
                var named = new ItemStack(material, 3);
                named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
                bag.setItem(35, named);
                bag.setItem(34, WrightItem.stack(whole(3), "Berta", 1));
                var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, bag, player);
                int materials = menu.inStock(material) + bag.countItem(material);
                int others = menu.inStock(other) + bag.countItem(other);
                int rotors = menu.inStock(rotor) + bag.countItem(rotor);
                helper.assertTrue(menu.clickMenuButton(player, AdvancedAssemblerMenu.putAllIn()), mode + ": nothing was put in");
                helper.assertFalse(menu.clickMenuButton(player, AdvancedAssemblerMenu.putAllIn()), mode + ": more went in the second time");
                helper.assertTrue(menu.inStock(material) == most && menu.inStock(rotor) == full, mode + ": it is not filled up");
                helper.assertTrue(menu.inStock(material) + bag.countItem(material) == materials && menu.inStock(other) + bag.countItem(other) == others
                        && menu.inStock(rotor) + bag.countItem(rotor) == rotors, mode + ": the number of items changed");
                for (int slot = 0; slot < 9; slot++) {
                    helper.assertTrue(bag.getItem(slot).getCount() == 5, mode + ": it took from the hotbar");
                }
                helper.assertTrue(ItemStack.matches(named, bag.getItem(35)) && bag.getItem(35).getCount() == 3 && "Berta".equals(WrightItem.nameOf(bag.getItem(34))), mode + ": it took what it should leave");
            }
            player.setGameMode(GameType.SURVIVAL);
        });
    }

    /** In Creative the game's own way of giving throws away what does not fit. With a full inventory all stays where it was. */
    @GameTest(template = "test_empty")
    public static void nothingIsLostWhenTheInventoryIsFull(GameTestHelper helper) {
        online(helper, player -> {
            for (var mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                player.setGameMode(mode);
                var assembler = assembler(helper, player);
                var bag = player.getInventory();
                for (int slot = 0; slot < 36; slot++) {
                    bag.setItem(slot, new ItemStack(Items.STICK, 64));
                }
                bag.setItem(20, WrightItem.stack(whole(2), "Berta", 1));
                assembler.wrights().setStackInSlot(OUT, WrightItem.stack(whole(4), "Dora", 1));
                var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, bag, player);
                menu.quickMoveStack(player, AdvancedAssemblerMenu.wrightSlot(OUT));
                helper.assertTrue("Dora".equals(WrightItem.nameOf(assembler.wrights().getStackInSlot(OUT))), mode + ": the finished wright is gone");
                helper.assertTrue(menu.clickMenuButton(player, AdvancedAssemblerMenu.putWright(3)) && bag.getItem(20).isEmpty(), mode + ": it was not put in");
                bag.setItem(20, new ItemStack(Items.STICK, 64));
                menu.quickMoveStack(player, AdvancedAssemblerMenu.wrightSlot(0));
                helper.assertTrue("Berta".equals(WrightItem.nameOf(assembler.wrights().getStackInSlot(0))), mode + ": the wright to upgrade is gone");
                helper.assertTrue(bag.countItem(Items.STICK) == 36 * 64, mode + ": the inventory changed");
            }
            player.setGameMode(GameType.SURVIVAL);
        });
    }

    /** The Build tab does not show the inventory, so a click on the empty slot takes the best wright for that tier out of it. */
    @GameTest(template = "test_empty")
    public static void aClickPutsTheBestWrightInToBeUpgraded(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var bag = player.getInventory();
            bag.setItem(3, WrightItem.stack(whole(1), "Anna", 1));
            bag.setItem(14, WrightItem.stack(whole(2), "Berta", 1));
            bag.setItem(15, WrightItem.stack(whole(4), "Carl", 1));
            // A finished one in the assembler is not in the way.
            assembler.wrights().setStackInSlot(OUT, WrightItem.stack(whole(2), "Dora", 1));
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, bag, player);
            helper.assertFalse(menu.clickMenuButton(player, AdvancedAssemblerMenu.putWright(1)), "Something becomes a Scout");
            helper.assertTrue(menu.clickMenuButton(player, AdvancedAssemblerMenu.putWright(3)), "Nothing was put in");
            helper.assertTrue("Berta".equals(WrightItem.nameOf(assembler.wrights().getStackInSlot(0))) && bag.getItem(14).isEmpty(), "Not the best one below a Vector");
            helper.assertFalse(menu.clickMenuButton(player, AdvancedAssemblerMenu.putWright(5)), "It put one on top of another");
            helper.assertTrue(bag.countItem(ModItems.WRIGHT.get()) == 2, "Wrights in the inventory: " + bag.countItem(ModItems.WRIGHT.get()));
            menu.quickMoveStack(player, AdvancedAssemblerMenu.wrightSlot(0));
            helper.assertTrue(assembler.wrights().getStackInSlot(0).isEmpty() && bag.countItem(ModItems.WRIGHT.get()) == 3, "It cannot be taken out");
        });
    }

    /** One with mixed parts is made whole by the same slot, when there is no whole one. */
    @GameTest(template = "test_empty")
    public static void aClickAlsoPutsInAWrightWithMixedParts(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            player.getInventory().setItem(20, WrightItem.stack(new Loadout(2, 1, 2, 2), "Mixed", 1));
            int target = AdvancedAssemblerBlockEntity.targetOf(player.getInventory().getItem(20));
            helper.assertTrue(target == 2, "It becomes " + target);
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, player.getInventory(), player);
            helper.assertTrue(menu.clickMenuButton(player, AdvancedAssemblerMenu.putWright(3)) && "Mixed".equals(WrightItem.nameOf(assembler.wrights().getStackInSlot(0))), "Not put in");
        });
    }

    /** Which slots are there on each tab. What is finished is on all of them. */
    @GameTest(template = "test_empty")
    public static void eachTabShowsItsOwnSlots(GameTestHelper helper) {
        online(helper, player -> {
            var menu = (AdvancedAssemblerMenu) assembler(helper, player).createMenu(1, player.getInventory(), player);
            for (var shown : AdvancedAssemblerMenu.Shown.values()) {
                menu.show(shown);
                boolean storage = shown == AdvancedAssemblerMenu.Shown.STORAGE;
                for (var slot : menu.slots) {
                    int wright = slot.index - AdvancedAssemblerMenu.wrightSlot(0);
                    boolean own = wright >= 0 && wright < AdvancedAssemblerBlockEntity.WRIGHT_SLOTS;
                    boolean material = slot.index >= AdvancedAssemblerBlockEntity.STOCK && wright < 0;
                    boolean there = own ? wright > 0 || shown == AdvancedAssemblerMenu.Shown.WRIGHT
                            : storage && (!material || menu.supplies().belongs(slot.index - AdvancedAssemblerBlockEntity.STOCK) != null);
                    helper.assertTrue(slot.isActive() == there, "Slot " + slot.index + " on " + shown);
                }
            }
        });
    }

    /** The window's size moves the slots, and turns the materials to other pages. They stay the same slots. */
    @GameTest(template = "test_empty")
    public static void slotsKeepTheirNumbersWhenTheyMove(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            assembler.stock().setStackInSlot(3, new ItemStack(PartSlot.values()[0].item(4), 2));
            var menu = (AdvancedAssemblerMenu) assembler.createMenu(1, player.getInventory(), player);
            menu.show(AdvancedAssemblerMenu.Shown.STORAGE);
            menu.place(slot -> 5 * slot, slot -> 7 * slot, 10);
            for (int i = 0; i < menu.slots.size(); i++) {
                var slot = menu.slots.get(i);
                helper.assertTrue(slot.index == i && slot.x == 5 * i && slot.y == 7 * i, "Slot " + i + " is number " + slot.index);
            }
            helper.assertTrue(menu.slots.get(3).getItem().getCount() == 2, "The part is gone");
            int first = AdvancedAssemblerBlockEntity.STOCK;
            helper.assertTrue(menu.supplyPages() == Math.ceilDiv(menu.supplies().used(), 10) && menu.slots.get(first).isActive() && !menu.slots.get(first + 10).isActive(), "Not the first page");
            menu.showSupplies(1);
            helper.assertTrue(!menu.slots.get(first).isActive() && menu.slots.get(first + 10).isActive(), "Not the second page");
            menu.place(slot -> 0, slot -> 0, 45);
            helper.assertTrue(menu.supplyPage() == 0 && menu.slots.get(first).isActive(), "It shows a page that is gone");
        });
    }

    // ------------------------------------------------------------------ digital storage

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void ae2SuppliesEveryStep(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        supplied(helper, DigitalLink.Kind.AE2, pos -> WrightsGameTestsAe2Network.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CORE.item(3))));
    }

    @GameTest(template = "test_empty", timeoutTicks = 700)
    public static void refinedStorageSuppliesEveryStep(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        supplied(helper, DigitalLink.Kind.RS, pos -> WrightsGameTestsRsNetwork.build(helper, pos, new ItemStack(Items.STONE), new ItemStack(PartSlot.CORE.item(3))));
    }

    /** All parts of a Vector's three steps lie in the network, but for the last core, which it makes once. That is asked for at once, not when its step comes. */
    private static void supplied(GameTestHelper helper, DigitalLink.Kind kind, Consumer<BlockPos> network) {
        var level = helper.getLevel();
        var player = login(helper);
        research(helper, player);
        var assembler = assembler(helper, player);
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
        network.accept(pos);
        var link = new DigitalLink(kind, GlobalPos.of(level.dimension(), pos));
        SchematicLibrary.get(level.getServer()).setDigital(player.getUUID(), link);
        charge(assembler, FULL);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(DigitalNetworks.online(level, link), kind + " is not online");
            into(player, link, new ItemStack(Items.STONE, 16));
            for (int tier = 1; tier <= 3; tier++) {
                for (PartSlot part : PartSlot.values()) {
                    if (tier < 3 || part != PartSlot.CORE) {
                        into(player, link, new ItemStack(part.item(tier), part.perWright()));
                    }
                }
            }
            helper.assertTrue(assembler.order(3, 1, player) == 1, "Not ordered");
        });
        helper.runAfterDelay(130, () -> {
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            helper.assertTrue(AdvancedAssemblerBlockEntity.count(chest, Items.STONE) == 1, kind + " was not asked for the last core at the start, but for " + AdvancedAssemblerBlockEntity.count(chest, Items.STONE));
        });
        helper.runAfterDelay(330, () -> {
            var chest = level.getCapability(Capabilities.ItemHandler.BLOCK, pos.above(2), Direction.UP);
            helper.assertTrue(AdvancedAssemblerBlockEntity.count(chest, Items.STONE) == 1, kind + " was asked again");
            helper.assertTrue(assembler.job() == null && assembler.orders().size() == 1 && assembler.orders().getFirst().target() == 3, "It does not wait as a Ranger: " + assembler.job() + assembler.orders());
            into(player, link, new ItemStack(PartSlot.CORE.item(3)));
        });
        helper.runAfterDelay(520, () -> {
            var done = List.copyOf(assembler.done());
            logout(player);
            helper.assertTrue(done.stream().anyMatch(each -> each.getItem() instanceof WrightItem && WrightItem.parts(each).equals(whole(3))), "No Vector from " + kind + ": " + done);
            helper.succeed();
        });
    }
}
