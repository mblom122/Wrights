package com.wrights.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.logistics.OwnStorage;
import com.wrights.network.TidyPayloads;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.TidyRules;

/** What the server last said about how the player's inventory is kept, and the word to it whether their inventory is open. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class TidyState {
    /** So long the page tells what came of tidying before it goes back to how the storage is. */
    private static final long READ = 6000L;

    @Nullable
    private static TidyRules rules;
    private static Result storage = new Result(0, 0, Trouble.NONE, ItemStack.EMPTY);
    @Nullable
    private static Result done;
    private static long doneUntil;
    private static List<OwnStorage.Use> uses = List.of();
    private static TidyView.Going going = TidyView.Going.NONE;
    private static boolean looking;

    private TidyState() {
    }

    /** Null until the server has told. */
    @Nullable
    static TidyRules rules() {
        return rules;
    }

    /** Shows the player's click at once. */
    static void rules(TidyRules now) {
        rules = now;
    }

    /** What came of tidying just now, or null. */
    @Nullable
    static Result done() {
        return done != null && Util.getMillis() < doneUntil ? done : null;
    }

    /** The same for as long as the page is open. */
    @Nullable
    static Result last() {
        return done;
    }

    /** The places the storage is made of now. */
    static List<OwnStorage.Use> uses() {
        return uses;
    }

    /** What the wrights are out with. */
    static TidyView.Going going() {
        return going;
    }

    /** How the storage is. */
    static Result storage() {
        return storage;
    }

    /** The page opens: what it showed the last time is old. */
    static void forget() {
        rules = null;
        done = null;
        uses = List.of();
        going = TidyView.Going.NONE;
        storage = new Result(0, 0, Trouble.NONE, ItemStack.EMPTY);
    }

    public static void hear(TidyPayloads.State said) {
        said.rules().ifPresent(now -> rules = now);
        uses = said.uses();
        going = new TidyView.Going(said.ways(), said.why(), said.pile());
        if (said.done()) {
            done = said.result();
            doneUntil = Util.getMillis() + READ;
        } else {
            storage = said.result();
        }
    }

    /** The game does not tell the server when a player opens their own inventory. */
    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null) {
            looking = false;
            return;
        }
        boolean now = game.screen instanceof AbstractContainerScreen<?>
                && (game.player.containerMenu == game.player.inventoryMenu || game.screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen);
        if (now != looking) {
            looking = now;
            PacketDistributor.sendToServer(new TidyPayloads.Looking(now));
        }
    }
}
