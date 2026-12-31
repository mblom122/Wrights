package com.wrights.job;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintActions;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.BlueprintTransforms;
import com.wrights.blueprint.MineLaunch;
import com.wrights.blueprint.OreScan;
import com.wrights.dig.DigMode;
import com.wrights.drone.Wrightports;
import com.wrights.drone.carry.CarryActions;
import com.wrights.energy.PortEnergy;
import com.wrights.item.BlueprintFolders;
import com.wrights.item.BlueprintItem;
import com.wrights.item.BlueprintFolderItem;
import com.wrights.item.BlueprintSlips;
import com.wrights.item.ClipboardExchange;
import com.wrights.item.ModItems;
import com.wrights.logistics.StorageBoards;
import com.wrights.logistics.StorageNets;
import com.wrights.network.BlueprintNetwork;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.CarryPayloads;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Ids;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.BlueprintShelf;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Each message that starts, stops or changes something: it works for a player, and a spectator is told they can only look. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSpectatorAsks {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final String LOOK = "message.wrights.spectator_look";
    private static final int SLOT = 20;

    private WrightsGameTestsSpectatorAsks() {
    }

    /** A guest with all research, a controller, a worn port, and a blueprint two blocks long. */
    private record Desk(GameTestHelper helper, WrightsGameTestsSpectator.Guest guest, Schematic blueprint, UUID folder) {
        ServerPlayer player() {
            return guest.player();
        }

        SchematicLibrary library() {
            return SchematicLibrary.get(player().level().getServer());
        }

        BlockPos at() {
            return helper.absolutePos(AT);
        }

        List<BuildJob> open() {
            return library().jobsFor(player().getUUID()).stream().filter(job -> !job.finished()).toList();
        }

        Schematic stored() {
            return library().schematic(blueprint.id()).orElse(null);
        }

        boolean edited() {
            return !stored().sameRevision(blueprint);
        }

        boolean told(String key) {
            guest.sent().runPendingTasks();
            return guest.sent().outboundMessages().stream().anyMatch(message -> message instanceof ClientboundSystemChatPacket chat
                    && chat.content().getContents() instanceof TranslatableContents text && text.getKey().equals(key));
        }

        boolean send(CustomPacketPayload payload) {
            guest.sent().runPendingTasks();
            guest.sent().outboundMessages().clear();
            guest.send(payload);
            return told(LOOK);
        }
    }

    private static Schematic blueprint(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(AT);
        UUID id = UUID.randomUUID();
        return new Schematic(id, "Look " + id.toString().substring(0, 8), 2, 1, 1, List.of(
                new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false),
                new Schematic.Entry((short) 1, (short) 0, (short) 0, Blocks.DIRT.defaultBlockState(), false)),
                at, at.east(), Ids.of(helper.getLevel().dimension()).toString());
    }

    private static Desk desk(GameTestHelper helper) {
        WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SURVIVAL);
        ServerPlayer player = guest.player();
        WrightsGameTestsCarry.equip(helper, player, 500_000);
        for (ResearchNode node : ResearchNode.values()) {
            ResearchLedger.get(player.level().getServer()).finish(player.getUUID(), node);
        }
        Schematic blueprint = blueprint(helper);
        UUID folder = UUID.randomUUID();
        SchematicLibrary library = SchematicLibrary.get(player.level().getServer());
        library.putSchematic(blueprint);
        library.shelf().createFolder(folder, null, "Look " + folder.toString().substring(0, 8), Map.of());
        return new Desk(helper, guest, blueprint, folder);
    }

    private static Set<UUID> blueprints(SchematicLibrary library) {
        Set<UUID> ids = new HashSet<>();
        library.schematics().forEach(each -> ids.add(each.id()));
        return ids;
    }

    private static Set<UUID> folders(SchematicLibrary library) {
        Set<UUID> ids = new HashSet<>();
        library.shelf().folders().forEach(each -> ids.add(each.id()));
        return ids;
    }

    /** The message is sent once by a spectator and once by a player, after the same preparations as a player. */
    private static void refused(GameTestHelper helper, Consumer<Desk> before, Function<Desk, CustomPacketPayload> message, Predicate<Desk> worked) {
        SchematicLibrary library = SchematicLibrary.get(helper.getLevel().getServer());
        for (GameType mode : List.of(GameType.SPECTATOR, GameType.SURVIVAL)) {
            Set<UUID> blueprints = blueprints(library);
            Set<UUID> folders = folders(library);
            for (int x = 0; x < 4; x++) {
                for (int y = 0; y < 4; y++) {
                    helper.setBlock(AT.offset(x, y, 0), y == 0 ? Blocks.STONE : Blocks.AIR);
                }
            }
            Desk desk = desk(helper);
            try {
                before.accept(desk);
                helper.assertFalse(worked.test(desk), mode + ": it was so before");
                CustomPacketPayload payload = message.apply(desk);
                desk.player().setGameMode(mode);
                boolean told = desk.send(payload);
                boolean may = mode == GameType.SURVIVAL;
                helper.assertTrue(worked.test(desk) == may, mode + (may ? ": it did nothing" : ": it went through"));
                helper.assertTrue(told != may, mode + (may ? ": was told to only look" : ": was not told why"));
            } finally {
                List.copyOf(library.jobsFor(desk.player().getUUID())).forEach(library::removeJob);
                blueprints(library).stream().filter(id -> !blueprints.contains(id)).forEach(library::removeSchematic);
                folders(library).stream().filter(id -> !folders.contains(id)).forEach(id -> library.shelf().deleteFolder(id, Map.of()));
                desk.guest().leave();
            }
        }
        helper.succeed();
    }

    private static void starts(GameTestHelper helper, Consumer<Desk> before, Function<Desk, CustomPacketPayload> message) {
        refused(helper, before, message, desk -> !desk.open().isEmpty());
    }

    private static void edits(GameTestHelper helper, Function<Desk, CustomPacketPayload> message) {
        refused(helper, desk -> { }, message, Desk::edited);
    }

    private static BlueprintPayloads.MineArea dig(Desk desk) {
        return new BlueprintPayloads.MineArea(desk.at(), desk.at().east(2), BlueprintPayloads.MineArea.QUARRY, DigMode.VOID, 0, false);
    }

    private static BlueprintPayloads.PlaceCells cells(Desk desk) {
        return new BlueprintPayloads.PlaceCells(List.of(desk.at().above(), desk.at().above().east()), false, true, 0, 1, "minecraft:stone=1", "", "Place", 0, false, true);
    }

    // Jobs.

    @GameTest(template = "test_empty")
    public static void aSpectatorBuildsNoBlueprint(GameTestHelper helper) {
        starts(helper, desk -> BlueprintActions.beginBuild(desk.player(), desk.blueprint().id()),
                desk -> new BlueprintPayloads.LaunchBuild(desk.blueprint().id(), desk.at().above(), 2, 1, 1, 0, 0, 0, 0, false, false, false, false, true, "",
                        false, false, false, false, false, BlockPos.ZERO, 0, 0, false, 0));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorBuildsNoShape(GameTestHelper helper) {
        starts(helper, desk -> { }, desk -> new BlueprintPayloads.ShapePlace(desk.at().above(), 1, false, false, BlockPos.ZERO, 0, 1, 1, 1, 0, 0, 0, false,
                false, true, true, 0, 1, "minecraft:stone=1", "", false, "", false, 0, false, false));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPlacesNoPath(GameTestHelper helper) {
        starts(helper, desk -> { }, WrightsGameTestsSpectatorAsks::cells);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPlacesNoMirroredBlock(GameTestHelper helper) {
        refused(helper, desk -> desk.player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE, 4)),
                desk -> new BlueprintPayloads.MirrorPlace(desk.at(), Direction.UP.get3DDataValue(), desk.at().getX() + 0.5, desk.at().getY() + 1, desk.at().getZ() + 0.5,
                        false, desk.at(), 0, 0, false, true, false, false, false, false, 1, "", false),
                desk -> helper.getLevel().getBlockState(desk.at().above()).is(Blocks.COBBLESTONE));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorDigsNoMirroredBlock(GameTestHelper helper) {
        starts(helper, desk -> { }, desk -> new BlueprintPayloads.MirrorMine(desk.at(), Block.getId(Blocks.STONE.defaultBlockState()), desk.at().east(),
                Direction.EAST.get3DDataValue(), 0, 1, false, true, false));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorDigsNoArea(GameTestHelper helper) {
        starts(helper, desk -> { }, WrightsGameTestsSpectatorAsks::dig);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorDigsNoStairs(GameTestHelper helper) {
        starts(helper, desk -> {
            for (int y = 1; y < 4; y++) {
                helper.setBlock(AT.offset(1, y, 0), Blocks.STONE);
                helper.setBlock(AT.offset(2, y, 0), Blocks.STONE);
            }
        }, desk -> new BlueprintPayloads.MineStairs(desk.at().above(), 1, 0, 0, 3, 2, true, DigMode.VOID, 0, false));
    }

    private static void scan(Desk desk) {
        desk.helper().setBlock(AT.above().east(2), Blocks.IRON_ORE);
        OreScan.scan(desk.player());
    }

    private static BlueprintPayloads.MineOres ores(Desk desk) {
        return new BlueprintPayloads.MineOres(new long[] {desk.at().above().east(2).asLong()}, false, DigMode.VOID, 0, false);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorSpendsNoEnergyOnAScan(GameTestHelper helper) {
        refused(helper, desk -> desk.helper().setBlock(AT.above().east(2), Blocks.IRON_ORE), desk -> new BlueprintPayloads.ScanOres(),
                desk -> PortEnergy.itemStored(Wrightports.worn(desk.player())) < 500_000);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorDigsNoOres(GameTestHelper helper) {
        starts(helper, WrightsGameTestsSpectatorAsks::scan, WrightsGameTestsSpectatorAsks::ores);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorStopsNoOres(GameTestHelper helper) {
        refused(helper, desk -> {
            scan(desk);
            MineLaunch.ores(desk.player(), ores(desk));
        }, desk -> new BlueprintPayloads.MineOresStop(), desk -> desk.open().isEmpty());
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPausesNoJob(GameTestHelper helper) {
        refused(helper, desk -> MineLaunch.mine(desk.player(), dig(desk)),
                desk -> new BlueprintPayloads.JobControl(desk.open().getFirst().id(), BlueprintPayloads.JobControl.PAUSE), desk -> desk.open().getFirst().paused());
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorRemovesNoJob(GameTestHelper helper) {
        refused(helper, desk -> MineLaunch.mine(desk.player(), dig(desk)),
                desk -> new BlueprintPayloads.JobControl(desk.open().getFirst().id(), BlueprintPayloads.JobControl.REMOVE_ACTIVE), desk -> desk.open().isEmpty());
    }

    // Carry a block. Both were stopped before, with another message.

    @GameTest(template = "test_empty")
    public static void aSpectatorPicksNothingUp(GameTestHelper helper) {
        refused(helper, desk -> helper.setBlock(AT, Blocks.CHEST), desk -> new CarryPayloads.PickUp(desk.at()), desk -> helper.getBlockState(AT).isAir());
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorSetsNothingDown(GameTestHelper helper) {
        refused(helper, desk -> {
            helper.setBlock(AT.above().east(2), Blocks.CHEST);
            helper.assertTrue(CarryActions.pickUp(desk.player(), desk.at().above().east(2)).ok(), "The chest was not picked up");
        }, desk -> new CarryPayloads.Drop(desk.at().east(2), Direction.UP, 0), desk -> helper.getBlockState(AT.above().east(2)).is(Blocks.CHEST));
    }

    // Blueprints.

    @GameTest(template = "test_empty")
    public static void aSpectatorSavesNoBlueprint(GameTestHelper helper) {
        refused(helper, desk -> {
            BlueprintActions.startCapture(desk.player());
            BlueprintActions.pick(desk.player(), desk.at(), BlueprintPayloads.CapturePick.BOX_BEGIN);
            BlueprintActions.pick(desk.player(), desk.at(), BlueprintPayloads.CapturePick.BOX_COMMIT);
        }, desk -> new BlueprintPayloads.CaptureConfirm("Look", false, false, false, false, false, new byte[0]),
                desk -> BlueprintSessions.get(desk.player()).mode() != BlueprintSessions.Mode.CAPTURE);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorSavesNoChanges(GameTestHelper helper) {
        refused(helper, desk -> {
            BlueprintActions.beginBuild(desk.player(), desk.blueprint().id());
            BlueprintActions.transform(desk.player(), desk.blueprint().id(), BlueprintTransforms.Op.ROTATE.ordinal());
        }, desk -> new BlueprintPayloads.SaveSession("", false, false, false, false, false, false, false), Desk::edited);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorSavesNoEdit(GameTestHelper helper) {
        refused(helper, desk -> {
            BlueprintActions.beginEdit(desk.player(), desk.blueprint().id());
            BlueprintActions.transform(desk.player(), desk.blueprint().id(), BlueprintTransforms.Op.ROTATE.ordinal());
        }, desk -> new BlueprintPayloads.FinishEdit(true, true, true, true, true), Desk::edited);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorOpensNoEditor(GameTestHelper helper) {
        refused(helper, desk -> { }, desk -> new BlueprintPayloads.BeginEdit(desk.blueprint().id()), desk -> BlueprintSessions.get(desk.player()).editBaseline() != null);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorEditsNoBlock(GameTestHelper helper) {
        edits(helper, desk -> new BlueprintPayloads.EditCell(desk.blueprint().id(), 0, 0, 0, 0, true));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorEditsNoLayer(GameTestHelper helper) {
        edits(helper, desk -> new BlueprintPayloads.EditLayer(desk.blueprint().id(), BlueprintPayloads.EditLayer.REMOVE, 0, 0, 0));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorMovesNoAnchor(GameTestHelper helper) {
        edits(helper, desk -> new BlueprintPayloads.SetAnchor(desk.blueprint().id(), 1, 0, 0));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorTurnsNoBlueprint(GameTestHelper helper) {
        edits(helper, desk -> new BlueprintPayloads.TransformBlueprint(desk.blueprint().id(), BlueprintTransforms.Op.ROTATE.ordinal()));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorDeletesNoBlueprint(GameTestHelper helper) {
        refused(helper, desk -> { }, desk -> new BlueprintPayloads.DeleteBlueprint(desk.blueprint().id()), desk -> desk.stored() == null);
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorRenamesNoBlueprint(GameTestHelper helper) {
        refused(helper, desk -> { }, desk -> new BlueprintPayloads.RenameBlueprint(desk.blueprint().id(), "New " + desk.blueprint().name()),
                desk -> !desk.stored().name().equals(desk.blueprint().name()));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorDuplicatesNoBlueprint(GameTestHelper helper) {
        UUID copy = UUID.randomUUID();
        refused(helper, desk -> { }, desk -> new BlueprintPayloads.DuplicateBlueprint(desk.blueprint().id(), copy), desk -> desk.library().schematic(copy).isPresent());
    }

    /** With a blueprint that is not there: the shared library is a file of the player's own, outside the test world. */
    @GameTest(template = "test_empty")
    public static void aSpectatorSharesNoBlueprint(GameTestHelper helper) {
        refused(helper, desk -> desk.guest().sent().outboundMessages().clear(), desk -> new BlueprintPayloads.LibraryMove(UUID.randomUUID(), true),
                desk -> desk.told("message.wrights.blueprint_missing"));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorMakesNoFolder(GameTestHelper helper) {
        UUID folder = UUID.randomUUID();
        refused(helper, desk -> { }, desk -> new BlueprintPayloads.ShelfEdit(BlueprintPayloads.ShelfEdit.CREATE, folder, true, net.minecraft.Util.NIL_UUID, 0, "Look new"),
                desk -> desk.library().shelf().folder(folder) != null);
    }

    // Blueprints on paper and from the clipboard.

    @GameTest(template = "test_empty")
    public static void aSpectatorWritesNoBlueprintItem(GameTestHelper helper) {
        refused(helper, desk -> desk.player().getInventory().setItem(SLOT, new ItemStack(ModItems.BLUEPRINT.get())),
                desk -> new BlueprintPayloads.WriteBlueprintItem(SLOT, desk.blueprint().id()),
                desk -> BlueprintItem.hasData(desk.player().getInventory().getItem(SLOT)));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorLoadsNoBlueprintItem(GameTestHelper helper) {
        refused(helper, desk -> {
            desk.player().getInventory().setItem(SLOT, new ItemStack(ModItems.BLUEPRINT.get()));
            BlueprintSlips.write(desk.player(), SLOT, desk.blueprint().id());
            desk.library().removeSchematic(desk.blueprint().id());
        }, desk -> new BlueprintPayloads.LoadBlueprintItem(SLOT, BlueprintSlips.LOAD, ""), WrightsGameTestsSpectatorAsks::named);
    }

    private static boolean named(Desk desk) {
        return desk.library().schematics().stream().anyMatch(each -> each.name().equals(desk.blueprint().name()));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorWritesNoFolderItem(GameTestHelper helper) {
        refused(helper, desk -> desk.player().getInventory().setItem(SLOT, new ItemStack(ModItems.BLUEPRINT_FOLDER.get())),
                desk -> new BlueprintPayloads.WriteFolderItem(SLOT, desk.folder()),
                desk -> BlueprintFolderItem.hasData(desk.player().getInventory().getItem(SLOT)));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorLoadsNoFolderItem(GameTestHelper helper) {
        refused(helper, desk -> {
            desk.player().getInventory().setItem(SLOT, new ItemStack(ModItems.BLUEPRINT_FOLDER.get()));
            BlueprintFolders.write(desk.player(), SLOT, desk.folder());
            desk.library().shelf().deleteFolder(desk.folder(), Map.of());
        }, desk -> new BlueprintPayloads.LoadFolderItem(SLOT, BlueprintSlips.LOAD, ""), desk -> desk.library().shelf().folders().stream()
                .map(BlueprintShelf.Folder::name).anyMatch(("Look " + desk.folder().toString().substring(0, 8))::equals));
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorPastesNoBlueprint(GameTestHelper helper) {
        refused(helper, desk -> desk.library().removeSchematic(desk.blueprint().id()), desk -> {
            CompoundTag clip = new CompoundTag();
            clip.putBoolean("folder", false);
            clip.put("body", desk.blueprint().save());
            return new BlueprintPayloads.ClipboardImport(BlueprintSlips.LOAD, "", ClipboardExchange.encode(clip));
        }, WrightsGameTestsSpectatorAsks::named);
    }

    // What a spectator still may do.

    /** Open a folder, mark a favorite, look at a blueprint, and leave an editor that was open. All of it is their own view. */
    @GameTest(template = "test_empty")
    public static void aSpectatorMayStillLook(GameTestHelper helper) {
        Desk desk = desk(helper);
        ServerPlayer player = desk.player();
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        try {
            UUID id = desk.blueprint().id();
            BlueprintActions.beginEdit(player, id);
            player.setGameMode(GameType.SPECTATOR);
            helper.assertFalse(desk.send(new BlueprintPayloads.FinishEdit(false, true, true, true, true)), "could not leave the editor");
            helper.assertTrue(session.editBaseline() == null && !desk.edited(), "the editor did not close");
            for (CustomPacketPayload payload : List.of(
                    new BlueprintPayloads.ShelfEdit(BlueprintPayloads.ShelfEdit.OPEN, desk.folder(), true, net.minecraft.Util.NIL_UUID, 1, ""),
                    new BlueprintPayloads.ShelfEdit(BlueprintPayloads.ShelfEdit.FAVORITE, id, false, net.minecraft.Util.NIL_UUID, 0, ""),
                    new BlueprintPayloads.JobControl(UUID.randomUUID(), BlueprintPayloads.JobControl.VISIT),
                    new BlueprintPayloads.PreviewBlueprint(id),
                    new BlueprintPayloads.BeginBuild(id))) {
                helper.assertFalse(desk.send(payload), "refused: " + payload);
            }
            helper.assertTrue(desk.library().shelf().favorite(player.getUUID(), id), "the favorite was not kept");
            helper.assertTrue(id.equals(session.buildId()), "the blueprint is not shown");
        } finally {
            desk.library().removeSchematic(desk.blueprint().id());
            desk.library().shelf().deleteFolder(desk.folder(), Map.of());
            desk.guest().leave();
        }
        helper.succeed();
    }

    /** What only shows something, or is the player's own view. A new message belongs here only when it changes nothing for anyone. */
    private static final Set<String> SHOWS = Set.of(
            // Asks for something to show.
            "clipboard_preview", "copy_clipboard", "deploy_ask", "digital_info_request", "library_request", "logistics_ask", "materials_request", "modules_ask", "orders_ask", "ore_map_ask", "owned_ask", "placed_ports_ask",
            "placed_swarm_ask", "port_map_ask", "preview_blueprint", "request_blueprint_items", "request_folder_items", "request_slip_library", "stock_request", "storage_count_ask", "storage_digital_ask", "storage_page_ask",
            "upgrade_ask", "upgrade_away_ask", "wrights_ask",
            // What the player has picked themself, and sees alone. Nothing is copied or built before another message, and that one is refused.
            "begin_build", "capture_cancel", "capture_pick", "capture_update", "controller_click", "copy_back", "port_hold", "resume", "start_capture",
            // Goes to look at a place, in Creative only.
            "placed_visit", "visit_supply", "visit_wright",
            // The player's own settings and lessons.
            "lesson_start", "lessons_seen", "set_pace", "set_port_order",
            // Lets go of the Beam Link the player has picked, which is a click in progress.
            "beam_let_go",
            // Whether the player has their inventory open.
            "tidy_looking");

    /** Refused where the chest is changed, each with a test of its own beside the chest tests. */
    private static final Set<String> CHESTS = Set.of("storage_fuel_edit", "storage_label_set", "storage_page_digital", "storage_page_rename", "storage_page_set",
            "storage_page_toggle", "storage_page_want", "storage_rule_edit", "storage_set_amount", "storage_set_filter", "storage_set_priority", "storage_set_role", "storage_set_want", "storage_side_edit", "storage_sort",
            "storage_taking_edit");

    @GameTest(template = "test_empty")
    public static void aSpectatorChangesNoFuelList(GameTestHelper helper) {
        WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SPECTATOR);
        try {
            var ask = new StoragePayloads.FuelEdit(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(AT)), StoragePayloads.FuelEdit.ADD, java.util.Optional.empty());
            helper.assertTrue(StorageBoards.fuel(guest.player(), ask).outcome() == StorageNets.Outcome.LOOK_ONLY, "A spectator may change the fuel");
            guest.player().setGameMode(GameType.SURVIVAL);
            helper.assertTrue(StorageBoards.fuel(guest.player(), ask).outcome() != StorageNets.Outcome.LOOK_ONLY, "A player may only look");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorChangesNoAmount(GameTestHelper helper) {
        WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SPECTATOR);
        try {
            var ask = new StoragePayloads.SetAmount(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(AT)), 0, false,
                    net.minecraft.resources.ResourceLocation.parse("minecraft:coal"), 5);
            helper.assertTrue(StorageBoards.amount(guest.player(), ask).outcome() == StorageNets.Outcome.LOOK_ONLY, "A spectator may set an amount");
            guest.player().setGameMode(GameType.SURVIVAL);
            helper.assertTrue(StorageBoards.amount(guest.player(), ask).outcome() != StorageNets.Outcome.LOOK_ONLY, "A player may only look");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorChangesNothingAboutWhatIsTakenOut(GameTestHelper helper) {
        WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SPECTATOR);
        try {
            var ask = StoragePayloads.TakingEdit.all(net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(AT)), 0, true);
            helper.assertTrue(StorageBoards.taking(guest.player(), ask).outcome() == StorageNets.Outcome.LOOK_ONLY, "A spectator may choose everything");
            guest.player().setGameMode(GameType.SURVIVAL);
            helper.assertTrue(StorageBoards.taking(guest.player(), ask).outcome() != StorageNets.Outcome.LOOK_ONLY, "A player may only look");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aSpectatorChangesNoTagForASide(GameTestHelper helper) {
        WrightsGameTestsSpectator.Guest guest = WrightsGameTestsSpectator.Guest.join(helper, GameType.SPECTATOR);
        try {
            var ask = StoragePayloads.SideEdit.click(helper.absolutePos(AT), com.wrights.logistics.ChestRole.DUMP, net.minecraft.core.Direction.UP);
            helper.assertTrue(com.wrights.logistics.StorageEdits.side(guest.player(), ask).outcome() == StorageNets.Outcome.LOOK_ONLY, "A spectator may tag a side");
            guest.player().setGameMode(GameType.SURVIVAL);
            helper.assertTrue(com.wrights.logistics.StorageEdits.side(guest.player(), ask).outcome() != StorageNets.Outcome.LOOK_ONLY, "A player may only look");
        } finally {
            guest.leave();
        }
        helper.succeed();
    }

    /** So that a new message cannot be forgotten: it is refused for a spectator, or somebody has put it on a list here. */
    @GameTest(template = "test_empty")
    public static void everyMessageIsRefusedOrOnlyShows(GameTestHelper helper) {
        Set<String> open = new java.util.TreeSet<>(serverbound());
        helper.assertTrue(open.size() > 80, "Only " + open.size() + " messages were found");
        open.removeAll(BlueprintNetwork.refusedForSpectators());
        Set<String> listed = new java.util.TreeSet<>(SHOWS);
        listed.addAll(CHESTS);
        Set<String> gone = new java.util.TreeSet<>(listed);
        gone.removeAll(open);
        open.removeAll(listed);
        helper.assertTrue(open.isEmpty(), "A spectator may send: " + open);
        helper.assertTrue(gone.isEmpty(), "On a list, but refused or not there: " + gone);
        helper.succeed();
    }

    /** Asked of the game itself, not of our own code. */
    private static Set<String> serverbound() {
        try {
            var field = net.neoforged.neoforge.network.registration.NetworkRegistry.class.getDeclaredField("PAYLOAD_REGISTRATIONS");
            field.setAccessible(true);
            Set<String> ids = new HashSet<>();
            Map<?, ?> play = (Map<?, ?>) ((Map<?, ?>) field.get(null)).get(net.minecraft.network.ConnectionProtocol.PLAY);
            for (Object each : play.values()) {
                var message = (net.neoforged.neoforge.network.registration.PayloadRegistration<?>) each;
                if (message.id().getNamespace().equals(WrightsMod.MOD_ID) && message.matchesFlow(net.minecraft.network.protocol.PacketFlow.SERVERBOUND)) {
                    ids.add(message.id().getPath());
                }
            }
            return ids;
        } catch (ReflectiveOperationException e) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("The game keeps its messages another way now: " + e);
        }
    }

    /** The player starts a job and goes into Spectator. The wrights do all of it, as if the player had stayed. */
    private static void goesOn(GameTestHelper helper, Consumer<Desk> start, Predicate<GameTestHelper> done) {
        for (int x = 0; x < 4; x++) {
            helper.setBlock(AT.east(x), Blocks.STONE);
        }
        Desk desk = desk(helper);
        desk.player().getInventory().add(new ItemStack(Items.STONE, 16));
        start.accept(desk);
        if (desk.open().size() != 1) {
            desk.guest().leave();
            helper.fail(desk.open().size() + " jobs started");
        }
        BuildJob job = desk.open().getFirst();
        desk.player().setGameMode(GameType.SPECTATOR);
        // The library is one for all tests, so it is tidied whether the job came through or not.
        helper.onEachTick(() -> {
            if (job.finished() || helper.getTick() == 550) {
                String how = "finished " + job.finished() + ", skipped " + job.skipped() + ", waits " + job.waitKind();
                boolean ok = job.finished() && job.skipped() == 0 && done.test(helper);
                if (desk.player().level().getServer().getPlayerList().getPlayers().contains(desk.player())) {
                    desk.library().removeJob(job);
                    desk.library().removeSchematic(desk.blueprint().id());
                    desk.library().shelf().deleteFolder(desk.folder(), Map.of());
                    desk.guest().leave();
                    helper.assertTrue(ok, how);
                    helper.succeed();
                }
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aDiggingJobGoesOnInSpectator(GameTestHelper helper) {
        goesOn(helper, desk -> desk.guest().send(dig(desk)), test -> test.getBlockState(AT).isAir() && test.getBlockState(AT.east(2)).isAir());
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aPlacingJobGoesOnInSpectator(GameTestHelper helper) {
        goesOn(helper, desk -> desk.guest().send(cells(desk)), test -> test.getBlockState(AT.above()).is(Blocks.STONE) && test.getBlockState(AT.above().east()).is(Blocks.STONE));
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aBlueprintJobGoesOnInSpectator(GameTestHelper helper) {
        goesOn(helper, desk -> {
            desk.player().getInventory().add(new ItemStack(Items.DIRT, 4));
            BlueprintActions.beginBuild(desk.player(), desk.blueprint().id());
            desk.guest().send(new BlueprintPayloads.LaunchBuild(desk.blueprint().id(), desk.at().above(), 2, 1, 1, 0, 0, 0, 0, false, false, false, false, true, "",
                    false, false, false, false, false, BlockPos.ZERO, 0, 0, false, 0));
        }, test -> test.getBlockState(AT.above()).is(Blocks.STONE) && test.getBlockState(AT.above().east()).is(Blocks.DIRT));
    }

    /** Undo asks the same question as building. */
    @GameTest(template = "test_empty")
    public static void anUndoGoesOnInSpectator(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.STONE);
        Desk desk = desk(helper);
        try {
            BuildJob job = BuildJob.paste(desk.player().getUUID(), desk.player().getUUID(), helper.getLevel().dimension(), desk.at(), UUID.randomUUID(), 1);
            desk.player().setGameMode(GameType.SPECTATOR);
            JobManager.removeOne(helper.getLevel(), desk.player(), desk.library(), job, null, desk.at(),
                    new BuildJob.Refund((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false), true);
            helper.assertTrue(helper.getBlockState(AT).isAir(), "the block stayed, skipped " + job.skipped());
        } finally {
            desk.library().removeSchematic(desk.blueprint().id());
            desk.library().shelf().deleteFolder(desk.folder(), Map.of());
            desk.guest().leave();
        }
        helper.succeed();
    }
}
