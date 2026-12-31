package com.wrights.job;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import io.netty.buffer.Unpooled;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.HangarOps;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightActions;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.Wrightports;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.WrightportMenu;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** The module slots of a wright: in and out in every kind of port, and what becomes of a module wherever its wright goes. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsModules {
    private WrightsGameTestsModules() {
    }

    private static ItemStack module(int count) {
        return new ItemStack(ModItems.CARRY_MODULE.get(), count);
    }

    private static int modules(ServerPlayer player) {
        return player.getInventory().countItem(ModItems.CARRY_MODULE.get());
    }

    static ItemStack fitted(int tier) {
        ItemStack wright = WrightItem.tierStack(tier);
        WrightModules.NONE.with(ModuleSlot.WORK, module(1)).write(wright);
        return wright;
    }

    private static boolean has(Swarm swarm, UUID wright) {
        return swarm.units().stream().filter(unit -> unit.id().equals(wright)).anyMatch(unit -> WrightModules.of(unit).has(ModItems.CARRY_MODULE.get()));
    }

    /** With the hangar open, from the list of ports, and in the personal port. */
    @GameTest(template = "test_empty")
    public static void modulesGoInAndOutInEveryPort(GameTestHelper helper) {
        online(helper, player -> {
            var port = port(helper, player);
            var placed = home(helper, player, port);
            for (String way : List.of("hangar", "list", "personal")) {
                boolean personal = way.equals("personal");
                player.getInventory().clearContent();
                Swarm swarm = Swarm.EMPTY.addUnit(Loadout.SCOUT, "A").addUnit(Loadout.SCOUT, "B");
                UUID wright = swarm.units().get(1).id();
                port.setSwarm(personal ? Swarm.EMPTY : swarm);
                if (personal) {
                    ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
                    Swarm.write(stack, swarm);
                    player.getInventory().setItem(8, stack);
                }
                var spot = personal ? WrightportPlaces.list(player).getFirst() : null;
                Hangar home = personal ? Hangar.personal(player.getUUID(), spot.kind(), spot.index()) : placed;
                Supplier<Swarm> now = () -> personal ? Swarm.from(player.getInventory().getItem(8)) : port.swarm();
                Runnable body = () -> {
                    player.getInventory().setItem(3, module(2));
                    player.getInventory().setItem(4, new ItemStack(Items.DIAMOND_SHOVEL));
                    helper.assertTrue(!WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 4) && !WrightActions.putModule(player, home, wright, ModuleSlot.MINING, 3)
                            && !WrightActions.putModule(player, home, wright, ModuleSlot.TOOL, 4) && !WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 5)
                            && !WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 5000) && now.get().equals(swarm) && modules(player) == 2, way + ", took what does not belong");
                    helper.assertTrue(WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 3) && has(now.get(), wright)
                            && !has(now.get(), swarm.units().getFirst().id()) && modules(player) == 1, way + ", not put in");
                    helper.assertTrue(!WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 3) && modules(player) == 1, way + ", a second went in");
                    helper.assertTrue(WrightActions.takeModule(player, home, wright, ModuleSlot.WORK) && now.get().equals(swarm) && modules(player) == 2
                            && !WrightActions.takeModule(player, home, wright, ModuleSlot.WORK) && modules(player) == 2, way + ", not taken out");
                    player.containerMenu.setCarried(module(1));
                    helper.assertTrue(WrightActions.putModule(player, home, wright, ModuleSlot.WORK, WrightActions.CURSOR) && player.containerMenu.getCarried().isEmpty()
                            && has(now.get(), wright), way + ", not from the cursor");
                };
                if (way.equals("hangar")) {
                    menu(player, port.getBlockPos(), body);
                } else {
                    body.run();
                }
            }
        });
    }

    private static void menu(ServerPlayer player, net.minecraft.core.BlockPos pos, Runnable body) {
        var before = player.containerMenu;
        player.containerMenu = new WrightportMenu(1, player.getInventory(), pos);
        try {
            body.run();
        } finally {
            player.containerMenu = before;
        }
    }

    private static void fill(ServerPlayer player) {
        for (int slot = 0; slot < Players.items(player.getInventory()).size(); slot++) {
            player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
        }
    }

    /** A named module is another item than a plain one, so the two change places. */
    @GameTest(template = "test_empty")
    public static void aFullInventoryLosesNoModule(GameTestHelper helper) {
        online(helper, player -> {
            for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                player.setGameMode(mode);
                var port = port(helper, player);
                var home = home(helper, player, port);
                port.setSwarm(Swarm.EMPTY.addWright(fitted(1), null));
                UUID wright = port.swarm().units().getFirst().id();
                fill(player);
                helper.assertTrue(!WrightActions.takeModule(player, home, wright, ModuleSlot.WORK) && has(port.swarm(), wright), mode + ": taken with no room");
                ItemStack named = module(2);
                named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
                player.getInventory().setItem(0, named);
                helper.assertTrue(!WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 0) && named.getCount() == 2, mode + ": swapped with no room");
                player.getInventory().setItem(0, named.copyWithCount(1));
                helper.assertTrue(WrightActions.putModule(player, home, wright, ModuleSlot.WORK, 0) && modules(player) == 1
                        && ItemStack.isSameItemSameComponents(player.getInventory().getItem(0), module(1))
                        && ItemStack.isSameItemSameComponents(WrightModules.of(port.swarm().units().getFirst()).work(), named), mode + ": the two did not change places");
            }
            player.setGameMode(GameType.SURVIVAL);
        });
    }

    @GameTest(template = "test_empty")
    public static void aWrightThatIsOutKeepsItsModules(GameTestHelper helper) {
        online(helper, player -> {
            var port = port(helper, player);
            var home = home(helper, player, port);
            port.setSwarm(Swarm.EMPTY.addWright(fitted(1), null).addUnit(Loadout.SCOUT, ""));
            UUID with = port.swarm().units().getFirst().id();
            UUID without = port.swarm().units().getLast().id();
            player.getInventory().setItem(0, module(1));
            BuildJob job = WrightsGameTestsAway.out(helper, player.getUUID(), with, port.getBlockPos(), true);
            boolean taken = WrightActions.takeModule(player, home, with, ModuleSlot.WORK);
            WrightsGameTestsAway.end(helper, job);
            job = WrightsGameTestsAway.out(helper, player.getUUID(), without, port.getBlockPos(), true);
            boolean put = WrightActions.putModule(player, home, without, ModuleSlot.WORK, 0);
            WrightsGameTestsAway.end(helper, job);
            helper.assertTrue(!taken && !put && modules(player) == 1, "Changed while out");
            helper.assertTrue(SchematicLibrary.get(helper.getLevel().getServer()).jobs().stream().noneMatch(each -> each.owner().equals(player.getUUID())), "A job was left");
            var stranger = fake(helper);
            research(helper, stranger);
            helper.assertTrue(!WrightActions.takeModule(stranger, home.of(stranger.getUUID()), with, ModuleSlot.WORK) && has(port.swarm(), with), "A stranger took it");
        });
    }

    /** From item to port and back, saved and loaded, sent to a client, and through an upgrade. */
    @GameTest(template = "test_empty")
    public static void modulesFollowTheirWright(GameTestHelper helper) {
        online(helper, player -> {
            var access = helper.getLevel().registryAccess();
            ItemStack item = fitted(2);
            WrightItem.writeName(item, "Atlas");
            helper.assertTrue(ItemStack.isSameItemSameComponents(fitted(2), fitted(2)), "Alike wrights do not stack");
            Swarm swarm = Swarm.EMPTY.addWright(item, null);
            helper.assertTrue(ItemStack.isSameItemSameComponents(WrightItem.stack(swarm.units().getFirst()), item), "Changed on the way through a port");
            var ops = access.createSerializationContext(NbtOps.INSTANCE);
            Swarm loaded = Swarm.CODEC.parse(ops, Swarm.CODEC.encodeStart(ops, swarm).getOrThrow()).getOrThrow();
            helper.assertTrue(loaded.equals(swarm), "Loaded " + loaded);
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), access, ConnectionType.NEOFORGE);
            ItemStack.STREAM_CODEC.encode(buf, item);
            helper.assertTrue(ItemStack.matches(ItemStack.STREAM_CODEC.decode(buf), item), "The client got another wright");

            // Taking the last module out leaves a wright like any other.
            ItemStack bare = WrightItem.stack(swarm.withModules(0, WrightModules.NONE).units().getFirst());
            ItemStack plain = WrightItem.tierStack(2);
            WrightItem.writeName(plain, "Atlas");
            helper.assertTrue(ItemStack.isSameItemSameComponents(bare, plain), "Something was left: " + bare.getComponentsPatch());

            var assembler = assembler(helper, player);
            load(assembler, 3, 1);
            charge(assembler, 1_000_000);
            put(assembler, item.copy());
            helper.assertTrue(assembler.order(3, 1) == 1, "Not ordered");
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            ItemStack made = assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT);
            helper.assertTrue(WrightItem.parts(made).equals(new Loadout(3, 3, 3, 3)) && WrightModules.of(made).equals(WrightModules.of(item))
                    && "Atlas".equals(WrightItem.nameOf(made)), "Upgraded to " + made.getComponentsPatch());
        });
    }

    /** The wright and its module are in one place each, wherever that is. */
    private static void once(GameTestHelper helper, ServerPlayer player, Swarm swarm, String when) {
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(3, 1, 3));
        List<ItemStack> wrights = new java.util.ArrayList<>(swarm.units().stream().map(WrightItem::stack).toList());
        List<ItemStack> loose = new java.util.ArrayList<>(Players.items(player.getInventory()));
        helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(6)).forEach(item -> loose.add(item.getItem()));
        for (ItemStack stack : loose) {
            if (stack.is(ModItems.WRIGHT.get())) {
                wrights.add(stack);
            }
            Swarm.from(stack).units().stream().map(WrightItem::stack).forEach(wrights::add);
        }
        int off = loose.stream().filter(stack -> stack.is(ModItems.CARRY_MODULE.get())).mapToInt(ItemStack::getCount).sum();
        helper.assertTrue(wrights.size() == 1 && wrights.getFirst().getCount() == 1 && WrightModules.of(wrights.getFirst()).equals(WrightModules.of(fitted(1))) && off == 0,
                when + ": " + wrights.stream().map(ItemStack::getComponentsPatch).toList() + ", loose modules " + off);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void modulesSurviveTripsAndABrokenPort(GameTestHelper helper) {
        WrightsGameTestsAway.whenDropsAreSeen(helper, () -> modulesSurviveTripsAndABrokenPortNow(helper));
    }

    /** A port that is broken where the chunk is not all up yet: no search finds the drop then, but it is there with its wright and module, and is seen later. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aPortBrokenInASleepingChunkKeepsItsModules(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new net.minecraft.core.BlockPos(0, 1, 0)).offset(4_000, 0, 0);
        var pos = new net.minecraft.core.BlockPos((at.getX() & ~15) + 8, at.getY(), (at.getZ() & ~15) + 8);
        var chunk = Chunks.at(pos);
        level.getChunk(pos);
        level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
        ((com.wrights.block.WrightportBlockEntity) level.getBlockEntity(pos)).setSwarm(Swarm.EMPTY.addWright(fitted(1), null));
        java.util.function.IntSupplier seen = () -> (int) level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(6)).stream()
                .flatMap(item -> Swarm.from(item.getItem()).units().stream()).filter(unit -> WrightModules.of(unit).equals(WrightModules.of(fitted(1)))).count();
        level.destroyBlock(pos, true);
        helper.assertTrue(seen.getAsInt() == 0, "The chunk is awake, so this shows nothing");
        level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), true);
        helper.succeedWhen(() -> {
            helper.assertTrue(seen.getAsInt() == 1, "Seen: " + seen.getAsInt());
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(6)).forEach(net.minecraft.world.entity.Entity::discard);
            level.setChunkForced(Chunks.x(chunk), Chunks.z(chunk), false);
        });
    }

    private static void modulesSurviveTripsAndABrokenPortNow(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            var port = port(helper, player);
            var home = home(helper, player, port);
            port.setSwarm(Swarm.EMPTY.addWright(fitted(1), null));
            UUID id = port.swarm().units().getFirst().id();

            helper.assertTrue(AssemblyTransfers.send(player, home, id) == AssemblyTransfers.Send.SENT && port.swarm().units().isEmpty(), "Not sent");
            helper.assertTrue(AssemblyTransfers.recall(player, home, id) == AssemblyTransfers.Recall.RECALLED, "Not called back");
            once(helper, player, port.swarm(), "Called back");

            // Taken out here, and put in the personal port.
            player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            var spot = WrightportPlaces.list(player).getFirst();
            WrightActions.act(player, home, id, HangarOps.TAKE);
            once(helper, player, port.swarm(), "Taken out");
            HangarOps.batchPort(player, spot.kind(), spot.index(), HangarOps.ADD_STOCK, 1, null);
            helper.assertTrue(Swarm.from(player.getInventory().getItem(8)).units().size() == 1, "Not in the personal port");
            once(helper, player, port.swarm(), "In the personal port");

            // Broken with the wright at home, and with it out on a job.
            for (boolean out : new boolean[] {false, true}) {
                player.getInventory().clearContent();
                port = port(helper, player);
                port.setSwarm(Swarm.EMPTY.addWright(fitted(1), null));
                var pos = port.getBlockPos();
                BuildJob job = out ? WrightsGameTestsAway.out(helper, player.getUUID(), port.swarm().units().getFirst().id(), pos, true) : null;
                helper.getLevel().destroyBlock(pos, true, player);
                if (out) {
                    for (int i = 0; i < 2; i++) {
                        DroneFleet.shelterLost(helper.getLevel(), player, SchematicLibrary.get(helper.getLevel().getServer()), job);
                    }
                }
                once(helper, player, Swarm.EMPTY, out ? "Broken while out" : "Broken");
                if (out) {
                    WrightsGameTestsAway.end(helper, job);
                }
                helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(6))
                        .forEach(net.minecraft.world.entity.Entity::discard);
            }
        });
    }

    /** A Ranger with one Scout part, made into a whole one. */
    @GameTest(template = "test_empty")
    public static void modulesSurviveMakingWhole(GameTestHelper helper) {
        online(helper, player -> {
            var assembler = assembler(helper, player);
            load(assembler, 2, 1);
            charge(assembler, 1_000_000);
            ItemStack mixed = fitted(2);
            WrightItem.writeParts(mixed, new Loadout(2, 1, 2, 2));
            put(assembler, mixed);
            helper.assertTrue(assembler.order(2, 1) == 1, "Not ordered");
            run(assembler, 2 * AdvancedAssemblerBlockEntity.MOVE_TICKS + assemblerTicks() + 5);
            ItemStack made = assembler.wrights().getStackInSlot(AdvancedAssemblerBlockEntity.OUT);
            helper.assertTrue(ItemStack.isSameItemSameComponents(made, fitted(2)), "Made " + made.getComponentsPatch());
        });
    }

    /** With the module in hand: onto the best wright that is free, and back again. */
    @GameTest(template = "test_empty")
    public static void aHeldModuleGoesOnTheWornWrights(GameTestHelper helper) {
        online(helper, player -> {
            player.setGameMode(GameType.SURVIVAL);
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            player.setItemInHand(hand, module(3));
            Runnable click = () -> player.gameMode.useItem(player, helper.getLevel(), player.getMainHandItem(), hand);
            click.run();
            helper.assertTrue(modules(player) == 3, "Used with no port");
            WrightsGameTestsCarry.equip(helper, player, 0);
            player.setItemInHand(hand, module(3));
            Wrightports.replaceWorn(player, Swarm.EMPTY.addUnit(Loadout.SCOUT, "Low").addUnit(new Loadout(4, 4, 4, 4), "High").addUnit(new Loadout(2, 2, 2, 2), "Mid"));
            Supplier<String> with = () -> Wrightports.swarm(player).units().stream().filter(unit -> !WrightModules.of(unit).isEmpty()).map(Swarm.Unit::name)
                    .collect(java.util.stream.Collectors.joining(" "));
            click.run();
            helper.assertTrue(with.get().equals("High") && modules(player) == 2, "First on " + with.get());
            click.run();
            helper.assertTrue(with.get().equals("High Mid") && modules(player) == 1, "Then on " + with.get());
            player.setShiftKeyDown(true);
            click.run();
            helper.assertTrue(with.get().equals("High") && modules(player) == 2, "Taken back, left on " + with.get());
            player.setShiftKeyDown(false);
            click.run();
            click.run();
            helper.assertTrue(with.get().equals("Low High Mid") && modules(player) == 0 && player.getMainHandItem().isEmpty(), "The last one: " + with.get());
            player.setItemInHand(hand, module(1));
            click.run();
            helper.assertTrue(modules(player) == 1, "A fourth went on");

            // A wright in the hand gives its own back, one of a stack at a time.
            player.setShiftKeyDown(true);
            player.setItemInHand(hand, fitted(1).copyWithCount(2));
            int before = modules(player);
            click.run();
            helper.assertTrue(player.getMainHandItem().getCount() == 1 && modules(player) == before + 1 && player.getInventory().countItem(ModItems.WRIGHT.get()) == 2, "One of two");
            click.run();
            helper.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), WrightItem.tierStack(1)) && modules(player) == before + 2, "The other");
            player.setShiftKeyDown(false);

            // Not researched.
            var beginner = fake(helper);
            beginner.setGameMode(GameType.SURVIVAL);
            WrightsGameTestsCarry.equip(helper, beginner, 0);
            Wrightports.replaceWorn(beginner, Swarm.EMPTY.addUnit());
            beginner.setItemInHand(hand, module(1));
            beginner.gameMode.useItem(beginner, helper.getLevel(), beginner.getMainHandItem(), hand);
            helper.assertTrue(modules(beginner) == 1 && WrightModules.of(Wrightports.swarm(beginner).units().getFirst()).isEmpty(), "Fitted without the research");
        });
    }

    /** Today's port windows have no place for one, so a Shift-click leaves it with the player. */
    @GameTest(template = "test_empty")
    public static void aShiftClickLosesNoModule(GameTestHelper helper) {
        online(helper, player -> {
            var port = port(helper, player);
            player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            var spot = WrightportPlaces.list(player).getFirst();
            for (var menu : List.of(new WrightportMenu(1, player.getInventory(), port.getBlockPos()),
                    new com.wrights.menu.PersonalHangarMenu(1, player.getInventory(), spot.kind(), spot.index()))) {
                player.getInventory().setItem(12, module(5));
                for (var slot : List.copyOf(menu.slots)) {
                    if (slot.container == player.getInventory() && slot.getItem().is(ModItems.CARRY_MODULE.get())) {
                        menu.quickMoveStack(player, slot.index);
                    }
                }
                helper.assertTrue(modules(player) == 5, menu + " took it, left " + modules(player));
                player.getInventory().clearOrCountMatchingItems(stack -> stack.is(ModItems.CARRY_MODULE.get()), -1, player.inventoryMenu.getCraftSlots());
            }
        });
    }

    /** A module of a mod that is gone costs that slot only. */
    @GameTest(template = "test_empty")
    public static void aModuleThatCannotBeReadLeavesTheOthers(GameTestHelper helper) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var saved = (CompoundTag) WrightModules.CODEC.encodeStart(ops, WrightModules.of(fitted(1)).with(ModuleSlot.TOOL, new ItemStack(Items.IRON_PICKAXE))).getOrThrow();
        Nbt.getCompound(saved, "tool").putString("id", "gone:pickaxe");
        var loaded = WrightModules.CODEC.parse(ops, saved).getOrThrow();
        helper.assertTrue(loaded.has(ModItems.CARRY_MODULE.get()) && !loaded.has(ModuleSlot.TOOL), "Loaded " + loaded + " from " + saved);
        helper.succeed();
    }

    /** Only the slot for work, once Carry is researched, and any slot that has something in it. */
    @GameTest(template = "test_empty")
    public static void onlySlotsThatWorkAreShown(GameTestHelper helper) {
        var player = fake(helper);
        player.setGameMode(GameType.SURVIVAL);
        WrightModules with = WrightModules.of(fitted(1));
        helper.assertTrue(ModuleSlot.shown(player, WrightModules.NONE).isEmpty() && ModuleSlot.shown(player, with).equals(List.of(ModuleSlot.WORK)), "Shown before the research");
        com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), ResearchNode.CARRY);
        helper.assertTrue(ModuleSlot.shown(player, WrightModules.NONE).equals(List.of(ModuleSlot.WORK)), "Shown after it: " + ModuleSlot.shown(player, WrightModules.NONE));
        helper.succeed();
    }
}
