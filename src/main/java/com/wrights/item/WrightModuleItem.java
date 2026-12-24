package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import com.wrights.WrightsConfig;
import com.wrights.drone.ModuleHand;
import com.wrights.drone.ModuleSlot;
import com.wrights.energy.PortEnergy;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** A module for one wright, whatever its tier. It goes in the {@link ModuleSlot} of its kind. */
public class WrightModuleItem extends Item {
    public enum Kind {
        /** Lets the wright lift a block. See {@link com.wrights.drone.carry.CarryActions}. */
        CARRY(ModuleSlot.WORK, ResearchNode.CARRY);

        private final ModuleSlot slot;
        private final ResearchNode research;

        Kind(ModuleSlot slot, ResearchNode research) {
            this.slot = slot;
            this.research = research;
        }

        public ModuleSlot slot() {
            return slot;
        }

        /** The project a player needs before it can be fitted. */
        public ResearchNode research() {
            return research;
        }

        /** Whether it does anything for this player now. */
        public boolean works(Player player) {
            return switch (this) {
                case CARRY -> WrightsConfig.carryEnabled();
            } && Research.has(player, research);
        }
    }

    private final Kind kind;

    public WrightModuleItem(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) {
            if (player.isSecondaryUseActive()) {
                ModuleHand.unfit(server, player.getItemInHand(hand));
            } else {
                ModuleHand.fit(server, hand);
            }
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        switch (kind) {
            case CARRY -> {
                tooltip.add(Component.translatable("item.wrights.carry_module.use").withStyle(ChatFormatting.GRAY));
                tooltip.add(WrightsConfig.carryEnabled()
                        ? Component.translatable("item.wrights.carry_module.cost", PortEnergy.fe(WrightsConfig.carryEnergy())).withStyle(ChatFormatting.GRAY)
                        : Component.translatable("item.wrights.carry_module.off").withStyle(ChatFormatting.RED));
            }
        }
        tooltip.add(Component.translatable("item.wrights.wright_module.hint").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.wrights.wright_module.back").withStyle(ChatFormatting.DARK_GRAY));
        com.wrights.recipe.AssemblerRecipe.hint(this, context.level(), tooltip);
    }
}
