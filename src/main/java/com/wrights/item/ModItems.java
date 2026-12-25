package com.wrights.item;

import java.util.ArrayList;
import java.util.List;

import com.wrights.WrightsMod;
import com.wrights.drone.PartSlot;
import com.wrights.drone.WrightTier;
import com.wrights.research.Ages;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WrightsMod.MOD_ID);

    public static final DeferredItem<ControllerItem> CONTROLLER = ITEMS.register("controller", () -> new ControllerItem(new net.minecraft.world.item.Item.Properties()
            .stacksTo(1)
            .rarity(Rarity.UNCOMMON)
            .component(ModDataComponents.CONTROLLER.get(), ControllerData.EMPTY)));

    /** No recipe: from the creative tab or a command. */
    public static final DeferredItem<CreativeControllerItem> CREATIVE_CONTROLLER = ITEMS.register("creative_controller", () -> new CreativeControllerItem(new net.minecraft.world.item.Item.Properties()
            .stacksTo(1)
            .rarity(Rarity.EPIC)
            .component(ModDataComponents.CONTROLLER.get(), ControllerData.EMPTY)));

    public static final DeferredItem<ControllerModuleItem> SCANNING_MODULE = ITEMS.register("scanning_module", () -> new ControllerModuleItem(new net.minecraft.world.item.Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), ControllerModuleItem.Kind.SCANNER));

    public static final DeferredItem<PersonalWrightportItem> PERSONAL_WRIGHTPORT = ITEMS.register("personal_wrightport", () -> new PersonalWrightportItem(new net.minecraft.world.item.Item.Properties()
            .stacksTo(1)
            .rarity(Rarity.UNCOMMON)
            .component(ModDataComponents.SWARM.get(), com.wrights.drone.Swarm.EMPTY)
            .component(ModDataComponents.PORT_ENERGY.get(), 0)));

    /** Grows a wrightport's energy store. Stacks in the port's energy upgrade slot. */
    public static final DeferredItem<PortUpgradeItem> ENERGY_UPGRADE = ITEMS.register("energy_upgrade", () -> new PortUpgradeItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), PortUpgrades.Kind.ENERGY));

    /** Lets a wrightport hold one more wright. Stacks in the port's bay upgrade slot. */
    public static final DeferredItem<PortUpgradeItem> BAY_UPGRADE = ITEMS.register("bay_upgrade", () -> new PortUpgradeItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), PortUpgrades.Kind.BAYS));

    /** The Stack Upgrades I to IV: in one of the mod's chests, each slot holds 2, 4, 8 or 16 stacks. */
    public static final java.util.List<DeferredItem<StackUpgradeItem>> STACK_UPGRADES = java.util.stream.IntStream.rangeClosed(1, com.wrights.logistics.StackUpgrades.TIERS)
            .mapToObj(tier -> ITEMS.register("stack_upgrade_" + tier, () -> new StackUpgradeItem(new Item.Properties()
                    .stacksTo(16)
                    .rarity(tier >= 3 ? Rarity.RARE : Rarity.UNCOMMON), tier)))
            .toList();

    /** The Stack Upgrade of a tier, 1 to 4. */
    public static StackUpgradeItem stackUpgrade(int tier) {
        return STACK_UPGRADES.get(tier - 1).get();
    }

    /** The ore lenses, in their order. Using one lets the player's scans tell more ores apart, for good. */
    public static final java.util.List<DeferredItem<OreLensItem>> ORE_LENSES = java.util.Arrays.stream(com.wrights.ore.OreLens.values())
            .map(lens -> ITEMS.register(lens.id() + "_lens", () -> new OreLensItem(new Item.Properties()
                    .stacksTo(16)
                    .rarity(lens.level() >= 3 ? Rarity.RARE : Rarity.UNCOMMON), lens)))
            .toList();

    public static OreLensItem lens(com.wrights.ore.OreLens lens) {
        return ORE_LENSES.get(lens.ordinal()).get();
    }

    static {
        // Ports had tiers, raised with kits, before they took upgrades. A kit still in a chest loads as an upgrade.
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "port_kit_mk2"), ENERGY_UPGRADE.getId());
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wrightport_kit_mk2"), ENERGY_UPGRADE.getId());
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "port_kit_mk3"), BAY_UPGRADE.getId());
        ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "wrightport_kit_mk3"), BAY_UPGRADE.getId());
    }

    public static final DeferredItem<PortModuleItem> SOLAR_MODULE = ITEMS.register("solar_module", () -> new PortModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), PortModuleItem.Kind.SOLAR));

    public static final DeferredItem<PortModuleItem> FUEL_MODULE = ITEMS.register("fuel_module", () -> new PortModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), PortModuleItem.Kind.FUEL));

    public static final DeferredItem<PortModuleItem> KINETIC_MODULE = ITEMS.register("kinetic_module", () -> new PortModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), PortModuleItem.Kind.KINETIC));

    public static final DeferredItem<PortModuleItem> FUSION_CORE_MODULE = ITEMS.register("fusion_core_module", () -> new PortModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.EPIC), PortModuleItem.Kind.FUSION));

    public static final DeferredItem<WrightModuleItem> CARRY_MODULE = ITEMS.register("carry_module", () -> new WrightModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.RARE), WrightModuleItem.Kind.CARRY));

    public static final DeferredItem<WrightModuleItem> FORTUNE_MODULE_1 = ITEMS.register("fortune_module_1", () -> new WrightModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), WrightModuleItem.Kind.FORTUNE_1));

    public static final DeferredItem<WrightModuleItem> FORTUNE_MODULE_2 = ITEMS.register("fortune_module_2", () -> new WrightModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.RARE), WrightModuleItem.Kind.FORTUNE_2));

    public static final DeferredItem<WrightModuleItem> FORTUNE_MODULE_3 = ITEMS.register("fortune_module_3", () -> new WrightModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.EPIC), WrightModuleItem.Kind.FORTUNE_3));

    public static final DeferredItem<WrightModuleItem> SILK_TOUCH_MODULE = ITEMS.register("silk_touch_module", () -> new WrightModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.UNCOMMON), WrightModuleItem.Kind.SILK_TOUCH));

    public static final DeferredItem<WrightModuleItem> SURVEY_MODULE = ITEMS.register("survey_module", () -> new WrightModuleItem(new Item.Properties()
            .stacksTo(16)
            .rarity(Rarity.RARE), WrightModuleItem.Kind.SURVEY));

    /** What a Research Lab works through, one at a time: a kind for each age. The Scout sample keeps the name it had before there were ages. */
    public static final List<DeferredItem<ResearchSampleItem>> SAMPLES = samples();

    private static List<DeferredItem<ResearchSampleItem>> samples() {
        List<DeferredItem<ResearchSampleItem>> samples = new ArrayList<>();
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            int of = age;
            samples.add(ITEMS.register(age == Ages.FIRST ? "research_sample" : "research_sample_" + Ages.id(age),
                    () -> new ResearchSampleItem(new Item.Properties().stacksTo(64), of)));
        }
        return List.copyOf(samples);
    }

    /** The Research Sample of that age. */
    public static ResearchSampleItem sample(int age) {
        return SAMPLES.get(Ages.clamp(age) - 1).get();
    }

    public static final DeferredItem<BlueprintItem> BLUEPRINT = ITEMS.register("blueprint", () -> new BlueprintItem(new net.minecraft.world.item.Item.Properties().stacksTo(16)));

    public static final DeferredItem<BlueprintFolderItem> BLUEPRINT_FOLDER = ITEMS.register("blueprint_folder", () -> new BlueprintFolderItem(new net.minecraft.world.item.Item.Properties().stacksTo(16)));

    public static final DeferredItem<WrightItem> WRIGHT = ITEMS.register("wright", () -> new WrightItem(new net.minecraft.world.item.Item.Properties().stacksTo(64)));

    /**
     * Metal names the parts were registered under before they were renamed; kept as aliases so saved items load.
     * Must stay above {@link #ROTORS} — static init runs top-to-bottom and {@link #parts} reads this.
     */
    private static final String[] RETIRED_TIERS = { "copper", "iron", "gold", "diamond", "netherite" };

    /** Rotor Assembly Scout (mk1) through Apex (mk5). */
    public static final List<DeferredItem<WrightPartItem>> ROTORS = parts(PartSlot.ROTOR);

    /** Fabricator Head Scout (mk1) through Apex (mk5). */
    public static final List<DeferredItem<WrightPartItem>> FABRICATORS = parts(PartSlot.FABRICATOR);

    /** Power Core Scout (mk1) through Apex (mk5). */
    public static final List<DeferredItem<WrightPartItem>> CORES = parts(PartSlot.CORE);

    /** Chassis Scout (mk1) through Apex (mk5): the frame a wright is built on; caps the tier of its other parts. */
    public static final List<DeferredItem<WrightPartItem>> CHASSIS = parts(PartSlot.CHASSIS);

    private static List<DeferredItem<WrightPartItem>> parts(PartSlot slot) {
        List<DeferredItem<WrightPartItem>> parts = new ArrayList<>();
        for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
            int mark = tier;
            String id = slot.getSerializedName() + "_mk" + mark;
            parts.add(ITEMS.register(id, () -> new WrightPartItem(new Item.Properties().stacksTo(64)
                    .rarity(mark == WrightTier.APEX ? Rarity.UNCOMMON : Rarity.COMMON), slot, mark)));
            String retired = switch (slot) {
                case ROTOR -> "wright_upgrade_";
                case FABRICATOR -> "wright_ops_";
                case CORE, CHASSIS -> null;
            };
            if (retired != null) {
                ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, retired + RETIRED_TIERS[mark - 1]),
                        ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, id));
            }
        }
        return List.copyOf(parts);
    }

    /** Copper, Iron, Gold, Obsidian and Netherite Plating: one for each tier, Scout first. */
    public static final List<DeferredItem<PartMaterialItem>> PLATINGS = List.of(material("copper_plating", new Item.Properties()),
            material("iron_plating", new Item.Properties()), material("gold_plating", new Item.Properties()),
            material("obsidian_plating", new Item.Properties()), material("netherite_plating", new Item.Properties().fireResistant()));

    public static final DeferredItem<PartMaterialItem> LIFT_COIL = material("lift_coil", new Item.Properties());
    public static final DeferredItem<PartMaterialItem> SWARM_THREAD = material("swarm_thread", new Item.Properties());
    public static final DeferredItem<PartMaterialItem> RESONANCE_CRYSTAL = material("resonance_crystal", new Item.Properties());

    /** Fitted to a Crystal Generator with a right-click, for Resonance Overdrive III ({@code CrystalLevels}). */
    public static final DeferredItem<OverdriveCoreItem> OVERDRIVE_CORE = ITEMS.register("overdrive_core", () -> new OverdriveCoreItem(new Item.Properties().rarity(net.minecraft.world.item.Rarity.RARE)));

    private static DeferredItem<PartMaterialItem> material(String id, Item.Properties properties) {
        return ITEMS.register(id, () -> new PartMaterialItem(properties));
    }

    private ModItems() {
    }
}
