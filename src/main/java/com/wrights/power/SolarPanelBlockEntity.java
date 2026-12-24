package com.wrights.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.block.ModBlockEntities;
import com.wrights.power.SolarMath.Sun;

/** A Solar Panel: what the sky gives it now, and the little power it holds until a neighbour takes it. */
public class SolarPanelBlockEntity extends BlockEntity implements PowerSource {
    /** Ticks between two looks at the sky. */
    static final int LOOKS = 20;
    private static final String ENERGY = "Energy";

    private final PowerBuffer buffer = new PowerBuffer(this, () -> tier().capacity());
    /** Null until the first look. */
    private Sun sun;

    public SolarPanelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SOLAR_PANEL.get(), pos, state);
    }

    public SolarTier tier() {
        return getBlockState().getBlock() instanceof SolarPanelBlock panel ? panel.tier() : SolarTier.SCOUT;
    }

    @Override
    public PowerBuffer buffer() {
        return buffer;
    }

    /** What the sky gave it at the last look. */
    public Sun sun() {
        return sun == null ? Sun.NONE : sun;
    }

    /** Forge Energy per tick it makes now, on average. */
    public int makes() {
        int perTick = tier().perTick();
        return sun() == Sun.FULL ? perTick : sun() == Sun.HALF ? perTick / 2 : 0;
    }

    /** What the sky gives a panel at {@code pos} right now. */
    public static Sun look(Level level, BlockPos pos) {
        return SolarMath.sun(level.dimensionType().hasSkyLight(), level.isDay(), level.canSeeSky(pos.above()), level.isRaining());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SolarPanelBlockEntity panel) {
        panel.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        long now = level.getGameTime();
        // Each panel looks in its own tick, so a field of them does not look all at once.
        if (sun == null || Math.floorMod(now + pos.asLong(), LOOKS) == 0) {
            sun = look(level, pos);
        }
        work(sun);
    }

    /** One tick under that sun: it makes its power, hands it on, and its cells light up or go dark when the sun has changed. */
    public void work(Sun given) {
        sun = given;
        Level level = getLevel();
        BlockPos pos = getBlockPos();
        BlockState state = getBlockState();
        int perTick = tier().perTick();
        buffer.add(SolarMath.made(perTick, sun, level.getGameTime(), buffer.room()));
        PowerShare.tick(level, pos, buffer);
        buffer.saveSoon();
        boolean lit = perTick > 0 && sun != Sun.NONE;
        if (state.getValue(SolarPanelBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(SolarPanelBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(ENERGY, buffer.getEnergyStored());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        buffer.set(tag.getInt(ENERGY));
        sun = null;
    }
}
