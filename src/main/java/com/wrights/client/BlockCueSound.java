package com.wrights.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** One sound of a block at work, which ends early when the block is gone, the player is far away or the work is broken off. */
final class BlockCueSound extends AbstractTickableSoundInstance {
    private static final float FADE_TICKS = 3.0F;

    private final BlockEntity block;
    private final float fade;
    private boolean ending;

    BlockCueSound(SoundEvent sound, BlockEntity block, float volume) {
        super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.block = block;
        this.volume = volume;
        this.fade = volume / FADE_TICKS;
        Vec3 middle = Vec3.atCenterOf(block.getBlockPos());
        this.x = middle.x;
        this.y = middle.y;
        this.z = middle.z;
    }

    /** Fades it out. */
    void end() {
        ending = true;
    }

    @Override
    public void tick() {
        var player = Minecraft.getInstance().player;
        if (block.isRemoved() || player == null || player.level() != block.getLevel()
                || player.distanceToSqr(x, y, z) > BlockWorkSound.RANGE * BlockWorkSound.RANGE) {
            stop();
        } else if (ending) {
            volume -= fade;
            if (volume <= 0.0F) {
                volume = 0.0F;
                stop();
            }
        }
    }
}
