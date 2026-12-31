package com.wrights.client;

import static com.wrights.client.DevShotWalk.move;
import static com.wrights.client.DevShotWalk.over;
import static com.wrights.client.DevShotWalk.tap;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.client.DevShotSteps.Step;
import com.wrights.client.DevShotWalk.Move;
import com.wrights.logistics.ChestRole;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Players;
import com.wrights.research.ResearchNode;

/** The rules of a furnace and of chests as a player sets them, with what each thing says under the pointer, and the same blocks in Storage mode. */
final class DevShotStepsRules {
    private DevShotStepsRules() {
    }

    static void add(Map<String, Step> steps) {
        for (int scale = 2; scale <= 4; scale++) {
            steps.put("rules_scale" + scale, DevShotWalk.at(scale, "rules_scale" + scale, 14, DevShotStepsRules::scene, () -> Minecraft.getInstance().setScreen(TagPage.screen(at("furnace"))), DevShotStepsRules::page));
            steps.put("rules_locked_scale" + scale, DevShotWalk.at(scale, "rules_locked_scale" + scale, 14, (player, pos) -> {
                scene(player, pos);
                DevShotSteps.research(player, true, Arrays.stream(ResearchNode.values()).filter(node -> node != ResearchNode.MACHINE_FEEDING).toArray(ResearchNode[]::new));
            }, () -> Minecraft.getInstance().setScreen(TagPage.screen(at("furnace"))), () -> List.of(
                    over("a locked type", "role/machine"),
                    tap("a click on it", "role/machine"),
                    move("closed", () -> Minecraft.getInstance().setScreen(null)))));
            steps.put("rules_list_scale" + scale, DevShotWalk.at(scale, "rules_list_scale" + scale, 14, DevShotStepsRules::scene, () -> Minecraft.getInstance().setScreen(TagPage.screen(at("dump chest"))), DevShotStepsRules::lists));
            steps.put("rules_find_scale" + scale, DevShotWalk.at(scale, "rules_find_scale" + scale, 14, DevShotStepsRules::scene, () -> Minecraft.getInstance().setScreen(TagPage.screen(at("dump chest"))), DevShotStepsRules::find));
            steps.put("rules_sign_scale" + scale, DevShotWalk.at(scale, "rules_sign_scale" + scale, 16, DevShotStepsRules::road, () -> { }, DevShotStepsRules::signs));
            steps.put("rules_hud_scale" + scale, DevShotWalk.at(scale, "rules_hud_scale" + scale, 16, DevShotStepsRules::scene, WrightsClientState::enterStorage, DevShotStepsRules::world));
        }
    }

    private static BlockPos at(String chest) {
        return DevShotStepsChests.chestAt(chest);
    }

    private static void scene(ServerPlayer player, BlockPos pos) {
        DevShotStepsSides.scene(player, pos);
        // One without a rule, and a Dump Chest as when the player has set it down.
        BlockPos plain = DevShotStepsChests.base.offset(2, 0, 4);
        Players.level(player).setBlockAndUpdate(plain, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        DevShotStepsChests.CHESTS.put("plain", plain);
        com.wrights.logistics.StorageNets.tag(player, Players.level(player), at("dump chest"), ChestRole.DUMP, null);
        int slot = 9;
        for (var item : List.of(Items.COAL, Items.CHARCOAL, Items.RAW_IRON, Items.RAW_COPPER, Items.IRON_INGOT, Items.GOLD_INGOT, Items.OAK_PLANKS, Items.SAND, Items.DIAMOND_PICKAXE)) {
            player.getInventory().setItem(slot, new ItemStack(item));
            slot += 2;
        }
    }

    /** The rule with that number, which is not its id. */
    private static String rule(int number) {
        var tag = StorageTool.tagAt(at("furnace"));
        return "tag/" + (tag == null || tag.tags().size() < number ? 0 : tag.tags().get(number - 1).id());
    }

    private static void amount(int rule, String item, int count) {
        var tag = StorageTool.tagAt(at("furnace"));
        if (tag != null && tag.tags().size() >= rule) {
            PacketDistributor.sendToServer(new StoragePayloads.SetAmount(GlobalPos.of(Minecraft.getInstance().level.dimension(), at("furnace")), tag.tags().get(rule - 1).id(), false,
                    ResourceLocation.withDefaultNamespace(item), count));
        }
    }

    private static List<Move> page() {
        Minecraft game = Minecraft.getInstance();
        return List.of(
                over("Run machine under the pointer", "role/machine"),
                over("Keep filled under the pointer", "role/request"),
                over("Empty it under the pointer", "role/dump"),
                over("Supply under the pointer", "role/supply"),
                over("Storage under the pointer", "role/storage"),
                tap("the top is chosen", "side/up"),
                tap("rule 1, Keep filled, empty", "role/request"),
                tap("raw iron in it", "bag/13"),
                over("the item under the pointer", "slot/0"),
                tap("New rule", "add"),
                over("a side of rule 1 under the pointer", "side/up"),
                tap("the left side for it", "side/west"),
                tap("rule 2", "role/request"),
                tap("coal in it", "bag/9"),
                tap("New rule again", "add"),
                tap("rule 3, Empty it", "role/dump"),
                tap("for ingots", "bag/17"),
                move("rule 1 again", () -> DevShotWalk.tap(rule(1))),
                move("rule 2 again", () -> DevShotWalk.tap(rule(2))),
                move("rule 3 under the pointer", () -> DevShotWalk.over(rule(3))),
                over("the side of another rule under the pointer", "side/up"),
                over("its own side under the pointer", "side/west"),
                over("New rule under the pointer", "add"),
                over("All sides under the pointer", "side_all"),
                over("Change type under the pointer", "change"),
                tap("Change type", "change"),
                tap("Cancel", "cancel"),
                move("raw copper where it cannot go in", () -> amount(2, "raw_copper", 8)),
                move("and gone again", () -> amount(2, "raw_copper", 0)),
                move("two rules more", () -> {
                    for (ChestRole role : new ChestRole[] {ChestRole.SUPPLY, ChestRole.REQUEST}) {
                        PacketDistributor.sendToServer(StoragePayloads.SideEdit.add(at("furnace"), role, 1 << net.minecraft.core.Direction.EAST.get3DDataValue()));
                    }
                }),
                move("the end of the list", () -> DevShotWalk.roll(60, 60, -5)),
                move("rule 5 of five", () -> DevShotWalk.tap(rule(5))),
                move("rule 2 with something in it", () -> {
                    DevShotWalk.roll(60, 60, 5);
                    DevShotWalk.tap(rule(2));
                }),
                tap("Remove rule", "remove"),
                move("the furnace starts afresh", () -> {
                    PacketDistributor.sendToServer(new StoragePayloads.SetRole(at("furnace"), null));
                }),
                tap("Run machine", "role/machine"),
                tap("it is fed raw iron", "bag/13"),
                over("what goes in under the pointer", "into/feed"),
                over("the fuel under the pointer", "into/fuel"),
                move("an ordinary chest", () -> game.setScreen(TagPage.screen(at("plain")))),
                over("Empty it on a chest under the pointer", "role/dump"),
                move("a storage chest", () -> game.setScreen(TagPage.screen(at("anything")))),
                tap("with a list of its own", "mode/pick"),
                move("a chest that is kept filled", () -> game.setScreen(TagPage.screen(at("request")))),
                move("a Dump Chest", () -> game.setScreen(TagPage.screen(at("dump chest")))),
                move("Storage, with the furnace", () -> StorageTool.openPage(DevShotStepsChests.base.offset(0, 0, 6))),
                move("the end of the chests", () -> DevShotWalk.roll(100, 100, -30)),
                tap("the furnace in Storage", "chest/" + at("furnace").toShortString()),
                move("Logistics", () -> game.setScreen(MainMenu.at("logistics"))),
                move("closed", () -> game.setScreen(null)));
    }

    private static void rule(String chest, StoragePayloads.RuleEdit ask) {
        PacketDistributor.sendToServer(ask);
        WrightsMod.LOGGER.info("QA rules: {} is asked for {}", chest, ask);
    }

    private static GlobalPos where(String chest) {
        return GlobalPos.of(Minecraft.getInstance().level.dimension(), at(chest));
    }

    private static void take(String chest, int part, String... items) {
        for (String item : items) {
            rule(chest, StoragePayloads.RuleEdit.add(where(chest), com.wrights.logistics.ChestFilter.Rule.take(ResourceLocation.withDefaultNamespace(item))).on(part));
        }
    }

    /** The list of each type of rule, with its numbers: what is taken out, what is put in, and what a chest stores. */
    private static List<Move> lists() {
        Minecraft game = Minecraft.getInstance();
        return List.of(
                over("Empty it takes everything. Right away under the pointer", "fetch/now"),
                over("Wait for under the pointer", "fetch/wait"),
                tap("it waits for a stack", "fetch/wait"),
                over("the number under the pointer", "fetch/count/value"),
                tap("the number is being typed", "fetch/count/value"),
                move("two digits so far", () -> DevShotWalk.type("16")),
                move("and Enter", DevShotStepsRules::enter),
                tap("raw iron is picked, and the list is there", "bag/13"),
                tap("and coal", "bag/9"),
                tap("and ingots", "bag/17"),
                tap("and gold", "bag/19"),
                over("a line under the pointer", "slot/1"),
                over("what it waits for under the pointer", "wait/1/value"),
                tap("the second line is picked", "slot/1"),
                tap("right away for it", "pick/now"),
                tap("eight more stay", "leave/1/more"),
                tap("the first line", "slot/0"),
                tap("is never taken", "flip"),
                over("Everything under the pointer", "all"),
                tap("Everything", "all"),
                over("the remembered picks under the pointer", "picks"),
                tap("Never take", "except"),
                tap("and back", "back"),
                tap("My picks again", "picks"),
                move("a long list", () -> take("dump chest", 0, "sand", "dirt", "gravel", "clay_ball", "oak_log", "birch_log", "redstone", "lapis_lazuli")),
                move("its end", () -> DevShotWalk.roll(260, 140, -12)),
                move("long names", () -> take("dump chest", 0, "waxed_weathered_cut_copper_stairs", "light_gray_glazed_terracotta", "polished_blackstone_brick_stairs", "silence_armor_trim_smithing_template", "ender_pearl", "iron_sword")),
                move("and those", () -> DevShotWalk.roll(260, 140, -20)),
                tap("one with a long name is picked", "slot/*"),
                tap("Everything with many picks", "all"),
                move("a chest for Supply", () -> game.setScreen(TagPage.screen(at("supply")))),
                tap("with a pick", "bag/9"),
                move("a chest that is kept filled", () -> game.setScreen(TagPage.screen(at("request")))),
                tap("with one more", "bag/13"),
                over("Keep under the pointer", "keep/0/value"),
                move("a storage chest", () -> game.setScreen(TagPage.screen(at("anything")))),
                tap("with a list of its own", "mode/pick"),
                move("of three", () -> take("anything", 0, "stone", "coal", "sand")),
                tap("the second is picked", "slot/1"),
                move("the furnace runs", () -> {
                    PacketDistributor.sendToServer(new StoragePayloads.SetRole(at("furnace"), ChestRole.MACHINE));
                    game.setScreen(TagPage.screen(at("furnace")));
                }),
                tap("on raw iron", "bag/13"),
                tap("its fuel", "into/fuel"),
                tap("what it makes may wait", "fetch/wait"),
                move("closed", () -> game.setScreen(null)));
    }

    private static void enter() {
        var screen = Minecraft.getInstance().screen;
        if (screen != null) {
            screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
        }
    }

    /** Items found in each place that offers them, those the player has the most of first, and one dragged from JEI onto the list. */
    private static List<Move> find() {
        Minecraft game = Minecraft.getInstance();
        return List.of(
                tap("My picks, with nothing in it", "picks"),
                tap("Search all items", "search"),
                over("the first one under the pointer", "item/*"),
                move("a search for iron", () -> DevShotWalk.type("iron")),
                tap("the first one is picked", "item/*"),
                move("back with it", () -> DevShotWalk.tap("back")),
                tap("Add a group", "groups"),
                tap("the groups of the first item", "item/*"),
                move("the rules again", () -> game.setScreen(TagPage.screen(at("dump chest")))),
                tap("Everything", "all"),
                move("a search in JEI", () -> DevShotStepsTidy.Jei.search("gunpowder")),
                move("an item of JEI is grabbed", () -> {
                    double[] from = DevShotStepsTidy.Jei.find("gunpowder");
                    if (from != null) {
                        DevShotWalk.point(from[0], from[1]);
                        DevShotWalk.button(true);
                    }
                }),
                over("and dragged onto the list", "list"),
                move("let go of there", () -> {
                    DevShotWalk.over("list");
                    DevShotWalk.button(false);
                }),
                move("the list has it", () -> {
                    var tag = StorageTool.tagAt(at("dump chest"));
                    boolean there = tag != null && !tag.tags().getFirst().filter().everything() && tag.tags().getFirst().filter().rules().stream().anyMatch(rule -> rule.id().getPath().equals("gunpowder"));
                    WrightsMod.LOGGER.info("QA walk: {} the list from JEI is {}", there ? "ok" : "FAULT", tag == null ? null : tag.tags().getFirst().filter());
                    DevShotStepsTidy.Jei.search("");
                }),
                move("Storage", () -> StorageTool.openPage(DevShotStepsChests.base.offset(0, 0, 6))),
                tap("a storage chest there", "chest/" + at("metals").toShortString()),
                tap("an item for it", "add"),
                move("a search there", () -> DevShotWalk.type("iron")),
                move("the block picker", () -> BlockPickerScreen.openBlocks(null, List.of(), picked -> { })),
                move("all blocks", () -> game.screen.children().stream().filter(one -> one instanceof WrightsButton button && button.getMessage().getString().startsWith("All"))
                        .findFirst().ifPresent(one -> ((WrightsButton) one).onPress())),
                move("closed", () -> game.setScreen(null)));
    }

    /** The scene with a way to stand on in front of the furnace, sixteen blocks long. */
    private static void road(ServerPlayer player, BlockPos pos) {
        scene(player, pos);
        BlockPos base = DevShotStepsChests.base;
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-5, -1, -14), base.offset(5, 6, -3))) {
            Players.level(player).setBlockAndUpdate(at, (at.getY() < base.getY() ? net.minecraft.world.level.block.Blocks.SMOOTH_STONE : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
        }
    }

    /** The signs over the blocks: a star for everything, else the first item of each rule. The controller is in the hand and Storage mode is off. */
    private static List<Move> signs() {
        return List.of(
                move("a furnace and a Dump Chest without items", () -> {
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.add(at("furnace"), ChestRole.REQUEST, 2));
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.add(at("furnace"), ChestRole.REQUEST, 16));
                    PacketDistributor.sendToServer(StoragePayloads.SideEdit.add(at("furnace"), ChestRole.DUMP, 1));
                    DevShotStepsChests.look(-0.5D, 0.5D, 10.0F);
                }),
                move("with raw iron, coal and everything", () -> {
                    amount(1, "raw_iron", 64);
                    amount(2, "coal", 16);
                }),
                move("ingots only, and a list for the chest", () -> {
                    take("furnace", 3, "iron_ingot", "gold_ingot");
                    take("dump chest", 0, "sand", "diamond", "cobblestone");
                }),
                move("right in front of it", () -> DevShotStepsChests.look(0.5D, 2.0D, 25.0F)),
                move("eight blocks away", () -> DevShotStepsChests.look(0.5D, -4.0D, 7.5F)),
                move("the chest from eight blocks away", () -> DevShotStepsChests.look(-1.5D, -4.0D, 7.5F)),
                move("sixteen blocks away", () -> DevShotStepsChests.look(0.5D, -12.0D, 3.8F)),
                move("the chest from sixteen blocks away", () -> DevShotStepsChests.look(-1.5D, -12.0D, 3.8F)),
                move("the chests further back", () -> DevShotStepsChests.look(0.5D, 4.0D, 10.0F)),
                move("from the side", () -> DevShotStepsChests.look(3.5D, 1.5D, 20.0F)),
                move("a chest looked at from far away", () -> DevShotStepsChests.look(-4.0D, -1.5D, 6.0F)));
    }

    private static void pick(ChestRole role) {
        StorageTool.pick(Arrays.asList(StorageTool.ROLES).indexOf(role));
    }

    private static List<Move> world() {
        Minecraft game = Minecraft.getInstance();
        int[] before = new int[1];
        return List.of(
                move("Keep filled, at the front of a furnace", () -> {
                    DevShotStepsChests.look(0.5D, 2.3D, 16.0F);
                    pick(ChestRole.REQUEST);
                }),
                move("a rule set there", () -> StorageTool.use(StorageTool.aimed(game))),
                move("Keep filled, at its top", () -> DevShotStepsChests.look(0.5D, 2.3D, 35.0F)),
                move("Empty it", () -> pick(ChestRole.DUMP)),
                move("a second rule set", () -> StorageTool.use(StorageTool.aimed(game))),
                move("Run machine", () -> pick(ChestRole.MACHINE)),
                move("Pick rule, the last in the row", () -> pick(null)),
                move("a chest without a rule", () -> {
                    DevShotStepsChests.look(2.5D, 2.3D, 30.0F);
                    pick(ChestRole.STORAGE);
                }),
                move("the plain wheel", () -> {
                    before[0] = game.player.getInventory().selected;
                    DevShotStepsControls.scroll(-1);
                    WrightsMod.LOGGER.info("QA walk: {} the plain wheel on a block goes from place {} to {}, role {}", game.player.getInventory().selected != before[0]
                            && StorageTool.pick().role() == ChestRole.STORAGE ? "ok" : "FAULT", before[0], game.player.getInventory().selected, StorageTool.pick().role());
                }),
                move("back to the controller", () -> DevShotStepsControls.scroll(1)),
                move("Shift and the wheel", () -> {
                    DevShotStepsControls.shiftScroll(1);
                    WrightsMod.LOGGER.info("QA walk: {} Shift and the wheel on a block: place {}, role {}", game.player.getInventory().selected == before[0]
                            && StorageTool.pick().role() == ChestRole.DUMP ? "ok" : "FAULT", game.player.getInventory().selected, StorageTool.pick().role());
                }),
                move("a Dump Chest", () -> DevShotStepsChests.look(-1.5D, 2.3D, 30.0F)),
                move("the sky", () -> DevShotStepsChests.look(0.5D, 2.3D, -70.0F)),
                move("the plain wheel in the air", () -> {
                    DevShotStepsControls.scroll(-1);
                    WrightsMod.LOGGER.info("QA walk: {} the plain wheel in the air goes to place {}, role {}", game.player.getInventory().selected != before[0]
                            && StorageTool.pick().role() == ChestRole.DUMP ? "ok" : "FAULT", game.player.getInventory().selected, StorageTool.pick().role());
                }),
                move("back in the air", () -> DevShotStepsControls.scroll(1)),
                move("Shift and the wheel in the air", () -> {
                    DevShotStepsControls.shiftScroll(-1);
                    WrightsMod.LOGGER.info("QA walk: {} Shift and the wheel in the air: place {}, role {}", game.player.getInventory().selected == before[0]
                            && StorageTool.pick().role() == ChestRole.STORAGE ? "ok" : "FAULT", game.player.getInventory().selected, StorageTool.pick().role());
                }));
    }
}
