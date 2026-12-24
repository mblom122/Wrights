package com.wrights.client;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.wrights.WrightsMod;
import com.wrights.sound.ModSounds;

/** The clicks of our own menus. Only this player hears them. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class UiSounds {
    private static final float VOLUME = 0.5F;
    /** For what opens and closes all the time, like the Shift menu. */
    static final float DISCREET = 0.25F;
    private static Screen last;

    private UiSounds() {
    }

    private static boolean ours(Screen screen) {
        return screen instanceof QuickEditScreen || screen instanceof MenuFrame;
    }

    static void play(Supplier<SoundEvent> sound) {
        play(sound, VOLUME);
    }

    static void play(Supplier<SoundEvent> sound, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound.get(), 1.0F, volume));
    }

    /** The menu and the quick settings open from the world and close back to it. A picker on top of them is neither. */
    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen now = minecraft.screen;
        Screen before = last;
        last = now;
        if (now == before || minecraft.player == null) {
            return;
        }
        if (before == null && ours(now)) {
            play(ModSounds.UI_OPEN);
        } else if (now == null && ours(before)) {
            play(ModSounds.UI_CLOSE);
        }
    }
}
