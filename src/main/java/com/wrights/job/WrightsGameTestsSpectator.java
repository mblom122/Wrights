package com.wrights.job;

import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintActions;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.drone.CraftDeliveries;
import com.wrights.drone.HangarOps;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.Wrightports;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.menu.ResearchLabMenu;
import com.wrights.menu.WrightportMenu;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.UpgradePayloads;
import com.wrights.platform.Ids;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** The game opens a block's screen another way in Spectator. The screen must open there too, and only be looked at. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSpectator {
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private WrightsGameTestsSpectator() {
    }

    /** Someone really on the server, and what was sent to them. */
    record Guest(ServerPlayer player, EmbeddedChannel sent) {
        static Guest join(GameTestHelper helper, GameType mode) {
            Guest guest = join(helper, new GameProfile(UUID.randomUUID(), "Guest"));
            guest.player.setGameMode(mode);
            return guest;
        }

        /** Somebody who was here before comes back as they left. */
        static Guest join(GameTestHelper helper, GameProfile profile) {
            var server = helper.getLevel().getServer();
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            EmbeddedChannel channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            Vec3 at = helper.absoluteVec(AT.getCenter().add(0, 1.5, 0));
            Players.teleport(player, helper.getLevel(), at.x, at.y, at.z, 0, 0);
            return new Guest(player, channel);
        }

        void leave() {
            player.level().getServer().getPlayerList().remove(player);
        }

        void click(GameTestHelper helper, BlockPos pos) {
            BlockPos at = helper.absolutePos(pos);
            player.gameMode.useItemOn(player, helper.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(at.getCenter(), Direction.NORTH, at, false));
        }

        void send(CustomPacketPayload payload) {
            player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(payload));
        }

        /** Clicks the block and builds the screen's menu from what was sent, as their game does. Null when nothing opened. */
        AbstractContainerMenu open(GameTestHelper helper, BlockPos pos, String what) {
            sent.runPendingTasks();
            sent.outboundMessages().clear();
            click(helper, pos);
            sent.runPendingTasks();
            for (Object message : sent.outboundMessages()) {
                try {
                    if (message instanceof ClientboundOpenScreenPacket plain) {
                        return plain.getType().create(plain.getContainerId(), player.getInventory());
                    }
                    if (message instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof AdvancedOpenScreenPayload with) {
                        RegistryFriendlyByteBuf data = new RegistryFriendlyByteBuf(
                                Unpooled.wrappedBuffer(with.additionalData()), player.registryAccess(), ConnectionType.NEOFORGE);
                        AbstractContainerMenu menu = with.menuType().create(with.windowId(), player.getInventory(), data);
                        helper.assertTrue(data.readableBytes() == 0, what + ": sent more than the screen reads");
                        return menu;
                    }
                } catch (GameTestAssertException e) {
                    throw e;
                } catch (RuntimeException e) {
                    throw WrightsGameTestsHelp.wrong(what + ": the player's game crashes, " + e);
                }
            }
            return null;
        }
    }

    private static void lab(GameTestHelper helper, Block block, int age, GameType mode) {
        helper.setBlock(AT, Blocks.AIR);
        helper.setBlock(AT, block);
        Guest guest = Guest.join(helper, mode);
        try {
            boolean owns = mode != GameType.SPECTATOR;
            AbstractContainerMenu menu = guest.open(helper, AT, block + " in " + mode);
            helper.assertTrue(menu instanceof ResearchLabMenu, block + " opened " + menu);
            ResearchLabMenu lab = (ResearchLabMenu) menu;
            helper.assertTrue(lab.labAge() == age, "age " + lab.labAge());
            helper.assertTrue(lab.mine() == owns, "mine: " + lab.mine());
            helper.assertTrue(lab.ownerName().equals(owns ? "Guest" : ""), "owner: " + lab.ownerName());
        } finally {
            guest.leave();
        }
    }

    @GameTest(template = "test_empty")
    public static void aResearchLabOpensInSpectator(GameTestHelper helper) {
        lab(helper, ModBlocks.RESEARCH_LAB.get(), 5, GameType.SURVIVAL);
        lab(helper, ModBlocks.RESEARCH_LAB.get(), 5, GameType.SPECTATOR);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBasicResearchLabOpensInSpectator(GameTestHelper helper) {
        lab(helper, ModBlocks.BASIC_RESEARCH_LAB.get(), 2, GameType.SURVIVAL);
        lab(helper, ModBlocks.BASIC_RESEARCH_LAB.get(), 2, GameType.SPECTATOR);
        helper.succeed();
    }

    private static WrightportBlockEntity port(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.WRIGHTPORT.get());
        helper.setBlock(AT.above(), ModBlocks.WRIGHTPORT.get().defaultBlockState()
                .setValue(com.wrights.block.WrightportBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        return WrightsGameTestsHelp.blockEntity(helper, AT);
    }

    private static void port(GameTestHelper helper, GameType mode) {
        port(helper);
        Guest guest = Guest.join(helper, mode);
        try {
            for (BlockPos half : List.of(AT, AT.above())) {
                AbstractContainerMenu menu = guest.open(helper, half, "Wrightport in " + mode);
                helper.assertTrue(menu instanceof WrightportMenu, half + " opened " + menu);
                helper.assertTrue(((WrightportMenu) menu).pos().equals(helper.absolutePos(AT)), "port at " + ((WrightportMenu) menu).pos());
            }
        } finally {
            guest.leave();
        }
    }

    @GameTest(template = "test_empty")
    public static void aWrightportOpensInSpectator(GameTestHelper helper) {
        port(helper, GameType.SURVIVAL);
        port(helper, GameType.SPECTATOR);
        helper.succeed();
    }

    /** Every block of ours with a screen, also one that comes later. */
    @GameTest(template = "test_empty")
    public static void everyScreenOpensInSpectator(GameTestHelper helper) {
        Guest guest = Guest.join(helper, GameType.SPECTATOR);
        int opened = 0;
        try {
            for (Block block : BuiltInRegistries.BLOCK) {
                if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(WrightsMod.MOD_ID)) {
                    continue;
                }
                helper.setBlock(AT, Blocks.AIR);
                helper.setBlock(AT, block);
                BlockPos at = helper.absolutePos(AT);
                if (helper.getLevel().getBlockState(at).getMenuProvider(helper.getLevel(), at) == null) {
                    continue;
                }
                helper.assertTrue(guest.open(helper, AT, block.toString()) != null, block + " did not open");
                opened++;
            }
            helper.assertTrue(opened >= 5, "only " + opened + " screens");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    private static Swarm crew() {
        return new Swarm(List.of(new Swarm.Unit(UUID.randomUUID(), Loadout.SCOUT, "")), 0);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorChangesNothingInAPort(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            helper.setBlock(AT, Blocks.AIR);
            WrightportBlockEntity port = port(helper);
            port.setSwarm(crew());
            Swarm before = port.swarm();
            Guest guest = Guest.join(helper, mode);
            boolean may = mode == GameType.SURVIVAL;
            BlockPos at = helper.absolutePos(AT);
            String dimension = Ids.of(helper.getLevel().dimension()).toString();
            try {
                guest.click(helper, AT);
                CraftDeliveries.Hangar home = CraftDeliveries.Hangar.placed(guest.player().getUUID(), helper.getLevel().dimension(), at);
                UUID wright = port.swarm().units().getFirst().id();
                guest.send(new UpgradePayloads.WrightName(home, wright, "Bolt"));
                helper.assertTrue(port.swarm().equals(before) != may, mode + " named a wright: " + !port.swarm().equals(before));
                helper.assertTrue((port.owner() != null) == may, mode + " owns the port: " + port.owner());

                port.assignOwner(guest.player().getUUID(), "Guest");
                guest.send(new BlueprintPayloads.RenameWrightport(dimension, at, "Tower"));
                guest.send(new UpgradePayloads.WrightName(home, wright, "Nut"));
                helper.assertTrue(port.label().equals("Tower") == may, mode + " named the port: " + port.label());
                helper.assertTrue("Nut".equals(port.swarm().units().getFirst().name()) == may, mode + " named a wright from a list");

                guest.send(new UpgradePayloads.WrightAct(home, wright, HangarOps.TAKE));
                helper.assertTrue(port.swarm().units().isEmpty() == may, mode + " took a wright: " + port.swarm().units().size() + " left");
                boolean has = guest.player().getInventory().contains(stack -> stack.getItem() instanceof WrightItem);
                helper.assertTrue(has == may, mode + " has a wright: " + has);
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorChangesNothingInALab(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            helper.setBlock(AT, Blocks.AIR);
            helper.setBlock(AT, ModBlocks.RESEARCH_LAB.get());
            ResearchLabBlockEntity lab = WrightsGameTestsHelp.blockEntity(helper, AT);
            Guest guest = Guest.join(helper, mode);
            boolean may = mode == GameType.SURVIVAL;
            try {
                guest.click(helper, AT);
                helper.assertTrue((lab.owner() != null) == may, mode + " owns the lab: " + lab.owner());
                lab.assignOwner(guest.player().getUUID(), "Guest");
                guest.player().connection.handleContainerButtonClick(new ServerboundContainerButtonClickPacket(
                        guest.player().containerMenu.containerId, ResearchLabMenu.button(ResearchLabMenu.PICK, ResearchNode.SHAPE)));
                helper.assertTrue((lab.target() == ResearchNode.SHAPE) == may, mode + " chose " + lab.target());
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }

    /** One message about a job's crew: it does its work for a player, and nothing for a spectator. */
    private static void crewMessage(GameTestHelper helper, BiFunction<UUID, BuildJob, CustomPacketPayload> message, BiPredicate<UUID, BuildJob> worked) {
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            Guest guest = Guest.join(helper, mode);
            ServerPlayer player = guest.player();
            ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
            Swarm.write(port, crew());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            WrightsGameTestsCarryFollow.wear(player, port);
            UUID unit = Wrightports.swarm(player).units().getFirst().id();
            SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
            BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(AT), UUID.randomUUID(), 1);
            job.setCrewQuota(1);
            library.addJob(job);
            try {
                helper.assertFalse(worked.test(unit, job), "it was so before");
                guest.send(message.apply(unit, job));
                helper.assertTrue(worked.test(unit, job) == (mode == GameType.SURVIVAL), mode + ": " + job.crewUnits() + ", " + job.crewQuota() + " wanted");
            } finally {
                library.removeJob(job);
                guest.leave();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPutsNoWrightOnAJob(GameTestHelper helper) {
        crewMessage(helper, (unit, job) -> new BlueprintPayloads.SetJobDrones(job.id(), unit, true), (unit, job) -> job.crewUnits().contains(unit));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorMovesNoWright(GameTestHelper helper) {
        crewMessage(helper, (unit, job) -> new BlueprintPayloads.MoveDrone(unit, job.id()), (unit, job) -> job.crewUnits().contains(unit));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorAsksForNoMoreWrights(GameTestHelper helper) {
        crewMessage(helper, (unit, job) -> new BlueprintPayloads.SetJobQuota(job.id(), 2), (unit, job) -> job.crewQuota() == 2);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorFetchesNoModule(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            helper.setBlock(AT, Blocks.AIR);
            WrightportBlockEntity port = port(helper);
            port.setSwarm(crew());
            Guest guest = Guest.join(helper, mode);
            boolean may = mode == GameType.SURVIVAL;
            try {
                ServerPlayer player = guest.player();
                port.assignOwner(player.getUUID(), "Guest");
                for (ResearchNode node : ResearchNode.values()) {
                    ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), node);
                }
                ItemStack module = new ItemStack(ModItems.FORTUNE_MODULE_1.get());
                player.getInventory().setItem(20, module.copy());
                guest.send(new UpgradePayloads.WrightModuleFetch(CraftDeliveries.Hangar.placed(player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(AT)),
                        port.swarm().units().getFirst().id(), ModuleSlot.MINING, module.copy()));
                helper.assertTrue(WrightModules.of(port.swarm().units().getFirst()).in(ModuleSlot.MINING).isEmpty() != may, mode + " put a module in: " + !may);
                helper.assertTrue(player.getInventory().getItem(20).isEmpty() == may, mode + " has " + player.getInventory().getItem(20));
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPutsNoWrightInAPort(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            helper.setBlock(AT, Blocks.AIR);
            WrightportBlockEntity port = port(helper);
            port.setSwarm(com.wrights.drone.Swarm.EMPTY);
            Guest guest = Guest.join(helper, mode);
            boolean may = mode == GameType.SURVIVAL;
            try {
                ServerPlayer player = guest.player();
                port.assignOwner(player.getUUID(), "Guest");
                ItemStack wright = com.wrights.item.WrightItem.tierStack(3);
                player.getInventory().setItem(20, wright.copy());
                guest.send(new UpgradePayloads.WrightPut(CraftDeliveries.Hangar.placed(player.getUUID(), helper.getLevel().dimension(), helper.absolutePos(AT)), wright.copy()));
                helper.assertTrue(port.swarm().units().size() == (may ? 1 : 0) && player.getInventory().getItem(20).isEmpty() == may,
                        mode + ": " + port.swarm().units().size() + " in the port, in the bag " + player.getInventory().getItem(20));
            } finally {
                guest.leave();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorCopiesAndSavesNothing(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.STONE);
        BlockPos at = helper.absolutePos(AT);
        Guest guest = Guest.join(helper, GameType.SURVIVAL);
        ServerPlayer player = guest.player();
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        Runnable check = () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), ResearchNode.BLUEPRINTS);
            BlueprintActions.startCapture(player);
            BlueprintActions.pick(player, at, BlueprintPayloads.CapturePick.BOX_BEGIN);
            BlueprintActions.pick(player, at, BlueprintPayloads.CapturePick.BOX_COMMIT);
            player.setGameMode(GameType.SPECTATOR);
            guest.send(new BlueprintPayloads.QuickCopy(true, false, false, false, false));
            helper.assertTrue(BlueprintSessions.get(player).mode() == BlueprintSessions.Mode.CAPTURE, "A spectator copied");
            player.setGameMode(GameType.SURVIVAL);
            guest.send(new BlueprintPayloads.QuickCopy(true, false, false, false, false));
            helper.assertTrue(BlueprintSessions.get(player).mode() != BlueprintSessions.Mode.CAPTURE, "A player could not copy");
        };
        leaveOnError(guest, check);
        helper.runAfterDelay(10, () -> {
            leaveOnError(guest, () -> {
                helper.assertTrue(BlueprintSessions.get(player).copyInHand(), "No copy in hand");
                player.setGameMode(GameType.SPECTATOR);
                guest.send(new BlueprintPayloads.SaveSession("", true, false, false, false, true, false, false));
                helper.assertTrue(!BlueprintSessions.get(player).copy().saved(), "A spectator saved a blueprint");
                player.setGameMode(GameType.SURVIVAL);
                guest.send(new BlueprintPayloads.SaveSession("", true, false, false, false, true, false, false));
                helper.assertTrue(BlueprintSessions.get(player).copy().saved(), "A player could not save");
            });
            guest.leave();
            helper.succeed();
        });
    }

    private static void leaveOnError(Guest guest, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            guest.leave();
            throw e;
        }
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorHarvestsNothing(GameTestHelper helper) {
        BlockPos bud = helper.absolutePos(AT);
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            helper.setBlock(AT, Blocks.BUDDING_AMETHYST);
            helper.setBlock(AT.above(), Blocks.AMETHYST_CLUSTER);
            Guest guest = Guest.join(helper, mode);
            ServerPlayer player = guest.player();
            SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
            try {
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
                for (ResearchNode node : List.of(ResearchNode.MINING, ResearchNode.KEEP_BLOCKS, ResearchNode.HARVEST)) {
                    ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), node);
                }
                ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
                Swarm.write(port, crew());
                WrightsGameTestsCarryFollow.wear(player, port);
                guest.send(new BlueprintPayloads.HarvestArea(bud, bud.above(), DigMode.VOID, 0, false));
                int jobs = library.jobsFor(player.getUUID()).size();
                helper.assertTrue(jobs == (mode == GameType.SURVIVAL ? 1 : 0), mode + " started " + jobs + " jobs");
            } finally {
                List.copyOf(library.jobsFor(player.getUUID())).forEach(library::removeJob);
                guest.leave();
            }
        }
        helper.succeed();
    }
}
