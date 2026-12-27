package com.wrights.client;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.client.BlueprintsPage.Copying;
import com.wrights.item.ControllerItem;
import com.wrights.network.BlueprintPayloads;
import com.wrights.research.ResearchNode;

/** What the buttons on the Blueprints page do to the game. */
final class PlanActions implements BlueprintsPage.Doing {
    /** Why the wrights take no orders now, or null: they listen to the player's controller, in a hand or in the bag. */
    @Nullable
    static Component carries() {
        return ControllerItem.isCarried(Minecraft.getInstance().player) ? null : Component.translatable("menu.wrights.controller_carried");
    }

    /** Why no tool can be put in the hand now, or null: that needs the controller in a hand or on the hotbar. */
    @Nullable
    static Component holds() {
        return ControllerHand.lock();
    }

    /** Why nothing can be built or copied now, or null. */
    @Nullable
    static Component lock() {
        Component hand = holds();
        return hand == null ? research() : hand;
    }

    @Nullable
    private static Component research() {
        return BuildModes.blueprints() ? null : BuildModes.needs(ResearchNode.BLUEPRINTS);
    }

    @Override
    public void build(BlueprintPayloads.Summary plan) {
        if (!ControllerHand.take()) {
            return;
        }
        WrightsClientState.armBuild(plan);
        WrightsClientState.selectBlueprintTool();
        PacketDistributor.sendToServer(new BlueprintPayloads.BeginBuild(plan.id()));
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public boolean waits() {
        return WrightsClientState.freeWrights() == 0 && com.wrights.WrightsClientConfig.QUEUE_JOBS.get();
    }

    @Override
    public void edit(BlueprintPayloads.Summary plan) {
        PlanPictures.forget(plan.id());
        PacketDistributor.sendToServer(new BlueprintPayloads.BeginEdit(plan.id()));
    }

    @Override
    @Nullable
    public Component editLock() {
        return research();
    }

    @Override
    public boolean canCopy() {
        return WrightsConfig.allowCapture();
    }

    @Override
    public void copyNew() {
        if (!ControllerHand.take()) {
            return;
        }
        WrightsClientState.beginCaptureLocal();
        PacketDistributor.sendToServer(new BlueprintPayloads.StartCapture());
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public Copying copying() {
        return switch (WrightsClientState.mode) {
            case CAPTURE -> Copying.OPEN;
            case SAVING -> Copying.SAVING;
            default -> Copying.NO;
        };
    }

    @Override
    public void goOnCopying() {
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void dropCopy() {
        PacketDistributor.sendToServer(new BlueprintPayloads.CaptureCancel());
        WrightsClientState.clearLocal();
        WrightsClientState.forgetMode();
    }

    @Override
    public boolean canTransfer() {
        return WrightsConfig.allowTransfer();
    }

    @Override
    public void files(@Nullable BlueprintList.Row row) {
        Minecraft game = Minecraft.getInstance();
        game.setScreen(new ImportExportScreen(game.screen, row));
    }

    @Override
    public void materials(UUID plan) {
        MaterialsScreen.request(plan, 0, 0, 0, Minecraft.getInstance().screen);
    }

    @Override
    public void chosen(UUID plan) {
        PacketDistributor.sendToServer(new BlueprintPayloads.PreviewBlueprint(plan));
    }
}
