package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import com.wrights.WrightsMod;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.platform.Stacks;

/**
 * Keeps chest items that are heavier than one item may be out of every player's slots. No chest is broken into such
 * an item any more, but a world may hold one from before there was a limit, and enough of them in one inventory
 * throw the player out of the game at every login. Such an item is taken out of the player's slots and ender chest
 * when the player's data is read, before anything is sent, and opened at the player's feet: what it holds lies
 * there as ordinary stacks, with the empty chest.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class RoleChestWeights {
    private static final String HELD_BACK = "wrights_heavy_chests";
    /** A player's slots are looked through this often for a chest that is too heavy. */
    private static final int EVERY = 40;

    private RoleChestWeights() {
    }

    /** Takes every chest item that is too heavy out of these slots. */
    public static List<ItemStack> takeHeavy(Container slots, net.minecraft.core.RegistryAccess registries) {
        List<ItemStack> heavy = new ArrayList<>();
        for (int slot = 0; slot < slots.getContainerSize(); slot++) {
            ItemStack stack = slots.getItem(slot);
            if (stack.getItem() instanceof RoleChestItem && RoleChestItem.filled(stack) && RoleChestItem.tooHeavy(stack, registries)) {
                heavy.add(slots.removeItemNoUpdate(slot));
            }
        }
        return heavy;
    }

    /** What the chest item holds, as stacks that can lie on the ground, and the chest itself, empty and with its set-up. */
    public static List<ItemStack> opened(ItemStack chest, net.minecraft.core.RegistryAccess registries) {
        List<ItemStack> out = new ArrayList<>();
        CustomData inside = chest.get(DataComponents.BLOCK_ENTITY_DATA);
        ListTag unreadable = new ListTag();
        if (inside != null) {
            CompoundTag data = inside.copyTag();
            ListTag slots = Nbt.getList(data, RoleChestBlockEntity.STORED, Tag.TAG_COMPOUND);
            for (int i = 0; i < slots.size(); i++) {
                CompoundTag entry = Nbt.getCompound(slots, i);
                ItemStack item = Stacks.parse(registries, Nbt.getCompound(entry, RoleChestBlockEntity.ITEM)).orElse(ItemStack.EMPTY);
                long count = Nbt.getInt(entry, RoleChestBlockEntity.COUNT);
                if (item.isEmpty() || count <= 0) {
                    unreadable.add(entry.copy());
                    continue;
                }
                for (; count > 0; count -= item.getMaxStackSize()) {
                    out.add(item.copyWithCount((int) Math.min(count, item.getMaxStackSize())));
                }
            }
            if (Nbt.contains(data, RoleChestBlockEntity.UPGRADE, Tag.TAG_COMPOUND)) {
                Stacks.parse(registries, Nbt.getCompound(data, RoleChestBlockEntity.UPGRADE)).ifPresent(out::add);
            }
        }
        // The chest keeps its set-up, and what could not be read as an item, which cannot lie on the ground as a stack.
        ItemStack empty = chest.copy();
        empty.remove(DataComponents.BLOCK_ENTITY_DATA);
        if (!unreadable.isEmpty()) {
            CompoundTag kept = new CompoundTag();
            kept.put(RoleChestBlockEntity.STORED, unreadable);
            net.minecraft.world.level.block.entity.BlockEntity.addEntityType(kept, com.wrights.block.ModBlockEntities.ROLE_CHEST.get());
            empty.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(kept));
        }
        if (!RoleChestItem.filled(empty)) {
            // Back to what a plain chest has: it stacks again.
            empty.set(DataComponents.MAX_STACK_SIZE, empty.getItem().getDefaultMaxStackSize());
        }
        out.add(empty);
        return out;
    }

    /** Before the game sends the player anything: heavy chests leave the slots and wait in the player's own saved data. */
    @SubscribeEvent
    public static void onLoad(PlayerEvent.LoadFromFile event) {
        Player player = event.getEntity();
        List<ItemStack> heavy = takeHeavy(player.getInventory(), player.registryAccess());
        heavy.addAll(takeHeavy(player.getEnderChestInventory(), player.registryAccess()));
        if (heavy.isEmpty()) {
            return;
        }
        ListTag waiting = Nbt.getList(player.getPersistentData(), HELD_BACK, Tag.TAG_COMPOUND);
        for (ItemStack stack : heavy) {
            waiting.add(Stacks.save(stack, player.registryAccess()));
        }
        player.getPersistentData().put(HELD_BACK, waiting);
        WrightsMod.LOGGER.warn("{} chests that hold too much for one item were taken out of the slots of {}; they are opened at the player's feet", heavy.size(), Players.name(player.getGameProfile()));
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % EVERY != 0) {
            return;
        }
        List<ItemStack> heavy = takeHeavy(player.getInventory(), player.registryAccess());
        if (Nbt.contains(player.getPersistentData(), HELD_BACK, Tag.TAG_LIST)) {
            ListTag waiting = Nbt.getList(player.getPersistentData(), HELD_BACK, Tag.TAG_COMPOUND);
            for (int i = 0; i < waiting.size(); i++) {
                Stacks.parse(player.registryAccess(), Nbt.getCompound(waiting, i)).ifPresent(heavy::add);
            }
            player.getPersistentData().remove(HELD_BACK);
        }
        if (heavy.isEmpty()) {
            return;
        }
        for (ItemStack chest : heavy) {
            for (ItemStack stack : opened(chest, player.registryAccess())) {
                ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY() + 0.5D, player.getZ(), stack);
                item.setDefaultPickUpDelay();
                player.level().addFreshEntity(item);
            }
        }
        Players.tell(player, Component.translatable("item.wrights.role_chest.opened", heavy.size()), false);
    }
}
