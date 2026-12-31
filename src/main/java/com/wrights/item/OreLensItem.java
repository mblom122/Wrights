package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import com.wrights.WrightsConfig;
import com.wrights.ore.OreLens;
import com.wrights.ore.OreSight;
import com.wrights.research.Research;
import com.wrights.research.ResearchLedger;
import com.wrights.util.Messages;
import com.wrights.platform.Results;
import com.wrights.platform.Players;

/** A lens for the ore scanner. Used once: from then on the player's scans tell more ores apart, with any controller. */
public class OreLensItem extends Item {
    private final OreLens lens;

    public OreLensItem(Properties properties, OreLens lens) {
        super(properties);
        this.lens = lens;
    }

    public OreLens lens() {
        return lens;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        return !(player instanceof ServerPlayer server) || fit(server, stack)
                ? Results.done(stack, level.isClientSide()) : Results.fail(stack);
    }

    /** Fits it for good and uses one up. The player is told why when it cannot be. */
    private boolean fit(ServerPlayer player, ItemStack stack) {
        if (!WrightsConfig.research()) {
            Messages.actionBar(player, "message.wrights.lens_not_needed");
            return false;
        }
        ResearchLedger ledger = ResearchLedger.get(player.level().getServer());
        int fitted = ledger.lens(player.getUUID());
        if (fitted >= lens.level()) {
            Messages.actionBar(player, "message.wrights.lens_fitted_already", stack.getHoverName());
            return false;
        }
        if (Research.refuse(player, lens.node())) {
            return false;
        }
        if (fitted < lens.level() - 1) {
            Messages.actionBar(player, "message.wrights.lens_first", Component.translatable(OreLens.at(fitted + 1).nameKey()));
            return false;
        }
        Component name = stack.getHoverName();
        ledger.fitLens(player.getUUID(), lens.level());
        stack.consume(1, player);
        OreSight.sync(player);
        Players.hear(player, SoundEvents.AMETHYST_BLOCK_CHIME, player.getSoundSource(), 1.0F, 1.0F);
        Messages.actionBar(player, "message.wrights.lens_fitted", name);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.wrights.ore_lens." + lens.id()).withStyle(ChatFormatting.GRAY));
        if (!Research.knownToClient(lens.node())) {
            tooltip.add(Component.translatable("item.wrights.ore_lens.locked", Component.translatable(lens.node().nameKey())).withStyle(ChatFormatting.RED));
        }
        tooltip.add(Component.translatable("item.wrights.ore_lens.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
