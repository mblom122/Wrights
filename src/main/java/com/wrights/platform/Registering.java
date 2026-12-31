package com.wrights.platform;

import com.mojang.serialization.Codec;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
//? if >=26.1 {
/*import com.wrights.WrightsMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.TicketType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Function;
*///?}

import java.util.function.Predicate;

/** Tells the game what the mod has. Newer versions want each block and item to know its own name while it is made. */
public final class Registering {
    private Registering() {}

    //? if >=26.1 {
    /*// The name of the block or item that is being made. Mods are started from several threads.
    private static final ThreadLocal<Identifier> NOW = new ThreadLocal<>();

    public static void start(IEventBus bus) {
        DeferredRegister<EntityDataSerializer<?>> synced = DeferredRegister.create(NeoForgeRegistries.Keys.ENTITY_DATA_SERIALIZERS, WrightsMod.MOD_ID);
        synced.register("tag", () -> SyncedTag.TAG);
        synced.register(bus);
        DeferredRegister<TicketType> tickets = DeferredRegister.create(Registries.TICKET_TYPE, WrightsMod.MOD_ID);
        tickets.register("port_wake", () -> WakeTicket.TYPE);
        tickets.register(bus);
    }

    public static DeferredRegister.Blocks blocks(String mod) { return new NamedBlocks(mod); }
    public static DeferredRegister.Items items(String mod) { return new NamedItems(mod); }
    public static BlockBehaviour.Properties block() { return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, NOW.get())); }
    public static Item.Properties item() { return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, NOW.get())); }
    public static Item.Properties itemOfBlock() { return item().useBlockDescriptionPrefix(); }

    public static <T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> maker, Block... blocks) {
        return new BlockEntityType<>(maker, blocks);
    }

    public static <T extends Entity> EntityType<T> entity(EntityType.Builder<T> builder, String name) {
        return builder.build(ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(WrightsMod.MOD_ID, name)));
    }

    public static <T> AttachmentType<T> saved(AttachmentType.Builder<T> builder, Codec<T> codec, Predicate<? super T> when) { return builder.serialize(codec.fieldOf("value"), when).build(); }

    private static <T> Function<Identifier, T> named(Function<Identifier, ? extends T> make) {
        return id -> {
            NOW.set(id);
            try {
                return make.apply(id);
            } finally {
                NOW.remove();
            }
        };
    }

    private static final class NamedBlocks extends DeferredRegister.Blocks {
        private NamedBlocks(String mod) { super(mod); }

        @Override
        public <B extends Block> DeferredBlock<B> register(String name, Function<Identifier, ? extends B> make) { return super.register(name, Registering.<B>named(make)); }
    }

    private static final class NamedItems extends DeferredRegister.Items {
        private NamedItems(String mod) { super(mod); }

        @Override
        public <I extends Item> DeferredItem<I> register(String name, Function<Identifier, ? extends I> make) { return super.register(name, Registering.<I>named(make)); }
    }
    *///?} else {
    /** Registers what only some game versions need. */
    public static void start(IEventBus bus) { }

    public static DeferredRegister.Blocks blocks(String mod) { return DeferredRegister.createBlocks(mod); }
    public static DeferredRegister.Items items(String mod) { return DeferredRegister.createItems(mod); }

    /** The start of a block's or an item's properties. Only for use where it is registered. */
    public static BlockBehaviour.Properties block() { return BlockBehaviour.Properties.of(); }
    public static Item.Properties item() { return new Item.Properties(); }
    /** For the item of a block, which has the name of the block. */
    public static Item.Properties itemOfBlock() { return new Item.Properties(); }

    /** What the given blocks remember. */
    public static <T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> maker, Block... blocks) {
        return BlockEntityType.Builder.of(maker, blocks).build(null);
    }

    public static <T extends Entity> EntityType<T> entity(EntityType.Builder<T> builder, String name) { return builder.build(name); }

    /** Something kept on a chunk or an entity, saved when {@code when} says so. */
    public static <T> AttachmentType<T> saved(AttachmentType.Builder<T> builder, Codec<T> codec, Predicate<? super T> when) { return builder.serialize(codec, when).build(); }
    //?}
}
