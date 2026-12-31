package com.wrights.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
//? if >=26.1 {
/*import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}

/** Something of ours that moves about. It is saved in a tag, and nothing hurts it. */
public abstract class OurEntity extends Entity {
    protected OurEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    /** The box in which it is seen, made from the one of its body. */
    public AABB seen(AABB body) {
        return body;
    }

    //? if >=26.1 {
    /*protected abstract void readAdditionalSaveData(CompoundTag tag);
    protected abstract void addAdditionalSaveData(CompoundTag tag);

    @Override
    protected final void readAdditionalSaveData(ValueInput input) { readAdditionalSaveData(SavedTags.read(input)); }

    @Override
    protected final void addAdditionalSaveData(ValueOutput output) {
        CompoundTag tag = new CompoundTag();
        addAdditionalSaveData(tag);
        SavedTags.write(output, tag);
    }

    @Override
    public final boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    *///?} else {
    // Newer versions ask the renderer: see seen(AABB).
    @Override
    public final AABB getBoundingBoxForCulling() { return seen(super.getBoundingBoxForCulling()); }

    @Override
    public final boolean hurt(DamageSource source, float amount) { return false; }
    //?}
}
