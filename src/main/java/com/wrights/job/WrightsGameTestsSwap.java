package com.wrights.job;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.AABB;

import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.AssemblyTransfers.Send;
import com.wrights.drone.DockRecovery;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.PlacedPortManage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.drone.WrightportOps;
import com.wrights.drone.WrightportPlaces;
import com.wrights.entity.DroneEntity;
import com.wrights.entity.ModEntities;
import com.wrights.item.ModDataComponents;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Ids;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.recipe.AssemblerRecipe;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** Parts are changed in an assembler and nowhere else, and a wright keeps all it carries wherever it goes. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSwap {
    /** What a packet from before said: build a chassis, fit the next part, take a part out; and in bulk the best parts or one part. */
    private static final int[] OLD_EDITS = {0, 20, 21, 22, 23, 30, 31, 32, 33};
    private static final int[] OLD_BATCHES = {3, 40, 41, 42, 43};
    private static final Loadout MIXED = new Loadout(2, 1, 3, 5);

    private WrightsGameTestsSwap() {
    }

    // ------------------------------------------------------------------ the three ways to a port

    /** One way to give orders to a port: from the open hangar, from the list of ports, or to a personal port. */
    private record Way(String name, Supplier<Swarm> swarm, Consumer<Swarm> set, BiConsumer<Integer, Integer> edit, Batch batch) {
    }

    private interface Batch {
        void run(int action, int value, int... units);
    }

    private static List<Way> ways(GameTestHelper helper, ServerPlayer player) {
        var port = port(helper, player);
        BlockPos pos = port.getBlockPos();
        String dimension = Ids.of(helper.getLevel().dimension()).toString();
        player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
        var spot = WrightportPlaces.list(player).getFirst();
        return List.of(
                new Way("the hangar", port::swarm, port::setSwarm,
                        (action, unit) -> inMenu(player, pos, menu -> WrightportOps.apply(player, menu, action, unit)),
                        (action, value, units) -> inMenu(player, pos, menu -> WrightportOps.batch(player, menu, action, value, units))),
                new Way("the list of ports", port::swarm, port::setSwarm,
                        (action, unit) -> PlacedPortManage.edit(player, dimension, pos, action, unit),
                        (action, value, units) -> PlacedPortManage.batch(player, dimension, pos, action, value, units)),
                new Way("the personal port", () -> Swarm.from(player.getInventory().getItem(8)), swarm -> Swarm.write(player.getInventory().getItem(8), swarm),
                        (action, unit) -> HangarOps.editPort(player, spot.kind(), spot.index(), action, unit),
                        (action, value, units) -> HangarOps.batchPort(player, spot.kind(), spot.index(), action, value, units)));
    }

    private static void inMenu(ServerPlayer player, BlockPos pos, Consumer<WrightportMenu> body) {
        var menu = new WrightportMenu(1, player.getInventory(), pos);
        player.containerMenu = menu;
        body.accept(menu);
        player.containerMenu = player.inventoryMenu;
    }

    private static List<ItemStack> bag(ServerPlayer player) {
        return Players.items(player.getInventory()).stream().filter(stack -> !stack.is(ModItems.PERSONAL_WRIGHTPORT.get())).map(ItemStack::copy).toList();
    }

    private static boolean same(List<ItemStack> a, List<ItemStack> b) {
        return ItemStack.listMatches(a, b);
    }

    private static void clearBag(ServerPlayer player) {
        for (int i = 0; i < Players.items(player.getInventory()).size(); i++) {
            if (i != 8) {
                Players.items(player.getInventory()).set(i, ItemStack.EMPTY);
            }
        }
    }

    // ------------------------------------------------------------------ a wright with something more on it

    private static ItemStack tagged(Loadout parts, String name) {
        ItemStack stack = WrightItem.stack(parts, name, 1);
        CompoundTag tag = new CompoundTag();
        tag.putString("other_mod", "keep me");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("From my first base"))));
        return stack;
    }

    private static void kept(GameTestHelper helper, ItemStack stack, Loadout parts, String name, String where) {
        helper.assertTrue(ItemStack.matches(stack, tagged(parts, name)), "Not all of it was kept " + where + ": " + stack.getComponentsPatch());
    }

    private static void kept(GameTestHelper helper, Swarm swarm, int bay, Loadout parts, String name, String where) {
        helper.assertTrue(swarm.units().size() > bay, "Not there: " + where);
        kept(helper, WrightItem.stack(swarm.units().get(bay)), parts, name, where);
    }

    // ------------------------------------------------------------------ the old ways are gone

    @GameTest(template = "test_empty")
    public static void hangarRefusesPartActions(GameTestHelper helper) {
        online(helper, player -> {
            for (Way way : ways(helper, player)) {
                clearBag(player);
                int slot = 9;
                for (PartSlot part : PartSlot.values()) {
                    for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                        player.getInventory().setItem(slot++, new ItemStack(part.item(tier), 16));
                    }
                }
                way.set.accept(Swarm.EMPTY.addUnit(MIXED, "Mixed").addUnit(Loadout.FRAME, "Bare").addUnit(Loadout.SCOUT, ""));
                Swarm before = way.swarm.get();
                var bag = bag(player);
                for (int unit = 0; unit < 3; unit++) {
                    for (int action : OLD_EDITS) {
                        way.edit.accept(action, unit);
                        helper.assertTrue(way.swarm.get().equals(before) && same(bag, bag(player)), way.name + " still does edit " + action + " to bay " + unit);
                    }
                }
                for (int action : OLD_BATCHES) {
                    for (int value = 0; value <= WrightTier.APEX; value++) {
                        way.batch.run(action, value, 0, 1, 2);
                        way.batch.run(action, value, 0);
                        helper.assertTrue(way.swarm.get().equals(before) && same(bag, bag(player)), way.name + " still does batch " + action + " with " + value);
                    }
                }
                way.set.accept(Swarm.EMPTY);
            }
        });
    }

    /** Everything else the ports did before, in each of the three ways. */
    @GameTest(template = "test_empty")
    public static void hangarKeepsAllItsOtherActions(GameTestHelper helper) {
        online(helper, player -> {
            for (Way way : ways(helper, player)) {
                clearBag(player);
                way.set.accept(Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(MIXED, "B").addUnit(Loadout.SCOUT, "C").addUnit(Loadout.SCOUT, "D"));
                way.edit.accept(HangarOps.UP, 1);
                helper.assertTrue(names(way).equals("B A C D"), way.name + ": up gave " + names(way));
                way.edit.accept(HangarOps.DOWN, 0);
                helper.assertTrue(names(way).equals("A B C D"), way.name + ": down gave " + names(way));
                way.edit.accept(HangarOps.ASSIGN, 3);
                helper.assertTrue(way.swarm.get().assignCount() == 3, way.name + ": assign");
                way.edit.accept(HangarOps.TAKE, 1);
                helper.assertTrue(names(way).equals("A C D") && Players.items(player.getInventory()).stream()
                        .anyMatch(stack -> stack.getItem() instanceof WrightItem && WrightItem.parts(stack).equals(MIXED)), way.name + ": take");
                way.batch.run(HangarOps.ADD_STOCK, 1);
                helper.assertTrue(names(way).equals("A C D B"), way.name + ": add from the bag gave " + names(way));
                way.batch.run(HangarOps.TAKE_MARKED, 0, 0, 2);
                helper.assertTrue(names(way).equals("C B"), way.name + ": take marked gave " + names(way));
                way.edit.accept(HangarOps.INSERT, HangarOps.ONE);
                helper.assertTrue(way.swarm.get().units().size() == 3, way.name + ": insert");
                way.edit.accept(HangarOps.EXTRACT, HangarOps.ALL);
                helper.assertTrue(way.swarm.get().units().isEmpty(), way.name + ": extract");
                way.batch.run(HangarOps.ADD_COUNT, 2);
                helper.assertTrue(way.swarm.get().units().size() == 2, way.name + ": add a number");
                way.edit.accept(HangarOps.REMOVE, 0);
                helper.assertTrue(way.swarm.get().units().size() == 1, way.name + ": remove");
                way.set.accept(Swarm.EMPTY);
            }
        });
    }

    private static String names(Way way) {
        return String.join(" ", way.swarm.get().units().stream().map(Swarm.Unit::name).toList());
    }

    @GameTest(template = "test_empty")
    public static void aFullInventoryKeepsTheWrightInItsBay(GameTestHelper helper) {
        online(helper, player -> {
            for (Way way : ways(helper, player)) {
                for (int i = 0; i < Players.items(player.getInventory()).size(); i++) {
                    if (i != 8) {
                        Players.items(player.getInventory()).set(i, new ItemStack(Items.DIRT, 64));
                    }
                }
                way.set.accept(Swarm.EMPTY.addUnit(MIXED, "A").addUnit(Loadout.SCOUT, "B"));
                Swarm before = way.swarm.get();
                way.edit.accept(HangarOps.TAKE, 0);
                way.edit.accept(HangarOps.EXTRACT, HangarOps.ALL);
                way.batch.run(HangarOps.TAKE_MARKED, 0, 0, 1);
                helper.assertTrue(way.swarm.get().equals(before), way.name + " lost a wright: " + names(way));
                way.set.accept(Swarm.EMPTY);
            }
        });
    }

    @GameTest(template = "test_empty")
    public static void aRightClickFitsNoPart(GameTestHelper helper) {
        online(helper, player -> {
            for (Loadout parts : List.of(Loadout.SCOUT, Loadout.FRAME, MIXED)) {
                for (PartSlot part : PartSlot.values()) {
                    for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                        ItemStack wright = WrightItem.stack(parts, "", 1);
                        ItemStack held = new ItemStack(part.item(tier), 8);
                        player.getInventory().setItem(0, wright);
                        boolean done = wright.overrideOtherStackedOnMe(held, new Slot(player.getInventory(), 0, 0, 0), ClickAction.SECONDARY, player, SlotAccess.NULL);
                        helper.assertTrue(!done && held.getCount() == 8 && WrightItem.parts(wright).equals(parts), "Fitted " + held + " to " + parts);
                    }
                }
            }
        });
    }

    @GameTest(template = "test_empty")
    public static void noCraftingGridMakesAWright(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            helper.assertTrue(!recipe.value().getResultItem(level.registryAccess()).is(ModItems.WRIGHT.get()), recipe.id() + " makes a wright");
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ mixed wrights

    @GameTest(template = "test_empty")
    public static void mixedWrightStillFlies(GameTestHelper helper) {
        online(helper, player -> {
            Way way = ways(helper, player).getFirst();
            BlockPos near = helper.absolutePos(new BlockPos(3, 1, 4));
            player.setPos(near.getX(), near.getY(), near.getZ());
            way.set.accept(Swarm.EMPTY.addUnit(MIXED, "Mixed"));
            // A new port is empty, and one without power is not free.
            helper.assertTrue(CrewRoster.freeWrightCount(player) == 0, "It is free for work without power");
            var home = com.wrights.drone.WrightHomes.nearby(player).ports().getFirst().pos();
            ((com.wrights.block.WrightportBlockEntity) helper.getLevel().getBlockEntity(home)).energyStorage().loadAmount(100_000);
            helper.assertTrue(CrewRoster.freeWrightCount(player) == 1, "It is not free for work");
            way.set.accept(way.swarm.get().addUnit(new Loadout(1, 1, 1, 1, 2), "Broken"));
            helper.assertTrue(CrewRoster.freeWrightCount(player) == 1 && CrewRoster.storedWrightCount(player) == 2, "One that misses parts counts as free for work");
            var unit = way.swarm.get().units().getFirst();
            helper.assertTrue(unit.parts().equals(MIXED) && unit.parts().complete() && unit.rotor() == 2 && unit.fabricator() == 1 && unit.core() == 3, "Its parts changed: " + unit);
        });
    }

    /** As a world saved it before: mixed and unfinished wrights in a port, and an item from before there were parts. */
    @GameTest(template = "test_empty")
    public static void anOldWorldKeepsItsMixedWrights(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            var registries = helper.getLevel().registryAccess();
            Swarm old = read(helper, """
                    {assign:1,units:[
                    {id:[I;1,2,3,4],name:"Mixed",parts:{rotor:2,fabricator:1,core:3,chassis:5,rotors:4}},
                    {id:[I;1,2,3,5],name:"Two rotors",parts:{rotor:1,fabricator:0,core:1,chassis:4,rotors:2}},
                    {id:[I;1,2,3,6],speed:3,power:2}]}""");
            helper.assertTrue(old.units().size() == 3 && old.units().getFirst().parts().equals(MIXED)
                    && old.units().get(1).parts().equals(new Loadout(1, 0, 1, 4, 2)), "Read as " + old);
            port.setSwarm(old);
            Levels.load(port, port.saveWithoutMetadata(registries), registries);
            helper.assertTrue(port.swarm().equals(old), "Changed by a reload: " + port.swarm());
            ItemStack retired = new ItemStack(ModItems.WRIGHT.get());
            retired.set(ModDataComponents.RETIRED_WRIGHT_TIER.get(), 3);
            helper.assertTrue(WrightItem.parts(retired).rotor() == 3, "The oldest item lost its rotors");
            // Both go to the assembler as they are, and come home whole, of the tier of their chassis.
            for (int bay = 0; bay < 2; bay++) {
                helper.assertTrue(AssemblyTransfers.sendBay(player, home(helper, player, port), 0) == Send.SENT, "Bay " + bay + " was refused");
            }
            charge(assembler, FULL);
            load(assembler, 5, 1);
            load(assembler, 4, 1);
            run(assembler, 2 * (2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks()) + 25);
            for (int tier : new int[] {5, 4}) {
                UUID id = old.units().get(5 - tier).id();
                var home = port.swarm().units().stream().filter(unit -> unit.id().equals(id)).findFirst().orElse(null);
                helper.assertTrue(home != null && home.parts().equals(AssemblyPlan.result(tier)), "Not whole at home with its id: " + port.swarm());
            }
            // The chassis stay, so one of each new one is over. All the old parts are here.
            helper.assertTrue(stock(assembler, PartSlot.CHASSIS, 5) == 1 && stock(assembler, PartSlot.CHASSIS, 4) == 1, "Used a chassis");
            helper.assertTrue(stock(assembler, PartSlot.ROTOR, 2) == 4 && stock(assembler, PartSlot.FABRICATOR, 1) == 1 && stock(assembler, PartSlot.CORE, 3) == 1
                    && stock(assembler, PartSlot.ROTOR, 1) == 2 && stock(assembler, PartSlot.CORE, 1) == 1, "Old parts were lost");
        });
    }

    private static Swarm read(GameTestHelper helper, String text) {
        try {
            return Swarm.CODEC.parse(helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), TagParser.parseTag(text)).getOrThrow();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Only the parts that differ from the chassis are used, and they come back; then it can go up a tier. Up to Vector in the Basic one. */
    @GameTest(template = "test_empty")
    public static void theBasicAssemblerMakesAMixedWrightWhole(GameTestHelper helper) {
        var player = fake(helper);
        research(helper, player);
        for (Loadout parts : List.of(Loadout.FRAME, new Loadout(1, 0, 1, 1, 3), new Loadout(1, 2, 1, 2), new Loadout(2, 3, 1, 3, 1), new Loadout(0, 0, 0, 3))) {
            var bench = bench(helper);
            int tier = parts.chassis();
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, tagged(parts, "Berta"));
            for (PartSlot slot : PartSlot.values()) {
                bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), new ItemStack(slot.item(tier), 8));
            }
            helper.assertTrue(bench.start(player), "Did not start on " + parts);
            finish(bench);
            kept(helper, bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT), AssemblyPlan.result(tier), "Berta", "when " + parts + " was made whole");
            for (PartSlot slot : PartSlot.values()) {
                int used = 8 - bench.items().getStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal()).getCount();
                boolean keeps = parts.tier(slot) == tier;
                helper.assertTrue(used == slot.perWright() - (keeps ? parts.count(slot) : 0), parts + " used " + used + " " + slot);
                int back = 0;
                for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
                    ItemStack stack = bench.items().getStackInSlot(i);
                    back += parts.has(slot) && stack.is(slot.item(parts.tier(slot))) ? stack.getCount() : 0;
                }
                helper.assertTrue(back == (keeps ? 0 : parts.count(slot)), parts + " gave back " + back + " " + slot);
            }
        }
        helper.succeed();
    }

    /** A chassis above Vector is not for the Basic Assembler. It leaves the wright as it was, and the Advanced one makes it whole. */
    @GameTest(template = "test_empty")
    public static void theAdvancedAssemblerMakesTheRestWhole(GameTestHelper helper) {
        var player = fake(helper);
        for (Loadout parts : List.of(new Loadout(1, 1, 1, 4), MIXED, new Loadout(5, 4, 0, 5, 3), new Loadout(0, 0, 0, 4), Loadout.FRAME, new Loadout(1, 2, 1, 2))) {
            int tier = parts.chassis();
            if (tier > AssemblyPlan.BASIC_TOP) {
                var bench = bench(helper);
                research(helper, player);
                bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, tagged(parts, "Berta"));
                for (PartSlot slot : PartSlot.values()) {
                    bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), new ItemStack(slot.item(tier), 8));
                }
                helper.assertTrue(!bench.start(player), "The Basic Assembler began on " + parts);
                kept(helper, bench.items().getStackInSlot(BasicAssemblerBlockEntity.WRIGHT), parts, "Berta", "in the Basic Assembler");
            }
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, tier, 2);
            put(assembler, tagged(parts, "Berta"));
            if (tier < WrightTier.APEX) {
                helper.assertTrue(AdvancedAssemblerBlockEntity.start(assembler.wrights(), player.getInventory(), tier + 1).order(tier + 1).target() == tier, parts + " went up a tier before it was whole");
            }
            helper.assertTrue(assembler.order(tier, 1) == 1, parts + " was refused");
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            kept(helper, assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT), AssemblyPlan.result(tier), "Berta", "when " + parts + " was made whole");
            for (PartSlot slot : PartSlot.values()) {
                boolean keeps = parts.tier(slot) == tier;
                helper.assertTrue(stock(assembler, slot, tier) == slot.perWright() + (keeps ? parts.count(slot) : 0), parts + ": stock of " + slot);
                helper.assertTrue(keeps || !parts.has(slot) || stock(assembler, slot, parts.tier(slot)) == parts.count(slot), parts + ": old " + slot);
            }
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ all of it comes along

    @GameTest(template = "test_empty")
    public static void allOfItGoesInAndOutOfAPort(GameTestHelper helper) {
        online(helper, player -> {
            var ways = ways(helper, player);
            for (Way way : ways) {
                clearBag(player);
                player.getInventory().setItem(9, tagged(MIXED, "Berta"));
                way.batch.run(HangarOps.ADD_STOCK, 1);
                kept(helper, way.swarm.get(), 0, MIXED, "Berta", "into " + way.name);
                way.edit.accept(HangarOps.TAKE, 0);
                kept(helper, only(player), MIXED, "Berta", "taken from " + way.name);
                way.batch.run(HangarOps.ADD_COUNT, 1);
                way.batch.run(HangarOps.TAKE_MARKED, 0, 0);
                kept(helper, only(player), MIXED, "Berta", "taken marked from " + way.name);
                way.edit.accept(HangarOps.INSERT, HangarOps.ONE);
                way.edit.accept(HangarOps.EXTRACT, HangarOps.ONE);
                kept(helper, only(player), MIXED, "Berta", "extracted from " + way.name);
            }
            // From the cursor, and with a shift-click in either screen.
            BlockPos pos = port(helper, player).getBlockPos();
            clearBag(player);
            inMenu(player, pos, menu -> {
                menu.setCarried(tagged(MIXED, "Berta"));
                WrightportOps.batch(player, menu, HangarOps.ADD_STOCK, 1, new int[0]);
                ItemStack clicked = tagged(Loadout.SCOUT, "Carl");
                WrightportOps.quickDepositWright(player, menu, clicked);
                helper.assertTrue(clicked.isEmpty(), "The shift-click did nothing");
            });
            kept(helper, ways.getFirst().swarm.get(), 0, MIXED, "Berta", "from the cursor");
            kept(helper, ways.getFirst().swarm.get(), 1, Loadout.SCOUT, "Carl", "with a shift-click");
            var spot = WrightportPlaces.list(player).getFirst();
            HangarOps.quickDepositPort(player, spot.kind(), spot.index(), tagged(MIXED, "Berta"));
            HangarOps.renamePort(player, spot.kind(), spot.index(), 0, "Dora");
            kept(helper, ways.getLast().swarm.get(), 0, MIXED, "Dora", "with a shift-click and a new name");
        });
    }

    private static ItemStack only(ServerPlayer player) {
        var found = Players.items(player.getInventory()).stream().filter(stack -> stack.getItem() instanceof WrightItem).toList();
        return found.size() == 1 ? found.getFirst() : ItemStack.EMPTY;
    }

    /** Two wrights with the same parts are not put in one stack when that would lose what one of them carries. */
    @GameTest(template = "test_empty")
    public static void unlikeWrightsAreNotStacked(GameTestHelper helper) {
        var player = fake(helper);
        ItemStack plain = WrightItem.stack(MIXED, "", 1);
        ItemStack other = tagged(MIXED, "");
        player.getInventory().setItem(0, plain);
        boolean done = plain.overrideOtherStackedOnMe(other, new Slot(player.getInventory(), 0, 0, 0), ClickAction.PRIMARY, player, SlotAccess.NULL);
        helper.assertTrue(!done && plain.getCount() == 1 && other.getCount() == 1, "They were stacked");
        helper.succeed();
    }

    /** Sent for a tier, home again with the same id, reloaded, and out with the port when that is broken. */
    @GameTest(template = "test_empty")
    public static void allOfItGoesToTheAssemblerAndHome(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            charge(assembler, FULL);
            load(assembler, 2, 1);
            var registries = helper.getLevel().registryAccess();
            for (Way way : ways(helper, player)) {
                clearBag(player);
                player.getInventory().setItem(9, tagged(Loadout.SCOUT, "Berta"));
                way.batch.run(HangarOps.ADD_STOCK, 1);
                UUID id = way.swarm.get().units().getFirst().id();
                way.edit.accept(HangarOps.SEND, 0);
                helper.assertTrue(way.swarm.get().units().isEmpty() && assembler.orders().size() == 1, way.name + " did not send it");
                run(assembler, 40);
                Levels.load(assembler, assembler.saveWithoutMetadata(registries), registries);
                run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks());
                kept(helper, way.swarm.get(), 0, new Loadout(2, 2, 2, 2), "Berta", "home in " + way.name);
                helper.assertTrue(way.swarm.get().units().getFirst().id().equals(id), "It has another id in " + way.name);
                way.set.accept(Swarm.EMPTY);
                load(assembler, 2, 1);
            }
        });
    }

    /** Its port is broken while it is out: the drone and the job remember all of it, also over a reload, and it docks somewhere else whole. */
    @GameTest(template = "test_empty")
    public static void allOfItIsKeptWhenThePortIsLost(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var owner = fake(helper);
        var stack = tagged(MIXED, "Berta");
        var unit = Swarm.EMPTY.addWright(stack, null).units().getFirst();
        var drone = new DroneEntity(ModEntities.DRONE.get(), level);
        drone.setParts(MIXED);
        drone.strand(unit.id(), unit.name(), unit.extra());
        var saved = new CompoundTag();
        drone.saveWithoutId(saved);
        Nbt.putUUID(saved, "Owner", owner.getUUID());
        var back = new DroneEntity(ModEntities.DRONE.get(), level);
        back.load(saved);
        var port = port(helper, owner);
        back.setHomePort(port.getBlockPos());
        back.recoverIfStranded();
        kept(helper, port.swarm(), 0, MIXED, "Berta", "In the next port");
        helper.assertTrue(port.swarm().contains(unit.id()), "Got another id");
        // No port left at all: it falls as an item.
        level.removeBlock(port.getBlockPos(), false);
        var area = new AABB(port.getBlockPos()).inflate(3.0D);
        level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        DockRecovery.recover(level, null, UUID.randomUUID(), port.getBlockPos(), unit);
        var dropped = level.getEntitiesOfClass(ItemEntity.class, area, item -> item.getItem().is(ModItems.WRIGHT.get()));
        helper.assertTrue(dropped.size() == 1, "Dropped " + dropped.size());
        kept(helper, dropped.getFirst().getItem(), MIXED, "Berta", "On the ground");
        dropped.getFirst().discard();
        var tag = new CompoundTag();
        Swarm.writeExtra(tag, "x", unit.extra(), registries);
        helper.assertTrue(Swarm.readExtra(tag, "x", registries).equals(unit.extra()) && Swarm.readExtra(new CompoundTag(), "x", registries).isEmpty(), "Changed in the job's save");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void allOfItIsSavedWithThePort(GameTestHelper helper) {
        online(helper, player -> {
            Way way = ways(helper, player).getFirst();
            clearBag(player);
            player.getInventory().setItem(9, tagged(MIXED, "Berta"));
            way.batch.run(HangarOps.ADD_STOCK, 1);
            var level = helper.getLevel();
            BlockPos pos = helper.absolutePos(new BlockPos(3, 1, 3));
            var port = (WrightportBlockEntity) level.getBlockEntity(pos);
            Levels.load(port, port.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            kept(helper, port.swarm(), 0, MIXED, "Berta", "after a reload");
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess(), net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
            Swarm.STREAM_CODEC.encode(buf, port.swarm());
            kept(helper, Swarm.STREAM_CODEC.decode(buf), 0, MIXED, "Berta", "over the network");
            level.destroyBlock(pos, true);
            var dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).stream().map(ItemEntity::getItem)
                    .filter(stack -> stack.is(ModBlocks.WRIGHTPORT_ITEM.get())).toList();
            helper.assertTrue(dropped.size() == 1, "Dropped " + dropped);
            kept(helper, Swarm.from(dropped.getFirst()), 0, MIXED, "Berta", "in the broken port");
        });
    }

    /** What belonged to a mod that is gone may be lost, but never the wright. */
    @GameTest(template = "test_empty")
    public static void aComponentNobodyKnowsDoesNotLoseTheWright(GameTestHelper helper) {
        Swarm swarm = read(helper, "{units:[{id:[I;1,2,3,4],name:\"Berta\",parts:{rotor:2,fabricator:1,core:3,chassis:5},extra:{\"gone:thing\":{a:1}}}]}");
        helper.assertTrue(swarm.units().size() == 1 && swarm.units().getFirst().parts().equals(MIXED) && "Berta".equals(swarm.units().getFirst().name()), "Read as " + swarm);
        helper.succeed();
    }

    // ------------------------------------------------------------------ new wrights are ordered in the assembler

    @GameTest(template = "test_empty")
    public static void theHangarOrdersNewScoutsInTheAssembler(GameTestHelper helper) {
        online(helper, player -> {
            var ways = ways(helper, player);
            for (Way way : ways) {
                clearBag(player);
                var assembler = assembler(helper, player);
                charge(assembler, FULL);
                load(assembler, 1, 3);
                way.batch.run(HangarOps.ADD_CRAFT, 2);
                helper.assertTrue(assembler.orders().size() == 2 && way.swarm.get().units().isEmpty(), way.name + " ordered " + assembler.orders().size());
                // The bays the two will need are spoken for.
                way.batch.run(HangarOps.ADD_CRAFT, 10);
                int bays = way.swarm.get().slots();
                helper.assertTrue(assembler.orders().size() == bays, way.name + " ordered " + assembler.orders().size() + " for " + bays + " bays");
                way.batch.run(HangarOps.ADD_CRAFT, 1);
                helper.assertTrue(assembler.orders().size() == bays, way.name + " ordered more than it has room for");
                run(assembler, 3 * (2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5));
                helper.assertTrue(way.swarm.get().units().size() == 3 && way.swarm.get().units().stream().allMatch(unit -> unit.parts().equals(Loadout.SCOUT))
                        && way.swarm.get().units().stream().map(Swarm.Unit::id).distinct().count() == 3, way.name + " got " + way.swarm.get());
                way.set.accept(Swarm.EMPTY);
            }
        });
    }

    /** What is at hand goes in first, and only the rest is ordered. */
    @GameTest(template = "test_empty")
    public static void readyWrightsAreFetchedBeforeAnyIsOrdered(GameTestHelper helper) {
        online(helper, player -> {
            Way way = ways(helper, player).getFirst();
            var assembler = assembler(helper, player);
            clearBag(player);
            player.getInventory().setItem(9, tagged(MIXED, "Berta"));
            way.batch.run(HangarOps.ADD_COUNT, 3);
            kept(helper, way.swarm.get(), 0, MIXED, "Berta", "fetched first");
            helper.assertTrue(way.swarm.get().units().size() == 1 && assembler.orders().size() == 2, "Ordered " + assembler.orders().size());
            way.batch.run(HangarOps.ADD_STOCK, 1);
            helper.assertTrue(assembler.orders().size() == 2, "Ordered when only what is at hand was asked for");
        });
    }

    @GameTest(template = "test_empty")
    public static void ordersAreRefusedWithoutLoss(GameTestHelper helper) {
        var player = login(helper);
        try {
            Way way = ways(helper, player).getFirst();
            var assembler = assembler(helper, null);
            assembler.own(player.getUUID());
            way.batch.run(HangarOps.ADD_CRAFT, 2);
            helper.assertTrue(assembler.orders().isEmpty(), "Ordered without the research");
            research(helper, player);
            helper.getLevel().removeBlock(assembler.getBlockPos(), false);
            way.batch.run(HangarOps.ADD_CRAFT, 2);
            helper.assertTrue(way.swarm.get().units().isEmpty(), "Made wrights without an assembler");
            // Someone else's port: the wrights would never get in, so none is made.
            assembler = assembler(helper, player);
            var port = port(helper, fake(helper));
            inMenu(player, port.getBlockPos(), menu -> WrightportOps.batch(player, menu, HangarOps.ADD_CRAFT, 2, new int[0]));
            helper.assertTrue(assembler.orders().isEmpty(), "Ordered to someone else's port");
        } finally {
            logout(player);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ from nothing to an Apex

    /** Every part, and both assemblers, can be had with nothing but the world, the crafting table and what was made before. */
    @GameTest(template = "test_empty")
    public static void everythingCanBeHadFromNothing(GameTestHelper helper) {
        var level = helper.getLevel();
        Set<Item> had = new HashSet<>();
        BuiltInRegistries.ITEM.stream().filter(item -> !BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(WrightsMod.MOD_ID)).forEach(had::add);
        int top = 0;
        for (int before = -1; before != had.size() + top;) {
            before = had.size() + top;
            for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
                if (!recipe.value().isSpecial() && recipe.value().getIngredients().stream()
                        .allMatch(cell -> cell.isEmpty() || Arrays.stream(cell.getItems()).anyMatch(stack -> had.contains(stack.getItem())))) {
                    had.add(recipe.value().getResultItem(level.registryAccess()).getItem());
                }
            }
            if (had.contains(ModBlocks.CRYSTAL_GROWER_ITEM.get())) {
                had.add(ModItems.RESONANCE_CRYSTAL.get());
            }
            if (had.contains(ModBlocks.BASIC_ASSEMBLER_ITEM.get()) || had.contains(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get())) {
                (had.contains(ModBlocks.ADVANCED_ASSEMBLER_ITEM.get()) ? AssemblerRecipe.all(level) : AssemblerRecipe.basic(level)).stream().filter(recipe -> had.containsAll(recipe.needs().keySet())).forEach(recipe -> had.add(recipe.makes().getItem()));
            }
            int next = top + 1;
            Item block = (next > AssemblyPlan.BASIC_TOP ? ModBlocks.ADVANCED_ASSEMBLER_ITEM : ModBlocks.BASIC_ASSEMBLER_ITEM).get();
            if (next <= WrightTier.APEX && had.contains(block) && Arrays.stream(PartSlot.values()).allMatch(part -> had.contains(part.item(next)))) {
                top = next;
            }
        }
        helper.assertTrue(top == WrightTier.APEX, "Stuck at tier " + top);
        helper.succeed();
    }

    /** The same wright, from its Scout parts to an Apex, with no other way than the two assemblers. */
    @GameTest(template = "test_empty")
    public static void aScoutBecomesAnApexInTheAssemblers(GameTestHelper helper) {
        var player = fake(helper);
        ItemStack wright = ItemStack.EMPTY;
        var bench = bench(helper);
        for (int tier = WrightTier.SCOUT; tier <= AssemblyPlan.BASIC_TOP; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), new ItemStack(slot.item(tier), slot.perWright()));
            }
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, wright);
            helper.assertTrue(bench.start(player), "The Basic Assembler did not start on tier " + tier);
            finish(bench);
            wright = bench.items().extractItem(BasicAssemblerBlockEntity.RESULT, 1, false);
            helper.assertTrue(WrightItem.parts(wright).equals(AssemblyPlan.result(tier)), "Made " + wright);
            for (int i = BasicAssemblerBlockEntity.RETURNED; i < BasicAssemblerBlockEntity.SLOTS; i++) {
                bench.items().setStackInSlot(i, ItemStack.EMPTY);
            }
            // The first is made with no research at all.
            research(helper, player);
        }
        var assembler = assembler(helper, player);
        for (int tier = AssemblyPlan.BASIC_TOP + 1; tier <= WrightTier.APEX; tier++) {
            charge(assembler, FULL);
            load(assembler, tier, 1);
            put(assembler, wright);
            helper.assertTrue(assembler.order(tier, 1) == 1, "The Advanced Assembler refused tier " + tier);
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            wright = assembler.wrights().extractItem(AdvancedAssemblerBlockEntity.OUT, 1, false);
            helper.assertTrue(WrightItem.parts(wright).equals(AssemblyPlan.result(tier)), "Made " + wright);
        }
        helper.succeed();
    }

    private static BasicAssemblerBlockEntity bench(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 1));
        WrightsGameTestsAssembler.clear(helper, pos);
        helper.getLevel().setBlockAndUpdate(pos, ModBlocks.BASIC_ASSEMBLER.get().defaultBlockState());
        return (BasicAssemblerBlockEntity) helper.getLevel().getBlockEntity(pos);
    }

    private static void finish(BasicAssemblerBlockEntity bench) {
        for (int i = 0; i < 2_000 && bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT).isEmpty(); i++) {
            BasicAssemblerBlockEntity.serverTick(bench.getLevel(), bench.getBlockPos(), bench.getBlockState(), bench);
        }
        bench.stop();
    }
}
