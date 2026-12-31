package com.wrights.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import com.wrights.block.ModBlockEntities;
import com.wrights.menu.SolarPanelMenu;
import com.wrights.platform.Nbt;
import com.wrights.power.SolarMath.Sun;
import com.wrights.platform.SavedBlockEntity;
import com.wrights.platform.Levels;

/** A Solar Panel: what the sky gives it now, a slot to charge an item in, and the little power it holds until a neighbour takes it. */
public class SolarPanelBlockEntity extends SavedBlockEntity implements MenuProvider, PowerSource {
    public static final int DATA_ENERGY_LOW = 0;
    public static final int DATA_ENERGY_HIGH = 1;
    public static final int DATA_TIER = 2;
    /** What it does, as {@link SolarPanelBlock.State}. */
    public static final int DATA_STATE = 3;
    public static final int DATA_COUNT = 4;
    /** Ticks between two looks at the sky. */
    static final int LOOKS = 20;
    private static final String ENERGY = "Energy";

    private final PowerBuffer buffer = new PowerBuffer(this, () -> tier().capacity());
    private final ChargeSlot charging = new ChargeSlot(this::setChanged);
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

    /** The slot an item is charged in. Hoppers and pipes do not see it. */
    public ChargeSlot charging() {
        return charging;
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
        return SolarMath.sun(level.dimensionType().hasSkyLight(), Levels.isDay(level), level.canSeeSky(pos.above()), level.isRaining());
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
        charging.charge(buffer);
        PowerShare.tick(level, pos, buffer);
        boolean lit = perTick > 0 && sun != Sun.NONE;
        if (state.getValue(SolarPanelBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(SolarPanelBlock.LIT, lit), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(ENERGY, buffer.getEnergyStored());
        charging.save(tag, ChargeSlot.KEY, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        buffer.set(Nbt.getInt(tag, ENERGY));
        charging.load(tag, ChargeSlot.KEY, registries);
        sun = null;
    }

    /** What its window is told. */
    public ContainerData data() {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_ENERGY_LOW -> buffer.getEnergyStored() & 0x7FFF;
                    case DATA_ENERGY_HIGH -> buffer.getEnergyStored() >> 15;
                    case DATA_TIER -> tier().ordinal();
                    case DATA_STATE -> level == null ? 0 : SolarPanelBlock.state(level, worldPosition, tier(), Levels.isDay(level)).ordinal();
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new SolarPanelMenu(id, inventory, this);
    }
}
