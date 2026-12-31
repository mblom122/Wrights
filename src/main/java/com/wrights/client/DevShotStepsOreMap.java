package com.wrights.client;

import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.item.ModItems;
import com.wrights.drone.ModuleSlot;
import com.wrights.ore.OreKinds;
import com.wrights.ore.OreSight;
import com.wrights.ore.OreSurvey;
import com.wrights.ore.SurveyFleet;
import com.wrights.platform.Chunks;
import com.wrights.platform.Levels;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/** Pictures of the ore map and of a survey. */
final class DevShotStepsOreMap {
    private static final Block[] ORES = {Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.GOLD_ORE, Blocks.REDSTONE_ORE, Blocks.DIAMOND_ORE, Blocks.COAL_ORE, Blocks.EMERALD_ORE, Blocks.LAPIS_ORE};

    private static GlobalPos port;

    private DevShotStepsOreMap() {
    }

    static void add(Map<String, Step> steps) {
        Predicate<ResearchNode> first = node -> node != ResearchNode.STANDING_ORDER && node != ResearchNode.DEEP_SCAN;
        map(steps, "map_new", 1, 0, -1, first, false, 0);
        map(steps, "map_metals", 1, 1, 1, first, false, 0);
        map(steps, "map_flying", 1, 1, 0, first, true, 0);
        map(steps, "map_gems", 3, 3, 2, node -> node != ResearchNode.DEEP_SCAN, false, 0);
        for (int scale = 1; scale <= 4; scale++) {
            map(steps, "map_deep_" + scale, 4, 5, 3, node -> true, false, scale);
        }
        steps.put("map_ports", new Step((player, pos) -> {
            setup(player, pos, 3, 2, 1, first, false);
            // A second port that works with it, with ore where the first does not reach.
            BlockPos other = pos.offset(5 * 16, 0, 0);
            var level = Players.level(player);
            level.getChunk(other);
            level.setBlockAndUpdate(other, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
            if (level.getBlockEntity(other) instanceof WrightportBlockEntity block) {
                block.assignOwner(player.getUUID(), Players.name(player.getGameProfile()));
            }
            ores(player, other, 1);
        }, () -> DevShotSteps.menuPage(OreMapPage.live(port)), () -> {
        }));
        steps.put("survey_world", new Step((player, spot) -> {
            // Land nobody has looked at, also when the world is used again.
            var level = Players.level(player);
            ChunkPos land = Chunks.at(spot.offset((int) (System.currentTimeMillis() / 1000 % 5000) * 16 + 2000, 0, 0));
            level.getChunk(Chunks.x(land), Chunks.z(land));
            BlockPos pos = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, land.getMiddleBlockPosition(0));
            setup(player, pos, 1, 1, -1, first, true);
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            BlockPos middle = pos;
            Players.teleport(player, Players.level(player), middle.getX() - 13, middle.getY() + 6, middle.getZ() - 13, -45, 14);
        }, () -> DevShots.burst(16, 15), () -> {
        }));
        for (int scale = 1; scale <= 4; scale++) {
            for (String tool : new String[] {"quarry", "scan", "mine_ores", "look_ore"}) {
                page(steps, "ore_dig_" + tool + "_" + scale, scale, () -> DevShotSteps.menuPage(new ToolPage("dig", tool, HoldMenuTree::build, MainMenu::open)));
            }
            page(steps, "ore_routines_" + scale, scale, () -> DevShotSteps.menuPage(RoutinesPage.live()));
            page(steps, "ore_orders_" + scale, scale, () -> DevShotSteps.menuPage(OreOrdersPage.live()));
        }
        for (int scale : new int[] {1, 2, 3, 4}) {
            steps.put("order_page_" + scale, new Step((player, pos) -> {
                setup(player, pos, 4, 4, 1, node -> true, false);
                var wants = new java.util.LinkedHashMap<String, Integer>();
                OreSight.picked(player).forEach(kind -> wants.put(kind, wants.isEmpty() ? 256 : 64));
                com.wrights.ore.OreBoard.order(player, new com.wrights.network.OrePayloads.MapOrder(port, 1, wants.entrySet().stream().map(each -> new com.wrights.network.OrePayloads.Want(each.getKey(), 0, each.getValue())).toList()));
            }, () -> {
                Minecraft.getInstance().options.guiScale().set(scale);
                Minecraft.getInstance().resizeDisplay();
                // The page shows what the map last heard.
                DevShotSteps.menuPage(OreMapPage.live(port));
            }, () -> DevShotSteps.menuPage(new OreOrderPage(new OreMapPage.Live(), port))));
        }
    }

    /** A page of the menu at that GUI scale, for a player with an order. */
    private static void page(Map<String, Step> steps, String name, int scale, Runnable open) {
        steps.put(name, new Step((player, pos) -> {
            setup(player, pos, 4, 2, 1, node -> true, false);
            com.wrights.ore.OreBoard.order(player, new com.wrights.network.OrePayloads.MapOrder(port, 1, OreSight.picked(player).stream().map(kind -> new com.wrights.network.OrePayloads.Want(kind, 0, 64)).toList()));
        }, () -> {
            Minecraft.getInstance().options.guiScale().set(scale);
            Minecraft.getInstance().resizeDisplay();
            open.run();
        }, () -> {
        }));
    }

    /** With that lens, so many ores picked, the chunks so far out surveyed, wrights on a survey or not, and a GUI scale (0 leaves it). */
    private static void map(Map<String, Step> steps, String name, int lens, int picks, int known, Predicate<ResearchNode> done, boolean flying, int scale) {
        steps.put(name, new Step((player, pos) -> {
            setup(player, pos, lens, picks, known, done, flying);
        }, () -> {
            if (scale > 0) {
                Minecraft.getInstance().options.guiScale().set(scale);
                Minecraft.getInstance().resizeDisplay();
            }
            DevShotSteps.menuPage(OreMapPage.live(port));
        }, () -> {
        }));
    }

    private static void setup(ServerPlayer player, BlockPos pos, int lens, int picks, int known, Predicate<ResearchNode> done, boolean flying) {
        DevShotSteps.hangar(player, pos);
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        DevShotSteps.research(player, true, java.util.Arrays.stream(ResearchNode.values()).filter(done).toArray(ResearchNode[]::new));
        var level = Players.level(player);
        port = GlobalPos.of(level.dimension(), pos.immutable());
        var ledger = ResearchLedger.get(player.level().getServer());
        ledger.takeLenses(player.getUUID());
        for (int i = 1; i <= lens; i++) {
            ledger.fitLens(player.getUUID(), i);
        }
        OreSight.pickAll(player);
        OreKinds.known(lens).stream().limit(picks).forEach(kind -> OreSight.pick(player, kind));
        if (level.getBlockEntity(pos) instanceof WrightportBlockEntity block) {
            Swarm crew = Swarm.EMPTY.withBays(6);
            for (int i = 0; i < 3; i++) {
                crew = crew.addUnit(new Loadout(3, 3, 3, 3), "").withModules(i, WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.SURVEY_MODULE.get())));
            }
            block.setSwarm(crew);
            block.energyStorage().loadAmount(block.energyCapacity());
            SurveyFleet.stop(player.level().getServer(), port);
            if (flying) {
                SurveyFleet.start(player, block);
            }
        }
        if (known >= 0) {
            ores(player, pos, known);
        }
    }

    /** Puts ores in the chunks round that place, so far out, and has them surveyed. */
    private static void ores(ServerPlayer player, BlockPos pos, int known) {
        var level = Players.level(player);
        ChunkPos.rangeClosed(Chunks.at(pos), known).forEach(chunk -> {
            for (int i = 0; i < 5; i++) {
                Block ore = ORES[Math.floorMod(Chunks.x(chunk) * 3 + Chunks.z(chunk) * 5 + i * i, ORES.length)];
                for (int j = 0; j <= i * 2; j++) {
                    level.setBlock(chunk.getBlockAt(2 + i * 3 - j % 2, Levels.bottom(level) + 2 + j / 2, (i * 7 + 3) % 15), ore.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            OreSurvey.survey(level, chunk, player.getUUID(), ready -> {
            });
        });
    }
}
