package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.wrights.block.RoleChestBlockEntity;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestTag;
import com.wrights.platform.Nbt;
import com.wrights.platform.Stacks;

import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.DamageTypeTags;

/**
 * The item of a Dump, Storage, Supply or Request Chest. A chest that held anything when it was broken is one item
 * that carries all of it, as a shulker box does: what lay in every slot, the Stack Upgrade, and how the chest was
 * set up. Such an item does not stack, is not lost to fire, lava, cactus or explosions, never fades away on the
 * ground, and goes into no chest of the mod, no shulker box and no bundle.
 */
public class RoleChestItem extends BlockItem {
    /** Where, in the item's own data, the chest's set-up is kept: name, label, filter and priority. */
    public static final String SETTINGS = "wrights_chest";
    /**
     * The most a chest's contents may weigh, by the game's own count of the data's size, for the chest to become
     * one item, whatever its bytes are: see {@link #MAX_PACKED} and {@link #MAX_PLAIN} for the limits that are met
     * first. The game refuses to read more than 2 097 152 of this count for one piece of data sent to a client;
     * this is a quarter of it. The count is two to five times the bytes that are sent: a chest at this limit is
     * between 100 000 and 230 000 bytes on the wire. Measured: a full chest of ordinary items counts about 36 000,
     * and 54 slots of swords with every enchantment there is count 337 000. 54 slots of full written books count
     * 9 470 000, which is 4.3 MB on the wire and more than the game will send.
     */
    public static final int MAX_SIZE = 500_000;
    private static final int SHOWN = 5;

    public RoleChestItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** Whether this is a chest item that carries contents or a set-up. */
    public static boolean filled(ItemStack stack) {
        if (!(stack.getItem() instanceof RoleChestItem)) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return stack.has(DataComponents.BLOCK_ENTITY_DATA) || data != null && data.contains(SETTINGS);
    }

    /** Whether the tag says more about a chest than its role: a name, a label, a filter or a priority. */
    public static boolean setUp(@Nullable ChestTag tag) {
        return tag != null && (!tag.name().isEmpty() || tag.priority() != 0 || !tag.label().equals(ChestLabel.DEFAULT) || !tag.filter().equals(ChestFilter.any()));
    }

    /**
     * The chest as one item, with everything in it. The chest itself is not changed.
     *
     * @param tag the chest's tag, or null when it has none
     */
    public static ItemStack pack(RoleChestBlockEntity chest, @Nullable ChestTag tag, HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(chest.getBlockState().getBlock());
        if (chest.holdsAnything()) {
            chest.saveToItem(stack, registries);
            // Who placed it is not a part of what it holds: the next one to place it is its placer.
            CustomData.update(DataComponents.BLOCK_ENTITY_DATA, stack, data -> data.remove(RoleChestBlockEntity.PLACER));
        }
        if (setUp(tag)) {
            CompoundTag settings = new CompoundTag();
            settings.put("filter", tag.filter().save());
            settings.putInt("priority", tag.priority());
            settings.putString("name", tag.name());
            tag.label().save(settings);
            CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.put(SETTINGS, settings));
        }
        if (filled(stack)) {
            stack.set(DataComponents.MAX_STACK_SIZE, 1);
        }
        return stack;
    }

    /** The tag with the set-up this item carries, or the tag as it is when the item carries none. */
    public static ChestTag restore(ItemStack stack, ChestTag tag) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(SETTINGS)) {
            return tag;
        }
        CompoundTag settings = Nbt.getCompound(data.copyTag(), SETTINGS);
        String name = Nbt.getString(settings, "name");
        return tag.withFilter(ChestFilter.load(Nbt.getCompound(settings, "filter"))).withPriority(Math.clamp(Nbt.getInt(settings, "priority"), -99, 99))
                .withName(name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name).withLabel(ChestLabel.load(settings));
    }

    /**
     * The most a chest item may be in bytes when it is compressed alone, as the game compresses what it sends. The
     * game refuses a compressed message of 2 MiB, and a player who is sent one is thrown out, at every login
     * again. The largest message of items is a double chest with the player's own slots under it and one on the
     * cursor: 91 items. 91 of the heaviest chest items, with text that does not compress, are 1.64 MB at this limit.
     */
    public static final int MAX_PACKED = 18_000;
    /**
     * The most a chest item may be in bytes before it is compressed: 91 of them stay under the 8 MiB the game
     * unpacks in one message. Things that compress well, such as many tools with the same enchantments, meet this
     * limit first.
     */
    public static final int MAX_PLAIN = 90_000;

    /**
     * How heavy an item is to send.
     *
     * @param plain  its bytes as the game writes it
     * @param packed those bytes compressed alone, as the game compresses a message
     */
    public record Weight(int plain, int packed) {
        public boolean within(int plainRoom, int packedRoom) {
            return plain <= MAX_PLAIN - plainRoom && packed <= MAX_PACKED - packedRoom;
        }
    }

    public static Weight weight(ItemStack stack, net.minecraft.core.RegistryAccess registries) {
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), registries);
        try {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
            byte[] plain = new byte[buf.readableBytes()];
            buf.readBytes(plain);
            java.util.zip.Deflater deflater = new java.util.zip.Deflater();
            try {
                deflater.setInput(plain);
                deflater.finish();
                byte[] out = new byte[8192];
                int total = 0;
                while (!deflater.finished()) {
                    total += deflater.deflate(out);
                }
                return new Weight(plain.length, total);
            } finally {
                deflater.end();
            }
        } finally {
            buf.release();
        }
    }

    /** The item compressed alone: how many bytes. */
    public static int packed(ItemStack stack, net.minecraft.core.RegistryAccess registries) {
        return weight(stack, registries).packed();
    }

    /** Whether the item is more than one item may be. The game's own count of its data is asked first, which is quick and never less than its bytes. */
    public static boolean tooHeavy(ItemStack stack, net.minecraft.core.RegistryAccess registries) {
        int size = size(stack);
        return size > MAX_SIZE || size > MAX_PACKED && !weight(stack, registries).within(0, 0);
    }

    /** How much the item's data weighs, by the game's own count. See {@link #MAX_SIZE}. */
    public static int size(ItemStack stack) {
        int size = 0;
        CustomData inside = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (inside != null) {
            size += inside.getUnsafe().sizeInBytes();
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            size += data.getUnsafe().sizeInBytes();
        }
        return size;
    }

    /** One line of what a filled chest item holds. */
    public record Held(ItemStack item, long count) {
    }

    /** What the item holds, one entry for each kind in the order of the slots, and the Stack Upgrade or an empty stack. */
    /** Whether a saved slot names an item this game has. One it does not have is kept in the chest, and is not read here. */
    private static boolean known(CompoundTag entry) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(Nbt.getString(Nbt.getCompound(entry, RoleChestBlockEntity.ITEM), "id"));
        return id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id);
    }

    /** How many of the chest's slots hold something this game cannot read. */
    public static int unknown(ItemStack stack) {
        CustomData inside = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (inside == null) {
            return 0;
        }
        ListTag slots = Nbt.getList(inside.getUnsafe(), RoleChestBlockEntity.STORED, Tag.TAG_COMPOUND);
        int unknown = 0;
        for (int i = 0; i < slots.size(); i++) {
            unknown += known(Nbt.getCompound(slots, i)) ? 0 : 1;
        }
        return unknown;
    }

    public static List<Held> held(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        List<Held> held = new ArrayList<>();
        CustomData inside = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (inside == null || registries == null) {
            return held;
        }
        ListTag slots = Nbt.getList(inside.getUnsafe(), RoleChestBlockEntity.STORED, Tag.TAG_COMPOUND);
        for (int i = 0; i < slots.size(); i++) {
            CompoundTag entry = Nbt.getCompound(slots, i);
            if (!known(entry)) {
                continue;
            }
            ItemStack item = Stacks.parse(registries, Nbt.getCompound(entry, RoleChestBlockEntity.ITEM)).orElse(ItemStack.EMPTY);
            int count = Nbt.getInt(entry, RoleChestBlockEntity.COUNT);
            if (item.isEmpty() || count <= 0) {
                continue;
            }
            boolean added = false;
            for (int at = 0; at < held.size() && !added; at++) {
                if (ItemStack.isSameItemSameComponents(held.get(at).item(), item)) {
                    held.set(at, new Held(held.get(at).item(), held.get(at).count() + count));
                    added = true;
                }
            }
            if (!added) {
                held.add(new Held(item, count));
            }
        }
        return held;
    }

    /** The Stack Upgrade in a filled chest item, or an empty stack. */
    public static ItemStack upgrade(ItemStack stack, @Nullable HolderLookup.Provider registries) {
        CustomData inside = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (inside == null || registries == null || !inside.contains(RoleChestBlockEntity.UPGRADE)) {
            return ItemStack.EMPTY;
        }
        return Stacks.parse(registries, Nbt.getCompound(inside.getUnsafe(), RoleChestBlockEntity.UPGRADE)).orElse(ItemStack.EMPTY);
    }

    /** How many of the chest's slots hold something. */
    public static int usedSlots(ItemStack stack) {
        CustomData inside = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return inside == null ? 0 : Nbt.getList(inside.getUnsafe(), RoleChestBlockEntity.STORED, Tag.TAG_COMPOUND).size();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        if (!filled(stack)) {
            return;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.contains(SETTINGS)) {
            String name = Nbt.getString(Nbt.getCompound(data.getUnsafe(), SETTINGS), "name");
            if (!name.isEmpty()) {
                lines.add(Component.translatable("item.wrights.role_chest.label", name).withStyle(ChatFormatting.AQUA));
            }
            lines.add(Component.translatable("item.wrights.role_chest.set_up").withStyle(ChatFormatting.DARK_GRAY));
        }
        ItemStack upgrade = upgrade(stack, context.registries());
        if (!upgrade.isEmpty()) {
            lines.add(Component.translatable("item.wrights.role_chest.upgrade", upgrade.getHoverName()).withStyle(ChatFormatting.GOLD));
        }
        List<Held> held = held(stack, context.registries());
        for (int i = 0; i < Math.min(SHOWN, held.size()); i++) {
            lines.add(Component.translatable("item.wrights.role_chest.holds", held.get(i).item().getHoverName(), Long.toString(held.get(i).count())).withStyle(ChatFormatting.GRAY));
        }
        if (held.size() > SHOWN) {
            lines.add(Component.translatable("item.wrights.role_chest.more", held.size() - SHOWN).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        int unknown = unknown(stack);
        if (unknown > 0) {
            lines.add(Component.translatable("item.wrights.role_chest.unknown", unknown).withStyle(ChatFormatting.GOLD));
        }
        if (stack.has(DataComponents.BLOCK_ENTITY_DATA)) {
            lines.add(Component.translatable("item.wrights.role_chest.place").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** A filled chest shows how many of its slots are in use, as a bar under the item. */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return usedSlots(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.clamp(Math.round(13.0F * usedSlots(stack) / RoleChestBlockEntity.SLOTS), 1, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x3FD0E0;
    }

    /** Nothing but the void and a command that kills takes a filled chest from the ground. */
    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return !filled(stack) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    /** A filled chest on the ground never fades away. */
    @Override
    public int getEntityLifespan(ItemStack stack, Level level) {
        return filled(stack) ? Integer.MAX_VALUE : super.getEntityLifespan(stack, level);
    }

    /** Not into a shulker box or a bundle: a chest in a chest in a chest would grow without end. */
    @Override
    public boolean canFitInsideContainerItems(ItemStack stack) {
        return !filled(stack);
    }
}
