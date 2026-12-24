package com.wrights.client;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** The hum of a block at work. It fades in and out, and ends when the work does, the block is gone or the player is far away. */
final class BlockWorkSound extends AbstractTickableSoundInstance {
    /** Beyond this it has ended; it can be heard for 16 blocks. */
    static final double RANGE = 20.0;
    private static final float FADE_TICKS = 6.0F;

    private final BlockEntity block;
    private final BooleanSupplier working;
    private final float loudest;

    BlockWorkSound(SoundEvent sound, BlockEntity block, BooleanSupplier working, float loudest) {
        super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.block = block;
        this.working = working;
        this.loudest = loudest;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0F;
        Vec3 middle = Vec3.atCenterOf(block.getBlockPos());
        this.x = middle.x;
        this.y = middle.y;
        this.z = middle.z;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        var player = Minecraft.getInstance().player;
        if (block.isRemoved() || player == null || player.level() != block.getLevel() || player.distanceToSqr(x, y, z) > RANGE * RANGE) {
            stop();
            return;
        }
        boolean on = working.getAsBoolean();
        volume = Mth.approach(volume, on ? loudest : 0.0F, loudest / FADE_TICKS);
        if (!on && volume <= 0.0F) {
            stop();
        }
    }
}
