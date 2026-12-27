package com.wrights.job;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.energy.PortEnergy;
import com.wrights.item.ModItems;
import com.wrights.menu.CoalGeneratorMenu;
import com.wrights.menu.CrystalGeneratorMenu;
import com.wrights.menu.GeneratorMenu;
import com.wrights.menu.SolarPanelMenu;
import com.wrights.power.ChargeSlot;
import com.wrights.power.CoalGeneratorBlockEntity;
import com.wrights.power.CrystalGeneratorBlockEntity;
import com.wrights.power.CrystalLevels;
import com.wrights.power.CrystalFuel;
import com.wrights.power.PowerBuffer;
import com.wrights.power.PowerSource;
import com.wrights.power.SolarMath.Sun;
import com.wrights.power.SolarPanelBlockEntity;
import com.wrights.power.SolarTier;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.util.BlockEntityNbt;

/** The charging slot of every machine that makes power, and the core slot of the Crystal Generator. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsChargeSlot {
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final int RATE = 10_000;

    private WrightsGameTestsChargeSlot() {
    }

    private enum Machine {
        COAL, CRYSTAL, SOLAR;

        Block block() {
            return switch (this) {
                case COAL -> ModBlocks.COAL_GENERATOR.get();
                case CRYSTAL -> ModBlocks.CRYSTAL_GENERATOR.get();
                case SOLAR -> ModBlocks.SOLAR_PANELS.get(SolarTier.APEX.ordinal()).get();
            };
        }

        GeneratorMenu menu(ServerPlayer player, BlockEntity machine) {
            return switch (this) {
                case COAL -> new CoalGeneratorMenu(1, player.getInventory(), (CoalGeneratorBlockEntity) machine);
                case CRYSTAL -> new CrystalGeneratorMenu(1, player.getInventory(), (CrystalGeneratorBlockEntity) machine);
                case SOLAR -> new SolarPanelMenu(1, player.getInventory(), (SolarPanelBlockEntity) machine);
            };
        }
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Charger"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    private static BlockEntity place(GameTestHelper helper, Machine machine, ServerPlayer owner) {
        var pos = helper.absolutePos(AT);
        var state = machine.block().defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos, state);
        state.getBlock().setPlacedBy(helper.getLevel(), pos, state, owner, new ItemStack(state.getBlock()));
        return helper.getLevel().getBlockEntity(pos);
    }

    private static CrystalGeneratorBlockEntity crystal(GameTestHelper helper, ServerPlayer owner) {
        return (CrystalGeneratorBlockEntity) place(helper, Machine.CRYSTAL, owner);
    }

    private static void clear(GameTestHelper helper) {
        helper.getLevel().removeBlock(helper.absolutePos(AT), false);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3.0)).forEach(ItemEntity::discard);
    }

    private static ChargeSlot slot(BlockEntity machine) {
        return switch (machine) {
            case CoalGeneratorBlockEntity coal -> coal.charging();
            case CrystalGeneratorBlockEntity crystal -> crystal.charging();
            case SolarPanelBlockEntity solar -> solar.charging();
            default -> throw new IllegalArgumentException(machine.toString());
        };
    }

    private static PowerBuffer buffer(BlockEntity machine) {
        return ((PowerSource) machine).buffer();
    }

    /** One tick in which the machine makes nothing of its own. */
    private static void tick(BlockEntity machine) {
        var level = machine.getLevel();
        var pos = machine.getBlockPos();
        switch (machine) {
            case CoalGeneratorBlockEntity coal -> CoalGeneratorBlockEntity.serverTick(level, pos, level.getBlockState(pos), coal);
            case CrystalGeneratorBlockEntity crystal -> CrystalGeneratorBlockEntity.serverTick(level, pos, level.getBlockState(pos), crystal);
            case SolarPanelBlockEntity solar -> solar.work(Sun.NONE);
            default -> throw new IllegalArgumentException(machine.toString());
        }
    }

    private static ItemStack port(int energy) {
        var port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        PortEnergy.writeItem(port, energy);
        return port;
    }

    private static int charge(BlockEntity machine) {
        return PortEnergy.itemStored(slot(machine).item());
    }

    private static Map<Item, Integer> dropped(GameTestHelper helper) {
        var counts = new HashMap<Item, Integer>();
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3.0))
                .forEach(item -> counts.merge(item.getItem().getItem(), item.getItem().getCount(), Integer::sum));
        return counts;
    }

    // ------------------------------------------------------------------ charging

    @GameTest(template = "test_empty")
    public static void everyMachineChargesFromWhatItHoldsAndNoFaster(GameTestHelper helper) {
        for (Machine kind : Machine.values()) {
            var machine = place(helper, kind, player(helper));
            buffer(machine).set(25_000);
            slot(machine).setStackInSlot(0, port(0));
            tick(machine);
            helper.assertTrue(charge(machine) == RATE && buffer(machine).getEnergyStored() == 25_000 - RATE, kind + ": after a tick " + charge(machine) + " and " + buffer(machine).getEnergyStored());
            tick(machine);
            tick(machine);
            tick(machine);
            helper.assertTrue(charge(machine) == 25_000 && buffer(machine).getEnergyStored() == 0, kind + ": empty at " + charge(machine) + " and " + buffer(machine).getEnergyStored());
            clear(helper);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aFullItemTakesNothingAndStays(GameTestHelper helper) {
        for (Machine kind : Machine.values()) {
            var machine = place(helper, kind, player(helper));
            int full = PortEnergy.itemCapacity(port(0));
            buffer(machine).set(20_000);
            slot(machine).setStackInSlot(0, port(full - 300));
            tick(machine);
            tick(machine);
            helper.assertTrue(charge(machine) == full && buffer(machine).getEnergyStored() == 19_700, kind + ": " + charge(machine) + " of " + full + ", left " + buffer(machine).getEnergyStored());
            helper.assertTrue(slot(machine).item().is(ModItems.PERSONAL_WRIGHTPORT.get()), kind + " lost the full item");
            clear(helper);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theSpeedIsAServerSettingAndZeroSwitchesItOff(GameTestHelper helper) {
        var machine = place(helper, Machine.COAL, player(helper));
        buffer(machine).set(1_000);
        slot(machine).setStackInSlot(0, port(0));
        try {
            WrightsConfig.GENERATOR_CHARGE_PER_TICK.set(0);
            tick(machine);
            helper.assertTrue(charge(machine) == 0 && buffer(machine).getEnergyStored() == 1_000, "Off, it charged " + charge(machine));
            WrightsConfig.GENERATOR_CHARGE_PER_TICK.set(70);
            tick(machine);
            helper.assertTrue(charge(machine) == 70 && buffer(machine).getEnergyStored() == 930, "At 70 it charged " + charge(machine));
        } finally {
            WrightsConfig.GENERATOR_CHARGE_PER_TICK.set(RATE);
        }
        helper.succeed();
    }

    /** A generator that was full burns on while an item takes its power. */
    @GameTest(template = "test_empty")
    public static void anItemKeepsAFullGeneratorBurning(GameTestHelper helper) {
        var coal = (CoalGeneratorBlockEntity) place(helper, Machine.COAL, player(helper));
        coal.buffer().set(coal.buffer().getMaxEnergyStored());
        coal.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 2));
        tick(coal);
        helper.assertTrue(coal.state() == CoalGeneratorBlockEntity.State.FULL && coal.burnLeft() == 0, "Full, it is " + coal.state());
        coal.charging().setStackInSlot(0, port(0));
        tick(coal);
        tick(coal);
        helper.assertTrue(coal.state() == CoalGeneratorBlockEntity.State.BURNING && charge(coal) == 2 * RATE, "It is " + coal.state() + " and charged " + charge(coal));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void onlyItemsThatTakePowerGoInAndOneAtATime(GameTestHelper helper) {
        for (Machine kind : Machine.values()) {
            var machine = place(helper, kind, player(helper));
            for (Item item : new Item[] {Items.COAL, Items.AMETHYST_SHARD, Items.COBBLESTONE, Items.DIAMOND_PICKAXE, ModItems.OVERDRIVE_CORE.get(), ModItems.CONTROLLER.get()}) {
                helper.assertTrue(slot(machine).insertItem(0, new ItemStack(item), false).getCount() == 1 && slot(machine).item().isEmpty(), kind + " took " + item);
            }
            var blocks = new ItemStack(ModBlocks.WRIGHTPORT_ITEM.get(), 1);
            helper.assertTrue(slot(machine).insertItem(0, blocks, false).isEmpty(), kind + " refused a Wrightport");
            helper.assertTrue(slot(machine).insertItem(0, port(0), false).getCount() == 1, kind + " took a second item");
            clear(helper);
        }
        helper.succeed();
    }

    /** Things of another mod, when it is there. */
    @GameTest(template = "test_empty")
    public static void anItemOfAnotherModIsCharged(GameTestHelper helper) {
        var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("ae2", "wireless_terminal"));
        if (item.isEmpty()) {
            helper.succeed();
            return;
        }
        var machine = place(helper, Machine.CRYSTAL, player(helper));
        buffer(machine).set(100_000);
        helper.assertTrue(slot(machine).insertItem(0, new ItemStack(item.get()), false).isEmpty(), "It did not go in");
        for (int i = 0; i < 5; i++) {
            tick(machine);
        }
        int has = slot(machine).item().getCapability(Capabilities.EnergyStorage.ITEM).getEnergyStored();
        helper.assertTrue(has > 0 && Math.abs(has + buffer(machine).getEnergyStored() - 100_000) <= 5, "It has " + has + ", the generator " + buffer(machine).getEnergyStored());
        helper.succeed();
    }

    // ------------------------------------------------------------------ hoppers, clicks

    @GameTest(template = "test_empty")
    public static void pipesNeverReachTheChargeAndCoreSlots(GameTestHelper helper) {
        for (Machine kind : Machine.values()) {
            var machine = place(helper, kind, player(helper));
            slot(machine).setStackInSlot(0, port(0));
            if (machine instanceof CrystalGeneratorBlockEntity crystal) {
                crystal.fitCore();
            }
            for (Direction side : Direction.values()) {
                var pipe = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(AT), side);
                if (pipe == null) {
                    helper.assertTrue(kind == Machine.SOLAR, kind + " has no way in");
                    continue;
                }
                for (int i = 0; i < pipe.getSlots(); i++) {
                    helper.assertTrue(pipe.extractItem(i, 64, false).isEmpty(), kind + " gave something out");
                }
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, port(0), false).getCount() == 1, kind + " took a port by pipe");
                helper.assertTrue(ItemHandlerHelper.insertItem(pipe, new ItemStack(ModItems.OVERDRIVE_CORE.get()), false).getCount() == 1, kind + " took a core by pipe");
            }
            clear(helper);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void shiftClickSendsEachThingToItsSlotAndBack(GameTestHelper helper) {
        for (Machine kind : Machine.values()) {
            var player = player(helper);
            var machine = place(helper, kind, player);
            var menu = kind.menu(player, machine);
            var inventory = player.getInventory();
            int first = menu.slots.size() - 36;
            inventory.setItem(9, port(500));
            inventory.setItem(10, port(600));
            inventory.setItem(11, new ItemStack(ModItems.OVERDRIVE_CORE.get(), 3));
            inventory.setItem(12, new ItemStack(kind == Machine.CRYSTAL ? Items.AMETHYST_SHARD : Items.COAL, 5));
            menu.quickMoveStack(player, first);
            helper.assertTrue(charge(machine) == 500 && inventory.getItem(9).isEmpty(), kind + ": the port did not go to the charging slot");
            menu.quickMoveStack(player, first + 1);
            helper.assertTrue(charge(machine) == 500 && PortEnergy.itemStored(inventory.getItem(10)) == 600, kind + ": a second port moved");
            menu.quickMoveStack(player, first + 2);
            menu.quickMoveStack(player, first + 3);
            if (machine instanceof CrystalGeneratorBlockEntity crystal) {
                helper.assertTrue(crystal.core() && inventory.countItem(ModItems.OVERDRIVE_CORE.get()) == 2 && crystal.fuel().getStackInSlot(0).getCount() == 5, "The core or the fuel went elsewhere");
                menu.quickMoveStack(player, first + 2);
                helper.assertTrue(inventory.getItem(11).getCount() == 2, "A second core moved");
                menu.quickMoveStack(player, 2);
                helper.assertTrue(!crystal.core() && inventory.countItem(ModItems.OVERDRIVE_CORE.get()) == 3, "The core did not come back");
            } else {
                helper.assertTrue(inventory.countItem(ModItems.OVERDRIVE_CORE.get()) == 3, kind + " took a core");
            }
            if (machine instanceof CoalGeneratorBlockEntity coal) {
                helper.assertTrue(coal.fuel().getStackInSlot(0).getCount() == 5, "The coal went elsewhere");
            }
            menu.quickMoveStack(player, menu.chargeSlot().index);
            helper.assertTrue(slot(machine).item().isEmpty() && inventory.countItem(ModItems.PERSONAL_WRIGHTPORT.get()) == 2, kind + ": the port did not come back");
            clear(helper);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ the core slot

    @GameTest(template = "test_empty")
    public static void theCoreGoesInAndOutInTheWindow(GameTestHelper helper) {
        var owner = player(helper, ResearchNode.RESONANCE_OVERDRIVE_1, ResearchNode.RESONANCE_OVERDRIVE, ResearchNode.RESONANCE_OVERDRIVE_3);
        var crystal = crystal(helper, owner);
        var menu = new CrystalGeneratorMenu(1, owner.getInventory(), crystal);
        crystal.fuel().setStackInSlot(0, new ItemStack(ModItems.RESONANCE_CRYSTAL.get(), 1));
        tick(crystal);
        long before = crystal.burnLeft();
        helper.assertTrue(crystal.level() == 2 && before == CrystalLevels.energy(CrystalFuel.Kind.CRYSTAL, 2) - CrystalLevels.rate(CrystalFuel.Kind.CRYSTAL, 2), "It starts at level " + crystal.level());
        var cores = new ItemStack(ModItems.OVERDRIVE_CORE.get(), 2);
        cores.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        menu.setCarried(cores);
        menu.clicked(menu.coreSlot().index, 0, ClickType.PICKUP, owner);
        helper.assertTrue(crystal.core() && crystal.level() == 3 && menu.getCarried().getCount() == 1, "In: level " + crystal.level() + ", carried " + menu.getCarried().getCount());
        helper.assertTrue(crystal.burnLeft() == before * 5, "The piece has " + crystal.burnLeft() + " left, not " + before * 5);
        tick(crystal);
        helper.assertTrue(helper.getBlockState(AT).getValue(com.wrights.power.CrystalGeneratorBlock.OVERDRIVE), "It does not look it");
        long after = crystal.burnLeft();
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(menu.coreSlot().index, 0, ClickType.PICKUP, owner);
        helper.assertTrue(!crystal.core() && crystal.level() == 2 && menu.getCarried().getHoverName().getString().equals("Mine"), "Out: level " + crystal.level() + " with " + menu.getCarried());
        helper.assertTrue(crystal.burnLeft() == after / 5, "The piece has " + crystal.burnLeft() + " left, not " + after / 5);
        // Told to the clients.
        var client = new CrystalGeneratorBlockEntity(crystal.getBlockPos(), crystal.getBlockState());
        client.loadWithComponents(crystal.getUpdateTag(helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(!client.core(), "The clients still see a core");
        helper.succeed();
    }

    /** With more power than it can hold at level II it keeps what it has and makes no more. */
    @GameTest(template = "test_empty")
    public static void takingTheCoreOutLosesNoPower(GameTestHelper helper) {
        var crystal = crystal(helper, player(helper, ResearchNode.RESONANCE_OVERDRIVE_1, ResearchNode.RESONANCE_OVERDRIVE, ResearchNode.RESONANCE_OVERDRIVE_3));
        crystal.fitCore();
        crystal.buffer().set(90_000_000);
        crystal.coreSlot().extractItem(0, 1, false);
        tick(crystal);
        helper.assertTrue(crystal.level() == 2 && crystal.buffer().getEnergyStored() == 90_000_000, "It holds " + crystal.buffer().getEnergyStored());
        helper.succeed();
    }

    // ------------------------------------------------------------------ saving, breaking

    @GameTest(template = "test_empty")
    public static void theSlotsAreSavedAndNeverCopied(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        for (Machine kind : Machine.values()) {
            var machine = place(helper, kind, player(helper));
            slot(machine).setStackInSlot(0, port(1_234));
            if (machine instanceof CrystalGeneratorBlockEntity crystal) {
                crystal.fitCore();
            }
            var tag = machine.saveWithoutMetadata(registries);
            var back = machine.getType().create(machine.getBlockPos(), machine.getBlockState());
            back.loadWithComponents(tag, registries);
            helper.assertTrue(charge(back) == 1_234 && (!(back instanceof CrystalGeneratorBlockEntity crystal) || crystal.core()), kind + " loaded " + charge(back));
            var settings = BlockEntityNbt.settings(tag);
            var copy = machine.getType().create(machine.getBlockPos(), machine.getBlockState());
            copy.loadWithComponents(settings == null ? new net.minecraft.nbt.CompoundTag() : settings, registries);
            helper.assertTrue(slot(copy).item().isEmpty() && (!(copy instanceof CrystalGeneratorBlockEntity crystal) || !crystal.core()), kind + ": a copy got " + settings);
            // As it was saved before there were such slots.
            tag.remove("ChargeItem");
            tag.remove("CoreItem");
            back.loadWithComponents(tag, registries);
            helper.assertTrue(slot(back).item().isEmpty(), kind + ": an older one has " + slot(back).item());
            if (back instanceof CrystalGeneratorBlockEntity crystal) {
                helper.assertTrue(crystal.core() && crystal.coreSlot().item().is(ModItems.OVERDRIVE_CORE.get()) && crystal.coreSlot().item().getCount() == 1, "An older one lost its core");
                tag.remove("OverdriveCore");
                back.loadWithComponents(tag, registries);
                helper.assertTrue(!crystal.core(), "An older one without a core has one");
            }
            clear(helper);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aBrokenMachineDropsEverythingOnce(GameTestHelper helper) {
        for (Machine kind : Machine.values()) {
            var player = player(helper);
            var machine = place(helper, kind, player);
            var menu = kind.menu(player, machine);
            slot(machine).setStackInSlot(0, port(777));
            var expected = new HashMap<Item, Integer>(Map.of(ModItems.PERSONAL_WRIGHTPORT.get(), 1, kind.block().asItem(), 1));
            if (machine instanceof CrystalGeneratorBlockEntity crystal) {
                crystal.fitCore();
                crystal.fuel().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD, 4));
                expected.put(ModItems.OVERDRIVE_CORE.get(), 1);
                expected.put(Items.AMETHYST_SHARD, 4);
            } else if (machine instanceof CoalGeneratorBlockEntity coal) {
                coal.fuel().setStackInSlot(0, new ItemStack(Items.COAL, 4));
                expected.put(Items.COAL, 4);
            }
            helper.getLevel().destroyBlock(helper.absolutePos(AT), true);
            helper.assertTrue(dropped(helper).equals(expected), kind + " dropped " + dropped(helper));
            // Someone still had its window open.
            for (int i = 0; i < menu.slots.size() - 36; i++) {
                menu.quickMoveStack(player, i);
            }
            helper.assertTrue(player.getInventory().isEmpty(), kind + " gave its things a second time through the window");
            clear(helper);
        }
        helper.succeed();
    }
}
