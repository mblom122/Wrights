package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.network.BlueprintPayloads;

/** Undoing would give back more than there is room for: asks before anything drops on the ground. */
final class UndoPage implements MenuPage {
    private final BlueprintPayloads.UndoPrompt about;
    @Nullable
    private MenuFrame frame;

    UndoPage(BlueprintPayloads.UndoPrompt about) {
        this.about = about;
    }

    @Override
    public boolean gone() {
        return true;
    }

    @Override
    public Component title() {
        return Component.translatable("screen.wrights.undo_title");
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    @Override
    public void parts(MenuParts parts) {
        String key = about.drop() == BlueprintPayloads.UndoPrompt.AT_CHEST ? "screen.wrights.undo_chest"
                : about.drop() == BlueprintPayloads.UndoPrompt.CHEST_GONE ? "screen.wrights.undo_missing" : "screen.wrights.undo_inventory";
        parts.wrapped(new Area(100, 104, 280, 60), Component.translatable(key, about.extra()), 1.2F, HoloStyle.TEXT);
    }

    @Override
    public Action action() {
        return new Action(Component.translatable("screen.wrights.undo_confirm"), null, () -> {
            PacketDistributor.sendToServer(new BlueprintPayloads.JobControl(about.id(), BlueprintPayloads.JobControl.UNDO_FORCE));
            if (frame != null) {
                frame.back();
            }
        });
    }
}
