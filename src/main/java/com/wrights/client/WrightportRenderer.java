package com.wrights.client;

import com.wrights.block.WrightportBlockEntity;
import com.wrights.block.WrightportLamp;
import com.wrights.drone.Swarm;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Draws the roof iris, the antenna status light and the charge gauges. The dock itself is the block model. */
public class WrightportRenderer implements BlockEntityRenderer<WrightportBlockEntity> {
    public WrightportRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(WrightportBlockEntity port, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        int roofLight = port.getLevel() == null ? light : LevelRenderer.getLightColor(port.getLevel(), port.getBlockPos().above());
        PartModels.render(pose, buffers, PartModels.frame(PartModels.PORT_IRIS, port.hatchOpen(partialTick)), roofLight, 0xFFFFFFFF);
        PartModels.render(pose, buffers, PartModels.PORT_LAMPS, PartModels.FULL_BRIGHT, 0xFF000000 | colorOf(port));
        PartModels.renderGauge(pose, buffers, PartModels.PORT_BARS, port.energyBars());
    }

    /** The dock with its antenna is about 1.3 blocks tall. */
    @Override
    public AABB getRenderBoundingBox(WrightportBlockEntity port) {
        BlockPos pos = port.getBlockPos();
        return new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0D, pos.getY() + 1.35D, pos.getZ() + 1.0D);
    }

    /** Red when empty, yellow when every wright is out, green when one is still home. */
    public static int colorOf(WrightportBlockEntity port) {
        Swarm swarm = port.swarm();
        if (swarm.units().isEmpty()) {
            return port.lampColor();
        }
        if (port.energyStored() <= 0) {
            return WrightportLamp.AMBER;
        }
        return WrightportLamp.color(swarm, id -> {
            for (var job : WrightsClientState.jobs) {
                if (job.finished() || job.saving()) {
                    continue;
                }
                if (job.crew().contains(id)) {
                    return true;
                }
            }
            return false;
        });
    }
}
