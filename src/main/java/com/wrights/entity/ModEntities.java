package com.wrights.entity;

import com.wrights.WrightsMod;
import com.wrights.platform.Registering;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, WrightsMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<DroneEntity>> DRONE = ENTITIES.register("drone", () -> Registering.entity(EntityType.Builder
            .<DroneEntity>of(DroneEntity::new, MobCategory.MISC)
            .sized(0.225F, 0.1125F)
            .clientTrackingRange(10)
            .updateInterval(1)
            .fireImmune(), "drone"));

    private ModEntities() {
    }
}
