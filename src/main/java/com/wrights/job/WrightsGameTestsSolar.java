package com.wrights.job;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.block.ModBlocks;
import com.wrights.power.SolarMath;
import com.wrights.power.SolarMath.Sun;
import com.wrights.power.SolarPanelBlock;
import com.wrights.power.SolarPanelBlockEntity;
import com.wrights.power.SolarTier;
import com.wrights.research.Research;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;

/**
 * The five Solar Panels: what they make under each sky, their light, their buffer, how they hand power on, and their research.
 * The test world is shared, so no test changes its time or weather: a test either says what the sky gives, or holds the panel
 * to what the world's own sky gives right now.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSolar {
    private static final BlockPos WEST = new BlockPos(0, 1, 1);
    private static final BlockPos AT = new BlockPos(1, 1, 1);
    private static final BlockPos EAST = new BlockPos(2, 1, 1);
    private static final int[] RATES = {10, 25, 60, 150, 400};

    private WrightsGameTestsSolar() {
    }

    private static ServerPlayer player(GameTestHelper helper, ResearchNode... done) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Solar"));
        for (ResearchNode node : done) {
            ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
        }
        return player;
    }

    private static SolarPanelBlockEntity panel(GameTestHelper helper, BlockPos at, SolarTier tier) {
        helper.setBlock(at, ModBlocks.solarPanel(tier).get());
        return helper.getBlockEntity(at);
    }

    /** A machine that takes power and uses none while it has nothing to grow. */
    private static CrystalGrowerBlockEntity grower(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.CRYSTAL_GROWER.get());
        CrystalGrowerBlockEntity grower = helper.getBlockEntity(at);
        grower.claim(player(helper, ResearchNode.CORE_TEMPEST));
        return grower;
    }

    private static void cable(GameTestHelper helper, BlockPos at) {
        var pos = helper.absolutePos(at);
        helper.getLevel().setBlockAndUpdate(pos, Block.updateFromNeighbourShapes(ModBlocks.ENERGY_CABLE.get().defaultBlockState(), helper.getLevel(), pos));
    }

    private static int stored(SolarPanelBlockEntity panel) {
        return panel.buffer().getEnergyStored();
    }

    private static boolean lit(SolarPanelBlockEntity panel) {
        return panel.getLevel().getBlockState(panel.getBlockPos()).getValue(SolarPanelBlock.LIT);
    }

    // ------------------------------------------------------------------ making power

    @GameTest(template = "test_empty")
    public static void eachPanelMakesItsRateInFullSun(GameTestHelper helper) {
        for (SolarTier tier : SolarTier.values()) {
            var panel = panel(helper, AT, tier);
            helper.assertTrue(panel.tier() == tier && tier.perTick() == RATES[tier.ordinal()], tier + " is set to " + tier.perTick());
            for (int i = 0; i < 20; i++) {
                panel.work(Sun.FULL);
            }
            helper.assertTrue(stored(panel) == 20 * RATES[tier.ordinal()], tier + " made " + stored(panel) + " in a second");
            helper.assertTrue(panel.makes() == RATES[tier.ordinal()] && lit(panel), tier + " says it makes " + panel.makes());
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void rainHalvesIt(GameTestHelper helper) {
        var apex = panel(helper, AT, SolarTier.APEX);
        var ranger = panel(helper, EAST, SolarTier.RANGER);
        // Panels that touch even out, so count what the two hold together.
        for (int i = 0; i < 20; i++) {
            apex.work(Sun.HALF);
            ranger.work(Sun.HALF);
        }
        // All in one game tick: the odd one of the Ranger's 25 comes every second tick, so here it is 12 or 13 each time.
        int odd = SolarMath.made(25, Sun.HALF, helper.getLevel().getGameTime(), 1_000_000);
        helper.assertTrue(odd == 12 || odd == 13, "Half of 25 came to " + odd);
        helper.assertTrue(stored(apex) + stored(ranger) == 20 * (200 + odd), "In a second of rain they made " + (stored(apex) + stored(ranger)));
        helper.assertTrue(ranger.makes() == 12 && apex.makes() == 200 && lit(ranger) && lit(apex), "In rain they say " + ranger.makes() + " and " + apex.makes());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void atNightItMakesNothingAndGoesDark(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.TEMPEST);
        panel.work(Sun.FULL);
        helper.assertTrue(lit(panel) && stored(panel) == 150, "In the sun it holds " + stored(panel));
        panel.work(Sun.NONE);
        helper.assertTrue(!lit(panel) && stored(panel) == 150 && panel.makes() == 0, "At night it holds " + stored(panel) + ", lit " + lit(panel));
        panel.work(Sun.HALF);
        helper.assertTrue(lit(panel) && stored(panel) == 225, "In the rain after it holds " + stored(panel));
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void itFollowsTheSkyOfItsWorldAndARoofStopsIt(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.SCOUT);
        var pos = helper.absolutePos(AT);
        // The clock runs in the test world, so night can fall or end while this waits.
        var seen = java.util.EnumSet.of(SolarPanelBlockEntity.look(helper.getLevel(), pos));
        helper.onEachTick(() -> {
            if (helper.getTick() <= 45) {
                seen.add(SolarPanelBlockEntity.look(helper.getLevel(), pos));
            }
        });
        helper.runAtTickTime(45, () -> {
            seen.add(SolarPanelBlockEntity.look(helper.getLevel(), pos));
            helper.assertTrue(seen.contains(panel.sun()), "The sky gave " + seen + " and the panel has " + panel.sun());
            helper.assertTrue(lit(panel) == (panel.sun() != Sun.NONE), "Under " + panel.sun() + " it is lit: " + lit(panel));
            if (seen.size() == 1) {
                helper.assertTrue(seen.contains(Sun.NONE) ? stored(panel) == 0 : stored(panel) > 0, "Under " + seen + " it made " + stored(panel));
            }
            helper.setBlock(AT.above(2), Blocks.STONE);
        });
        int[] under = {0};
        helper.runAtTickTime(90, () -> {
            helper.assertTrue(panel.sun() == Sun.NONE && !lit(panel), "Under a roof it has " + panel.sun());
            under[0] = stored(panel);
        });
        helper.runAtTickTime(130, () -> {
            helper.assertTrue(stored(panel) == under[0], "Under a roof it went from " + under[0] + " to " + stored(panel));
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void itHoldsTenSecondsOfSunAndNoMore(GameTestHelper helper) {
        for (SolarTier tier : SolarTier.values()) {
            var panel = panel(helper, AT, tier);
            int full = RATES[tier.ordinal()] * 200;
            helper.assertTrue(tier.capacity() == full && panel.buffer().getMaxEnergyStored() == full, tier + " holds " + tier.capacity());
            panel.buffer().set(full - 3);
            panel.work(Sun.FULL);
            panel.work(Sun.FULL);
            helper.assertTrue(stored(panel) == full && lit(panel), tier + " holds " + stored(panel) + " of " + full);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void energySwitchedOffInTheConfigStopsIt(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.APEX);
        WrightsConfig.ENERGY.set(false);
        try {
            panel.work(Sun.FULL);
            helper.assertTrue(stored(panel) == 0 && !lit(panel) && SolarTier.APEX.perTick() == 0, "Switched off it made " + stored(panel));
        } finally {
            WrightsConfig.ENERGY.set(true);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void theRateIsAServerSetting(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.VECTOR);
        WrightsConfig.VECTOR_SOLAR_PANEL_FE_PER_TICK.set(77);
        WrightsConfig.SOLAR_PANEL_BUFFER_SECONDS.set(1);
        try {
            for (int i = 0; i < 30; i++) {
                panel.work(Sun.FULL);
            }
            helper.assertTrue(stored(panel) == 77 * 20 && panel.makes() == 77, "Set to 77 with a second of buffer it holds " + stored(panel));
        } finally {
            WrightsConfig.VECTOR_SOLAR_PANEL_FE_PER_TICK.set(60);
            WrightsConfig.SOLAR_PANEL_BUFFER_SECONDS.set(10);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ handing it on

    @GameTest(template = "test_empty")
    public static void itFillsTheMachineBesideIt(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.APEX);
        var grower = grower(helper, EAST);
        for (int i = 0; i < 10; i++) {
            panel.work(Sun.FULL);
        }
        helper.assertTrue(grower.power().getEnergyStored() == 4_000 && stored(panel) == 0, "The machine got " + grower.power().getEnergyStored() + ", left " + stored(panel));
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aCableCarriesItToAMachine(GameTestHelper helper) {
        var panel = panel(helper, WEST, SolarTier.TEMPEST);
        cable(helper, AT);
        var grower = grower(helper, EAST);
        for (int i = 0; i < 10; i++) {
            panel.work(Sun.FULL);
        }
        helper.assertTrue(grower.power().getEnergyStored() == 1_500 && stored(panel) == 0, "Through the cable came " + grower.power().getEnergyStored());
        helper.assertTrue(helper.getBlockState(AT).getValue(com.wrights.power.EnergyCableBlock.POWERED), "The cable's line is dark");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aRowOfPanelsWorksAsOne(GameTestHelper helper) {
        var first = panel(helper, WEST, SolarTier.SCOUT);
        var middle = panel(helper, AT, SolarTier.SCOUT);
        var grower = grower(helper, EAST);
        for (int i = 0; i < 200; i++) {
            first.work(Sun.FULL);
            middle.work(Sun.NONE);
        }
        int got = grower.power().getEnergyStored();
        helper.assertTrue(got + stored(first) + stored(middle) == 2_000, "200 ticks of 10 came to " + (got + stored(first) + stored(middle)));
        helper.assertTrue(got >= 1_900, "Only " + got + " reached the machine past the dark panel");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void otherModsMayTakeItsPowerButNotPutAnyIn(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.RANGER);
        panel.buffer().set(100);
        var storage = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(AT), Direction.DOWN);
        helper.assertTrue(storage != null && storage.getEnergyStored() == 100 && storage.getMaxEnergyStored() == 5_000, "No power to take from below");
        helper.assertTrue(storage.receiveEnergy(50, false) == 0 && storage.extractEnergy(60, false) == 60 && stored(panel) == 40, "After taking 60 it holds " + stored(panel));
        helper.succeed();
    }

    // ------------------------------------------------------------------ the block

    @GameTest(template = "test_empty")
    public static void itsPowerIsSavedAndItDropsItself(GameTestHelper helper) {
        var panel = panel(helper, AT, SolarTier.VECTOR);
        panel.buffer().set(1_234);
        var registries = helper.getLevel().registryAccess();
        var back = new SolarPanelBlockEntity(panel.getBlockPos(), panel.getBlockState());
        back.setLevel(helper.getLevel());
        back.loadWithComponents(panel.saveWithoutMetadata(registries), registries);
        helper.assertTrue(stored(back) == 1_234 && back.tier() == SolarTier.VECTOR, "Loaded " + stored(back));
        for (SolarTier tier : SolarTier.values()) {
            var state = ModBlocks.solarPanel(tier).get().defaultBlockState();
            var drops = Block.getDrops(state, helper.getLevel(), helper.absolutePos(AT), null, null, new ItemStack(Items.IRON_PICKAXE));
            helper.assertTrue(drops.size() == 1 && drops.getFirst().is(ModBlocks.solarPanelItem(tier).get()), tier + " dropped " + drops);
            helper.assertTrue(state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE), "A pickaxe is no help with " + tier);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aClickSaysWhatItMakesOrWhyNot(GameTestHelper helper) {
        var pos = helper.absolutePos(AT);
        panel(helper, AT, SolarTier.APEX);
        var level = helper.getLevel();
        if (level.dimensionType().hasSkyLight() && level.canSeeSky(pos.above())) {
            String day = SolarPanelBlock.status(level, pos, SolarTier.APEX, true).getString();
            String night = SolarPanelBlock.status(level, pos, SolarTier.APEX, false).getString();
            String wanted = level.isRaining() ? "Rain: making 200 FE per tick" : "Making 400 FE per tick";
            helper.assertTrue(day.equals(wanted), "By day it says: " + day);
            helper.assertTrue(night.equals("Night: making nothing until morning"), "At night it says: " + night);
        }
        helper.setBlock(AT.above(2), Blocks.STONE);
        // The shadow of the roof comes with the light, a moment later.
        helper.runAfterDelay(20, () -> {
            String covered = SolarPanelBlock.status(level, pos, SolarTier.APEX, true).getString();
            helper.assertTrue(covered.equals("Something is above it: it needs open sky"), "Under a roof it says: " + covered);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ research

    @GameTest(template = "test_empty")
    public static void eachPanelIsMadeAfterItsOwnProject(GameTestHelper helper) {
        ResearchNode[] projects = {ResearchNode.SOLAR, ResearchNode.RANGER_SOLAR_PANEL, ResearchNode.VECTOR_SOLAR_PANEL, ResearchNode.TEMPEST_SOLAR_PANEL,
                ResearchNode.APEX_SOLAR_PANEL};
        var nobody = player(helper);
        var done = player(helper, projects);
        for (SolarTier tier : SolarTier.values()) {
            var stack = new ItemStack(ModBlocks.solarPanelItem(tier).get());
            ResearchNode project = projects[tier.ordinal()];
            helper.assertTrue(ResearchCrafting.nodeFor(stack) == project, tier + " is behind " + ResearchCrafting.nodeFor(stack));
            helper.assertTrue(ResearchCrafting.lockedFor(nobody, stack, null) == project, tier + " is open without research");
            helper.assertTrue(ResearchCrafting.lockedFor(done, stack, null) == null, tier + " is locked after its research");
        }
        helper.assertTrue(Research.has(done, ResearchNode.APEX_SOLAR_PANEL) && !Research.has(nobody, ResearchNode.RANGER_SOLAR_PANEL), "The projects are not kept");
        helper.succeed();
    }

    /** The panel projects made the Ranger age ask for 10 projects where it asked for 9. Who had opened the next age with 9 keeps it. */
    @GameTest(template = "test_empty")
    public static void anAgeThatIsOpenStaysOpenThoughItNowAsksForMore(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var ledger = ResearchLedger.get(server);
        var player = player(helper);
        var id = player.getUUID();
        // An old world: 9 of the Ranger age's projects, none of them new, and the Vector age already opened.
        java.util.List<ResearchNode> old = java.util.List.of(ResearchNode.MIRROR, ResearchNode.SCANNING, ResearchNode.CHASSIS_RANGER, ResearchNode.ROTOR_RANGER,
                ResearchNode.FABRICATOR_RANGER, ResearchNode.CORE_RANGER, ResearchNode.KINETIC, ResearchNode.ENERGY_UPGRADE_1, ResearchNode.RESEARCH_LAB);
        old.forEach(node -> ledger.finish(id, node));
        helper.assertTrue(ledger.advance(id) && ledger.advance(id) && ledger.age(id) == 3, "The old world is in age " + ledger.age(id));
        int found = com.wrights.research.Ages.found(2, ledger.mask(id));
        int needed = com.wrights.research.Ages.needed(2, WrightsConfig.ageResearchPercent());
        helper.assertTrue(found == 9 && needed > found, "The Ranger age asks for " + needed + " and they have " + found);
        // Saved and loaded again, as when the world is opened in the new version.
        var registries = server.registryAccess();
        var back = ResearchLedger.load(ledger.save(new net.minecraft.nbt.CompoundTag(), registries), registries);
        helper.assertTrue(back.age(id) == 3, "After loading they are in age " + back.age(id));
        helper.assertTrue(com.wrights.research.Breakthrough.check(player).age() == 3, "Their age is counted as " + com.wrights.research.Breakthrough.check(player).age());
        helper.assertTrue(ResearchNode.CHASSIS_VECTOR.available(back.mask(id), back.age(id)), "A Vector project is closed to them");
        helper.assertTrue(ResearchNode.VECTOR_SOLAR_PANEL.age() <= back.age(id) && ResearchNode.RANGER_SOLAR_PANEL.available(back.mask(id), back.age(id)) == Research.has(player, ResearchNode.SOLAR),
                "The Ranger panel's project does not follow the Solar Module's");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void everyPanelHasARecipe(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (SolarTier tier : SolarTier.values()) {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, tier.id());
            var recipe = recipes.byKey(id);
            helper.assertTrue(recipe.isPresent() && recipe.get().value().getResultItem(helper.getLevel().registryAccess()).is(ModBlocks.solarPanelItem(tier).get()),
                    "No recipe makes the " + tier + " panel");
            if (tier != SolarTier.SCOUT) {
                var before = ModBlocks.solarPanelItem(SolarTier.values()[tier.ordinal() - 1]).get();
                helper.assertTrue(recipe.get().value().getIngredients().stream().anyMatch(part -> part.test(new ItemStack(before))), tier + " is not made from the panel before it");
            }
        }
        helper.succeed();
    }
}
