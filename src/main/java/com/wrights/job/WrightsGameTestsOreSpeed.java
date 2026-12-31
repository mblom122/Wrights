package com.wrights.job;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.dig.DigMode;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreBoard;
import com.wrights.ore.OreOrder;
import com.wrights.ore.OreOrders;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/** How long the server's ticks are with four ports at work on 7 by 7 chunks and ten players. Only measured when the environment variable WRIGHTS_SPEED is set. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOreSpeed {
    private static final int PORTS = 4;
    private static final int PLAYERS = 10;
    private static final List<String> KINDS = List.of("c:ores/iron", "c:ores/gold", "c:ores/diamond", "c:ores/redstone");
    private static final Block[] ORES = {Blocks.IRON_ORE, Blocks.GOLD_ORE, Blocks.DIAMOND_ORE, Blocks.REDSTONE_ORE, Blocks.COAL_ORE, Blocks.LAPIS_ORE};

    private WrightsGameTestsOreSpeed() {
    }

    @GameTest(template = "test_empty", batch = "wrights_ore_speed", timeoutTicks = 4000)
    public static void fourPortsAndTenPlayers(GameTestHelper helper) {
        if (System.getenv("WRIGHTS_SPEED") == null) {
            helper.succeed();
            return;
        }
        List<ServerPlayer> players = new ArrayList<>();
        for (int i = 0; i < PLAYERS; i++) {
            players.add(WrightsGameTestsCarryPlayer.join(helper, new GameProfile(UUID.randomUUID(), "Speed" + i)));
        }
        Camp camp = new Camp(helper, 60, 4, players.getFirst());
        List<GlobalPos> ports = new ArrayList<>(List.of(camp.at));
        camp.around(3).forEach(chunk -> {
            camp.hold(chunk, true);
            fill(camp, chunk);
        });
        for (int i = 0; i < PLAYERS; i++) {
            ServerPlayer player = players.get(i);
            player.setInvulnerable(true);
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            // They stand by the ports, not in the hole that the wrights dig.
            camp.level.setBlockAndUpdate(new BlockPos(camp.at.pos().getX() + 3 + i, 99, camp.at.pos().getZ() + 3), Blocks.STONE.defaultBlockState());
            Players.teleport(player, camp.level, camp.at.pos().getX() + 3.5D + i, 100, camp.at.pos().getZ() + 3.5D, 0, 0);
            var ledger = ResearchLedger.get(camp.level.getServer());
            for (ResearchNode node : ResearchNode.values()) {
                ledger.finish(player.getUUID(), node);
            }
            for (int lens = 1; lens <= 4; lens++) {
                ledger.fitLens(player.getUUID(), lens);
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        }
        for (int i = 0; i < PORTS; i++) {
            BlockPos at = camp.at.pos().offset(i * 4, 0, 0);
            if (i > 0) {
                camp.level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                ports.add(GlobalPos.of(camp.level.dimension(), at));
            }
            camp.level.setBlockAndUpdate(at.north(2), Blocks.CHEST.defaultBlockState());
            var port = (WrightportBlockEntity) camp.level.getBlockEntity(at);
            port.assignOwner(players.get(i).getUUID(), "Speed" + i);
            port.setSupplyChest(at.north(2));
            var swarm = camp.port.swarm();
            if (i > 0) {
                swarm = com.wrights.drone.Swarm.EMPTY;
                for (int wright = 0; wright < 4; wright++) {
                    swarm = swarm.addUnit(new com.wrights.drone.Loadout(5, 5, 5, 5), "").withModules(wright,
                            com.wrights.drone.WrightModules.NONE.with(com.wrights.drone.ModuleSlot.MINING, new ItemStack(ModItems.SURVEY_MODULE.get())));
                }
                port.setSwarm(swarm);
            }
            port.energyStorage().loadAmount(1_000_000);
        }
        helper.onEachTick(() -> ports.forEach(at -> {
            if (camp.level.getBlockEntity(at.pos()) instanceof WrightportBlockEntity port) {
                port.energyStorage().loadAmount(1_000_000);
            }
        }));
        helper.startSequence()
                .thenIdle(400)
                .thenExecute(() -> {
                    report(camp, "before");
                    for (int i = 0; i < PORTS; i++) {
                        camp.check(OreBoard.order(players.get(i), new OrePayloads.MapOrder(ports.get(i), DigMode.KEEP.ordinal(), KINDS.stream().map(kind -> new OrePayloads.Want(kind, 0, OreOrder.MOST)).toList())), "No order");
                    }
                })
                .thenIdle(105)
                .thenExecute(() -> report(camp, "surveys, start"))
                .thenIdle(200)
                .thenExecute(() -> report(camp, "surveys, on the way"))
                .thenIdle(200)
                .thenExecute(() -> working(camp, ports, "orders, 25 s"))
                .thenIdle(400)
                .thenExecute(() -> working(camp, ports, "orders, 45 s"))
                .thenIdle(1000)
                .thenExecute(() -> {
                    working(camp, ports, "orders, 95 s");
                    for (int i = 0; i < PORTS; i++) {
                        OreBoard.order(players.get(i), new OrePayloads.MapOrder(ports.get(i), 0, List.of()));
                    }
                    var library = SchematicLibrary.get(camp.level.getServer());
                    players.forEach(player -> List.copyOf(library.jobsFor(player.getUUID())).forEach(library::removeJob));
                    camp.around(3).forEach(chunk -> camp.hold(chunk, false));
                    camp.over();
                    players.forEach(player -> camp.level.getServer().getPlayerList().remove(player));
                })
                .thenSucceed();
    }

    /** Stone up to 63 with 60 small veins, as much as in a real chunk. */
    private static void fill(Camp camp, ChunkPos chunk) {
        var random = net.minecraft.util.RandomSource.create(Chunks.key(chunk));
        BlockPos.betweenClosed(chunk.getMinBlockX(), 0, chunk.getMinBlockZ(), chunk.getMaxBlockX(), 63, chunk.getMaxBlockZ())
                .forEach(pos -> camp.level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
        for (int vein = 0; vein < 60; vein++) {
            BlockPos at = chunk.getBlockAt(random.nextInt(14), random.nextInt(60), random.nextInt(14));
            Block ore = ORES[vein % ORES.length];
            for (int i = 0; i < 8; i++) {
                camp.level.setBlock(at.offset(i & 1, i >> 1 & 1, i >> 2), ore.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void working(Camp camp, List<GlobalPos> ports, String when) {
        report(camp, when);
        Map<String, Integer> things = new TreeMap<>();
        camp.level.getAllEntities().forEach(entity -> things.merge(entity.getType().toShortString(), 1, Integer::sum));
        System.out.println("SPEED " + when + ": " + things);
        for (GlobalPos port : ports) {
            OreOrder order = OreOrders.get(camp.level.getServer()).at(port);
            System.out.println("SPEED " + when + ": " + order.state() + ", in stock " + KINDS.stream().map(order::stock).toList());
        }
    }

    private static void report(Camp camp, String when) {
        long[] times = camp.level.getServer().getTickTimesNanos().clone();
        Arrays.sort(times);
        System.out.printf("SPEED %s: mean %.2f ms, median %.2f ms, 95 of 100 under %.2f ms, longest %.2f ms%n", when, Arrays.stream(times).average().orElse(0) / 1e6,
                times[times.length / 2] / 1e6, times[times.length * 95 / 100] / 1e6, times[times.length - 1] / 1e6);
    }
}
