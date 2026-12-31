package com.wrights.platform;

import net.minecraft.world.InteractionResult;
//? if <26.1 {
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.ItemInteractionResult;
//?}
import net.minecraft.world.item.ItemStack;

/** What a click led to. */
public final class Results {
    private Results() {}

    //? if >=26.1 {
    /*public static InteractionResult done(boolean client) { return client ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER; }
    public static InteractionResult doneWithItem(boolean client) { return done(client); }

    public static InteractionResult done(ItemStack held, boolean client) {
        return (client ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER).heldItemTransformedTo(held);
    }
    public static InteractionResult success(ItemStack held) { return InteractionResult.SUCCESS.heldItemTransformedTo(held); }
    public static InteractionResult fail(ItemStack held) { return InteractionResult.FAIL; }
    *///?} else {
    /** The hand swings once: the client shows it and the server does not tell others again. */
    public static InteractionResult done(boolean client) { return InteractionResult.sidedSuccess(client); }
    /** The same, for a click on a block with an item. */
    public static ItemInteractionResult doneWithItem(boolean client) { return ItemInteractionResult.sidedSuccess(client); }

    /** The same, for an item that is used by itself. */
    public static InteractionResultHolder<ItemStack> done(ItemStack held, boolean client) { return InteractionResultHolder.sidedSuccess(held, client); }
    public static InteractionResultHolder<ItemStack> success(ItemStack held) { return InteractionResultHolder.success(held); }
    public static InteractionResultHolder<ItemStack> fail(ItemStack held) { return InteractionResultHolder.fail(held); }
    //?}
}
