package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import com.wrights.WrightsConfig;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.energy.PortEnergy;

/**
 * A wright stored as an item. It keeps its fitted parts ({@link Loadout}) and its name, so it comes back out
 * of a wrightport exactly as it went in.
 * <p>
 * Player inventory and chests stack up to 64 when the fitted parts match (all Scout with no parts component,
 * or the same loadout). A custom name is also a stack key, so differently named wrights stay apart.
 * Hangar bays hold one wright per slot.
 */
public class WrightItem extends Item {
    public WrightItem(Properties properties) {
        super(properties);
    }

    /** Same item and same fitted parts, ignoring custom names. */
    public static boolean sameUpgrades(ItemStack a, ItemStack b) {
        return a != null && b != null && !a.isEmpty() && !b.isEmpty()
                && a.getItem() instanceof WrightItem && b.getItem() instanceof WrightItem
                && parts(a).equals(parts(b));
    }

    public static ItemStack stack(Loadout parts, String name, int count) {
        ItemStack stack = new ItemStack(ModItems.WRIGHT.get(), count);
        writeParts(stack, parts);
        writeName(stack, name);
        return stack;
    }

    public static ItemStack stack(Swarm.Unit unit) {
        return stack(unit.parts(), unit.name(), 1);
    }

    /** One unnamed wright of every allowed part combination, all Scout first. Used to match stored wrights. */
    public static List<ItemStack> variants() {
        if (variants == null) {
            List<ItemStack> all = new ArrayList<>();
            for (int chassis = WrightTier.SCOUT; chassis <= WrightTier.APEX; chassis++) {
                for (int rotor = WrightTier.SCOUT; rotor <= chassis; rotor++) {
                    for (int fabricator = WrightTier.SCOUT; fabricator <= chassis; fabricator++) {
                        for (int core = WrightTier.SCOUT; core <= chassis; core++) {
                            all.add(stack(new Loadout(rotor, fabricator, core, chassis), "", 1));
                        }
                    }
                }
            }
            variants = List.copyOf(all);
        }
        return variants.stream().map(ItemStack::copy).toList();
    }

    private static List<ItemStack> variants;

    /** A wright with every part at {@code tier}. */
    public static ItemStack tierStack(int tier) {
        return stack(new Loadout(tier, tier, tier, tier), "", 1);
    }

    public static Loadout parts(ItemStack stack) {
        Loadout parts = stack.get(ModDataComponents.WRIGHT_PARTS.get());
        if (parts != null) {
            return parts;
        }
        Integer retired = stack.get(ModDataComponents.RETIRED_WRIGHT_TIER.get());
        return retired == null ? Loadout.SCOUT : Loadout.SCOUT.with(PartSlot.ROTOR, Math.max(WrightTier.SCOUT, retired));
    }

    public static void writeParts(ItemStack stack, Loadout parts) {
        stack.remove(ModDataComponents.RETIRED_WRIGHT_TIER.get());
        if (parts == null || parts.isStock()) {
            stack.remove(ModDataComponents.WRIGHT_PARTS.get());
        } else {
            stack.set(ModDataComponents.WRIGHT_PARTS.get(), parts);
        }
    }

    public static String nameOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        return Swarm.cleanName(stack.get(ModDataComponents.WRIGHT_NAME.get()));
    }

    public static void writeName(ItemStack stack, String name) {
        String clean = Swarm.cleanName(name);
        if (clean.isBlank()) {
            stack.remove(ModDataComponents.WRIGHT_NAME.get());
        } else {
            stack.set(ModDataComponents.WRIGHT_NAME.get(), clean);
        }
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && stack.has(ModDataComponents.RETIRED_WRIGHT_TIER.get())) {
            writeParts(stack, parts(stack));
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        Loadout parts = parts(stack);
        int color = WrightTier.textColor(parts.topTier()) & 0xFFFFFF;
        String called = nameOf(stack);
        if (!called.isBlank()) {
            return Component.translatable("screen.wrights.drone_named", called).withColor(color);
        }
        return Component.translatable("item.wrights.wright").withColor(color);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Loadout parts = parts(stack);
        for (PartSlot slot : PartSlot.UPGRADE_ORDER) {
            int tier = parts.tier(slot);
            net.minecraft.network.chat.MutableComponent fitted = Component.translatable(slot.fittedKey(tier)).withColor(WrightTier.textColor(tier) & 0xFFFFFF);
            if (slot == PartSlot.ROTOR && parts.rotors() > 0 && parts.rotors() < Loadout.ROTORS) {
                fitted.append(Component.translatable("item.wrights.wright.rotors", parts.rotors(), Loadout.ROTORS).withStyle(ChatFormatting.GOLD));
            }
            tooltip.add(Component.translatable("item.wrights.wright.part", Component.translatable(slot.nameKey()), fitted)
                    .withStyle(ChatFormatting.GRAY));
            if (!parts.has(slot)) {
                continue;
            }
            for (Component line : WrightPartItem.stats(slot, tier)) {
                tooltip.add(Component.literal("  ").append(line).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        if (!parts.complete()) {
            tooltip.add(Component.translatable("item.wrights.wright.incomplete").withColor(0xFFA62B));
        } else {
            tooltip.add(energyLine(parts));
        }
        tooltip.add(Component.translatable("item.wrights.wright.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    /**
     * Place cost after this wright's rotor, fabricator and core, plus the same cost for a full
     * actions/tick burst. Amount and FE stay white.
     */
    public static Component energyLine(Loadout parts) {
        int base = WrightsConfig.ENERGY.get() ? WrightsConfig.ENERGY_PLACE.get() : 0;
        int perAction = WrightTier.energyCost(base, parts.rotor(), parts.fabricator(), parts.core());
        int fullTick = perAction * WrightTier.actionsPerTick(parts.fabricator());
        return Component.translatable(
                "item.wrights.wright.energy",
                PortEnergy.fe(perAction),
                PortEnergy.fe(fullTick)).withStyle(ChatFormatting.GRAY);
    }

    /** Left-click another wright with the same upgrades onto this stack: merge up to 64, ignoring names. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
        if (action == ClickAction.PRIMARY && sameUpgrades(stack, other) && slot.allowModification(player)
                && !ItemStack.isSameItemSameComponents(stack, other)) {
            int room = Math.max(0, stack.getMaxStackSize() - stack.getCount());
            if (room <= 0 || other.isEmpty()) {
                return true;
            }
            int move = Math.min(room, other.getCount());
            stack.grow(move);
            other.shrink(move);
            access.set(other);
            slot.setChanged();
            return true;
        }
        if (action != ClickAction.SECONDARY || !(other.getItem() instanceof WrightPartItem part) || !slot.allowModification(player)) {
            return false;
        }
        Loadout parts = parts(stack);
        PartSlot partSlot = part.slot();
        int fitted = parts.tier(partSlot);
        if (parts.full(partSlot, part.tier())) {
            return true;
        }
        int count = parts.needFor(partSlot, part.tier());
        int backCount = parts.backFor(partSlot, part.tier());
        com.wrights.research.ResearchNode locked = com.wrights.research.Research.partNode(partSlot, part.tier());
        if (!com.wrights.research.Research.has(player, locked)) {
            if (player.level().isClientSide) {
                player.displayClientMessage(com.wrights.research.Research.needs(locked).copy().withStyle(net.minecraft.ChatFormatting.RED), true);
            }
            return true;
        }
        if (!parts.allows(partSlot, part.tier()) || other.getCount() < count) {
            if (player.level().isClientSide) {
                player.displayClientMessage(!parts.allows(partSlot, part.tier())
                        ? (partSlot == PartSlot.CHASSIS
                                ? Component.translatable("message.wrights.chassis_under_parts", Component.translatable(partSlot.fittedKey(part.tier())),
                                        Component.translatable(WrightTier.nameKey(parts.topPart())))
                                : Component.translatable("message.wrights.part_over_chassis", Component.translatable(PartSlot.CHASSIS.fittedKey(parts.chassis()))))
                        : Component.translatable("message.wrights.part_need_count", count, Component.translatable(partSlot.fittedKey(part.tier()))), true);
            }
            return true;
        }
        ItemStack target = stack.getCount() > 1 ? stack.split(1) : stack;
        writeParts(target, parts.fit(partSlot, part.tier()));
        other.shrink(count);
        Item backItem = partSlot.item(fitted);
        ItemStack back = backItem == null || backCount <= 0 ? ItemStack.EMPTY : new ItemStack(backItem, backCount);
        if (back.isEmpty()) {
            if (other.isEmpty()) {
                access.set(ItemStack.EMPTY);
            }
        } else if (other.isEmpty()) {
            access.set(back);
        } else {
            hand(player, back);
        }
        if (target != stack) {
            hand(player, target);
        }
        slot.setChanged();
        player.playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.8F, 1.2F);
        return true;
    }

    private static void hand(Player player, ItemStack stack) {
        if (!player.getInventory().add(stack) && !stack.isEmpty() && !player.level().isClientSide) {
            player.drop(stack, false);
        }
    }
}
