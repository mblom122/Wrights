package com.wrights.item;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import com.wrights.platform.Players;
import com.wrights.util.Messages;

import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public class PersonalWrightportItem extends Item implements ICurioItem {
    private static final int WARN = 0xFFFF5555;

    public PersonalWrightportItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        return Wrightports.SLOT.equals(slotContext.identifier());
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        // use() does it, as it also swaps and says why it cannot.
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server && !player.isSecondaryUseActive()) {
            return InteractionResultHolder.success(wear(server, hand));
        }
        if (player instanceof ServerPlayer server) {
            WrightportPlaces.Spot spot = hand == InteractionHand.OFF_HAND
                    ? new WrightportPlaces.Spot(WrightportPlaces.OFF, 0)
                    : new WrightportPlaces.Spot(WrightportPlaces.MAIN, Players.slot(player.getInventory()));
            PersonalHangars.open(server, spot);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    /** Returns what is in the hand afterwards. */
    private ItemStack wear(ServerPlayer player, InteractionHand hand) {
        switch (Wrightports.wear(player, hand)) {
            case WORN -> worn(player);
            case SWAPPED -> {
                worn(player);
                Messages.actionBar(player, "message.wrights.port_swapped");
            }
            case WRIGHTS_OUT -> Messages.actionBar(player, WARN, "message.wrights.port_wrights_out");
            case NO_SLOT -> Messages.actionBar(player, WARN, "message.wrights.port_no_slot");
        }
        return player.getItemInHand(hand);
    }

    private void worn(ServerPlayer player) {
        player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
        // A button that is held down would swap them back and forth.
        player.getCooldowns().addCooldown(this, 10);
    }

    /**
     * Right-click the item in an inventory / Curios slot: with an empty cursor it opens the
     * hangar, with upgrades on the cursor it fits as many as the player's research allows.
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
        if (other.getItem() instanceof PortUpgradeItem upgrade) {
            if (player instanceof ServerPlayer server) {
                fitUpgrades(server, stack, other, upgrade.kind());
            }
            return true;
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

    /** Fits upgrades from the cursor. Only the server changes anything; the slots are sent back to the client. */
    private static void fitUpgrades(ServerPlayer player, ItemStack port, ItemStack upgrades, PortUpgrades.Kind kind) {
        PortUpgrades.migrate(port);
        NonNullList<ItemStack> items = PortItems.read(port);
        int moved = PortItems.fitUpgrades(player, items, kind, upgrades.getCount());
        if (moved > 0) {
            PortItems.write(port, items);
            upgrades.shrink(moved);
        }
    }

    /** The upgrades line of a port's tooltip, placed or personal; nothing when it has none. */
    public static void appendUpgrades(ItemStack port, List<Component> tooltip) {
        int energy = PortUpgrades.count(port, PortUpgrades.Kind.ENERGY);
        int bays = PortUpgrades.count(port, PortUpgrades.Kind.BAYS);
        if (energy > 0 || bays > 0) {
            tooltip.add(Component.translatable("item.wrights.port.upgrades", energy, bays).withStyle(ChatFormatting.AQUA));
        }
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
        tooltip.add(Component.translatable("item.wrights.personal_wrightport.modules", PortItems.kinds(stack).size(), PortItems.MODULE_SLOTS)
                .withStyle(ChatFormatting.GRAY));
        PortEnergy.appendItemTooltip(stack, tooltip);
        appendUpgrades(stack, tooltip);
        tooltip.add(Component.translatable("item.wrights.personal_wrightport.wear").withStyle(ChatFormatting.DARK_GRAY));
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
