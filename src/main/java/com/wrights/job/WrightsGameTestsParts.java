package com.wrights.job;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.ModBlocks;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.item.ModCreativeTabs;
import com.wrights.item.ModItems;
import com.wrights.item.WrightItem;
import com.wrights.research.Research;
import com.wrights.recipe.AssemblerRecipe;
import com.wrights.research.ResearchCrafting;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.platform.Levels;
import com.wrights.platform.Ids;

/** Platings and the other part materials: what they are made of, and what opens them. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsParts {
    private static final List<String> MATERIALS = List.of("copper_plating", "iron_plating", "gold_plating", "obsidian_plating",
            "netherite_plating", "lift_coil", "swarm_thread", "resonance_crystal");
    private static final List<String> PLATINGS = MATERIALS.subList(0, 5);
    private static final List<Item> METALS = List.of(Items.COPPER_INGOT, Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND, Items.NETHERITE_INGOT);

    private WrightsGameTestsParts() {
    }

    private static Item item(String id) {
        return Ids.item(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, id));
    }

    private static ItemStack craft(GameTestHelper helper, int width, List<Item> cells) {
        var input = CraftingInput.of(width, cells.size() / width, cells.stream().map(ItemStack::new).toList());
        return Levels.recipes(helper.getLevel()).getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
                .map(found -> found.value().assemble(input, helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
    }

    /** Fills a 3x3 grid from a pattern like "PRP/ A /PRP" and checks what comes out. */
    private static void makes(GameTestHelper helper, String id, int count, String pattern, Object... keys) {
        Map<Character, Item> key = new HashMap<>();
        for (int i = 0; i < keys.length; i += 2) {
            key.put((Character) keys[i], (Item) keys[i + 1]);
        }
        List<Item> cells = new ArrayList<>();
        String[] rows = pattern.split("/");
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                char c = y < rows.length && x < rows[y].length() ? rows[y].charAt(x) : ' ';
                cells.add(c == ' ' ? Items.AIR : key.get(c));
            }
        }
        ItemStack made = craft(helper, 3, cells);
        helper.assertTrue(made.is(item(id)) && made.getCount() == count, "Expected " + count + " " + id + ", got " + made);
    }

    @GameTest(template = "test_empty")
    public static void partMaterialsAreItems(GameTestHelper helper) {
        for (String id : MATERIALS) {
            Item item = item(id);
            helper.assertTrue(item != Items.AIR, id + " is not registered");
            helper.assertTrue(item.getDefaultMaxStackSize() == 64, id + " does not stack to 64");
            helper.assertTrue(item.components().has(DataComponents.FIRE_RESISTANT) == id.equals("netherite_plating"), id + " fire resistance");
        }
        CreativeModeTab tab = ModCreativeTabs.WRIGHTS.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true, helper.getLevel().registryAccess()));
        for (String id : MATERIALS) {
            helper.assertTrue(tab.getDisplayItems().stream().anyMatch(stack -> stack.is(item(id))), id + " is not in the creative tab");
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void partMaterialRecipes(GameTestHelper helper) {
        Item copper = Items.COPPER_INGOT, redstone = Items.REDSTONE, shard = Items.AMETHYST_SHARD, diamond = Items.DIAMOND, pane = Items.GLASS_PANE;
        Item coil = item("lift_coil"), thread = item("swarm_thread"), crystal = item("resonance_crystal"), glow = Items.GLOWSTONE_DUST;
        makes(helper, "copper_plating", 1, "M/M", 'M', copper);
        makes(helper, "iron_plating", 1, "M/M", 'M', Items.IRON_INGOT);
        makes(helper, "gold_plating", 1, "MTM", 'M', Items.GOLD_INGOT, 'T', thread);
        assembled(helper, "obsidian_plating", 4, Map.of(Items.OBSIDIAN, 8, diamond, 2, thread, 4, crystal, 1));
        assembled(helper, "netherite_plating", 4, Map.of(Items.NETHERITE_INGOT, 1, thread, 2, crystal, 1));
        makes(helper, "lift_coil", 1, "CRC/I I/CRC", 'C', copper, 'R', redstone, 'I', Items.IRON_INGOT);
        makes(helper, "swarm_thread", 2, "CSR/RSC", 'C', copper, 'S', Items.STRING, 'R', redstone);
        Item none = Items.AIR;
        helper.assertTrue(craft(helper, 3, List.of(none, diamond, none, shard, thread, shard, shard, thread, shard)).isEmpty()
                && Levels.recipes(helper.getLevel()).getRecipes().stream().noneMatch(found ->
                        found.value().getResultItem(helper.getLevel().registryAccess()).is(crystal)), "A Resonance Crystal can still be crafted");

        makes(helper, "chassis_mk1", 1, "PRP/ A /PRP", 'P', item("copper_plating"), 'R', redstone, 'A', shard);
        makes(helper, "rotor_mk1", 1, "GPG/R R/GGG", 'G', pane, 'P', item("copper_plating"), 'R', redstone);
        makes(helper, "fabricator_mk1", 1, "GCG/ACA/GGG", 'G', pane, 'C', copper, 'A', shard);
        makes(helper, "core_mk1", 1, "GPG/A A/GGG", 'G', pane, 'P', item("copper_plating"), 'A', shard);
        for (int tier = 2; tier <= 5; tier++) {
            Item plating = item(PLATINGS.get(tier - 1)), metal = METALS.get(tier - 1);
            // The same as they cost in a crafting grid before, and the rotors four at a time.
            assembled(helper, "chassis_mk" + tier, 1, Map.of(plating, 4, redstone, 2));
            assembled(helper, "rotor_mk" + tier, 4, Map.of(plating, 4, redstone, 8, PartSlot.ROTOR.item(tier - 1), 4, coil, 4));
            Item head = PartSlot.FABRICATOR.item(tier - 1), core = PartSlot.CORE.item(tier - 1);
            if (tier == 2) {
                assembled(helper, "fabricator_mk2", 1, Map.of(metal, 1, shard, 2, head, 1));
            } else {
                assembled(helper, "fabricator_mk" + tier, 1, Map.of(metal, 1, shard, 2, head, 1, thread, 2));
            }
            switch (tier) {
                case 2 -> assembled(helper, "core_mk2", 1, Map.of(plating, 1, redstone, 4, core, 1));
                case 3 -> assembled(helper, "core_mk3", 1, Map.of(plating, 1, Items.AMETHYST_SHARD, 2, core, 1));
                case 4 -> assembled(helper, "core_mk4", 1, Map.of(plating, 1, glow, 2, core, 1, crystal, 1));
                default -> assembled(helper, "core_mk5", 1, Map.of(coil, 4, crystal, 1, plating, 2, core, 1));
            }
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void platingLeavesVanillaIronRecipesAlone(GameTestHelper helper) {
        Item iron = Items.IRON_INGOT, none = Items.AIR;
        helper.assertTrue(craft(helper, 2, List.of(iron, iron, none, none)).is(Items.HEAVY_WEIGHTED_PRESSURE_PLATE), "Two iron side by side is no pressure plate");
        helper.assertTrue(craft(helper, 2, List.of(none, iron, iron, none)).is(Items.SHEARS), "Two iron on the diagonal is no shears");
        helper.assertTrue(craft(helper, 2, List.of(iron, none, iron, none)).is(item("iron_plating")), "Two upright iron is no plating in the small grid");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the recipe tree

    /** Checks that an item is made in the Advanced Assembler of just that, and that nothing crafts it. */
    private static void assembled(GameTestHelper helper, String id, int count, Map<Item, Integer> of) {
        AssemblerRecipe recipe = AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), item(id));
        helper.assertTrue(recipe != null && recipe.makes().getCount() == count && recipe.needs().equals(of), id + " is made with " + recipe);
        helper.assertTrue(Levels.recipes(helper.getLevel()).getAllRecipesFor(RecipeType.CRAFTING).stream()
                .noneMatch(found -> found.value().getResultItem(helper.getLevel().registryAccess()).is(item(id))), id + " can still be crafted");
    }

    /** The recipe for one of our own items, by its id, or null for anything else. */
    private static CraftingRecipe recipe(GameTestHelper helper, Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return !id.getNamespace().equals(WrightsMod.MOD_ID) ? null : Levels.recipes(helper.getLevel()).byKey(id)
                .filter(found -> found.value() instanceof CraftingRecipe).map(found -> (CraftingRecipe) found.value()).orElse(null);
    }

    /** One way to make something: what goes in, and how many come out. */
    private record Making(List<Item> uses, int gives) {
    }

    /** How one of our own items is made: grown in the Research Lab, made in the Advanced Assembler or crafted. Null for anything else. */
    private static Making making(GameTestHelper helper, Item item) {
        if (item == ModItems.RESONANCE_CRYSTAL.get()) {
            List<Item> uses = new ArrayList<>();
            CrystalGrowth.INGREDIENTS.forEach(part -> uses.addAll(java.util.Collections.nCopies(part.count(), part.item().get())));
            return new Making(uses, 1);
        }
        AssemblerRecipe component = AssemblerRecipe.making(AssemblerRecipe.all(helper.getLevel()), item);
        if (component != null) {
            List<Item> uses = new ArrayList<>();
            component.needs().forEach((each, count) -> uses.addAll(java.util.Collections.nCopies(count, each)));
            return new Making(uses, component.makes().getCount());
        }
        CraftingRecipe recipe = recipe(helper, item);
        return recipe == null ? null : new Making(ingredients(recipe), recipe.getResultItem(helper.getLevel().registryAccess()).getCount());
    }

    private static List<Item> ingredients(CraftingRecipe recipe) {
        List<Item> items = new ArrayList<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (!ingredient.isEmpty()) {
                items.add(ingredient.getItems()[0].getItem());
            }
        }
        return items;
    }

    /** The tier an item belongs to: a part's own, a plating's metal, and the first tier the others are used in. */
    private static int tier(Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).getPath();
        return switch (id) {
            case "scout_solar_panel" -> 1;
            case "lift_coil" -> 2;
            case "swarm_thread" -> 3;
            case "resonance_crystal", "carry_module", "crystal_generator", "beam_link" -> 4;
            case "advanced_assembler" -> 4;
            default -> PLATINGS.contains(id) ? PLATINGS.indexOf(id) + 1
                    : item instanceof com.wrights.item.WrightPartItem part ? part.tier() : 0;
        };
    }

    /** Adds the item after everything it is made of. Fails on a loop, a missing recipe, or an ingredient of a later tier. */
    static void walk(GameTestHelper helper, Item item, Set<Item> path, Set<Item> done) {
        if (done.contains(item)) {
            return;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        helper.assertTrue(path.add(item), "Loop through " + id);
        if (!id.getNamespace().equals("minecraft")) {
            Making making = making(helper, item);
            helper.assertTrue(making != null, "No way to make " + id);
            for (Item part : making.uses()) {
                helper.assertTrue(tier(part) <= tier(item), id + " needs the later " + part);
                walk(helper, part, path, done);
            }
        }
        path.remove(item);
        done.add(item);
    }

    @GameTest(template = "test_empty")
    public static void everyPartCanBeMadeFromVanillaItems(GameTestHelper helper) {
        Set<Item> done = new LinkedHashSet<>();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                walk(helper, slot.item(tier), new LinkedHashSet<>(), done);
            }
        }
        for (String id : MATERIALS) {
            helper.assertTrue(done.contains(item(id)), "No part uses " + id);
        }
        helper.succeed();
    }

    /** A Scout and a Ranger, the benches and samples on the way to them, and the first solar power are made of cheap things from the Overworld. */
    @GameTest(template = "test_empty")
    public static void nothingUpToAVectorNeedsTheNether(GameTestHelper helper) {
        Set<Item> used = new LinkedHashSet<>();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.RANGER; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                walk(helper, slot.item(tier), new LinkedHashSet<>(), used);
            }
        }
        for (String id : List.of("wrightport", "controller", "basic_assembler", "basic_research_lab", "research_sample", "research_sample_ranger", "scout_solar_panel", "solar_module")) {
            walk(helper, item(id), new LinkedHashSet<>(), used);
        }
        walk(helper, com.wrights.research.Breakthrough.price(1).core(), new LinkedHashSet<>(), used);
        used.removeIf(item -> !BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("minecraft"));
        Set<Item> cheap = Set.of(Items.COPPER_INGOT, Items.IRON_INGOT, Items.REDSTONE, Items.AMETHYST_SHARD, Items.GLASS, Items.GLASS_PANE, Items.PAPER, Items.LAPIS_LAZULI);
        used.removeAll(cheap);
        helper.assertTrue(used.isEmpty(), "A Scout or a Ranger also needs " + used);
        // A Vector comes before the diamonds a Nether portal takes.
        Set<Item> vector = new LinkedHashSet<>();
        for (PartSlot slot : PartSlot.values()) {
            walk(helper, slot.item(WrightTier.VECTOR), new LinkedHashSet<>(), vector);
        }
        for (Item late : List.of(Items.GLOWSTONE_DUST, Items.QUARTZ, Items.DIAMOND, Items.OBSIDIAN, Items.NETHERITE_INGOT)) {
            helper.assertTrue(!vector.contains(late), "A Vector needs " + late);
        }
        helper.succeed();
    }

    /**
     * Nobody gets stuck on the way to an Apex: what the Advanced Assembler and the Tempest age cost can be made without the
     * assembler, and each age's price without anything of a later one.
     */
    @GameTest(template = "test_empty")
    public static void noComponentIsNeededBeforeTheAssembler(GameTestHelper helper) {
        List<Item> components = AssemblerRecipe.all(helper.getLevel()).stream().filter(each -> each.maker() == AssemblerRecipe.Maker.ADVANCED).map(each -> each.makes().getItem()).toList();
        helper.assertTrue(components.size() == 14, "Components: " + components);
        Set<Item> before = new LinkedHashSet<>();
        walk(helper, com.wrights.block.ModBlocks.ADVANCED_ASSEMBLER_ITEM.get(), new LinkedHashSet<>(), before);
        walk(helper, item("research_sample_tempest"), new LinkedHashSet<>(), before);
        for (int age = 1; age <= 3; age++) {
            walk(helper, com.wrights.research.Breakthrough.price(age).core(), new LinkedHashSet<>(), before);
        }
        for (Item each : components) {
            helper.assertTrue(!before.contains(each), "The way to the Advanced Assembler goes through " + each);
        }
        helper.assertTrue(com.wrights.research.Breakthrough.price(4).core() == PartSlot.CORE.item(4), "The Apex age costs another core");
        Set<ResearchNode> needed = EnumSet.noneOf(ResearchNode.class);
        List<ResearchNode> open = new ArrayList<>(List.of(ResearchNode.ADVANCED_ASSEMBLER));
        while (!open.isEmpty()) {
            ResearchNode node = open.removeLast();
            if (needed.add(node)) {
                open.addAll(node.needs());
            }
        }
        helper.assertTrue(java.util.Collections.disjoint(needed, tierNodes(4, 5)), "The Advanced Assembler needs " + needed);
        helper.succeed();
    }

    /**
     * A new player gets all the way to an Apex with no crafting grid for the parts from Ranger and up. What they can make opens
     * research, and research opens more to make: labs, ages and assemblers are only used once they can be had.
     */
    @GameTest(template = "test_empty")
    public static void aNewPlayerGetsToAnApexWithAssemblersAlone(GameTestHelper helper) {
        var manager = Levels.recipes(helper.getLevel());
        var registries = helper.getLevel().registryAccess();
        Item basic = ModBlocks.BASIC_ASSEMBLER_ITEM.get(), advanced = ModBlocks.ADVANCED_ASSEMBLER_ITEM.get();
        Item firstLab = ModBlocks.BASIC_RESEARCH_LAB_ITEM.get(), lab = ModBlocks.RESEARCH_LAB_ITEM.get();
        List<String> samples = List.of("research_sample", "research_sample_ranger", "research_sample_vector", "research_sample_tempest", "research_sample_apex");
        Set<Item> have = new LinkedHashSet<>();
        java.util.function.Predicate<Item> has = item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("minecraft") || have.contains(item);
        com.wrights.research.ResearchSet[] done = {com.wrights.research.ResearchSet.EMPTY};
        java.util.function.Predicate<Item> open = item -> ResearchCrafting.missing(item, node -> node.done(done[0])) == null;
        int age = 1;
        for (boolean more = true; more;) {
            more = false;
            for (var found : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
                Item made = found.value().getResultItem(registries).getItem();
                boolean ours = BuiltInRegistries.ITEM.getKey(made).getNamespace().equals(WrightsMod.MOD_ID);
                boolean assemblerOnly = made instanceof com.wrights.item.WrightPartItem part && part.tier() > WrightTier.SCOUT;
                if (ours && !assemblerOnly && open.test(made) && found.value().getIngredients().stream()
                        .allMatch(each -> each.isEmpty() || java.util.Arrays.stream(each.getItems()).anyMatch(stack -> has.test(stack.getItem())))) {
                    more |= have.add(made);
                }
            }
            for (AssemblerRecipe recipe : AssemblerRecipe.all(helper.getLevel())) {
                boolean machine = have.contains(advanced) || have.contains(basic) && recipe.maker() == AssemblerRecipe.Maker.BASIC;
                Item made = recipe.makes().getItem();
                if (machine && open.test(made) && recipe.needs().keySet().stream().allMatch(has)) {
                    more |= have.add(made);
                }
            }
            if (have.contains(ModBlocks.CRYSTAL_GROWER_ITEM.get()) && open.test(ModItems.RESONANCE_CRYSTAL.get())
                    && CrystalGrowth.INGREDIENTS.stream().allMatch(each -> has.test(each.item().get()))) {
                more |= have.add(ModItems.RESONANCE_CRYSTAL.get());
            }
            for (ResearchNode node : ResearchNode.values()) {
                boolean aLab = have.contains(lab) || have.contains(firstLab) && node.age() <= com.wrights.research.Ages.BASIC_LAB;
                boolean aSample = samples.stream().anyMatch(id -> node.takes(samples.indexOf(id) + 1) && have.contains(item(id)));
                if (aLab && aSample && node.available(done[0], age)) {
                    done[0] = done[0].with(node);
                    more = true;
                }
            }
            if (age < com.wrights.research.Ages.LAST) {
                int now = age;
                var key = com.wrights.research.Ages.key(age);
                // Each tier starts from a finished wright of the one below, so all lower parts are needed too.
                boolean flies = have.contains(now > 3 ? advanced : basic) && java.util.stream.IntStream.rangeClosed(1, now)
                        .allMatch(tier -> java.util.Arrays.stream(PartSlot.values()).allMatch(slot -> have.contains(slot.item(tier))));
                if (flies && have.contains(com.wrights.research.Breakthrough.price(age).core()) && (key == null || key.done(done[0]))
                        && com.wrights.research.Ages.found(age, done[0]) >= com.wrights.research.Ages.needed(age, WrightsConfig.ageResearchPercent())) {
                    age++;
                    more = true;
                }
            }
        }
        List<Item> goals = new ArrayList<>(List.of(basic, advanced, firstLab, lab, ModBlocks.WRIGHTPORT_ITEM.get(), item("personal_wrightport")));
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                goals.add(slot.item(tier));
            }
        }
        goals.removeIf(have::contains);
        helper.assertTrue(age == com.wrights.research.Ages.LAST && goals.isEmpty(), "Stuck in age " + age + " without " + goals);
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void firstApexCostsFourNetherite(GameTestHelper helper) {
        // One Scout raised a tier at a time. The parts taken off go into the next tier's parts.
        Map<Item, Integer> need = new HashMap<>();
        for (PartSlot slot : PartSlot.values()) {
            need.merge(slot.item(WrightTier.APEX), slot.perWright(), Integer::sum);
        }
        for (int tier = WrightTier.SCOUT; tier < WrightTier.APEX; tier++) {
            need.merge(PartSlot.CHASSIS.item(tier), 1, Integer::sum);
        }
        Set<Item> order = new LinkedHashSet<>();
        need.keySet().forEach(item -> walk(helper, item, new LinkedHashSet<>(), order));
        for (Item item : new ArrayList<>(order).reversed()) {
            Making making = making(helper, item);
            if (making == null) {
                continue;
            }
            int crafts = Math.ceilDiv(need.getOrDefault(item, 0), making.gives());
            making.uses().forEach(part -> need.merge(part, crafts, Integer::sum));
        }
        Map<String, Integer> raw = new java.util.TreeMap<>();
        need.forEach((item, count) -> {
            if (making(helper, item) == null) {
                raw.put(BuiltInRegistries.ITEM.getKey(item).getPath(), count);
            }
        });
        WrightsMod.LOGGER.info("First Apex, raw: {}", raw);
        helper.assertTrue(raw.get("netherite_ingot") == 4, "A first Apex costs " + raw);
        helper.succeed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 60)
    public static void aCrafterMakesPlatingWithNoPlayer(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, Blocks.CRAFTER.defaultBlockState().setValue(BlockStateProperties.ORIENTATION, net.minecraft.core.FrontAndTop.UP_NORTH));
        CrafterBlockEntity crafter = WrightsGameTestsHelp.blockEntity(helper, at);
        crafter.setItem(1, new ItemStack(Items.IRON_INGOT));
        crafter.setItem(4, new ItemStack(Items.IRON_INGOT));
        helper.setBlock(at.relative(Direction.EAST), Blocks.REDSTONE_BLOCK);
        helper.succeedWhen(() -> helper.assertItemEntityPresent(item("iron_plating"), at.above(), 2.0));
    }

    @GameTest(template = "test_empty")
    public static void aKitFromTheBasicAssemblerTurnsAScoutIntoARanger(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos, ModBlocks.BASIC_ASSEMBLER.get().defaultBlockState());
        var bench = (BasicAssemblerBlockEntity) level.getBlockEntity(pos);
        var player = player(helper);
        for (PartSlot slot : PartSlot.values()) {
            finish(helper, player, node(slot, 2));
            AssemblerRecipe recipe = AssemblerRecipe.making(AssemblerRecipe.basic(level), slot.item(2));
            helper.assertTrue(recipe != null && recipe(helper, slot.item(2)) == null, "Not made in the Basic Assembler alone: " + slot);
            ItemStack made = recipe.makes().copy();
            helper.assertTrue(made.is(slot.item(2)) && ResearchCrafting.lockedFor(player, made, null) == null, "Could not make " + slot);
            bench.items().setStackInSlot(BasicAssemblerBlockEntity.PARTS + slot.ordinal(), made.copyWithCount(slot.perWright()));
        }
        bench.items().setStackInSlot(BasicAssemblerBlockEntity.WRIGHT, WrightItem.stack(Loadout.SCOUT, "Berta", 1));
        helper.assertTrue(bench.start(player), "The assembler did not start");
        for (int i = 0; i < 2_000 && bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT).isEmpty(); i++) {
            BasicAssemblerBlockEntity.serverTick(level, pos, bench.getBlockState(), bench);
        }
        ItemStack ranger = bench.items().getStackInSlot(BasicAssemblerBlockEntity.RESULT);
        helper.assertTrue(WrightItem.parts(ranger).equals(new Loadout(2, 2, 2, 2)) && "Berta".equals(WrightItem.nameOf(ranger)), "Made " + ranger);
        helper.succeed();
    }

    // ------------------------------------------------------------------ research

    private static ServerPlayer player(GameTestHelper helper) {
        return FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Maker"));
    }

    private static ResearchNode locked(ServerPlayer player, String id) {
        return ResearchCrafting.lockedFor(player, new ItemStack(item(id)), null);
    }

    private static ResearchNode node(PartSlot slot, int tier) {
        return Research.partNode(slot, tier);
    }

    /** Refused with that project named before, and open with only one of {@code openers} done. */
    private static void opens(GameTestHelper helper, String id, ResearchNode named, Set<ResearchNode> openers) {
        var ledger = ResearchLedger.get(helper.getLevel().getServer());
        var fresh = player(helper);
        helper.assertTrue(locked(fresh, id) == named, id + " is refused with " + locked(fresh, id));
        for (ResearchNode node : ResearchNode.values()) {
            var player = player(helper);
            ledger.finish(player.getUUID(), node);
            ResearchNode left = locked(player, id);
            helper.assertTrue(left == (openers.contains(node) ? null : named), id + " with only " + node + ": " + left);
        }
    }

    static Set<ResearchNode> tierNodes(int from, int to) {
        Set<ResearchNode> nodes = EnumSet.noneOf(ResearchNode.class);
        for (int tier = from; tier <= to; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                nodes.add(node(slot, tier));
            }
        }
        return nodes;
    }

    @GameTest(template = "test_empty")
    public static void oneProjectOpensAPartMaterial(GameTestHelper helper) {
        helper.assertTrue(locked(player(helper), "copper_plating") == null, "Copper Plating is locked");
        for (int tier = 2; tier <= 5; tier++) {
            Set<ResearchNode> plating = tierNodes(tier, tier);
            // The modules of that age are made with it too.
            switch (tier) {
                case 2 -> plating.addAll(List.of(ResearchNode.FORTUNE_1, ResearchNode.SILK_TOUCH));
                case 3 -> plating.addAll(List.of(ResearchNode.FORTUNE_2, ResearchNode.SURVEY));
                case 4 -> plating.addAll(List.of(ResearchNode.CARRY, ResearchNode.CRYSTAL_GENERATOR, ResearchNode.BEAM_LINKS));
                default -> plating.add(ResearchNode.FORTUNE_3);
            }
            opens(helper, PLATINGS.get(tier - 1), node(PartSlot.CHASSIS, tier), plating);
        }
        // The Carry Module is made with all four of these.
        Set<ResearchNode> thread = tierNodes(3, 5);
        thread.add(ResearchNode.CARRY);
        opens(helper, "swarm_thread", ResearchNode.CHASSIS_VECTOR, thread);
        // The Apex Core is made with Lift Coils, and its project asks for no rotor project.
        opens(helper, "lift_coil", ResearchNode.ROTOR_RANGER, EnumSet.of(ResearchNode.ROTOR_RANGER, ResearchNode.ROTOR_VECTOR,
                ResearchNode.ROTOR_TEMPEST, ResearchNode.ROTOR_APEX, ResearchNode.CORE_APEX, ResearchNode.CARRY, ResearchNode.CRYSTAL_GENERATOR, ResearchNode.BEAM_LINKS));
        Set<ResearchNode> crystal = tierNodes(4, 5);
        crystal.add(ResearchNode.ADVANCED_ASSEMBLER);
        crystal.add(ResearchNode.CARRY);
        crystal.add(ResearchNode.GEMS_LENS);
        crystal.add(ResearchNode.DEEP_LENS);
        opens(helper, "resonance_crystal", ResearchNode.ADVANCED_ASSEMBLER, crystal);
        helper.succeed();
    }

    static void finish(GameTestHelper helper, ServerPlayer player, ResearchNode node) {
        node.needs().forEach(need -> finish(helper, player, need));
        ResearchLedger.get(helper.getLevel().getServer()).finish(player.getUUID(), node);
    }

    @GameTest(template = "test_empty")
    public static void aResearchedPartCanAlwaysBeMade(GameTestHelper helper) {
        for (int tier = 1; tier <= 5; tier++) {
            for (PartSlot slot : PartSlot.values()) {
                var player = player(helper);
                if (tier > 1) {
                    helper.assertTrue(ResearchCrafting.lockedFor(player, new ItemStack(slot.item(tier)), null) != null, slot + " " + tier + " was never locked");
                    finish(helper, player, node(slot, tier));
                }
                Set<Item> all = new LinkedHashSet<>();
                walk(helper, slot.item(tier), new LinkedHashSet<>(), all);
                for (Item item : all) {
                    ResearchNode left = ResearchCrafting.lockedFor(player, new ItemStack(item), null);
                    helper.assertTrue(left == null, slot + " " + tier + " is researched, but " + item + " needs " + left);
                }
            }
        }
        var carries = player(helper);
        ItemStack module = new ItemStack(ModItems.CARRY_MODULE.get());
        helper.assertTrue(ResearchCrafting.lockedFor(carries, module, null) == ResearchNode.CARRY, "The Carry Module was never locked");
        finish(helper, carries, ResearchNode.CARRY);
        Set<Item> all = new LinkedHashSet<>();
        walk(helper, module.getItem(), new LinkedHashSet<>(), all);
        for (Item item : all) {
            ResearchNode left = ResearchCrafting.lockedFor(carries, new ItemStack(item), null);
            helper.assertTrue(left == null, "Carry is researched, but " + item + " needs " + left);
        }
        var burns = player(helper);
        ItemStack generator = new ItemStack(ModBlocks.CRYSTAL_GENERATOR_ITEM.get());
        helper.assertTrue(ResearchCrafting.lockedFor(burns, generator, null) == ResearchNode.CRYSTAL_GENERATOR, "The Crystal Generator was never locked");
        finish(helper, burns, ResearchNode.CRYSTAL_GENERATOR);
        // It takes a Tempest Power Core, a part with a project of its own, so the generator's project needs that one first.
        helper.assertTrue(ResearchNode.CRYSTAL_GENERATOR.needs().contains(ResearchNode.CORE_TEMPEST), "The Crystal Generator can be researched before its Tempest Power Core");
        for (AssemblerRecipe recipe : AssemblerRecipe.all(helper.getLevel())) {
            if (recipe.makes().is(generator.getItem())) {
                for (ItemStack each : recipe.takes()) {
                    ResearchNode left = ResearchCrafting.lockedFor(burns, each, null);
                    helper.assertTrue(left == null, "For the Crystal Generator " + each + " needs " + left);
                }
            }
        }
        all.clear();
        walk(helper, generator.getItem(), new LinkedHashSet<>(), all);
        for (Item item : all) {
            ResearchNode left = ResearchCrafting.lockedFor(burns, new ItemStack(item), null);
            helper.assertTrue(left == null, "The Crystal Generator is researched, but " + item + " needs " + left);
        }
        var beams = player(helper);
        ItemStack link = new ItemStack(ModBlocks.BEAM_LINK_ITEM.get());
        helper.assertTrue(ResearchCrafting.lockedFor(beams, link, null) == ResearchNode.BEAM_LINKS, "The Beam Link was never locked");
        finish(helper, beams, ResearchNode.BEAM_LINKS);
        all.clear();
        walk(helper, link.getItem(), new LinkedHashSet<>(), all);
        for (Item item : all) {
            ResearchNode left = ResearchCrafting.lockedFor(beams, new ItemStack(item), null);
            helper.assertTrue(left == null, "Beam Links is researched, but " + item + " needs " + left);
        }
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void nothingIsLockedWithoutResearchOrInCreative(GameTestHelper helper) {
        var creative = player(helper);
        creative.getAbilities().instabuild = true;
        var carrier = player(helper);
        carrier.getInventory().add(new ItemStack(ModItems.CREATIVE_CONTROLLER.get()));
        var plain = player(helper);
        for (String id : MATERIALS) {
            helper.assertTrue(locked(creative, id) == null, id + " is locked in creative");
            helper.assertTrue(locked(carrier, id) == null, id + " is locked with a Creative Controller");
        }
        helper.assertTrue(locked(plain, "netherite_plating") != null, "Research is off in this test world");
        WrightsConfig.RESEARCH.set(false);
        try {
            for (String id : MATERIALS) {
                helper.assertTrue(locked(plain, id) == null, id + " is locked with research off");
            }
        } finally {
            WrightsConfig.RESEARCH.set(true);
        }
        helper.succeed();
    }
}
