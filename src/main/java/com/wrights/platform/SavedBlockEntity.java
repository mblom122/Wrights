package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
//? if >=26.1 {
/*import com.mojang.serialization.MapCodec;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
*///?} else {
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
//?}
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** What a block remembers. It is written to and read from a tag, in every game version. */
public abstract class SavedBlockEntity extends BlockEntity {
    protected SavedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** What the server has sent about a loaded block. */
    protected void received(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.isEmpty()) {
            handleUpdateTag(tag, registries);
        }
    }

    //? if >=26.1 {
    /*private static final MapCodec<CompoundTag> WHOLE = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) { }
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) { }
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) { Levels.load(this, tag, registries); }

    @Override
    protected final void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries());
        output.store(WHOLE, tag);
    }

    @Override
    protected final void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        loadAdditional(tag(input), input.lookup());
    }

    @Override
    public final void handleUpdateTag(ValueInput input) { handleUpdateTag(tag(input), input.lookup()); }

    @Override
    public final void onDataPacket(Connection net, ValueInput input) { received(tag(input), input.lookup()); }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && state.getBlock() instanceof OurBlock block) {
            block.gone(state, level, pos, this);
        }
    }

    private static CompoundTag tag(ValueInput input) { return input.read(WHOLE).orElseGet(CompoundTag::new); }

    private HolderLookup.Provider registries() {
        if (level != null) {
            return level.registryAccess();
        }
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? RegistryAccess.EMPTY : server.registryAccess();
    }
    *///?} else {
    @Override
    public final void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        received(packet.getTag(), registries);
    }
    //?}
}
