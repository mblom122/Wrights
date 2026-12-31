package com.wrights.network;

import com.wrights.job.HandSlices;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.Util;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.blueprint.BlueprintActions;
import com.wrights.entity.DroneEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.job.BuildJob;
import com.wrights.job.JobManager;
import com.wrights.platform.Ids;
import com.wrights.schematic.Requirements;
import com.wrights.schematic.Schematic;

public final class BlueprintNetwork {
    private BlueprintNetwork() {
    }

    private static final java.util.Set<String> REFUSED = new java.util.TreeSet<>();

    /** The names of the messages a spectator is refused, also those that only sometimes change something. */
    public static java.util.Set<String> refusedForSpectators() {
        return java.util.Collections.unmodifiableSet(REFUSED);
    }

    /** A message that changes something: the world, a port, its wrights, a blueprint or a job. The game stops a spectator's clicks in a screen, but not these. */
    static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void change(PayloadRegistrar registrar,
            net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type,
            net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, T> codec,
            net.neoforged.neoforge.network.handling.IPayloadHandler<T> handler) {
        change(registrar, type, codec, handler, payload -> true);
    }

    /** The same for a message that only sometimes changes something. */
    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void change(PayloadRegistrar registrar,
            net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type,
            net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, T> codec,
            net.neoforged.neoforge.network.handling.IPayloadHandler<T> handler, java.util.function.Predicate<T> changes) {
        REFUSED.add(type.id().getPath());
        registrar.playToServer(type, codec, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.isSpectator() && changes.test(payload)) {
                com.wrights.util.Messages.actionBar(player, "message.wrights.spectator_look");
                return;
            }
            handler.handle(payload, context);
        });
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        // Raise when a payload's fields change, so a client on another version is refused at login, not mid-game.
        // 2: MaterialsRequest carries the placed spot and supply order.
        // 3: Research is sent by the names of its projects.
        // 4: A tagged chest is sent with its name.
        // 7: A digging job is sent with its way to dig, and each wright on a job with whether it digs.
        // 8: Who does which kind of job.
        // 9: Harvest crystals.
        // 11: Digital storage on the Storage page, and what a tagged chest keeps unused is counted for the removal warning.
        // 12: A copy goes straight on to paste.
        // 13: A port's screen is told how its chest is.
        // 14: A chest on the Storage page is sent with whether the digital storage sees it.
        // 16: The Machine role: a tagged machine is sent with its fuel list, and the list is edited from its settings.
        // 17: The Storage page is sent what waits at the port because no chest took it, and can ask to take it.
        // 19: Scanned ores are sent with their kind, and what the player can tell apart and looks for. The ore map.
        // 20: A player in Spectator is told whether they came from Creative. A job can wait for an owner in Adventure.
        // 21: The lab screen and the sign over a lab are sent the power it holds and whether it stands still without.
        // 22: A player's game is told whether a Beam Link is picked, and can ask to let go of it.
        // 23: The window of a Crystal Grower no longer has a number for the Wrightport beside it.
        // 24: A chest with work waiting is sent with the reason nobody comes.
        // 25: A copy is saved with a name, and a job is sent with the blocks and operations it has used.
        // 26: A wright shows where it is on its way through a portal, and a survey can say that its port is blocked.
        // 27: The label of a Beam Link is sent how many links its network has.
        // 28: The choice of which storage a port uses is sent both ways, with the reason a job waits for that storage.
        // 29: The map of a player's ports, and the switch that lets a port work with others.
        // 30: A harvest has a name, an area from corner to corner and changes while it goes on. Lists of harvests and ore orders.
        // 31: The Storage page is told how many ports share their chests, and a chest can wait for one that is not loaded.
        // 32: Which kinds of job a wright takes.
        // 34: The menu can open the screen of a port the player carries.
        // 35: Storage has a page of its own: chests are sent with their label, counted for the front page, and the digital storage's items come in pages.
        // 36: Routes between chests, what goes on by itself paused and who does it, and a chest that waits because of that.
        // 37: Seven messages that no screen sent any more are gone.
        // 39: Middle-click in Link mode clears the links of a block, and the label of a Beam Link is sent what it sends on; an unsaved copy is saved with a name from the editor; the screen of a port is told of a job that waits for a change of work.
        // 40: A block with sides has a tag for each: sent with the tags near a player, changed by one new message, and named by the changes to rules, fuels and request lines.
        // 41: A port is told which wrights the player can put in, and puts in the one that is picked.
        // 41: What a Beam Link says to Jade has one number more: how many links beam to it.
        // 41: A tag holds an amount for each item, and a route has several blocks at each end, each with its own sides.
        // 41: The Tidy page of the Personal Wrightport: how each place of the inventory is kept, and what tidying did.
        // 42: The Tidy page is told which chests and ports it uses, where each thing went, and why something stays.
        // 42: A research project can have levels: the lab's screen has a queue place and a number for each, and can take one level out of the queue.
        // 43: A wright can go through the portals of two ports, which an older client would draw wrongly.
        // 44: The Tidy page has one switch for tidying and one for filling, and one reason more why something stays.
        // 44: A route or a rule can wait because no side of a block takes the item.
        // 45: A list to pick an item from asks how many of each the player has stored.
        // 45: A rule says how long it waits, whether it takes everything, and what comes first in its list.
        // 45: The Tidy page is told what the wrights carry for the player, and why none goes.
        PayloadRegistrar registrar = event.registrar("45");
        PortPayloads.register(registrar);
        TidyPayloads.register(registrar);
        OwnedPayloads.register(registrar);
        CarryPayloads.register(registrar);
        ControllerClicks.register(registrar);
        BeamPayloads.register(registrar);
        registrar.playToServer(BlueprintPayloads.LibraryRequest.TYPE, BlueprintPayloads.LibraryRequest.STREAM_CODEC, BlueprintNetwork::library);
        change(registrar, BlueprintPayloads.LibraryMove.TYPE, BlueprintPayloads.LibraryMove.STREAM_CODEC, BlueprintNetwork::libraryMove);
        // Which folders are open and what is a favorite is each player's own view.
        change(registrar, BlueprintPayloads.ShelfEdit.TYPE, BlueprintPayloads.ShelfEdit.STREAM_CODEC, BlueprintNetwork::shelf,
                edit -> edit.action() != BlueprintPayloads.ShelfEdit.OPEN && edit.action() != BlueprintPayloads.ShelfEdit.FAVORITE);
        registrar.playToServer(BlueprintPayloads.StartCapture.TYPE, BlueprintPayloads.StartCapture.STREAM_CODEC, BlueprintNetwork::startCapture);
        registrar.playToServer(BlueprintPayloads.CaptureUpdate.TYPE, BlueprintPayloads.CaptureUpdate.STREAM_CODEC, BlueprintNetwork::update);
        registrar.playToServer(BlueprintPayloads.CapturePick.TYPE, BlueprintPayloads.CapturePick.STREAM_CODEC, BlueprintNetwork::pick);
        change(registrar, BlueprintPayloads.CaptureConfirm.TYPE, BlueprintPayloads.CaptureConfirm.STREAM_CODEC, BlueprintNetwork::confirm);
        registrar.playToServer(BlueprintPayloads.CaptureCancel.TYPE, BlueprintPayloads.CaptureCancel.STREAM_CODEC, BlueprintNetwork::cancel);
        change(registrar, BlueprintPayloads.QuickCopy.TYPE, BlueprintPayloads.QuickCopy.STREAM_CODEC, BlueprintNetwork::quickCopy);
        registrar.playToServer(BlueprintPayloads.CopyBack.TYPE, BlueprintPayloads.CopyBack.STREAM_CODEC, BlueprintNetwork::copyBack);
        registrar.playToClient(BlueprintPayloads.CopyHeld.TYPE, BlueprintPayloads.CopyHeld.STREAM_CODEC, BlueprintNetwork::clientCopyHeld);
        registrar.playToServer(BlueprintPayloads.Resume.TYPE, BlueprintPayloads.Resume.STREAM_CODEC, BlueprintNetwork::resume);
        change(registrar, BlueprintPayloads.DeleteBlueprint.TYPE, BlueprintPayloads.DeleteBlueprint.STREAM_CODEC, BlueprintNetwork::delete);
        change(registrar, BlueprintPayloads.RenameBlueprint.TYPE, BlueprintPayloads.RenameBlueprint.STREAM_CODEC, BlueprintNetwork::rename);
        change(registrar, BlueprintPayloads.DuplicateBlueprint.TYPE, BlueprintPayloads.DuplicateBlueprint.STREAM_CODEC, BlueprintNetwork::duplicate);
        registrar.playToServer(BlueprintPayloads.PreviewBlueprint.TYPE, BlueprintPayloads.PreviewBlueprint.STREAM_CODEC, BlueprintNetwork::previewBlueprint);
        registrar.playToServer(BlueprintPayloads.MaterialsRequest.TYPE, BlueprintPayloads.MaterialsRequest.STREAM_CODEC, BlueprintNetwork::materialsRequest);
        change(registrar, BlueprintPayloads.BeginEdit.TYPE, BlueprintPayloads.BeginEdit.STREAM_CODEC, BlueprintNetwork::edit);
        change(registrar, BlueprintPayloads.FinishEdit.TYPE, BlueprintPayloads.FinishEdit.STREAM_CODEC, BlueprintNetwork::finishEdit, BlueprintPayloads.FinishEdit::keep);
        registrar.playToServer(BlueprintPayloads.BeginBuild.TYPE, BlueprintPayloads.BeginBuild.STREAM_CODEC, BlueprintNetwork::build);
        change(registrar, BlueprintPayloads.LaunchBuild.TYPE, BlueprintPayloads.LaunchBuild.STREAM_CODEC, BlueprintNetwork::launch);
        change(registrar, BlueprintPayloads.MirrorPlace.TYPE, BlueprintPayloads.MirrorPlace.STREAM_CODEC, BlueprintNetwork::mirrorPlace);
        change(registrar, BlueprintPayloads.MirrorMine.TYPE, BlueprintPayloads.MirrorMine.STREAM_CODEC, BlueprintNetwork::mirrorMine);
        change(registrar, BlueprintPayloads.MineArea.TYPE, BlueprintPayloads.MineArea.STREAM_CODEC, BlueprintNetwork::mineArea);
        change(registrar, BlueprintPayloads.HarvestArea.TYPE, BlueprintPayloads.HarvestArea.STREAM_CODEC, BlueprintNetwork::harvestArea);
        change(registrar, RoutinePayloads.HarvestName.TYPE, RoutinePayloads.HarvestName.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.job.HarvestJobs.rename((ServerPlayer) context.player(), payload.job(), payload.name())));
        change(registrar, RoutinePayloads.HarvestMove.TYPE, RoutinePayloads.HarvestMove.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.job.HarvestJobs.move((ServerPlayer) context.player(), payload.job(), payload.one(), payload.other())));
        change(registrar, RoutinePayloads.HarvestDig.TYPE, RoutinePayloads.HarvestDig.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.job.HarvestJobs.dig((ServerPlayer) context.player(), payload.job(), payload.mode())));
        change(registrar, RoutinePayloads.HarvestCrew.TYPE, RoutinePayloads.HarvestCrew.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.job.HarvestJobs.crew((ServerPlayer) context.player(), payload.job(), payload.wrights())));
        change(registrar, RoutinePayloads.JobsControl.TYPE, RoutinePayloads.JobsControl.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.job.HarvestJobs.control((ServerPlayer) context.player(), payload.jobs(), payload.action())));
        registrar.playToServer(RoutinePayloads.OrdersAsk.TYPE, RoutinePayloads.OrdersAsk.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.orders((ServerPlayer) context.player())));
        change(registrar, RoutinePayloads.OrdersControl.TYPE, RoutinePayloads.OrdersControl.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.control((ServerPlayer) context.player(), payload)));
        change(registrar, BlueprintPayloads.MineStairs.TYPE, BlueprintPayloads.MineStairs.STREAM_CODEC, BlueprintNetwork::mineStairs);
        change(registrar, BlueprintPayloads.ScanOres.TYPE, BlueprintPayloads.ScanOres.STREAM_CODEC, BlueprintNetwork::scanOres);
        change(registrar, OrePayloads.Pick.TYPE, OrePayloads.Pick.STREAM_CODEC, BlueprintNetwork::orePick);
        registrar.playToServer(OrePayloads.MapAsk.TYPE, OrePayloads.MapAsk.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.ask((ServerPlayer) context.player(), payload)));
        change(registrar, OrePayloads.MapSurvey.TYPE, OrePayloads.MapSurvey.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.survey((ServerPlayer) context.player(), payload)));
        change(registrar, OrePayloads.MapMine.TYPE, OrePayloads.MapMine.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.mine((ServerPlayer) context.player(), payload)));
        change(registrar, OrePayloads.MapOrder.TYPE, OrePayloads.MapOrder.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.order((ServerPlayer) context.player(), payload)));
        change(registrar, OrePayloads.MapAdd.TYPE, OrePayloads.MapAdd.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.ore.OreBoard.add((ServerPlayer) context.player(), payload)));
        change(registrar, BlueprintPayloads.MineOres.TYPE, BlueprintPayloads.MineOres.STREAM_CODEC, BlueprintNetwork::mineOres);
        change(registrar, BlueprintPayloads.MineOresStop.TYPE, BlueprintPayloads.MineOresStop.STREAM_CODEC, BlueprintNetwork::mineOresStop);
        change(registrar, BlueprintPayloads.ShapePlace.TYPE, BlueprintPayloads.ShapePlace.STREAM_CODEC, BlueprintNetwork::shapePlace);
        change(registrar, BlueprintPayloads.PlaceCells.TYPE, BlueprintPayloads.PlaceCells.STREAM_CODEC, BlueprintNetwork::placeCells);
        change(registrar, BlueprintPayloads.SaveSession.TYPE, BlueprintPayloads.SaveSession.STREAM_CODEC, BlueprintNetwork::saveSession);
        change(registrar, BlueprintPayloads.JobControl.TYPE, BlueprintPayloads.JobControl.STREAM_CODEC, BlueprintNetwork::control,
                ask -> ask.action() != BlueprintPayloads.JobControl.VISIT);
        registrar.playToServer(BlueprintPayloads.SetPace.TYPE, BlueprintPayloads.SetPace.STREAM_CODEC, BlueprintNetwork::pace);
        registrar.playToServer(LearnPayloads.LessonStart.TYPE, LearnPayloads.LessonStart.STREAM_CODEC, BlueprintNetwork::lessonStart);
        registrar.playToServer(LearnPayloads.LessonsSeen.TYPE, LearnPayloads.LessonsSeen.STREAM_CODEC, BlueprintNetwork::lessonsSeen);
        registrar.playToClient(LearnPayloads.LessonSync.TYPE, LearnPayloads.LessonSync.STREAM_CODEC, BlueprintNetwork::clientLessons);
        change(registrar, CrewPayloads.SetCrew.TYPE, CrewPayloads.SetCrew.STREAM_CODEC, BlueprintNetwork::setCrew);
        change(registrar, CrewPayloads.Stay.TYPE, CrewPayloads.Stay.STREAM_CODEC, BlueprintNetwork::stay);
        change(registrar, CrewPayloads.Work.TYPE, CrewPayloads.Work.STREAM_CODEC, BlueprintNetwork::work);
        change(registrar, CrewPayloads.NextCrew.TYPE, CrewPayloads.NextCrew.STREAM_CODEC, BlueprintNetwork::nextCrew);
        change(registrar, CrewPayloads.SetJobCrew.TYPE, CrewPayloads.SetJobCrew.STREAM_CODEC, BlueprintNetwork::setJobCrew);
        registrar.playToClient(CrewPayloads.CrewSync.TYPE, CrewPayloads.CrewSync.STREAM_CODEC, BlueprintNetwork::clientCrews);
        registrar.playToClient(CrewPayloads.JobCrews.TYPE, CrewPayloads.JobCrews.STREAM_CODEC, BlueprintNetwork::clientJobCrews);
        registrar.playToServer(BlueprintPayloads.SetPortOrder.TYPE, BlueprintPayloads.SetPortOrder.STREAM_CODEC, BlueprintNetwork::portOrder);
        change(registrar, BlueprintPayloads.SetAssign.TYPE, BlueprintPayloads.SetAssign.STREAM_CODEC, BlueprintNetwork::assign);
        registrar.playToServer(BlueprintPayloads.DeployAsk.TYPE, BlueprintPayloads.DeployAsk.STREAM_CODEC, BlueprintNetwork::deployAsk);
        change(registrar, BlueprintPayloads.SetJobDrones.TYPE, BlueprintPayloads.SetJobDrones.STREAM_CODEC, BlueprintNetwork::jobDrones);
        change(registrar, BlueprintPayloads.SetJobQuota.TYPE, BlueprintPayloads.SetJobQuota.STREAM_CODEC, BlueprintNetwork::jobQuota);
        change(registrar, BlueprintPayloads.MoveDrone.TYPE, BlueprintPayloads.MoveDrone.STREAM_CODEC, BlueprintNetwork::moveDrone);
        registrar.playToServer(BlueprintPayloads.VisitWright.TYPE, BlueprintPayloads.VisitWright.STREAM_CODEC, BlueprintNetwork::visitWright);
        change(registrar, BlueprintPayloads.HangarBatch.TYPE, BlueprintPayloads.HangarBatch.STREAM_CODEC, BlueprintNetwork::hangarBatch);
        change(registrar, BlueprintPayloads.PortBatch.TYPE, BlueprintPayloads.PortBatch.STREAM_CODEC, BlueprintNetwork::portBatch);
        registrar.playToServer(BlueprintPayloads.PortHold.TYPE, BlueprintPayloads.PortHold.STREAM_CODEC, BlueprintNetwork::portHold);
        change(registrar, BlueprintPayloads.PortItemClick.TYPE, BlueprintPayloads.PortItemClick.STREAM_CODEC, BlueprintNetwork::portItemClick);
        registrar.playToServer(BlueprintPayloads.PlacedPortsAsk.TYPE, BlueprintPayloads.PlacedPortsAsk.STREAM_CODEC, BlueprintNetwork::placedPortsAsk);
        registrar.playToServer(UpgradePayloads.Ask.TYPE, UpgradePayloads.Ask.STREAM_CODEC, BlueprintNetwork::upgradeAsk);
        change(registrar, UpgradePayloads.WrightModuleFetch.TYPE, UpgradePayloads.WrightModuleFetch.STREAM_CODEC, BlueprintNetwork::wrightModuleFetch);
        registrar.playToServer(UpgradePayloads.ModulesAsk.TYPE, UpgradePayloads.ModulesAsk.STREAM_CODEC, BlueprintNetwork::modulesAsk);
        registrar.playToServer(UpgradePayloads.WrightsAsk.TYPE, UpgradePayloads.WrightsAsk.STREAM_CODEC, BlueprintNetwork::wrightsAsk);
        change(registrar, UpgradePayloads.WrightPut.TYPE, UpgradePayloads.WrightPut.STREAM_CODEC, BlueprintNetwork::wrightPut);
        registrar.playToServer(UpgradePayloads.AwayAsk.TYPE, UpgradePayloads.AwayAsk.STREAM_CODEC, BlueprintNetwork::awayAsk);
        change(registrar, UpgradePayloads.RecallAsk.TYPE, UpgradePayloads.RecallAsk.STREAM_CODEC, BlueprintNetwork::recallAsk);
        change(registrar, UpgradePayloads.WrightAct.TYPE, UpgradePayloads.WrightAct.STREAM_CODEC, BlueprintNetwork::wrightAct);
        change(registrar, UpgradePayloads.WrightModulePut.TYPE, UpgradePayloads.WrightModulePut.STREAM_CODEC, BlueprintNetwork::wrightModulePut);
        change(registrar, UpgradePayloads.WrightModuleTake.TYPE, UpgradePayloads.WrightModuleTake.STREAM_CODEC, BlueprintNetwork::wrightModuleTake);
        change(registrar, UpgradePayloads.WrightName.TYPE, UpgradePayloads.WrightName.STREAM_CODEC, BlueprintNetwork::wrightName);
        change(registrar, UpgradePayloads.WrightsTake.TYPE, UpgradePayloads.WrightsTake.STREAM_CODEC, BlueprintNetwork::wrightsTake);
        registrar.playToServer(StoragePayloads.SetRole.TYPE, StoragePayloads.SetRole.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageEdits.setRole((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.SideEdit.TYPE, StoragePayloads.SideEdit.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageEdits.side((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.SetFilter.TYPE, StoragePayloads.SetFilter.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageEdits.setFilter((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.SetWant.TYPE, StoragePayloads.SetWant.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageEdits.setWant((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.SetPriority.TYPE, StoragePayloads.SetPriority.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageEdits.setPriority((ServerPlayer) context.player(), payload)));
        registrar.playToServer(BlueprintPayloads.PlacedSwarmAsk.TYPE, BlueprintPayloads.PlacedSwarmAsk.STREAM_CODEC, BlueprintNetwork::placedSwarmAsk);
        registrar.playToServer(BlueprintPayloads.PlacedVisit.TYPE, BlueprintPayloads.PlacedVisit.STREAM_CODEC, BlueprintNetwork::placedVisit);
        change(registrar, BlueprintPayloads.RenameWrightport.TYPE, BlueprintPayloads.RenameWrightport.STREAM_CODEC, BlueprintNetwork::renameWrightport);
        change(registrar, BlueprintPayloads.BindSupply.TYPE, BlueprintPayloads.BindSupply.STREAM_CODEC, BlueprintNetwork::bindSupply);
        registrar.playToServer(BlueprintPayloads.VisitSupply.TYPE, BlueprintPayloads.VisitSupply.STREAM_CODEC, BlueprintNetwork::visitSupply);
        change(registrar, BlueprintPayloads.BindPortChest.TYPE, BlueprintPayloads.BindPortChest.STREAM_CODEC, BlueprintNetwork::bindPortChest);
        change(registrar, PortStorePayloads.Pick.TYPE, PortStorePayloads.Pick.STREAM_CODEC, BlueprintNetwork::pickPortStore);
        change(registrar, BlueprintPayloads.BindDigital.TYPE, BlueprintPayloads.BindDigital.STREAM_CODEC, BlueprintNetwork::bindDigital);
        registrar.playToServer(BlueprintPayloads.DigitalInfoRequest.TYPE, BlueprintPayloads.DigitalInfoRequest.STREAM_CODEC, BlueprintNetwork::digitalInfo);
        change(registrar, BlueprintPayloads.SetAnchor.TYPE, BlueprintPayloads.SetAnchor.STREAM_CODEC, BlueprintNetwork::anchor);
        change(registrar, BlueprintPayloads.EditCell.TYPE, BlueprintPayloads.EditCell.STREAM_CODEC, BlueprintNetwork::editCell);
        change(registrar, BlueprintPayloads.EditLayer.TYPE, BlueprintPayloads.EditLayer.STREAM_CODEC, BlueprintNetwork::editLayer);
        change(registrar, BlueprintPayloads.TransformBlueprint.TYPE, BlueprintPayloads.TransformBlueprint.STREAM_CODEC, BlueprintNetwork::transform);
        registrar.playToServer(BlueprintPayloads.RequestBlueprintItems.TYPE, BlueprintPayloads.RequestBlueprintItems.STREAM_CODEC, BlueprintNetwork::requestBlueprintItems);
        registrar.playToServer(BlueprintPayloads.RequestSlipLibrary.TYPE, BlueprintPayloads.RequestSlipLibrary.STREAM_CODEC, BlueprintNetwork::requestSlipLibrary);
        change(registrar, BlueprintPayloads.WriteBlueprintItem.TYPE, BlueprintPayloads.WriteBlueprintItem.STREAM_CODEC, BlueprintNetwork::writeBlueprintItem);
        change(registrar, BlueprintPayloads.LoadBlueprintItem.TYPE, BlueprintPayloads.LoadBlueprintItem.STREAM_CODEC, BlueprintNetwork::loadBlueprintItem);
        registrar.playToServer(BlueprintPayloads.RequestFolderItems.TYPE, BlueprintPayloads.RequestFolderItems.STREAM_CODEC, BlueprintNetwork::requestFolderItems);
        change(registrar, BlueprintPayloads.WriteFolderItem.TYPE, BlueprintPayloads.WriteFolderItem.STREAM_CODEC, BlueprintNetwork::writeFolderItem);
        change(registrar, BlueprintPayloads.LoadFolderItem.TYPE, BlueprintPayloads.LoadFolderItem.STREAM_CODEC, BlueprintNetwork::loadFolderItem);
        registrar.playToServer(BlueprintPayloads.CopyClipboard.TYPE, BlueprintPayloads.CopyClipboard.STREAM_CODEC, BlueprintNetwork::copyClipboard);
        registrar.playToServer(BlueprintPayloads.ClipboardPreview.TYPE, BlueprintPayloads.ClipboardPreview.STREAM_CODEC, BlueprintNetwork::previewClipboard);
        change(registrar, BlueprintPayloads.ClipboardImport.TYPE, BlueprintPayloads.ClipboardImport.STREAM_CODEC, BlueprintNetwork::importClipboard);

        registrar.playToClient(BlueprintPayloads.LibrarySync.TYPE, BlueprintPayloads.LibrarySync.STREAM_CODEC, BlueprintNetwork::clientLibrary);
        registrar.playToClient(BlueprintPayloads.CaptureSync.TYPE, BlueprintPayloads.CaptureSync.STREAM_CODEC, BlueprintNetwork::clientCapture);
        registrar.playToClient(BlueprintPayloads.Preview.TYPE, BlueprintPayloads.Preview.STREAM_CODEC, BlueprintNetwork::clientPreview);
        registrar.playToServer(BlueprintPayloads.StockRequest.TYPE, BlueprintPayloads.StockRequest.STREAM_CODEC, BlueprintNetwork::stockRequest);
        registrar.playToClient(BlueprintPayloads.Stock.TYPE, BlueprintPayloads.Stock.STREAM_CODEC, BlueprintNetwork::clientStock);
        registrar.playToClient(BlueprintPayloads.Materials.TYPE, BlueprintPayloads.Materials.STREAM_CODEC, BlueprintNetwork::clientMaterials);
        registrar.playToClient(BlueprintPayloads.CaptureFinished.TYPE, BlueprintPayloads.CaptureFinished.STREAM_CODEC, BlueprintNetwork::clientFinished);
        registrar.playToClient(BlueprintPayloads.JobHologram.TYPE, BlueprintPayloads.JobHologram.STREAM_CODEC, BlueprintNetwork::clientJobHologram);
        registrar.playToClient(BlueprintPayloads.JobGhostDrop.TYPE, BlueprintPayloads.JobGhostDrop.STREAM_CODEC, BlueprintNetwork::clientJobGhostDrop);
        registrar.playToClient(RoutinePayloads.HarvestZones.TYPE, RoutinePayloads.HarvestZones.STREAM_CODEC, BlueprintNetwork::clientHarvestZones);
        registrar.playToServer(LogisticsPayloads.Ask.TYPE, LogisticsPayloads.Ask.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.LogisticsBoard.ask((ServerPlayer) context.player(), payload.port())));
        change(registrar, LogisticsPayloads.KindSet.TYPE, LogisticsPayloads.KindSet.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            com.wrights.logistics.LogisticsBoard.kind((ServerPlayer) context.player(), payload);
            com.wrights.logistics.LogisticsBoard.ask((ServerPlayer) context.player(), java.util.Optional.of(payload.port()));
        }));
        change(registrar, LogisticsPayloads.RouteSet.TYPE, LogisticsPayloads.RouteSet.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> {
            com.wrights.logistics.LogisticsBoard.save((ServerPlayer) context.player(), payload.route());
            com.wrights.logistics.LogisticsBoard.ask((ServerPlayer) context.player(), java.util.Optional.of(payload.route().home()));
        }));
        change(registrar, LogisticsPayloads.RoutesControl.TYPE, LogisticsPayloads.RoutesControl.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.LogisticsBoard.control((ServerPlayer) context.player(), payload)));
        registrar.playToClient(LogisticsPayloads.View.TYPE, LogisticsPayloads.View.STREAM_CODEC, BlueprintNetwork::clientLogistics);
        registrar.playToClient(RoutinePayloads.OrdersView.TYPE, RoutinePayloads.OrdersView.STREAM_CODEC, BlueprintNetwork::clientOrders);
        registrar.playToClient(OrePayloads.MapView.TYPE, OrePayloads.MapView.STREAM_CODEC, BlueprintNetwork::clientOreMap);
        registrar.playToClient(OrePayloads.Sight.TYPE, OrePayloads.Sight.STREAM_CODEC, BlueprintNetwork::clientOreSight);
        registrar.playToClient(BlueprintPayloads.OreMarks.TYPE, BlueprintPayloads.OreMarks.STREAM_CODEC, BlueprintNetwork::clientOreMarks);
        registrar.playToClient(BlueprintPayloads.ResearchSync.TYPE, BlueprintPayloads.ResearchSync.STREAM_CODEC, BlueprintNetwork::clientResearch);
        registrar.playToClient(BlueprintPayloads.EarlierCreative.TYPE, BlueprintPayloads.EarlierCreative.STREAM_CODEC, BlueprintNetwork::clientEarlierCreative);
        registrar.playToClient(BlueprintPayloads.CreditSync.TYPE, BlueprintPayloads.CreditSync.STREAM_CODEC, BlueprintNetwork::clientCredits);
        registrar.playToClient(BlueprintPayloads.JobSync.TYPE, BlueprintPayloads.JobSync.STREAM_CODEC, BlueprintNetwork::clientJobs);
        registrar.playToClient(BlueprintPayloads.WrightSpots.TYPE, BlueprintPayloads.WrightSpots.STREAM_CODEC, BlueprintNetwork::clientWrightSpots);
        registrar.playToClient(BlueprintPayloads.PlacedPorts.TYPE, BlueprintPayloads.PlacedPorts.STREAM_CODEC, BlueprintNetwork::clientPlacedPorts);
        registrar.playToClient(BlueprintPayloads.PortGlow.TYPE, BlueprintPayloads.PortGlow.STREAM_CODEC, BlueprintNetwork::clientPortGlow);
        registrar.playToClient(UpgradePayloads.Answer.TYPE, UpgradePayloads.Answer.STREAM_CODEC, BlueprintNetwork::clientUpgradeAnswer);
        registrar.playToClient(UpgradePayloads.ModulesAnswer.TYPE, UpgradePayloads.ModulesAnswer.STREAM_CODEC, BlueprintNetwork::clientModulesAnswer);
        registrar.playToClient(UpgradePayloads.WrightsAnswer.TYPE, UpgradePayloads.WrightsAnswer.STREAM_CODEC, BlueprintNetwork::clientWrightsAnswer);
        registrar.playToClient(UpgradePayloads.AwayAnswer.TYPE, UpgradePayloads.AwayAnswer.STREAM_CODEC, BlueprintNetwork::clientAwayAnswer);
        registrar.playToClient(StoragePayloads.Tags.TYPE, StoragePayloads.Tags.STREAM_CODEC, BlueprintNetwork::clientStorageTags);
        registrar.playToClient(StoragePayloads.Waits.TYPE, StoragePayloads.Waits.STREAM_CODEC, BlueprintNetwork::clientStorageWaits);
        registrar.playToClient(StoragePayloads.Plates.TYPE, StoragePayloads.Plates.STREAM_CODEC, BlueprintNetwork::clientStoragePlates);
        registrar.playToClient(StoragePayloads.OpenLabel.TYPE, StoragePayloads.OpenLabel.STREAM_CODEC, BlueprintNetwork::clientOpenLabel);
        registrar.playToServer(StoragePayloads.LabelSet.TYPE, StoragePayloads.LabelSet.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.label((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.RuleEdit.TYPE, StoragePayloads.RuleEdit.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.rule((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.FuelEdit.TYPE, StoragePayloads.FuelEdit.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.fuel((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.SetAmount.TYPE, StoragePayloads.SetAmount.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.amount((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.TakingEdit.TYPE, StoragePayloads.TakingEdit.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.taking((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.SortAsk.TYPE, StoragePayloads.SortAsk.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.sort((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.PageAsk.TYPE, StoragePayloads.PageAsk.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.ask((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.PageRename.TYPE, StoragePayloads.PageRename.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.rename((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.PageSet.TYPE, StoragePayloads.PageSet.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.set((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.PageToggle.TYPE, StoragePayloads.PageToggle.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.toggle((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.PageWant.TYPE, StoragePayloads.PageWant.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.want((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.PageDigital.TYPE, StoragePayloads.PageDigital.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.digital((ServerPlayer) context.player(), payload)));
        change(registrar, StoragePayloads.PageHeld.TYPE, StoragePayloads.PageHeld.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.takeHeld((ServerPlayer) context.player(), payload)));
        registrar.playToServer(StoragePayloads.CountAsk.TYPE, StoragePayloads.CountAsk.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.StorageBoards.askCounts((ServerPlayer) context.player())));
        registrar.playToServer(StoragePayloads.DigitalAsk.TYPE, StoragePayloads.DigitalAsk.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.wrights.logistics.DigitalItems.ask((ServerPlayer) context.player(), payload)));
        registrar.playToClient(StoragePayloads.CountView.TYPE, StoragePayloads.CountView.STREAM_CODEC, BlueprintNetwork::clientStorageCounts);
        registrar.playToClient(StoragePayloads.DigitalView.TYPE, StoragePayloads.DigitalView.STREAM_CODEC, BlueprintNetwork::clientStorageDigital);
        registrar.playToClient(StoragePayloads.PageView.TYPE, StoragePayloads.PageView.STREAM_CODEC, BlueprintNetwork::clientStoragePage);
        registrar.playToClient(BlueprintPayloads.PlacedSwarm.TYPE, BlueprintPayloads.PlacedSwarm.STREAM_CODEC, BlueprintNetwork::clientPlacedSwarm);
        registrar.playToClient(BlueprintPayloads.DeployPool.TYPE, BlueprintPayloads.DeployPool.STREAM_CODEC, BlueprintNetwork::clientDeployPool);
        registrar.playToClient(BlueprintPayloads.SupplySync.TYPE, BlueprintPayloads.SupplySync.STREAM_CODEC, BlueprintNetwork::clientSupply);
        registrar.playToClient(GrowerPriceSync.TYPE, GrowerPriceSync.STREAM_CODEC, (payload, context) -> context.enqueueWork(() -> com.wrights.block.GrowerPrice.hear(payload.perTick())));
        registrar.playToClient(PortChestSync.TYPE, PortChestSync.STREAM_CODEC, BlueprintNetwork::clientPortChest);
        registrar.playToClient(PortHintSync.TYPE, PortHintSync.STREAM_CODEC, BlueprintNetwork::clientPortHint);
        registrar.playToClient(PortStorePayloads.Sync.TYPE, PortStorePayloads.Sync.STREAM_CODEC, BlueprintNetwork::clientPortStore);
        registrar.playToClient(PortEnergySync.TYPE, PortEnergySync.STREAM_CODEC, BlueprintNetwork::clientPortEnergy);
        registrar.playToClient(BlueprintPayloads.DigitalSync.TYPE, BlueprintPayloads.DigitalSync.STREAM_CODEC, BlueprintNetwork::clientDigital);
        registrar.playToClient(BlueprintPayloads.DigitalInfoSync.TYPE, BlueprintPayloads.DigitalInfoSync.STREAM_CODEC, BlueprintNetwork::clientDigitalInfo);
        registrar.playToClient(BlueprintPayloads.DigitalUse.TYPE, BlueprintPayloads.DigitalUse.STREAM_CODEC, BlueprintNetwork::clientDigitalUse);
        registrar.playToClient(BlueprintPayloads.Notice.TYPE, BlueprintPayloads.Notice.STREAM_CODEC, BlueprintNetwork::clientNotice);
        registrar.playToClient(BlueprintPayloads.UndoPrompt.TYPE, BlueprintPayloads.UndoPrompt.STREAM_CODEC, BlueprintNetwork::clientUndoPrompt);
        registrar.playToClient(BlueprintPayloads.JobDone.TYPE, BlueprintPayloads.JobDone.STREAM_CODEC, BlueprintNetwork::clientJobDone);
        registrar.playToClient(BlueprintPayloads.HistorySync.TYPE, BlueprintPayloads.HistorySync.STREAM_CODEC, BlueprintNetwork::clientHistory);
        registrar.playToClient(BlueprintPayloads.DockToast.TYPE, BlueprintPayloads.DockToast.STREAM_CODEC, BlueprintNetwork::clientDockToast);
        registrar.playToClient(BlueprintPayloads.BlueprintItemList.TYPE, BlueprintPayloads.BlueprintItemList.STREAM_CODEC, BlueprintNetwork::clientBlueprintItems);
        registrar.playToClient(BlueprintPayloads.FolderItemList.TYPE, BlueprintPayloads.FolderItemList.STREAM_CODEC, BlueprintNetwork::clientFolderItems);
        registrar.playToClient(BlueprintPayloads.ClipboardOffer.TYPE, BlueprintPayloads.ClipboardOffer.STREAM_CODEC, BlueprintNetwork::clientClipboardOffer);
        registrar.playToClient(BlueprintPayloads.ClipboardView.TYPE, BlueprintPayloads.ClipboardView.STREAM_CODEC, BlueprintNetwork::clientClipboardView);
    }

    public static void syncHistory(ServerPlayer player, java.util.List<com.wrights.job.JobEventLog.Event> events) {
        if (player == null) {
            return;
        }
        java.util.List<BlueprintPayloads.HistoryLine> lines = new java.util.ArrayList<>();
        if (events != null) {
            for (com.wrights.job.JobEventLog.Event event : events) {
                lines.add(new BlueprintPayloads.HistoryLine(
                        event.kind(),
                        event.jobName(),
                        event.detail(),
                        event.location(),
                        event.gameTime(),
                        event.sizeX(),
                        event.sizeY(),
                        event.sizeZ(),
                        event.blocks(),
                        event.elapsedSeconds()));
            }
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.HistorySync(lines));
    }

    private static void clientHistory(BlueprintPayloads.HistorySync payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyHistory(payload));
    }

    public static void syncLibrary(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.LibrarySync(
                BlueprintActions.summaries(player),
                BlueprintActions.busy(player),
                BlueprintActions.folders(player),
                BlueprintActions.openFolders(player),
                BlueprintSessions.get(player).libraryGlobal()));
    }

    public static void syncCapture(ServerPlayer player) {
        BlueprintSessions.BlueprintSession session = BlueprintSessions.get(player);
        boolean hasA = session.cornerA() != null;
        boolean hasB = session.cornerB() != null;
        boolean hasEdit = session.editingId() != null;
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.CaptureSync(
                session.mode().ordinal(),
                session.generation(),
                session.seq(),
                hasA,
                hasA ? session.cornerA() : net.minecraft.core.BlockPos.ZERO,
                hasB,
                hasB ? session.cornerB() : net.minecraft.core.BlockPos.ZERO,
                session.name(),
                hasEdit,
                hasEdit ? session.editingId() : Util.NIL_UUID));
    }

    public static void preview(ServerPlayer player, Schematic schematic, boolean forBuild, boolean openEditor) {
        PacketDistributor.sendToPlayer(player, BlueprintActions.previewOf(schematic, forBuild, openEditor));
    }

    public static void materials(ServerPlayer player, java.util.UUID id, boolean shortage, java.util.List<Requirements.Cost> costs) {
        java.util.List<BlueprintPayloads.MaterialLine> lines = new java.util.ArrayList<>(costs.size());
        for (Requirements.Cost cost : costs) {
            lines.add(new BlueprintPayloads.MaterialLine(cost.itemId(), cost.count(), cost.player(), cost.supply(), cost.digital()));
        }
        boolean supply = com.wrights.blueprint.BlueprintSessions.get(player).supplyPos() != null;
        boolean digital = com.wrights.storage.ItemSource.linkOf(player).bound();
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.Materials(id, shortage, supply, digital, lines));
    }

    public static void finished(ServerPlayer player, UUID id, boolean saved, boolean stay) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.CaptureFinished(id, saved, stay));
    }

    private static void library(BlueprintPayloads.LibraryRequest payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            BlueprintActions.requestLibrary(player, payload.global());
            BlueprintNetwork.syncJobs(player);
        });
    }

    private static void libraryMove(BlueprintPayloads.LibraryMove payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.moveLibrary(player, payload.id(), payload.toGlobal()));
    }

    private static void shelf(BlueprintPayloads.ShelfEdit payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.shelf(player, payload));
    }

    private static void startCapture(BlueprintPayloads.StartCapture payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.startCapture(player));
    }

    private static void pick(BlueprintPayloads.CapturePick payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.pick(player, payload.pos(), payload.action()));
    }

    private static void update(BlueprintPayloads.CaptureUpdate payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.updateCapture(
                player,
                payload.generation(),
                payload.seq(),
                payload.hasA(),
                payload.cornerA(),
                payload.hasB(),
                payload.cornerB(),
                payload.name()));
    }

    private static void quickCopy(BlueprintPayloads.QuickCopy payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.quickCopy(
                player, payload.fluids(), payload.nbtBlocks(), payload.nbtSettings(), payload.nbtAll(), payload.keepBox()));
    }

    private static void copyBack(BlueprintPayloads.CopyBack payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.copyBack(player));
    }

    public static void copyHeld(ServerPlayer player, com.wrights.blueprint.BlueprintSessions.Copy copy) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.CopyHeld(copy.schematic().id(), copy.saved()));
    }

    private static void confirm(BlueprintPayloads.CaptureConfirm payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.confirm(
                player,
                payload.name(),
                payload.fluids(),
                payload.nbtBlocks(),
                payload.nbtSettings(),
                payload.nbtAll(),
                payload.buildAfter(),
                payload.turns()));
    }

    private static void cancel(BlueprintPayloads.CaptureCancel payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.cancel(player));
    }

    private static void resume(BlueprintPayloads.Resume payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.resume(player, payload.mode(), payload.buildId()));
    }

    private static void delete(BlueprintPayloads.DeleteBlueprint payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.delete(player, payload.id()));
    }

    private static void rename(BlueprintPayloads.RenameBlueprint payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.rename(player, payload.id(), payload.name()));
    }

    private static void duplicate(BlueprintPayloads.DuplicateBlueprint payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.duplicate(player, payload.id(), payload.copyId()));
    }

    private static void previewBlueprint(BlueprintPayloads.PreviewBlueprint payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.previewBlueprint(player, payload.id()));
    }

    private static void stockRequest(BlueprintPayloads.StockRequest payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> PacketDistributor.sendToPlayer(player, stock(player, payload)));
    }

    /** What the wrights that would take a job where the player stands can fetch, counted as for a real job. */
    public static BlueprintPayloads.Stock stock(ServerPlayer player, BlueprintPayloads.StockRequest payload) {
        List<Requirements.Cost> asked = payload.items().stream().distinct().limit(BlueprintPayloads.StockRequest.MOST).map(item -> new Requirements.Cost(item, 0)).toList();
        com.wrights.blueprint.BlueprintSessions.BlueprintSession session = com.wrights.blueprint.BlueprintSessions.get(player);
        return new BlueprintPayloads.Stock(Requirements.stocked(player, asked, session.supplyPos(), session.supplyDimension(), player.blockPosition(), player.blockPosition(),
                com.wrights.blueprint.ShapeSupply.parse(payload.supplyOrder())).stream()
                .map(cost -> new BlueprintPayloads.StockLine(cost.itemId(), (long) cost.player() + cost.supply() + cost.digital())).toList());
    }

    private static void clientStock(BlueprintPayloads.Stock payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.client.MenuStock.received(payload));
    }

    private static void materialsRequest(BlueprintPayloads.MaterialsRequest payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.sendMaterials(
                player,
                payload.id(),
                payload.clipX(),
                payload.clipY(),
                payload.clipZ(),
                payload.placeFluids(),
                payload.placeNbt(),
                payload.placeSettings(),
                payload.placeAll(),
                payload.site() ? payload.anchor() : null,
                payload.pivotX(),
                payload.pivotY(),
                payload.pivotZ(),
                payload.supplyOrder()));
    }

    private static void edit(BlueprintPayloads.BeginEdit payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.beginEdit(player, payload.id()));
    }

    private static void finishEdit(BlueprintPayloads.FinishEdit payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.finishEdit(player, payload.keep(), payload.placeFluids(), payload.placeNbt(), payload.placeSettings(), payload.placeAll()));
    }

    private static void build(BlueprintPayloads.BeginBuild payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.beginBuild(player, payload.id()));
    }

    private static void mirrorPlace(BlueprintPayloads.MirrorPlace payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.MirrorLaunch.placeHeld(player, payload));
    }

    private static void mirrorMine(BlueprintPayloads.MirrorMine payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.MirrorLaunch.mine(player, payload));
    }

    private static void mineArea(BlueprintPayloads.MineArea payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.MineLaunch.mine(player, payload));
    }

    private static void harvestArea(BlueprintPayloads.HarvestArea payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.job.HarvestJobs.start(player, payload));
    }

    private static void scanOres(BlueprintPayloads.ScanOres payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.OreScan.scan(player));
    }

    private static void mineStairs(BlueprintPayloads.MineStairs payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.MineLaunch.stairs(player, payload));
    }

    private static void orePick(OrePayloads.Pick payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            if (payload.kind().isEmpty()) {
                com.wrights.ore.OreSight.pickAll(player);
            } else {
                com.wrights.ore.OreSight.pick(player, payload.kind());
            }
        });
    }

    private static void mineOres(BlueprintPayloads.MineOres payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.MineLaunch.ores(player, payload));
    }

    private static void mineOresStop(BlueprintPayloads.MineOresStop payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.MineLaunch.stopOres(player));
    }

    private static void shapePlace(BlueprintPayloads.ShapePlace payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.ShapeLaunch.place(player, payload));
    }

    private static void placeCells(BlueprintPayloads.PlaceCells payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.blueprint.ShapeLaunch.placeCells(player, payload));
    }

    private static void launch(BlueprintPayloads.LaunchBuild payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.launch(
                player,
                payload.id(),
                payload.origin(),
                payload.sizeX(),
                payload.sizeY(),
                payload.sizeZ(),
                payload.pivotX(),
                payload.pivotY(),
                payload.pivotZ(),
                payload.drones(),
                payload.placeFluids(),
                payload.voidBlocks(),
                payload.voidFluids(),
                payload.voidNbt(),
                payload.force(),
                payload.supplyOrder(),
                payload.queue(),
                payload.placeNbt(),
                payload.placeSettings(),
                payload.placeAll(),
                payload.mirror(),
                payload.mirrorAnchor(),
                payload.mirrorFace(),
                payload.mirrorPattern(),
                payload.mirrorShapes(),
                payload.mirrorAxes()));
    }

    private static void editCell(BlueprintPayloads.EditCell payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.editCell(player, payload.id(), payload.x(), payload.y(), payload.z(), payload.stateId(), payload.remove()));
    }

    private static void editLayer(BlueprintPayloads.EditLayer payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.editLayer(player, payload.id(), payload.operation(), payload.from(), payload.to(), payload.axis()));
    }

    private static void anchor(BlueprintPayloads.SetAnchor payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.setAnchor(player, payload.id(), payload.x(), payload.y(), payload.z()));
    }

    private static void transform(BlueprintPayloads.TransformBlueprint payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.transform(player, payload.id(), payload.operation()));
    }

    private static void saveSession(BlueprintPayloads.SaveSession payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintActions.saveSession(player, payload.name(), payload.placeFluids(), payload.voidBlocks(), payload.voidFluids(), payload.voidNbt(), payload.placeNbt(), payload.placeSettings(), payload.placeAll()));
    }

    private static void control(BlueprintPayloads.JobControl payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> JobManager.control(player, payload.id(), payload.action()));
    }

    private static void setCrew(CrewPayloads.SetCrew payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.crew.CrewBook.get(player.level().getServer()).choose(player.getUUID(), payload.job(), payload.choice());
            com.wrights.crew.CrewBook.sync(player);
            syncJobs(player);
        });
    }

    private static void stay(CrewPayloads.Stay payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            if (!payload.stays() || com.wrights.drone.WrightHomes.findUnit(player, payload.wright()) != null) {
                com.wrights.crew.CrewBook.get(player.level().getServer()).stay(player.getUUID(), payload.wright(), payload.stays());
            }
            com.wrights.crew.CrewBook.sync(player);
        });
    }

    private static void work(CrewPayloads.Work payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.job.CrewRoster.setWork(player, payload.wright(), payload.kinds());
            if (player.containerMenu instanceof com.wrights.menu.WrightportMenu menu) {
                menu.lookAgain();
            }
            com.wrights.crew.CrewBook.sync(player);
            syncJobs(player);
        });
    }

    private static void nextCrew(CrewPayloads.NextCrew payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.crew.CrewBook.get(player.level().getServer()).answer(player, payload.job(), payload.choice()));
    }

    private static void setJobCrew(CrewPayloads.SetJobCrew payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.job.CrewRoster.setJobChoice(player, payload.job(), payload.choice()));
    }

    private static void clientCrews(CrewPayloads.CrewSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.CrewState.accept(payload));
    }

    private static void clientJobCrews(CrewPayloads.JobCrews payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.CrewState.accept(payload));
    }

    private static void lessonStart(LearnPayloads.LessonStart payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.learn.Lessons.start(player, com.wrights.learn.Lesson.at(payload.lesson())));
    }

    private static void lessonsSeen(LearnPayloads.LessonsSeen payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.learn.Lessons.see(player));
    }

    private static void clientLessons(LearnPayloads.LessonSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.LearnState.accept(payload));
    }

    private static void portOrder(BlueprintPayloads.SetPortOrder payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> BlueprintSessions.get(player).setPortPlayerFirst(payload.playerFirst()));
    }

    private static void pace(BlueprintPayloads.SetPace payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            if (player.getAbilities().instabuild && !player.isSpectator()) {
                BlueprintSessions.get(player).setInstantJobs(payload.instant());
            } else {
                BlueprintSessions.get(player).setInstantJobs(false);
            }
        });
    }

    private static void jobDrones(BlueprintPayloads.SetJobDrones payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.job.CrewRoster.setJobDrones(player, payload.id(), payload.unit(), payload.add()));
    }

    private static void jobQuota(BlueprintPayloads.SetJobQuota payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.job.CrewRoster.setJobQuota(player, payload.id(), payload.quota()));
    }

    private static void moveDrone(BlueprintPayloads.MoveDrone payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.job.CrewRoster.moveDrone(player, payload.unit(), payload.job()));
    }

    private static void visitWright(BlueprintPayloads.VisitWright payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.job.WrightFlights.visitWright(player, payload.unit()));
    }

    private static void assign(BlueprintPayloads.SetAssign payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.drone.Swarm swarm = com.wrights.drone.Wrightports.swarm(player);
            com.wrights.drone.Wrightports.replaceWorn(player, swarm.withAssign(payload.count()));
        });
    }

    private static void deployAsk(BlueprintPayloads.DeployAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DeployPool(
                com.wrights.job.CrewRoster.freeWrightCount(player),
                com.wrights.job.CrewRoster.storedWrightCount(player))));
    }

    private static void clientDeployPool(BlueprintPayloads.DeployPool payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyPool(payload.free(), payload.stored()));
    }

    private static void hangarBatch(BlueprintPayloads.HangarBatch payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            if (player.containerMenu instanceof com.wrights.menu.WrightportMenu menu && menu.pos().equals(payload.pos())) {
                com.wrights.drone.WrightportOps.batch(player, menu, payload.action(), payload.value(), payload.units());
            }
        });
    }

    private static void portBatch(BlueprintPayloads.PortBatch payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.HangarOps.batchPort(player, payload.kind(), payload.index(), payload.action(), payload.value(), payload.units()));
    }

    private static void portItemClick(BlueprintPayloads.PortItemClick payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.item.PortItems.click(
                player, payload.kind(), payload.index(), payload.slot(), payload.button(), payload.shift()));
    }

    private static void portHold(BlueprintPayloads.PortHold payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            if (!payload.active()) {
                com.wrights.drone.ManageLock.clear(player);
                return;
            }
            net.minecraft.world.item.ItemStack stack = com.wrights.drone.WrightportPlaces.stack(player, payload.kind(), payload.index());
            if (!(stack.getItem() instanceof com.wrights.item.PersonalWrightportItem)) {
                com.wrights.drone.ManageLock.clear(player);
                return;
            }
            com.wrights.drone.ManageLock.hold(player, payload.kind(), payload.index());
        });
    }

    private static void placedPortsAsk(BlueprintPayloads.PlacedPortsAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.PlacedPortManage.sync(player));
    }

    private static void upgradeAsk(UpgradePayloads.Ask payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> PacketDistributor.sendToPlayer(player,
                new UpgradePayloads.Answer(payload.unit(), com.wrights.drone.AssemblyTransfers.check(player, payload.parts()))));
    }

    private static void awayAsk(UpgradePayloads.AwayAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> sendAway(player, payload.home()));
    }

    private static void recallAsk(UpgradePayloads.RecallAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.drone.AssemblyTransfers.recallAndTell(player, payload.home().of(player.getUUID()), payload.id());
            sendAway(player, payload.home());
        });
    }

    private static void wrightAct(UpgradePayloads.WrightAct payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.WrightActions.act(player, payload.home().of(player.getUUID()), payload.wright(), payload.action()));
    }

    private static void wrightModulePut(UpgradePayloads.WrightModulePut payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.drone.WrightActions.putModule(player, payload.home().of(player.getUUID()), payload.wright(), payload.slot(), payload.from());
            sendModules(player, payload.home());
        });
    }

    private static void wrightModuleTake(UpgradePayloads.WrightModuleTake payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.drone.WrightActions.takeModule(player, payload.home().of(player.getUUID()), payload.wright(), payload.slot());
            sendModules(player, payload.home());
        });
    }

    private static void wrightName(UpgradePayloads.WrightName payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.WrightActions.rename(player, payload.home().of(player.getUUID()), payload.wright(), payload.name()));
    }

    private static void wrightsTake(UpgradePayloads.WrightsTake payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.WrightActions.takeMarked(player, payload.home().of(player.getUUID()), payload.wrights()));
    }

    private static void wrightModuleFetch(UpgradePayloads.WrightModuleFetch payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.drone.ModuleStore.put(player, payload.home().of(player.getUUID()), payload.wright(), payload.slot(), payload.one());
            sendModules(player, payload.home());
        });
    }

    private static void modulesAsk(UpgradePayloads.ModulesAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> sendModules(player, payload.home()));
    }

    private static void sendModules(ServerPlayer player, com.wrights.drone.CraftDeliveries.Hangar home) {
        PacketDistributor.sendToPlayer(player, new UpgradePayloads.ModulesAnswer(home, com.wrights.drone.ModuleStore.find(player, home.of(player.getUUID()))));
    }

    private static void clientModulesAnswer(UpgradePayloads.ModulesAnswer payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.ModuleHave.accept(payload.home(), payload.found()));
    }

    private static void wrightsAsk(UpgradePayloads.WrightsAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> sendWrights(player, payload.home()));
    }

    private static void wrightPut(UpgradePayloads.WrightPut payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            com.wrights.drone.WrightStore.put(player, payload.home().of(player.getUUID()), payload.one());
            sendWrights(player, payload.home());
        });
    }

    private static void sendWrights(ServerPlayer player, com.wrights.drone.CraftDeliveries.Hangar home) {
        var own = home.of(player.getUUID());
        PacketDistributor.sendToPlayer(player, new UpgradePayloads.WrightsAnswer(home, com.wrights.drone.WrightStore.find(player, own),
                com.wrights.drone.WrightStore.left(player, own), com.wrights.WrightsConfig.maxWrightsOwned()));
    }

    private static void clientWrightsAnswer(UpgradePayloads.WrightsAnswer payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightHave.accept(payload));
    }

    private static void sendAway(ServerPlayer player, com.wrights.drone.CraftDeliveries.Hangar home) {
        PacketDistributor.sendToPlayer(player,
                new UpgradePayloads.AwayAnswer(home, com.wrights.drone.AssemblyTransfers.away(player, home.of(player.getUUID()))));
    }

    private static void clientAwayAnswer(UpgradePayloads.AwayAnswer payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.AwayWrights.accept(payload.home(), payload.list()));
    }

    private static void clientUpgradeAnswer(UpgradePayloads.Answer payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.UpgradeNeeds.accept(payload.unit(), payload.check()));
    }

    private static void placedSwarmAsk(BlueprintPayloads.PlacedSwarmAsk payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.PlacedPortManage.swarm(player, payload.dimension(), payload.pos()));
    }

    private static void placedVisit(BlueprintPayloads.PlacedVisit payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.PlacedPortManage.visit(player, payload.dimension(), payload.pos()));
    }

    private static void renameWrightport(BlueprintPayloads.RenameWrightport payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.drone.PlacedPortManage.rename(player, payload.dimension(), payload.pos(), payload.name()));
    }

    private static void clientPortGlow(BlueprintPayloads.PortGlow payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.glowPort(payload.dimension(), payload.pos(), payload.line(), payload.anchor()));
    }

    private static void clientPlacedPorts(BlueprintPayloads.PlacedPorts payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyPlacedPorts(payload.ports()));
    }

    private static void clientPlacedSwarm(BlueprintPayloads.PlacedSwarm payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyPlacedSwarm(payload.dimension(), payload.pos(), payload.missing(), payload.swarm()));
    }

    private static void bindSupply(BlueprintPayloads.BindSupply payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> JobManager.bindSupply(player, payload.pos(), payload.clear()));
    }

    private static void visitSupply(BlueprintPayloads.VisitSupply payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> JobManager.visitSupply(player));
    }

    private static void bindPortChest(BlueprintPayloads.BindPortChest payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> JobManager.bindPortChest(player, payload.port(), payload.chest(), payload.clear()));
    }

    private static void pickPortStore(PortStorePayloads.Pick payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> {
            if (!com.wrights.logistics.StorageNets.tickStorage(player, payload.port(), payload.place(), payload.on())) {
                com.wrights.util.Messages.actionBar(player, "message.wrights.port_chest_owner");
            } else if (player.containerMenu instanceof com.wrights.menu.WrightportMenu menu) {
                menu.lookAgain();
            }
        });
    }

    private static void bindDigital(BlueprintPayloads.BindDigital payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> com.wrights.storage.DigitalBinder.bind(player, payload.pos(), payload.clear()));
    }

    private static void digitalInfo(BlueprintPayloads.DigitalInfoRequest payload, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        context.enqueueWork(() -> syncDigitalInfo(player));
    }

    private static void clientLibrary(BlueprintPayloads.LibrarySync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyLibrary(payload));
    }

    private static void clientCapture(BlueprintPayloads.CaptureSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyCapture(payload));
    }

    private static void clientMaterials(BlueprintPayloads.Materials payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.MaterialsScreen.show(payload));
    }

    private static void clientPreview(BlueprintPayloads.Preview payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyPreview(payload));
    }

    private static void clientCopyHeld(BlueprintPayloads.CopyHeld payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyCopyHeld(payload));
    }

    private static void clientFinished(BlueprintPayloads.CaptureFinished payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyFinished(payload));
    }

    private static void clientJobHologram(BlueprintPayloads.JobHologram payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyJobHologram(payload));
    }

    private static void clientResearch(BlueprintPayloads.ResearchSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.research.Research.acceptClient(payload.mask(), payload.age()));
    }

    private static void clientEarlierCreative(BlueprintPayloads.EarlierCreative payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.util.EarlierMode.acceptClient(payload.creative()));
    }

    private static void clientCredits(BlueprintPayloads.CreditSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.job.JobCredits.acceptClient(payload.amount(), payload.pool()));
    }

    private static void clientOreSight(OrePayloads.Sight payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.OreMap.sight(payload));
    }

    private static void clientHarvestZones(RoutinePayloads.HarvestZones payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.HarvestList.accept(payload));
    }

    private static void clientLogistics(LogisticsPayloads.View payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.LogisticsPage.hear(payload));
    }

    private static void clientOrders(RoutinePayloads.OrdersView payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.OreOrdersPage.hear(payload));
    }

    private static void clientOreMap(OrePayloads.MapView payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.OreMap.view(payload));
    }

    private static void clientOreMarks(BlueprintPayloads.OreMarks payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.OreMap.apply(payload));
    }

    private static void clientJobGhostDrop(BlueprintPayloads.JobGhostDrop payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.dropJobGhost(payload.jobId(), payload.x(), payload.y(), payload.z()));
    }

    private static void clientJobs(BlueprintPayloads.JobSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyJobs(payload));
    }

    private static void clientWrightSpots(BlueprintPayloads.WrightSpots payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyWrightSpots(payload));
    }

    private static void clientStorageCounts(StoragePayloads.CountView payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.StorageTool.hearCounts(payload.counts()));
    }

    private static void clientStorageDigital(StoragePayloads.DigitalView payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.StorageTool.hearDigital(payload));
    }

    private static void clientStoragePage(StoragePayloads.PageView payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.StorageTool.hearPage(payload));
    }

    private static void clientStoragePlates(StoragePayloads.Plates payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.ChestPlateRenderer.hear(payload.plates()));
    }

    private static void clientOpenLabel(StoragePayloads.OpenLabel payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.ChestLabelOverlay.hear(payload));
    }

    private static void clientStorageWaits(StoragePayloads.Waits payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.StorageTool.hearWaits(payload.waits()));
    }

    private static void clientStorageTags(StoragePayloads.Tags payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.StorageTool.hear(payload.tags()));
    }

    private static void clientPortStore(PortStorePayloads.Sync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.hearPortStore(payload));
    }

    private static void clientPortHint(PortHintSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.hearPortHint(payload));
    }

    private static void clientPortChest(PortChestSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.hearPortChest(payload));
    }

    private static void clientPortEnergy(PortEnergySync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> {
            if (net.minecraft.client.Minecraft.getInstance().screen instanceof com.wrights.client.WrightportScreen screen) {
                screen.acceptEnergy(payload.pos(), payload.stored(), payload.capacity());
            }
        });
    }

    private static void clientSupply(BlueprintPayloads.SupplySync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applySupply(payload));
    }

    private static void clientDigital(BlueprintPayloads.DigitalSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyDigital(payload));
    }

    private static void clientDigitalInfo(BlueprintPayloads.DigitalInfoSync payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.applyDigitalInfo(payload));
    }

    private static void clientNotice(BlueprintPayloads.Notice payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> {
            if (payload.center()) {
                com.wrights.client.WrightsClientState.showCenterTip(payload.text());
            } else {
                com.wrights.client.WrightsClientState.showNotice(payload.text(), payload.color());
            }
        });
    }

    private static void clientDigitalUse(BlueprintPayloads.DigitalUse payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.showDigitalUse(payload.lines()));
    }

    private static void clientJobDone(BlueprintPayloads.JobDone payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.showJobDone(payload.header(), payload.name(), payload.detail(), payload.seconds()));
    }

    private static void clientDockToast(BlueprintPayloads.DockToast payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.showDockToast(payload));
    }

    public static void dockToast(ServerPlayer player, int docked, BlockPos dock, String port, int digital, BlockPos storage, int dropped, BlockPos ground) {
        if (player == null) {
            return;
        }
        BlockPos dockAt = dock == null ? BlockPos.ZERO : dock;
        BlockPos storedAt = storage == null ? BlockPos.ZERO : storage;
        BlockPos droppedAt = ground == null ? BlockPos.ZERO : ground;
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DockToast(
                docked, dockAt.getX(), dockAt.getY(), dockAt.getZ(), port == null ? "" : port,
                digital, storedAt.getX(), storedAt.getY(), storedAt.getZ(),
                dropped, droppedAt.getX(), droppedAt.getY(), droppedAt.getZ()));
    }

    private static void clientUndoPrompt(BlueprintPayloads.UndoPrompt payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.WrightsClientState.openUndoPrompt(payload));
    }

    public static void sendBlueprintItems(ServerPlayer player, java.util.List<BlueprintPayloads.BlueprintItemLine> lines) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.BlueprintItemList(lines));
    }

    private static void requestBlueprintItems(BlueprintPayloads.RequestBlueprintItems payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.BlueprintSlips.sendList((ServerPlayer) context.player()));
    }

    private static void requestSlipLibrary(BlueprintPayloads.RequestSlipLibrary payload, IPayloadContext context) {
        context.enqueueWork(() -> syncLibrary((ServerPlayer) context.player()));
    }

    private static void writeBlueprintItem(BlueprintPayloads.WriteBlueprintItem payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.BlueprintSlips.write((ServerPlayer) context.player(), payload.slot(), payload.schematicId()));
    }

    private static void loadBlueprintItem(BlueprintPayloads.LoadBlueprintItem payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.BlueprintSlips.load((ServerPlayer) context.player(), payload.slot(), payload.mode(), payload.name()));
    }

    public static void sendClipboard(ServerPlayer player, byte[] data, BlueprintPayloads.ClipboardStatus status) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.ClipboardOffer(data, status));
    }

    public static void sendClipboardStatus(ServerPlayer player, BlueprintPayloads.ClipboardStatus status) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.ClipboardView(status));
    }

    private static void copyClipboard(BlueprintPayloads.CopyClipboard payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.ClipboardExchange.copy((ServerPlayer) context.player(), payload.id(), payload.folder()));
    }

    private static void previewClipboard(BlueprintPayloads.ClipboardPreview payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.ClipboardExchange.preview((ServerPlayer) context.player(), payload.data()));
    }

    private static void importClipboard(BlueprintPayloads.ClipboardImport payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.ClipboardExchange.importClip((ServerPlayer) context.player(), payload.data(), payload.mode(), payload.name()));
    }

    private static void clientClipboardOffer(BlueprintPayloads.ClipboardOffer payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> {
            com.wrights.client.BlueprintClipboard.store(payload.data());
            if (net.minecraft.client.Minecraft.getInstance().screen instanceof com.wrights.client.ImportExportScreen screen) {
                // Copy only writes the clipboard — import preview waits for Paste from clipboard.
                screen.copied(payload.status());
            }
        });
    }

    private static void clientClipboardView(BlueprintPayloads.ClipboardView payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> {
            if (net.minecraft.client.Minecraft.getInstance().screen instanceof com.wrights.client.ImportExportScreen screen) {
                screen.apply(payload.status());
            }
        });
    }

    public static void sendFolderItems(ServerPlayer player, java.util.List<BlueprintPayloads.FolderItemLine> lines) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.FolderItemList(lines));
    }

    private static void requestFolderItems(BlueprintPayloads.RequestFolderItems payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.BlueprintFolders.sendList((ServerPlayer) context.player()));
    }

    private static void writeFolderItem(BlueprintPayloads.WriteFolderItem payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.BlueprintFolders.write((ServerPlayer) context.player(), payload.slot(), payload.folderId()));
    }

    private static void loadFolderItem(BlueprintPayloads.LoadFolderItem payload, IPayloadContext context) {
        context.enqueueWork(() -> com.wrights.item.BlueprintFolders.load((ServerPlayer) context.player(), payload.slot(), payload.mode(), payload.name()));
    }

    private static void clientFolderItems(BlueprintPayloads.FolderItemList payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.BlueprintSlipScreens.applyFolders(payload.lines()));
    }

    private static void clientBlueprintItems(BlueprintPayloads.BlueprintItemList payload, IPayloadContext context) {
        if (FMLEnvironment.dist != Dist.CLIENT) {
            return;
        }
        context.enqueueWork(() -> com.wrights.client.BlueprintSlipScreens.applyItems(payload.lines()));
    }

    /** What a player's game was told last about their jobs. */
    private static final class Told {
        @org.jetbrains.annotations.Nullable
        private BlueprintPayloads.JobSync jobs;
        @org.jetbrains.annotations.Nullable
        private CrewPayloads.JobCrews crews;
        @org.jetbrains.annotations.Nullable
        private RoutinePayloads.HarvestZones zones;
        private int tick;
    }

    /** Gone with the player: one who joins again or comes back from the dead is a new one, and is told everything. */
    private static final java.util.Map<ServerPlayer, Told> TOLD = new java.util.WeakHashMap<>();
    /** While this is set the list of that player is asked for and not sent. */
    @org.jetbrains.annotations.Nullable
    private static ServerPlayer holding;
    /** The list is sent this often also when it is the same. */
    private static final int REPEAT_TICKS = 100;

    /** Does something with many of the player's jobs, and sends the new list once instead of for each. */
    public static void syncOnce(ServerPlayer player, Runnable work) {
        if (holding == player) {
            work.run();
            return;
        }
        holding = player;
        try {
            work.run();
        } finally {
            holding = null;
            syncJobs(player);
        }
    }

    public static void syncJobs(ServerPlayer player) {
        syncJobs(player, true);
    }

    /** @param always false for the list that goes out by itself: it is left out when it says what the last one said */
    public static void syncJobs(ServerPlayer player, boolean always) {
        if (player == holding) {
            return;
        }
        com.wrights.schematic.SchematicLibrary library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
        com.wrights.job.CrewRoster.bindCrewIds(player, library);
        java.util.List<BuildJob> jobs = new java.util.ArrayList<>(library.jobsFor(player.getUUID()));
        jobs.sort(java.util.Comparator.comparing(BuildJob::finished).thenComparing(java.util.Comparator.comparingInt(BuildJob::historyOrder).reversed()));
        java.util.List<BlueprintPayloads.JobLine> lines = new java.util.ArrayList<>();
        for (BuildJob job : jobs) {
            String name = com.wrights.job.JobTitles.jobCardTitle(job, library);
            int done = job.progressDone();
            int total = job.undoing() ? Math.max(1, job.undoTotal()) : job.total();
            if (job.harvests()) {
                // All it has taken, and what is ready now on top of that.
                int ready = job.finished() || job.resting() ? 0 : Math.max(0, total - done);
                done = job.harvested();
                total = done + ready;
            }
            lines.add(new BlueprintPayloads.JobLine(
                    job.id(),
                    name,
                    done,
                    total,
                    job.progressSkipped(),
                    HandSlices.countHeld(player, library, job),
                    job.paused(),
                    job.kind() == BuildJob.Kind.COPY,
                    job.finished(),
                    job.canUndo(),
                    job.undoing(),
                    job.stopped(),
                    job.undone(),
                    Ids.of(job.dimension()).toString(),
                    job.anchor(),
                    job.min(),
                    job.boxSizeX(),
                    job.boxSizeY(),
                    job.boxSizeZ(),
                    wrightsOut(player.level().getServer(), job),
                    job.crewUnits(),
                    job.workedTicks(),
                    job.hold(),
                    job.waitKind(),
                    jobSource(job),
                    jobSourcePort(job),
                    labelPort(player, job),
                    job.queued(),
                    job.crewQuota(),
                    com.wrights.WrightsConfig.maxWrightsPerJob(job),
                    jobSourceName(player, job),
                    cellMarks(library, job),
                    crewHands(player.level().getServer(), job),
                    job.harvests() ? job.harvested() : job.placed(),
                    job.operations()));
        }
        CrewPayloads.JobCrews crews = new CrewPayloads.JobCrews(jobs.stream().filter(job -> !job.finished())
                .map(job -> new CrewPayloads.JobCrewLine(job.id(), com.wrights.job.CrewRoster.typeOf(library, job), job.crewChoice(), com.wrights.job.CrewRoster.waitingText(player, library, job),
                        com.wrights.job.CrewRoster.note(player, library, job))).toList());
        BlueprintPayloads.JobSync list = new BlueprintPayloads.JobSync(lines);
        Told told = TOLD.computeIfAbsent(player, each -> new Told());
        RoutinePayloads.HarvestZones zones = com.wrights.job.HarvestJobs.zones(jobs);
        if (told.zones == null ? !zones.zones().isEmpty() : !zones.equals(told.zones)) {
            // Before the jobs, so that none is listed without its place.
            PacketDistributor.sendToPlayer(player, zones);
            told.zones = zones;
        }
        int now = player.level().getServer().getTickCount();
        boolean same = !always && now - told.tick < REPEAT_TICKS && list.equals(told.jobs) && crews.equals(told.crews);
        if (!same) {
            told.jobs = list;
            told.crews = crews;
            told.tick = now;
            PacketDistributor.sendToPlayer(player, crews);
            PacketDistributor.sendToPlayer(player, list);
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.WrightSpots(com.wrights.job.WrightFlights.wrightSpots(player)));
        if (!same) {
            syncHistory(player, library.eventLog().events(player.getUUID()));
        }
    }

    /** Per-wright status for Manage: wait reason, strip, position, and current target block. */
    private static List<BlueprintPayloads.CrewHand> crewHands(MinecraftServer server, BuildJob job) {
        List<UUID> units = job.crewUnits();
        if (units.isEmpty()) {
            return List.of();
        }
        ServerLevel level = server.getLevel(job.dimension());
        List<BlueprintPayloads.CrewHand> hands = new ArrayList<>(units.size());
        for (int i = 0; i < units.size(); i++) {
            UUID unit = units.get(i);
            BuildJob.Hand hand = i < job.hands().size() ? job.hands().get(i) : null;
            DroneEntity drone = null;
            if (level != null && hand != null && hand.entityId != null
                    && level.getEntity(hand.entityId) instanceof DroneEntity living && living.isAlive()) {
                drone = living;
            }
            boolean out = drone != null;
            boolean idle = hand != null && hand.idle;
            // Only report WAIT_HOME while a flyer is actually linked. After recall clears entityId,
            // the wright is docked/assigned — not "Flying home".
            int wait = drone != null ? drone.waitReason()
                    : (hand != null && hand.sheltering ? DroneEntity.WAIT_SHELTER
                            : idle ? DroneEntity.WAIT_IDLE : DroneEntity.WAIT_NONE);
            // Range/dimension hold freezes placement; surface that even if the flyer still has stale WAIT_NONE.
            if (out && wait == DroneEntity.WAIT_NONE
                    && (job.paused()
                            || job.hold() == BuildJob.HOLD_PLAYER_RANGE
                            || job.hold() == BuildJob.HOLD_DIMENSION
                            || job.hold() == BuildJob.HOLD_PORT_RANGE)) {
                wait = DroneEntity.WAIT_PAUSED;
            }
            BlockPos at = drone != null ? drone.blockPosition()
                    : (hand != null && hand.lastPos != null ? hand.lastPos : BlockPos.ZERO);
            BlockPos target = BlockPos.ZERO;
            if (hand != null && hand.aim >= 0 && hand.aim < job.total()) {
                target = job.scanPosAt(hand.aim);
            }
            ItemStack block = drone != null ? drone.currentBlock().copy() : ItemStack.EMPTY;
            int lane = hand == null ? i : hand.lane;
            int lanes = hand == null ? Math.max(1, units.size()) : Math.max(1, hand.lanes);
            hands.add(new BlueprintPayloads.CrewHand(unit, wait, idle, out, lane, lanes, at, target, block, job.digs(hand)));
        }
        return hands;
    }

    /** Mirror jobs are a sparse set of blocks, so the client marks those cells instead of the bounding box. */
    private static boolean cellMarks(com.wrights.schematic.SchematicLibrary library, BuildJob job) {
        if (job.schematicId() == null) {
            return false;
        }
        return library.schematic(job.schematicId())
                .filter(schematic -> schematic.ephemeral() && com.wrights.blueprint.Mirror.marksBlocks(schematic.name()))
                .isPresent();
    }

    /** Wrights still out on the build. Ones already sent home are not counted. */
    private static int wrightsOut(MinecraftServer server, BuildJob job) {
        ServerLevel level = server.getLevel(job.dimension());
        if (level == null) {
            return 0;
        }
        int out = 0;
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.entityId != null && level.getEntity(hand.entityId) instanceof DroneEntity drone && drone.isAlive()) {
                out++;
            }
        }
        if (job.hands().isEmpty() && job.droneId() != null && level.getEntity(job.droneId()) instanceof DroneEntity drone && drone.isAlive()) {
            out++;
        }
        return out;
    }

    private static int jobSource(BuildJob job) {
        if (!job.hands().isEmpty()) {
            job.refreshCrewSource();
        }
        int source = job.crewSource();
        // Older finished jobs cleared hands before we snapshot — treat unknown as from you.
        if (source == 0 && job.finished()) {
            return 1;
        }
        return source;
    }

    private static String jobSourceName(ServerPlayer player, BuildJob job) {
        BlockPos pos = jobSourcePort(job);
        if (pos == null || pos.equals(BlockPos.ZERO) || player.level().getServer() == null) {
            return "";
        }
        var level = player.level().getServer().getLevel(job.dimension());
        if (level != null && level.getBlockEntity(pos) instanceof com.wrights.block.WrightportBlockEntity port) {
            return port.label();
        }
        return com.wrights.drone.WrightLedger.get(player.level().getServer()).label(Ids.of(job.dimension()).toString(), pos);
    }

    private static BlockPos jobSourcePort(BuildJob job) {
        for (BuildJob.Hand hand : job.hands()) {
            if (hand.homePort != null) {
                return hand.homePort;
            }
        }
        return job.crewSourcePort();
    }

    private static boolean labelPort(ServerPlayer player, BuildJob job) {
        net.minecraft.server.level.ServerLevel level = player.level().getServer().getLevel(job.dimension());
        return level != null && com.wrights.drone.WrightHomes.reach(player, level, job.min(), id -> true).ports() > 1;
    }

    public static void syncSupply(ServerPlayer player) {
        BlockPos pos = BlueprintSessions.get(player).supplyPos();
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.SupplySync(pos != null, pos == null ? BlockPos.ZERO : pos));
    }

    public static void syncDigital(ServerPlayer player) {
        com.wrights.storage.DigitalLink link = BlueprintSessions.get(player).digitalLink();
        boolean online = false;
        var trouble = com.wrights.storage.DigitalAccess.Trouble.NONE;
        BlockPos pos = BlockPos.ZERO;
        String dim = "";
        int kind = com.wrights.storage.DigitalLink.Kind.NONE.ordinal();
        if (link != null && link.bound()) {
            kind = link.kind().ordinal();
            pos = link.pos().pos();
            dim = Ids.of(link.pos().dimension()).toString();
            var level = com.wrights.storage.DigitalNetworks.levelOf(player, link.pos());
            online = level != null && com.wrights.storage.DigitalNetworks.online(level, link);
            trouble = com.wrights.storage.DigitalNetworks.trouble(level, link);
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DigitalSync(kind, online, trouble, pos, dim));
    }

    public static void syncDigitalInfo(ServerPlayer player) {
        com.wrights.storage.DigitalLink link = com.wrights.storage.ItemSource.linkOf(player);
        boolean online = false;
        var trouble = com.wrights.storage.DigitalAccess.Trouble.NONE;
        BlockPos pos = BlockPos.ZERO;
        String dim = "";
        int kind = com.wrights.storage.DigitalLink.Kind.NONE.ordinal();
        java.util.List<BlueprintPayloads.DigitalInfoLine> lines = new java.util.ArrayList<>();
        if (link != null && link.bound()) {
            kind = link.kind().ordinal();
            pos = link.pos().pos();
            dim = Ids.of(link.pos().dimension()).toString();
            var level = com.wrights.storage.DigitalNetworks.levelOf(player, link.pos());
            online = level != null && com.wrights.storage.DigitalNetworks.online(level, link);
            trouble = com.wrights.storage.DigitalNetworks.trouble(level, link);
            if (level != null && online) {
                var items = com.wrights.storage.DigitalCatalog.items();
                var counts = com.wrights.storage.DigitalNetworks.counts(level, link, items);
                for (net.minecraft.world.item.Item item : items) {
                    long stock = counts.get(item);
                    boolean craftable = com.wrights.storage.DigitalNetworks.craftable(level, link, item);
                    lines.add(new BlueprintPayloads.DigitalInfoLine(net.minecraft.world.item.Item.getId(item), stock, craftable));
                }
            }
        }
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.DigitalInfoSync(kind, online, trouble, pos, dim, lines));
    }

    public static void jobDone(ServerPlayer player, net.minecraft.network.chat.Component name, net.minecraft.network.chat.Component detail, int seconds) {
        jobDone(player, net.minecraft.network.chat.Component.empty(), name, detail, seconds);
    }

    public static void jobDone(
            ServerPlayer player,
            net.minecraft.network.chat.Component header,
            net.minecraft.network.chat.Component name,
            net.minecraft.network.chat.Component detail,
            int seconds) {
        net.minecraft.network.chat.Component title = name == null ? net.minecraft.network.chat.Component.translatable("hud.wrights.tool_build") : name;
        net.minecraft.network.chat.Component line = detail == null ? net.minecraft.network.chat.Component.empty() : detail;
        net.minecraft.network.chat.Component top = header == null ? net.minecraft.network.chat.Component.empty() : header;
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.JobDone(top, title, line, seconds));
    }

    public static void undoPrompt(ServerPlayer player, java.util.UUID id, int extra, int drop) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.UndoPrompt(id, extra, drop));
    }

    public static void showJobHologram(ServerPlayer player, BuildJob job, Schematic schematic) {
        if (schematic == null) {
            return;
        }
        if (job.finished() && !(schematic.ephemeral() && com.wrights.blueprint.Mirror.marksBlocks(schematic.name()))) {
            return;
        }
        java.util.List<BlueprintPayloads.Bit> bits = hologramBits(job, schematic);
        int clipX = job.clipX() == Integer.MAX_VALUE ? schematic.sizeX() : job.clipX();
        int clipY = job.clipY() == Integer.MAX_VALUE ? schematic.sizeY() : job.clipY();
        int clipZ = job.clipZ() == Integer.MAX_VALUE ? schematic.sizeZ() : job.clipZ();
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.JobHologram(job.id(), job.min(), clipX, clipY, clipZ, false, bits, Ids.of(job.dimension()).toString(), job.mining()));
    }

    /** Wire box plus any ghost cells, using the job's own AABB. Shape and copy use this when they have no blueprint. */
    public static void showBoxHologram(ServerPlayer player, com.wrights.job.BuildJob job, java.util.List<BlueprintPayloads.Bit> bits, boolean mine) {
        if (player == null || job == null) {
            return;
        }
        int limit = com.wrights.WrightsConfig.networkPreviewLimit();
        java.util.List<BlueprintPayloads.Bit> ghosts = bits == null || bits.size() > limit ? java.util.List.of() : bits;
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.JobHologram(
                job.id(),
                job.min(),
                job.boxSizeX(),
                job.boxSizeY(),
                job.boxSizeZ(),
                false,
                ghosts,
                Ids.of(job.dimension()).toString(),
                mine));
    }

    /** Every cell that still needs a block, up to the preview cap. Stepping used to leave empty holes. */
    private static java.util.List<BlueprintPayloads.Bit> hologramBits(BuildJob job, Schematic schematic) {
        int limit = com.wrights.WrightsConfig.networkPreviewLimit();
        if (limit == 0) {
            return java.util.List.of();
        }
        int remaining = Math.max(1, job.total() - job.placed() - job.skipped());
        java.util.List<BlueprintPayloads.Bit> bits = new java.util.ArrayList<>(Math.min(remaining, limit));
        for (Schematic.Entry entry : schematic.entries()) {
            if (bits.size() >= limit) {
                break;
            }
            if (job.outsideClip(entry) || job.isSettled(entry.x(), entry.y(), entry.z())) {
                continue;
            }
            bits.add(new BlueprintPayloads.Bit(entry.x(), entry.y(), entry.z(), net.minecraft.world.level.block.Block.getId(entry.state())));
        }
        return bits;
    }

    public static void dropJobGhost(ServerPlayer player, java.util.UUID jobId, short x, short y, short z) {
        PacketDistributor.sendToPlayer(player, new BlueprintPayloads.JobGhostDrop(jobId, Short.toUnsignedInt(x), Short.toUnsignedInt(y), Short.toUnsignedInt(z)));
    }

    public static void clearJobHologram(ServerPlayer player, java.util.UUID jobId) {
        PacketDistributor.sendToPlayer(player, BlueprintPayloads.JobHologram.clear(jobId));
    }

    public static void syncJobHolograms(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, BlueprintPayloads.JobHologram.clearAll());
        com.wrights.schematic.SchematicLibrary library = com.wrights.schematic.SchematicLibrary.get(player.level().getServer());
        for (com.wrights.job.BuildJob job : library.jobsFor(player.getUUID())) {
            if (job.finished()) {
                continue;
            }
            if (job.kind() == com.wrights.job.BuildJob.Kind.SHAPE) {
                if (job.exchangeJob() && job.schematicId() != null) {
                    library.schematic(job.schematicId()).ifPresent(schematic -> showJobHologram(player, job, schematic));
                } else if (!job.exchangeJob()) {
                    net.minecraft.server.level.ServerLevel shapeLevel = player.level().getServer().getLevel(job.dimension());
                    if (shapeLevel != null) {
                        com.wrights.job.ShapeJobs.publishShapeGhost(player, library, shapeLevel, job);
                    }
                }
                continue;
            }
            if (job.kind() == com.wrights.job.BuildJob.Kind.COPY) {
                showBoxHologram(player, job, java.util.List.of(), false);
                continue;
            }
            if (job.schematicId() == null || job.kind() != com.wrights.job.BuildJob.Kind.PASTE) {
                continue;
            }
            library.schematic(job.schematicId()).ifPresent(schematic -> showJobHologram(player, job, schematic));
        }
    }
}
