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
        player.serverLevel().setBlockAndUpdate(plain, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        DevShotStepsChests.CHESTS.put("plain", plain);
        com.wrights.logistics.StorageNets.tag(player, player.serverLevel(), at("dump chest"), ChestRole.DUMP, null);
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
