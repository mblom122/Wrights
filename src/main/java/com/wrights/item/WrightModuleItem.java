package com.wrights.item;

import java.util.List;

import javax.annotation.Nullable;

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
import com.wrights.dig.DigMode;
import com.wrights.drone.ModuleHand;
import com.wrights.drone.ModuleSlot;
import com.wrights.energy.PortEnergy;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Results;

/** A module for one wright, whatever its tier. It goes in the {@link ModuleSlot} of its kind. */
public class WrightModuleItem extends Item {
    public enum Kind {
        /** Lets the wright lift a block. See {@link com.wrights.drone.carry.CarryActions}. */
        CARRY(ModuleSlot.WORK, ResearchNode.CARRY, null, 0),
        FORTUNE_1(ModuleSlot.MINING, ResearchNode.FORTUNE_1, DigMode.FORTUNE, 1),
        FORTUNE_2(ModuleSlot.MINING, ResearchNode.FORTUNE_2, DigMode.FORTUNE, 2),
        FORTUNE_3(ModuleSlot.MINING, ResearchNode.FORTUNE_3, DigMode.FORTUNE, 3),
        SILK_TOUCH(ModuleSlot.MINING, ResearchNode.SILK_TOUCH, DigMode.SILK, 1),
        /** Lets the wright look for ores round its port. See {@link com.wrights.ore.SurveyFleet}. */
        SURVEY(ModuleSlot.MINING, ResearchNode.SURVEY, null, 0);

        private final ModuleSlot slot;
        private final ResearchNode research;
        private final DigMode digs;
        private final int level;

        Kind(ModuleSlot slot, ResearchNode research, @Nullable DigMode digs, int level) {
            this.slot = slot;
            this.research = research;
            this.digs = digs;
            this.level = level;
        }

        /** The way of digging it is for, or null. */
        @Nullable
        public DigMode digs() {
            return digs;
        }

        /** How good it is at that. */
        public int level() {
            return level;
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
                case FORTUNE_1, FORTUNE_2, FORTUNE_3, SILK_TOUCH, SURVEY -> true;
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
        return Results.done(player.getItemInHand(hand), level.isClientSide());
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
            case FORTUNE_1, FORTUNE_2, FORTUNE_3 -> tooltip.add(Component.translatable("item.wrights.fortune_module.use").withStyle(ChatFormatting.GRAY));
            case SILK_TOUCH -> tooltip.add(Component.translatable("item.wrights.silk_touch_module.use").withStyle(ChatFormatting.GRAY));
            case SURVEY -> {
                tooltip.add(Component.translatable("item.wrights.survey_module.use").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("item.wrights.survey_module.cost", PortEnergy.fe(WrightsConfig.surveyEnergy())).withStyle(ChatFormatting.GRAY));
            }
        }
        tooltip.add(Component.translatable("item.wrights.wright_module.hint").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.wrights.wright_module.back").withStyle(ChatFormatting.DARK_GRAY));
        com.wrights.recipe.AssemblerRecipe.hint(this, context.level(), tooltip);
    }
}
