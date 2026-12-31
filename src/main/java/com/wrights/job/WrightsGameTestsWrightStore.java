package com.wrights.job;

import java.util.List;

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
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightStore;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.WrightportMenu;
import com.wrights.network.UpgradePayloads;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

import static com.wrights.job.WrightsGameTestsAssembler.*;

/** The list a free bay opens: which wrights a player can put in, and the one they pick put in from where it lies. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsWrightStore {
    private WrightsGameTestsWrightStore() {
    }

    /** A port with a chest bound to it, or a worn port with the player's own chest. */
    private record Scene(Hangar home, WrightportBlockEntity port, ServerPlayer player, Container chest) {
        Swarm swarm() {
            return port != null ? port.swarm() : Swarm.from(player.getInventory().getItem(8));
        }

        void swarm(Swarm swarm) {
            if (port != null) {
                port.setSwarm(swarm);
            } else {
                Swarm.write(player.getInventory().getItem(8), swarm);
            }
        }

        boolean put(ItemStack wright) {
            return WrightStore.put(player, home, wright);
        }

        /** In the port, the bag and the chest together. */
        int all() {
            return swarm().units().size() + player.getInventory().countItem(ModItems.WRIGHT.get()) + chest.countItem(ModItems.WRIGHT.get());
        }
    }

    private static Scene scene(GameTestHelper helper, ServerPlayer player, boolean worn) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 0));
        helper.getLevel().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        Container chest = (Container) helper.getLevel().getBlockEntity(at);
        player.getInventory().clearContent();
        if (worn) {
            player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), GlobalPos.of(helper.getLevel().dimension(), at));
            var spot = WrightportPlaces.list(player).getFirst();
            return new Scene(Hangar.personal(player.getUUID(), spot.kind(), spot.index()), null, player, chest);
        }
        var port = port(helper, player);
        port.setSwarm(Swarm.EMPTY);
        port.setSupplyChest(at);
        return new Scene(home(helper, player, port), port, player, chest);
    }

    /** One with a name, two modules and something another mod could have put on it. */
    private static ItemStack special() {
        ItemStack wright = WrightItem.stack(new Loadout(2, 3, 2, 3), "Berta", 1);
        WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_3.get())).with(ModuleSlot.TOOL, new ItemStack(Items.IRON_PICKAXE)).write(wright);
        wright.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        return wright;
    }

    private static List<String> found(Scene scene) {
        return WrightStore.find(scene.player, scene.home).stream()
                .map(each -> WrightItem.parts(each.one()).chassis() + WrightItem.nameOf(each.one()) + " " + each.bag() + "/" + each.chest() + "/" + each.net()).toList();
    }

    @GameTest(template = "test_empty")
    public static void theWrightsAreListedByTierWithWhereTheyAre(GameTestHelper helper) {
        online(helper, player -> {
            for (boolean worn : new boolean[] {false, true}) {
                Scene scene = scene(helper, player, worn);
                helper.assertTrue(found(scene).isEmpty(), "Something was found where nothing is: " + found(scene));
                player.getInventory().setItem(0, WrightItem.stack(Loadout.SCOUT, "", 5));
                player.getInventory().setItem(20, WrightItem.stack(Loadout.SCOUT, "", 1));
                player.getInventory().setItem(21, WrightItem.stack(new Loadout(3, 3, 3, 3), "", 1));
                scene.chest.setItem(2, WrightItem.stack(Loadout.SCOUT, "", 7));
                scene.chest.setItem(3, special());
                scene.chest.setItem(4, WrightItem.tierStack(5));
                scene.chest.setItem(5, new ItemStack(ModItems.FORTUNE_MODULE_1.get()));
                helper.assertTrue(found(scene).equals(List.of("5 0/1/0", "3 1/0/0", "3Berta 0/1/0", "1 6/7/0")), "worn " + worn + ": " + found(scene));
            }
        });
    }

    /** The one that was picked goes in, from the bag first, and keeps its parts, its name, its modules and all else. */
    @GameTest(template = "test_empty")
    public static void thePickedWrightGoesInWithAllItHas(GameTestHelper helper) {
        online(helper, player -> {
            for (boolean worn : new boolean[] {false, true}) {
                Scene scene = scene(helper, player, worn);
                player.getInventory().setItem(0, WrightItem.stack(Loadout.SCOUT, "", 1));
                scene.chest.setItem(2, WrightItem.stack(Loadout.SCOUT, "", 2));
                scene.chest.setItem(3, special());
                int all = scene.all();
                helper.assertTrue(scene.put(special()) && scene.chest.getItem(3).isEmpty() && scene.chest.getItem(2).getCount() == 2, "Not the one that was picked");
                ItemStack back = WrightItem.stack(scene.swarm().units().getFirst());
                helper.assertTrue(ItemStack.isSameItemSameComponents(back, special()), "It lost something: " + back.getComponentsPatch());
                helper.assertTrue(scene.put(WrightItem.stack(Loadout.SCOUT, "", 64)) && player.getInventory().getItem(0).isEmpty() && scene.chest.getItem(2).getCount() == 2, "Not one from the bag");
                helper.assertTrue(scene.put(WrightItem.tierStack(1)) && scene.chest.getItem(2).getCount() == 1, "Not one from the chest");
                helper.assertTrue(!scene.put(WrightItem.tierStack(4)) && !scene.put(new ItemStack(Items.DIRT)) && !scene.put(ItemStack.EMPTY), "Something that is not there went in");
                helper.assertTrue(scene.swarm().units().size() == 3 && scene.all() == all, "There were " + all + " and now " + scene.all());
            }
        });
    }

    /** With the port full nothing leaves the bag or the chest. */
    @GameTest(template = "test_empty")
    public static void aFullPortTakesNone(GameTestHelper helper) {
        online(helper, player -> {
            for (boolean worn : new boolean[] {false, true}) {
                Scene scene = scene(helper, player, worn);
                scene.chest.setItem(0, WrightItem.stack(Loadout.SCOUT, "", 20));
                int slots = scene.swarm().slots();
                for (int i = 0; i < slots; i++) {
                    helper.assertTrue(scene.put(WrightItem.tierStack(1)), "No room for number " + i + " of " + slots);
                }
                player.getInventory().setItem(0, special());
                helper.assertTrue(!scene.put(WrightItem.tierStack(1)) && !scene.put(special()), "One went into a full port");
                helper.assertTrue(scene.swarm().units().size() == slots && scene.all() == 21, "There are " + scene.all());
            }
        });
    }

    /** Two ask for the same last wright, from two ports. It goes to one of them only. */
    @GameTest(template = "test_empty")
    public static void theLastWrightGoesToOnePortOnly(GameTestHelper helper) {
        online(helper, player -> {
            Scene placed = scene(helper, player, false);
            player.getInventory().setItem(8, new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get()));
            SchematicLibrary.get(player.level().getServer()).setSupply(player.getUUID(), GlobalPos.of(helper.getLevel().dimension(), placed.port.supplyChest()));
            var spot = WrightportPlaces.list(player).getFirst();
            Scene worn = new Scene(Hangar.personal(player.getUUID(), spot.kind(), spot.index()), null, player, placed.chest);
            placed.chest.setItem(0, special());
            helper.assertTrue(found(placed).size() == 1 && found(worn).size() == 1, "Not listed in both");
            helper.assertTrue(worn.put(special()) && !placed.put(special()), "Both got it, or none");
            helper.assertTrue(worn.swarm().units().size() == 1 && placed.swarm().units().isEmpty() && placed.chest.isEmpty(), "It is there twice");
        });
    }

    /** Someone else at the port puts in their own wrights, and neither sees nor takes those in the owner's chest. */
    @GameTest(template = "test_empty")
    public static void anotherPlayerGivesOnlyTheirOwn(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            scene.chest.setItem(0, WrightItem.tierStack(5));
            var stranger = fake(helper);
            research(helper, stranger);
            stranger.getInventory().clearContent();
            stranger.getInventory().setItem(0, WrightItem.tierStack(2));
            Hangar home = scene.home.of(stranger.getUUID());
            helper.assertTrue(!WrightStore.put(stranger, home, WrightItem.tierStack(2)) && !stranger.getInventory().getItem(0).isEmpty(), "Put in from far away");
            var before = stranger.containerMenu;
            stranger.containerMenu = new WrightportMenu(1, stranger.getInventory(), scene.port.getBlockPos());
            helper.assertTrue(WrightStore.find(stranger, home).size() == 1 && !WrightStore.put(stranger, home, WrightItem.tierStack(5)) && !scene.chest.getItem(0).isEmpty(), "The stranger got at the chest");
            helper.assertTrue(WrightStore.put(stranger, home, WrightItem.tierStack(2)) && stranger.getInventory().getItem(0).isEmpty() && scene.swarm().units().size() == 1
                    && player.getUUID().equals(scene.port.owner()), "Their own did not go in");
            stranger.containerMenu = before;
        });
    }

    @GameTest(template = "test_empty")
    public static void theListAndTheChoiceTravel(GameTestHelper helper) {
        online(helper, player -> {
            Scene scene = scene(helper, player, false);
            scene.chest.setItem(0, special());
            scene.chest.setItem(1, WrightItem.stack(Loadout.SCOUT, "", 9));
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess(), net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
            UpgradePayloads.WrightsAnswer.STREAM_CODEC.encode(buf, new UpgradePayloads.WrightsAnswer(scene.home, WrightStore.find(player, scene.home), WrightStore.left(player, scene.home), 200));
            var got = UpgradePayloads.WrightsAnswer.STREAM_CODEC.decode(buf);
            helper.assertTrue(buf.readableBytes() == 0 && got.home().equals(scene.home) && got.left() == 200 && got.most() == 200 && got.found().size() == 2
                    && ItemStack.isSameItemSameComponents(got.found().getFirst().one(), special()) && got.found().getLast().chest() == 9, "The list changed on the way: " + got);
            UpgradePayloads.WrightPut.STREAM_CODEC.encode(buf, new UpgradePayloads.WrightPut(scene.home, got.found().getFirst().one()));
            var asked = UpgradePayloads.WrightPut.STREAM_CODEC.decode(buf);
            helper.assertTrue(buf.readableBytes() == 0 && scene.put(asked.one()), "The choice changed");
        });
    }

    /** From the network, the very one that was picked. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void wrightsComeFromTheNetworkToo(GameTestHelper helper) {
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
        boolean[] filled = new boolean[1];
        helper.succeedWhen(() -> {
            var level = helper.getLevel();
            helper.assertTrue(DigitalNetworks.online(level, link), "The network is not up yet");
            if (!filled[0]) {
                filled[0] = DigitalNetworks.insert(player, level, link, special()) == 1;
                DigitalNetworks.insert(player, level, link, WrightItem.stack(Loadout.SCOUT, "", 3));
            }
            helper.assertTrue(filled[0], "It takes nothing yet");
            if (scene.swarm().units().isEmpty()) {
                helper.assertTrue(found(scene).equals(List.of("3Berta 0/0/1", "1 0/0/3")), "Found " + found(scene));
                helper.assertTrue(scene.put(special()) && !scene.put(special()), "Not taken from the network, or taken twice");
            }
            helper.assertTrue(ItemStack.isSameItemSameComponents(WrightItem.stack(scene.swarm().units().getFirst()), special())
                    && DigitalNetworks.count(level, link, ModItems.WRIGHT.get()) == 3, "The network still has it, or it lost something");
            helper.assertTrue(found(scene).equals(List.of("1 0/0/3")), "The list is old: " + found(scene));
            logout(player);
        });
    }
}
