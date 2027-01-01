package com.wrights.compat.jade;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import com.wrights.drone.WrightTier;
import com.wrights.entity.DroneEntity;

import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/** What a wright is, carries and waits for, and how far its job has come. */
public enum WrightJadeTooltip implements IEntityComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
        if (accessor.getEntity() instanceof DroneEntity drone) {
            tooltip.add(WrightTier.numbered(Component.translatable("jade.wrights.tier", Component.translatable(WrightTier.nameKey(drone.rotor()))), drone.rotor()));
            if (drone.carrying()) {
                tooltip.add(Component.translatable("hud.wrights.info_wright_carry", com.wrights.drone.carry.CarryLook.name(drone.carryLook())));
            }
            int reason = drone.waitReason();
            boolean waitingItemsOrFloor = reason == DroneEntity.WAIT_ITEMS || reason == DroneEntity.WAIT_FLOOR;
            // Wait line already names the stuck block — skip a duplicate "Placing".
            if (!drone.currentBlock().isEmpty() && !waitingItemsOrFloor) {
                tooltip.add(Component.translatable("hud.wrights.info_wright_placing", drone.currentBlock().getHoverName()));
            }
            if (!drone.nextBlock().isEmpty()) {
                tooltip.add(Component.translatable("hud.wrights.info_wright_next", drone.nextBlock().getHoverName()));
            }
            Component waiting = waitLine(drone);
            if (waiting != null) {
                tooltip.add(waiting);
            }
        }
        WrightJadeProvider.INSTANCE.decodeFromData(accessor).ifPresent(status -> {
            tooltip.add(Component.translatable(status.kind().key(), status.name()));
            int percent = Mth.clamp(status.done() * 100 / Math.max(1, status.total()), 0, 100);
            if (status.held() > 0) {
                tooltip.add(Component.translatable("hud.wrights.job_detail_held", status.done(), status.total(), percent, status.skipped(), status.held()));
            } else {
                tooltip.add(Component.translatable("hud.wrights.job_detail", status.done(), status.total(), percent, status.skipped()));
            }
            tooltip.add(Component.translatable("jade.wrights.size", status.sizeX(), status.sizeY(), status.sizeZ()));
        });
    }

    private static Component waitLine(DroneEntity drone) {
        int reason = drone.waitReason();
        boolean named = !drone.currentBlock().isEmpty();
        return switch (reason) {
            case DroneEntity.WAIT_FLOOR -> named
                    ? Component.translatable("hud.wrights.info_wright_wait_floor_named", drone.currentBlock().getHoverName())
                    : Component.translatable("hud.wrights.info_wright_wait_floor");
            case DroneEntity.WAIT_ITEMS -> named
                    ? Component.translatable("hud.wrights.info_wright_wait_items_named", drone.currentBlock().getHoverName())
                    : Component.translatable("hud.wrights.info_wright_wait_items");
            case DroneEntity.WAIT_CHUNK -> Component.translatable("hud.wrights.info_wright_wait_chunk");
            case DroneEntity.WAIT_TUNNEL -> Component.translatable("hud.wrights.info_wright_wait_tunnel");
            case DroneEntity.WAIT_IDLE -> Component.translatable("hud.wrights.info_wright_idle");
            case DroneEntity.WAIT_HOME -> Component.translatable("hud.wrights.info_wright_home");
            case DroneEntity.WAIT_SHELTER -> Component.translatable("hud.wrights.info_wright_shelter");
            case DroneEntity.WAIT_PAUSED -> Component.translatable("hud.wrights.info_wright_paused");
            default -> null;
        };
    }

    @Override
    public ResourceLocation getUid() {
        return WrightJadeProvider.UID;
    }
}
