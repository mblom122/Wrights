package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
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
import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.Loadout;
import com.wrights.drone.ModuleHand;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.PartSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.drone.WrightTier;
import com.wrights.energy.PortEnergy;
import com.wrights.research.WorkLevels;
import com.wrights.platform.Results;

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

    /** Same item, same fitted parts and the same other components, ignoring custom names. */
    public static boolean sameUpgrades(ItemStack a, ItemStack b) {
        return a != null && b != null && !a.isEmpty() && !b.isEmpty()
                && a.getItem() instanceof WrightItem && b.getItem() instanceof WrightItem
                && parts(a).equals(parts(b)) && extra(a).equals(extra(b));
    }

    public static ItemStack stack(Loadout parts, String name, int count) {
        ItemStack stack = new ItemStack(ModItems.WRIGHT.get(), count);
        writeParts(stack, parts);
        writeName(stack, name);
        return stack;
    }

    public static ItemStack stack(Swarm.Unit unit) {
        ItemStack stack = stack(unit.parts(), unit.name(), 1);
        stack.applyComponents(unit.extra());
        return stack;
    }

    /** What the item carries besides its parts and its name. */
    public static DataComponentPatch extra(ItemStack stack) {
        return stack.getComponentsPatch().forget(type -> type == ModDataComponents.WRIGHT_PARTS.get() || type == ModDataComponents.WRIGHT_NAME.get()
                || type == ModDataComponents.RETIRED_WRIGHT_TIER.get());
    }

    /** One unnamed wright of every allowed part combination, all Scout first. Used to match stored wrights. */
    public static List<ItemStack> variants() {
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
        return List.copyOf(all);
    }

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
        if (!level.isClientSide() && stack.has(ModDataComponents.RETIRED_WRIGHT_TIER.get())) {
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

    /** Sneaking takes the modules off it. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!player.isSecondaryUseActive() || WrightModules.of(player.getItemInHand(hand)).isEmpty()) {
            return super.use(level, player, hand);
        }
        if (player instanceof ServerPlayer server) {
            ModuleHand.empty(server, hand);
        }
        return Results.done(player.getItemInHand(hand), level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Loadout parts = parts(stack);
        tooltip.add(WrightTier.called(parts.chassis()).copy().withColor(WrightTier.textColor(parts.chassis()) & 0xFFFFFF));
        for (PartSlot slot : PartSlot.UPGRADE_ORDER) {
            int tier = parts.tier(slot);
            net.minecraft.network.chat.MutableComponent fitted = Component.translatable(slot.onWrightKey(tier)).withColor(WrightTier.textColor(tier) & 0xFFFFFF);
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
        WrightModules modules = WrightModules.of(stack);
        for (ModuleSlot slot : ModuleSlot.values()) {
            if (modules.has(slot)) {
                tooltip.add(Component.translatable("item.wrights.wright.part", Component.translatable(slot.nameKey()),
                        modules.in(slot).getHoverName().copy().withStyle(ChatFormatting.WHITE)).withStyle(ChatFormatting.GRAY));
            }
        }
        if (!modules.isEmpty()) {
            tooltip.add(Component.translatable("item.wrights.wright.modules_off").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!parts.complete()) {
            tooltip.add(Component.translatable("item.wrights.wright.incomplete").withColor(0xFFA62B));
        } else {
            tooltip.add(energyLine(parts));
        }
        if (!AssemblyPlan.whole(parts)) {
            tooltip.add(Component.translatable("item.wrights.wright.make_whole").withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable("item.wrights.wright.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    /**
     * Place cost after this wright's rotor, fabricator and core, plus the same cost for a full
     * actions/tick burst. Amount and FE stay white.
     */
    public static Component energyLine(Loadout parts) {
        int base = WrightsConfig.placementEnergy();
        int perAction = WrightTier.energyCost(base, parts.rotor(), parts.fabricator(), parts.core());
        int fullTick = perAction * WorkLevels.known(parts.fabricator());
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
        return false;
    }
}
