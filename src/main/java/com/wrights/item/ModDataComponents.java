package com.wrights.item;

import com.mojang.serialization.Codec;
import com.wrights.WrightsMod;
import com.wrights.drone.Loadout;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, WrightsMod.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ControllerData>> CONTROLLER =
            DATA_COMPONENTS.registerComponentType("controller", builder -> builder
                    .persistent(ControllerData.CODEC)
                    .networkSynchronized(ControllerData.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.wrights.drone.Swarm>> SWARM =
            DATA_COMPONENTS.registerComponentType("swarm", builder -> builder
                    .persistent(com.wrights.drone.Swarm.CODEC)
                    .networkSynchronized(com.wrights.drone.Swarm.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CompoundTag>> BLUEPRINT =
            DATA_COMPONENTS.registerComponentType("blueprint", builder -> builder
                    .persistent(CompoundTag.CODEC)
                    .networkSynchronized(ByteBufCodecs.TRUSTED_COMPOUND_TAG));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CompoundTag>> FOLDER =
            DATA_COMPONENTS.registerComponentType("blueprint_folder", builder -> builder
                    .persistent(CompoundTag.CODEC)
                    .networkSynchronized(ByteBufCodecs.TRUSTED_COMPOUND_TAG));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> WRIGHT_NAME =
            DATA_COMPONENTS.registerComponentType("wright_name", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.stringUtf8(32)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PORT_NAME =
            DATA_COMPONENTS.registerComponentType("port_name", builder -> builder
                    .persistent(Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.stringUtf8(32)));

    /** Access point this controller was linked to, the same way a wireless terminal stores its link. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GlobalPos>> AE_LINK =
            DATA_COMPONENTS.registerComponentType("ae_link", builder -> builder
                    .persistent(GlobalPos.CODEC)
                    .networkSynchronized(GlobalPos.STREAM_CODEC));

    /** Parts fitted to a wright item. Absent on a Basic wright. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Loadout>> WRIGHT_PARTS =
            DATA_COMPONENTS.registerComponentType("wright_parts", builder -> builder
                    .persistent(Loadout.CODEC)
                    .networkSynchronized(Loadout.STREAM_CODEC));

    /** What is in a wright's module slots. Absent while all are empty. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.wrights.drone.WrightModules>> WRIGHT_MODULES =
            DATA_COMPONENTS.registerComponentType("wright_modules", builder -> builder
                    .persistent(com.wrights.drone.WrightModules.CODEC)
                    .networkSynchronized(com.wrights.drone.WrightModules.STREAM_CODEC));

    /** Rotor tier on wright items saved before parts. Registered so those stacks still load; read once into {@link #WRIGHT_PARTS}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> RETIRED_WRIGHT_TIER =
            DATA_COMPONENTS.registerComponentType("wright_tier", builder -> builder
                    .persistent(Codec.INT));

    /** Forge Energy stored on a wrightport / personal wrightport item (0 when empty or newly crafted). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PORT_ENERGY =
            DATA_COMPONENTS.registerComponentType("port_energy", builder -> builder
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /** Modules fitted to a controller. Absent while every slot is empty. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> MODULES =
            DATA_COMPONENTS.registerComponentType("controller_modules", builder -> builder
                    .persistent(com.wrights.platform.Stacks.CONTENTS)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC));

    /**
     * Tier a wrightport item had, 1 to 3, from before ports took upgrades. Only read to turn an old
     * port's tier into upgrades ({@link PortUpgrades#migrate}); nothing writes it any more.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PORT_TIER =
            DATA_COMPONENTS.registerComponentType("port_tier", builder -> builder
                    .persistent(Codec.intRange(1, 3))
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    /** What a personal wrightport holds besides wrights: its generator modules, then its fuel. See {@link PortItems}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> PORT_ITEMS =
            DATA_COMPONENTS.registerComponentType("port_items", builder -> builder
                    .persistent(com.wrights.platform.Stacks.CONTENTS)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC));

    /** The fuel item a Fuel Generator Module is burning now. Absent while nothing burns. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PortBurn>> PORT_BURN =
            DATA_COMPONENTS.registerComponentType("port_burn", builder -> builder
                    .persistent(PortBurn.CODEC)
                    .networkSynchronized(PortBurn.STREAM_CODEC));

    /** On a personal wrightport whose Fusion Core has started. Gone again when the core is taken out. See {@link com.wrights.energy.FusionCore}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> FUSION_LIT =
            DATA_COMPONENTS.registerComponentType("fusion_lit", builder -> builder
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL));

    private ModDataComponents() {
    }
}
