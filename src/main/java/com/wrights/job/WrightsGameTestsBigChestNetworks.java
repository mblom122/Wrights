package com.wrights.job;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.RoleChestBlockEntity;
import com.wrights.logistics.ChestRole;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;

/**
 * A chest of the mod with a Stack Upgrade IV and 1000 of one item in a slot, read and used by the storage mods'
 * own blocks: an Applied Energistics 2 storage bus and a Refined Storage external storage. Each takes out and puts
 * in through the chest's item handler, as it does in a world, and every count is exact.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsBigChestNetworks {
    private static final BlockPos CHEST = new BlockPos(1, 1, 1);
    /** North of the chest, looking south at it. */
    private static final BlockPos READER = new BlockPos(1, 1, 0);
    private static final BlockPos CORE = new BlockPos(0, 1, 0);

    private WrightsGameTestsBigChestNetworks() {
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void anAe2StorageBusCountsTakesAndPutsIntoAChestWithAThousandInASlot(GameTestHelper helper) {
        if (!DigitalNetworks.ae2Loaded()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        WrightsGameTestsAssembler.place(level, helper.absolutePos(CORE), "ae2:controller");
        WrightsGameTestsAssembler.place(level, helper.absolutePos(CORE.above()), "ae2:creative_energy_cell");
        // A cable with a storage bus on its south side, as the game saves it.
        BlockPos at = helper.absolutePos(READER);
        WrightsGameTestsAssembler.place(level, at, "ae2:cable_bus");
        CompoundTag bus = new CompoundTag();
        bus.put("cable", part("ae2:fluix_glass_cable"));
        bus.put("south", part("ae2:storage_bus"));
        reload(level, at, bus);
        run(helper, DigitalLink.Kind.AE2, CORE);
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void anRsExternalStorageCountsTakesAndPutsIntoAChestWithAThousandInASlot(GameTestHelper helper) {
        if (!DigitalNetworks.rsLoaded()) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        WrightsGameTestsAssembler.place(level, helper.absolutePos(CORE), "refinedstorage:creative_controller");
        BlockPos at = helper.absolutePos(READER);
        WrightsGameTestsAssembler.place(level, at, "refinedstorage:external_storage");
        BlockState state = level.getBlockState(at);
        boolean turned = false;
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals("direction")) {
                state = turned(state, property, Direction.SOUTH);
                turned = true;
            }
        }
        helper.assertTrue(turned, "The external storage has no direction: " + state);
        level.setBlockAndUpdate(at, state);
        run(helper, DigitalLink.Kind.RS, CORE);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState turned(BlockState state, Property<T> property, Object value) {
        return state.setValue(property, (T) value);
    }

    private static CompoundTag part(String id) {
        CompoundTag part = new CompoundTag();
        part.putString("id", id);
        return part;
    }

    /** Puts saved data into the block that stands there, as when its chunk is loaded. */
    private static void reload(ServerLevel level, BlockPos at, CompoundTag more) {
        BlockEntity old = level.getBlockEntity(at);
        CompoundTag tag = old.saveWithFullMetadata(level.registryAccess());
        tag.merge(more);
        level.removeBlockEntity(at);
        level.setBlockEntity(BlockEntity.loadStatic(at, level.getBlockState(at), tag, level.registryAccess()));
    }

    private static int[] slots(RoleChestBlockEntity chest) {
        int[] slots = new int[3];
        for (int slot = 0; slot < 54; slot++) {
            ItemStack stack = chest.inside().getItem(slot);
            if (!stack.isEmpty() && !stack.is(Items.COBBLESTONE)) {
                return new int[] {-1, -1, -1};
            }
            slots[Math.min(slot, 2)] += stack.getCount();
        }
        return slots;
    }

    /**
     * The same for both mods. The network holds nothing of its own, so all it counts is the chest, and all it takes
     * and stores is taken from and stored in the chest. A step is taken every tenth tick, once the network counts
     * the chest's thousand.
     */
    private static void run(GameTestHelper helper, DigitalLink.Kind kind, BlockPos core) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = WrightsGameTestsStackUpgrade.player(helper, "Bus" + kind, 3, 4);
        RoleChestBlockEntity chest = WrightsGameTestsStackUpgrade.place(helper, player, CHEST, ChestRole.STORAGE, 4);
        chest.inside().setItem(0, new ItemStack(Items.COBBLESTONE, 1000));
        DigitalLink link = new DigitalLink(kind, GlobalPos.of(level.dimension(), helper.absolutePos(core)));
        ItemStack cobble = new ItemStack(Items.COBBLESTONE);

        List<Runnable> steps = new ArrayList<>();
        // Less than a stack, an odd number.
        steps.add(() -> {
            long got = DigitalNetworks.extract(player, level, link, Items.COBBLESTONE, 77);
            check(helper, kind, "took 77", got == 77, chest, link, 923, 0, 0, got);
        });
        // More than four stacks in one asking: the chest gives a stack at a time, and the network asks again.
        steps.add(() -> {
            long got = DigitalNetworks.extract(player, level, link, Items.COBBLESTONE, 300);
            check(helper, kind, "took 300", got == 300, chest, link, 623, 0, 0, got);
        });
        // Asked first, then put in: 130 into the slot that is partly filled.
        steps.add(() -> {
            long room = DigitalNetworks.insertable(player, level, link, cobble.copyWithCount(130));
            int[] untouched = slots(chest);
            helper.assertTrue(room == 130 && untouched[0] == 623, kind + ": asked for room for 130 it said " + room + " and the chest holds " + untouched[0]);
            long put = DigitalNetworks.insert(player, level, link, cobble.copyWithCount(130));
            check(helper, kind, "put 130", put == 130, chest, link, 753, 0, 0, put);
        });
        // 400 more: the first slot stops at 16 stacks, 1024, and the other 129 go into the next slot.
        steps.add(() -> {
            long put = 0;
            for (int part : new int[] {64, 64, 64, 64, 64, 64, 16}) {
                put += DigitalNetworks.insert(player, level, link, cobble.copyWithCount(part));
            }
            check(helper, kind, "put 400", put == 400, chest, link, 1024, 129, 0, put);
        });
        // Everything, asked for with more than there is.
        steps.add(() -> {
            long got = DigitalNetworks.extract(player, level, link, Items.COBBLESTONE, 2000);
            check(helper, kind, "took all", got == 1153, chest, link, 0, 0, 0, got);
        });

        int[] at = {0};
        int[] wait = {0};
        helper.succeedWhen(() -> {
            if (at[0] == 0 && wait[0] == 0) {
                helper.assertTrue(DigitalNetworks.online(level, link), kind + ": the network is not up: " + DigitalNetworks.trouble(level, link));
                long counted = DigitalNetworks.count(level, link, Items.COBBLESTONE);
                helper.assertTrue(counted == 1000, kind + ": the network counts " + counted + " cobblestone for the 1000 in the chest");
            }
            if (wait[0] > 0) {
                wait[0]--;
            } else if (at[0] < steps.size()) {
                // A failed check in a step is a failed test, not one more try: the step has already moved items.
                int now = at[0]++;
                wait[0] = 10;
                try {
                    steps.get(now).run();
                } catch (RuntimeException failure) {
                    helper.fail(failure.getMessage());
                }
            }
            helper.assertTrue(at[0] == steps.size() && wait[0] == 0, kind + ": at step " + at[0]);
            WrightsMod.LOGGER.info("Big chest through {}: all {} steps done with exact counts", kind, steps.size());
            WrightsGameTestsStackUpgrade.tidy(helper);
        });
    }

    private static void check(GameTestHelper helper, DigitalLink.Kind kind, String what, boolean moved, RoleChestBlockEntity chest, DigitalLink link,
            int first, int second, int rest, long amount) {
        int[] slots = slots(chest);
        if (!moved || slots[0] != first || slots[1] != second || slots[2] != rest) {
            throw new IllegalStateException(kind + " " + what + ": it moved " + amount + " and the chest's slots hold " + slots[0] + ", " + slots[1] + " and " + slots[2]
                    + " for " + first + ", " + second + " and " + rest);
        }
    }
}
