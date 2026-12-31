package com.wrights.item;

import com.wrights.platform.Results;
import com.wrights.platform.Players;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** A module that slotted into the controller in older versions. It is only there for the ones that are left. */
public class ControllerModuleItem extends Item {
    /** What a module does. A controller holds one of each kind at most. */
    public enum Kind {
        /** Scanned for ores when Scanning still asked for a module. */
        SCANNER
    }

    private final Kind kind;

    public ControllerModuleItem(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    /** What one was made of. */
    public static List<ItemStack> materials() {
        return List.of(new ItemStack(Items.SPYGLASS), new ItemStack(Items.ENDER_PEARL), new ItemStack(Items.REDSTONE, 2),
                new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.COPPER_INGOT));
    }

    /** Scanning needs no module any more, so one that is left gives back what it was made of. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            stack.shrink(1);
            for (ItemStack each : materials()) {
                player.getInventory().placeItemBackInInventory(each);
            }
            Players.hear(player, SoundEvents.ITEM_FRAME_REMOVE_ITEM, player.getSoundSource(), 0.8F, 1.2F);
        }
        // What is in the hand now: the game empties the hand after the last one, and an item given back may lie there.
        return Results.done(player.getItemInHand(hand), level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.scanning_module.use").withStyle(ChatFormatting.GRAY));
    }
}
