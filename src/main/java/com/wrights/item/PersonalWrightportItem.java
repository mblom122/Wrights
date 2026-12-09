package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import com.wrights.drone.PersonalHangars;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightportPlaces;
import com.wrights.drone.Wrightports;
import com.wrights.energy.PortEnergy;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.util.Messages;

import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public class PersonalWrightportItem extends Item implements ICurioItem {
    public PersonalWrightportItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        return Wrightports.SLOT.equals(slotContext.identifier());
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        // Right-click opens the hangar; equip from the Curios inventory instead.
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            WrightportPlaces.Spot spot = hand == InteractionHand.OFF_HAND
                    ? new WrightportPlaces.Spot(WrightportPlaces.OFF, 0)
                    : new WrightportPlaces.Spot(WrightportPlaces.MAIN, player.getInventory().selected);
            PersonalHangars.open(server, spot);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /**
     * Right-click the item in an inventory / Curios slot: with an empty cursor it opens the
     * hangar, with an upgrade kit on the cursor it raises the port one tier.
     */
    @Override
    public boolean overrideOtherStackedOnMe(
            ItemStack stack,
            ItemStack other,
            Slot slot,
            ClickAction action,
            Player player,
            SlotAccess access) {
        if (action != ClickAction.SECONDARY) {
            return false;
        }
        if (other.getItem() instanceof PortKitItem kit) {
            return applyKit(stack, other, kit, player);
        }
        if (!other.isEmpty()) {
            return false;
        }
        if (player instanceof ServerPlayer server) {
            WrightportPlaces.Spot spot = WrightportPlaces.find(server, stack);
            if (spot != null) {
                PersonalHangars.open(server, spot);
            }
        }
        return true;
    }

    /**
     * One tier up, in order. Runs on both sides so the click looks right at once; only the
     * server says why a kit did not fit. The click is always used up, so a kit never swaps
     * places with the port by mistake.
     */
    private static boolean applyKit(ItemStack port, ItemStack kitStack, PortKitItem kit, Player player) {
        int tier = PortTier.of(port);
        ResearchNode research = kit.tier() >= PortTier.MK3 ? ResearchNode.PORT_MK3 : ResearchNode.PORT_MK2;
        if (!Research.has(player, research)) {
            if (player instanceof ServerPlayer server) {
                Research.refuse(server, research);
            }
            return true;
        }
        if (tier != kit.tier() - 1) {
            if (player instanceof ServerPlayer server) {
                if (tier >= kit.tier()) {
                    Messages.actionBar(server, 0xFFFF5555, "message.wrights.port_kit_done", PortTier.label(tier));
                } else {
                    Messages.actionBar(server, 0xFFFF5555, "message.wrights.port_kit_order", PortTier.label(kit.tier() - 1));
                }
            }
            return true;
        }
        PortTier.set(port, kit.tier());
        kitStack.shrink(1);
        if (player instanceof ServerPlayer server) {
            Messages.actionBar(server, 0xFF6FCF97, "message.wrights.port_kit_applied", PortTier.label(kit.tier()));
            server.playNotifySound(SoundEvents.SMITHING_TABLE_USE, server.getSoundSource(), 0.8F, 1.2F);
        }
        return true;
    }

    /**
     * Creative, JEI and {@code /give} without components used to hand out a stack with no tier,
     * which {@link PortTier#of} reads as Mk III. New stacks start as Mk I; older ports with no
     * tier written on them still count as Mk III.
     */
    @Override
    public ItemStack getDefaultInstance() {
        return PortTier.stack(PortTier.MK1);
    }

    /** "Personal Wrightport Mk II". A port from before tiers reads as Mk III. */
    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.wrights.personal_wrightport.tiered", super.getName(stack), PortTier.label(PortTier.of(stack)));
    }

    /** Charge ticking up or down in the hand is not a new item: no re-equip bob. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Swarm swarm = Swarm.from(stack);
        tooltip.add(Component.translatable("item.wrights.personal_wrightport.drones", swarm.units().size(), swarm.slots()).withStyle(ChatFormatting.GRAY));
        int slots = PortTier.moduleSlots(stack);
        if (slots > 0) {
            tooltip.add(Component.translatable("item.wrights.personal_wrightport.modules", PortItems.kinds(stack).size(), slots).withStyle(ChatFormatting.GRAY));
        }
        PortEnergy.appendItemTooltip(stack, tooltip);
        tooltip.add(Component.translatable("item.wrights.personal_wrightport.open").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.wrights.personal_wrightport.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return PortEnergy.itemBarVisible(stack);
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return PortEnergy.itemBarWidth(stack);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return PortEnergy.itemBarColor(stack) & 0xFFFFFF;
    }
}
