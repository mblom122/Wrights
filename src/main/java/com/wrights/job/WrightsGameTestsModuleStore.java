package com.wrights.job;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.CraftDeliveries.Hangar;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.ModuleStore;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.platform.Players;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** What modules a player has for a wright, counted where they lie, and one of them put in from there. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsModuleStore {
    private WrightsGameTestsModuleStore() {
    }

    private static ItemStack fortune(int level, int count) {
        return new ItemStack((level == 1 ? ModItems.FORTUNE_MODULE_1 : level == 2 ? ModItems.FORTUNE_MODULE_2 : ModItems.FORTUNE_MODULE_3).get(), count);
    }

    /** A port with one wright and a chest bound to it, or a worn port with the player's own chest. */
    private record Scene(Hangar home, WrightportBlockEntity port, ServerPlayer player, Container chest) {
        Swarm swarm() {
            return port != null ? port.swarm() : Swarm.from(player.getInventory().getItem(8));
        }

        UUID wright() {
            return swarm().units().getFirst().id();
        }

        ItemStack in(ModuleSlot slot) {
            return WrightModules.of(swarm().units().getFirst()).in(slot);
        }

        int chest(ItemStack module) {
            return chest.countItem(module.getItem());
        }

        boolean put(ModuleSlot slot, ItemStack module) {
            return ModuleStore.put(player, home, wright(), slot, module);
        }
    }

    private static Scene scene(GameTestHelper helper, ServerPlayer player, boolean worn) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 0));
        helper.getLevel().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        Container chest = (Container) helper.getLevel().getBlockEntity(at);
        player.getInventory().clearContent();
        Swarm swarm = Swarm.EMPTY.addUnit(Loadout.SCOUT, "A");
        if (worn) {
            ItemStack stack = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(stack, swarm);
            player.getInventory().setItem(8, stack);
            SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), GlobalPos.of(helper.getLevel().dimension(), at));
            var spot = WrightportPlaces.list(player).getFirst();
            return new Scene(Hangar.personal(player.getUUID(), spot.kind(), spot.index()), null, player, chest);
        }
        var port = port(helper, player);
        port.setSwarm(swarm);
        port.setSupplyChest(at);
        return new Scene(home(helper, player, port), port, player, chest);
    }

    private static List<String> found(Scene scene) {
        return ModuleStore.find(scene.player, scene.home).stream()
                .map(each -> each.slot().id() + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(each.one().getItem()).getPath() + " " + each.bag() + "/" + each.chest() + "/" + each.net()).toList();
    }

    private static void fill(ServerPlayer player, int from) {
        for (int slot = from; slot < Players.items(player.getInventory()).size(); slot++) {
            if (player.getInventory().getItem(slot).isEmpty()) {
                player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
            }
        }
    }

    /** The best first, each kind by itself, from the bag and the chest together. */
    @GameTest(template = "test_empty")
    public static void modulesAreCountedInTheBagAndTheChest(GameTestHelper helper) {
        online(helper, player -> {
            for (boolean worn : new boolean[] {false, true}) {
                Scene scene = scene(helper, player, worn);
                helper.assertTrue(found(scene).isEmpty(), "Something was found where nothing is: " + found(scene));
                player.getInventory().setItem(0, fortune(1, 2));
                player.getInventory().setItem(20, fortune(1, 1));
                scene.chest.setItem(3, fortune(1, 4));
                scene.chest.setItem(5, fortune(3, 1));
                scene.chest.setItem(6, new ItemStack(Items.IRON_PICKAXE));
                scene.chest.setItem(7, new ItemStack(Items.COBBLESTONE, 64));
                List<String> expected = List.of("mining fortune_module_3 0/1/0", "mining fortune_module_1 3/4/0", "tool iron_pickaxe 0/1/0");
                helper.assertTrue(found(scene).equals(expected), "worn " + worn + ": " + found(scene));
            }
        });
    }

    @GameTest(template = "test_empty")
    public static void aModuleComesFromTheBagFirstAndThenFromTheChest(GameTestHelper helper) {
        online(helper, player -> {
            for (boolean worn : new boolean[] {false, true}) {
                Scene scene = scene(helper, player, worn);
                player.getInventory().setItem(0, fortune(1, 1));
                scene.chest.setItem(3, fortune(1, 1));
                scene.chest.setItem(5, fortune(3, 1));
                helper.assertTrue(scene.put(ModuleSlot.MINING, fortune(1, 1)) && player.getInventory().getItem(0).isEmpty() && scene.chest(fortune(1, 1)) == 1, "Not from the bag first");
                helper.assertTrue(scene.put(ModuleSlot.MINING, fortune(3, 1)) && scene.chest(fortune(3, 1)) == 0 && scene.in(ModuleSlot.MINING).is(fortune(3, 1).getItem())
                        && player.getInventory().countItem(fortune(1, 1).getItem()) == 1, "The better one did not take its place, or the old one is gone");
                helper.assertTrue(!scene.put(ModuleSlot.WORK, fortune(1, 1)) && !scene.put(ModuleSlot.MINING, new ItemStack(Items.DIRT)) && !scene.put(ModuleSlot.MINING, fortune(2, 1)),
                        "Something that is not there, or does not belong, went in");
            }
        });
    }

    /** With no room in the bag the old module goes to the chest the new one came from, and with no room there either nothing happens. */
    @GameTest(template = "test_empty")
    public static void theOldModuleIsNeverLost(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            player.getInventory().setItem(0, fortune(1, 1));
            scene.put(ModuleSlot.MINING, fortune(1, 1));
            fill(player, 0);
            scene.chest.setItem(0, fortune(2, 1));
            helper.assertTrue(scene.put(ModuleSlot.MINING, fortune(2, 1)) && scene.chest(fortune(1, 1)) == 1 && scene.chest(fortune(2, 1)) == 0, "The old one is not in the chest");
            for (int slot = 0; slot < scene.chest.getContainerSize(); slot++) {
                scene.chest.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            // Two of them, so that taking one leaves no slot free.
            scene.chest.setItem(4, fortune(3, 2));
            helper.assertTrue(!scene.put(ModuleSlot.MINING, fortune(3, 1)) && scene.in(ModuleSlot.MINING).is(fortune(2, 1).getItem()) && scene.chest(fortune(3, 1)) == 2,
                    "Swapped with no room, or one is missing: " + scene.chest(fortune(3, 1)));
        });
    }

    /** Two players look at the same last module. The slower one gets a message, and there is still one. */
    @GameTest(template = "test_empty")
    public static void theLastOneGoesToOneOnly(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            scene.chest.setItem(0, fortune(3, 1));
            helper.assertTrue(ModuleStore.find(player, scene.home).size() == 1, "Not found");
            scene.chest.setItem(0, ItemStack.EMPTY);
            helper.assertTrue(!scene.put(ModuleSlot.MINING, fortune(3, 1)) && scene.in(ModuleSlot.MINING).isEmpty(), "A copy was made");
        });
    }

    /** A named one is another one: it is listed by itself, and the one that was picked goes in. */
    @GameTest(template = "test_empty")
    public static void theVeryOneThatWasPickedGoesIn(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            ItemStack named = new ItemStack(Items.IRON_PICKAXE);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
            scene.chest.setItem(0, new ItemStack(Items.IRON_PICKAXE));
            scene.chest.setItem(1, named.copy());
            helper.assertTrue(ModuleStore.find(player, scene.home).size() == 2, "The two are one");
            helper.assertTrue(scene.put(ModuleSlot.TOOL, named) && ItemStack.isSameItemSameComponents(scene.in(ModuleSlot.TOOL), named) && scene.chest.getItem(1).isEmpty() && !scene.chest.getItem(0).isEmpty(),
                    "Another one went in");
        });
    }

    /** Someone who may use the port sees and takes only what is their own, not what lies in the owner's chest. */
    @GameTest(template = "test_empty")
    public static void theOwnersChestIsNotForOthers(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            scene.chest.setItem(0, fortune(3, 1));
            var stranger = fake(helper);
            research(helper, stranger);
            var before = stranger.containerMenu;
            stranger.containerMenu = new com.wrights.menu.WrightportMenu(1, stranger.getInventory(), scene.port.getBlockPos());
            helper.assertTrue(ModuleStore.find(stranger, scene.home.of(stranger.getUUID())).isEmpty()
                    && !ModuleStore.put(stranger, scene.home.of(stranger.getUUID()), scene.wright(), ModuleSlot.MINING, fortune(3, 1)) && scene.chest(fortune(3, 1)) == 1, "The stranger got at the chest");
            stranger.containerMenu = before;
        });
    }

    /** What the server counts and what is asked for reach the other side unchanged. */
    @GameTest(template = "test_empty")
    public static void theCountAndTheChoiceTravel(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            ItemStack named = new ItemStack(Items.IRON_PICKAXE);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
            scene.chest.setItem(0, named.copy());
            scene.chest.setItem(1, fortune(3, 5));
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess(), net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
            var sent = new com.wrights.network.UpgradePayloads.ModulesAnswer(scene.home, ModuleStore.find(player, scene.home));
            com.wrights.network.UpgradePayloads.ModulesAnswer.STREAM_CODEC.encode(buf, sent);
            var got = com.wrights.network.UpgradePayloads.ModulesAnswer.STREAM_CODEC.decode(buf);
            helper.assertTrue(buf.readableBytes() == 0 && got.home().equals(scene.home) && got.found().size() == 2 && got.found().getFirst().chest() == 5
                    && ItemStack.isSameItemSameComponents(got.found().getLast().one(), named), "The count changed on the way: " + got);
            var ask = new com.wrights.network.UpgradePayloads.WrightModuleFetch(scene.home, scene.wright(), ModuleSlot.TOOL, named);
            com.wrights.network.UpgradePayloads.WrightModuleFetch.STREAM_CODEC.encode(buf, ask);
            var asked = com.wrights.network.UpgradePayloads.WrightModuleFetch.STREAM_CODEC.decode(buf);
            helper.assertTrue(buf.readableBytes() == 0 && asked.slot() == ModuleSlot.TOOL && asked.wright().equals(scene.wright()) && ItemStack.isSameItemSameComponents(asked.one(), named), "The choice changed");
        });
    }

    /** A wright that is out is left alone, and the module stays where it was. */
    @GameTest(template = "test_empty")
    public static void nothingLeavesTheChestForAWrightThatIsOut(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            scene.chest.setItem(0, fortune(3, 1));
            BuildJob job = WrightsGameTestsAway.out(helper, player.getUUID(), scene.wright(), scene.port.getBlockPos(), true);
            boolean put = scene.put(ModuleSlot.MINING, fortune(3, 1));
            WrightsGameTestsAway.end(helper, job);
            helper.assertTrue(!put && scene.chest(fortune(3, 1)) == 1 && scene.in(ModuleSlot.MINING).isEmpty(), "Changed while out");
        });
    }

    /** From the network, the very variant that was picked. Without power there is nothing there. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void modulesComeFromTheNetworkToo(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var player = login(helper);
        research(helper, player);
        Scene scene = scene(helper, player, false);
        DigitalLink link = WrightsGameTestsDigitalSeen.network(helper, player);
        // Refined Storage puts things in the chest its reader looks at, so the port must not have that one.
        scene.port.setSupplyChest(null);
        ItemStack named = new ItemStack(Items.IRON_PICKAXE);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        boolean[] filled = new boolean[1];
        helper.succeedWhen(() -> {
            var level = helper.getLevel();
            helper.assertTrue(DigitalNetworks.online(level, link), "The network is not up yet");
            if (!filled[0]) {
                filled[0] = DigitalNetworks.insert(player, level, link, fortune(2, 3)) == 3;
                DigitalNetworks.insert(player, level, link, named.copy());
                DigitalNetworks.insert(player, level, link, new ItemStack(Items.IRON_PICKAXE));
            }
            helper.assertTrue(filled[0], "It takes nothing yet");
            if (scene.in(ModuleSlot.MINING).isEmpty()) {
                helper.assertTrue(found(scene).equals(List.of("mining fortune_module_2 0/0/3", "tool iron_pickaxe 0/0/1", "tool iron_pickaxe 0/0/1")), "Found " + found(scene));
                helper.assertTrue(scene.put(ModuleSlot.MINING, fortune(2, 1)) && scene.put(ModuleSlot.TOOL, named), "Not taken from the network");
            }
            helper.assertTrue(DigitalNetworks.count(level, link, fortune(2, 1).getItem()) == 2 && ItemStack.isSameItemSameComponents(scene.in(ModuleSlot.TOOL), named), "The network still has it");
            level.setBlockAndUpdate(link.pos().pos(), Blocks.AIR.defaultBlockState());
            helper.assertTrue(found(scene).isEmpty(), "Found in a network that is gone");
            logout(player);
        });
    }

    /** A network that sees into the port's chest holds the same ones, not more. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aChestTheNetworkSeesIsNotCountedTwice(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var player = login(helper);
        research(helper, player);
        Scene scene = scene(helper, player, false);
        scene.chest.setItem(0, fortune(3, 4));
        player.getInventory().setItem(20, fortune(3, 2));
        DigitalLink link = WrightsGameTestsDigitalSeen.network(helper, player);
        helper.succeedWhen(() -> {
            helper.assertTrue(DigitalNetworks.online(helper.getLevel(), link) && DigitalNetworks.count(helper.getLevel(), link, fortune(3, 1).getItem()) == 4, "The network does not see the chest yet");
            var all = ModuleStore.find(player, scene.home);
            helper.assertTrue(found(scene).equals(List.of("mining fortune_module_3 2/4/0")) && all.getFirst().total() == 6, "Found " + found(scene) + ", in all " + all.getFirst().total());
            logout(player);
        });
    }

    /** What lies in a chest the network does not reach is counted besides what the network holds. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aChestTheNetworkCannotSeeIsCountedToo(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var player = login(helper);
        research(helper, player);
        Scene scene = scene(helper, player, false);
        scene.chest.setItem(0, fortune(3, 4));
        // With only the bound chest the network would not count.
        scene.port.setStorage(com.wrights.logistics.PortStorage.Choice.ALL);
        DigitalLink link = WrightsGameTestsDigitalSeen.network(helper, player);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.AIR);
        boolean[] filled = new boolean[1];
        helper.succeedWhen(() -> {
            helper.assertTrue(DigitalNetworks.online(helper.getLevel(), link), "The network is not up yet");
            filled[0] = filled[0] || DigitalNetworks.insert(player, helper.getLevel(), link, fortune(3, 3)) == 3;
            var all = ModuleStore.find(player, scene.home);
            helper.assertTrue(found(scene).equals(List.of("mining fortune_module_3 0/4/3")) && all.getFirst().total() == 7, "Found " + found(scene));
            logout(player);
        });
    }

    /** An open port asks every second. That must not read through a whole big network each time, but a change shows at once. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void askingOftenReadsABigNetworkOnce(GameTestHelper helper) {
        if (WrightsGameTestsDigital.none()) {
            helper.succeed();
            return;
        }
        var player = login(helper);
        research(helper, player);
        Scene scene = scene(helper, player, false);
        scene.port.setSupplyChest(null);
        DigitalLink link = WrightsGameTestsDigitalSeen.network(helper, player);
        var level = helper.getLevel();
        // An AE2 cell holds 63 kinds.
        int kinds = link.kind() == DigitalLink.Kind.RS ? 900 : 50;
        boolean[] filled = new boolean[1];
        helper.succeedWhen(() -> {
            helper.assertTrue(DigitalNetworks.online(level, link), "The network is not up yet");
            if (!filled[0]) {
                helper.assertTrue(DigitalNetworks.insert(player, level, link, fortune(2, 3)) == 3, "It takes nothing yet");
                filled[0] = true;
                for (int kind = 0; kind < kinds; kind++) {
                    ItemStack named = new ItemStack(Items.STICK);
                    named.set(DataComponents.CUSTOM_NAME, Component.literal("kind " + kind));
                    DigitalNetworks.insert(player, level, link, named);
                }
            }
            helper.assertTrue(found(scene).equals(List.of("mining fortune_module_2 0/0/3")), "Found " + found(scene));
            long before = DigitalNetworks.walks();
            for (int i = 0; i < 100; i++) {
                found(scene);
            }
            helper.assertTrue(DigitalNetworks.walks() == before, "Asking 100 times read the network " + (DigitalNetworks.walks() - before) + " times");
            helper.assertTrue(scene.put(ModuleSlot.MINING, fortune(2, 1)), "Not taken from the network");
            helper.assertTrue(found(scene).equals(List.of("mining fortune_module_2 0/0/2")), "The change does not show: " + found(scene));
            before = DigitalNetworks.walks();
            found(scene);
            helper.assertTrue(DigitalNetworks.walks() == before, "It read the network again");
            logout(player);
        });
    }
}
