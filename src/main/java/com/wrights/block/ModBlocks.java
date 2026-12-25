package com.wrights.block;

import com.wrights.WrightsMod;
import com.wrights.drone.Swarm;
import com.wrights.item.ModDataComponents;
import com.wrights.item.ModItems;
import com.wrights.research.Ages;
import com.wrights.item.WrightportBlockItem;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(WrightsMod.MOD_ID);

    public static final DeferredBlock<WrightportBlock> WRIGHTPORT = BLOCKS.register("wrightport", () -> new WrightportBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> WRIGHTPORT_ITEM = ModItems.ITEMS.register("wrightport",
            () -> new WrightportBlockItem(WRIGHTPORT.get(), new Item.Properties()
                    .stacksTo(64)
                    .component(ModDataComponents.SWARM.get(), Swarm.EMPTY)
                    .component(ModDataComponents.PORT_ENERGY.get(), 0)));

    public static final DeferredBlock<ResearchLabBlock> RESEARCH_LAB = BLOCKS.register("research_lab", () -> new ResearchLabBlock(
            BlockBehaviour.Properties.of(), Ages.LAST, LabLook.HOLO_FORGE, () -> ModBlockEntities.RESEARCH_LAB.get()));
    public static final DeferredItem<BlockItem> RESEARCH_LAB_ITEM = ModItems.ITEMS.register("research_lab",
            () -> new BlockItem(RESEARCH_LAB.get(), new Item.Properties()));
    /** The lab a player starts with. It does projects of the first two ages. */
    public static final DeferredBlock<ResearchLabBlock> BASIC_RESEARCH_LAB = BLOCKS.register("basic_research_lab", () -> new ResearchLabBlock(
            BlockBehaviour.Properties.of(), Ages.BASIC_LAB, LabLook.BASIC, () -> ModBlockEntities.BASIC_RESEARCH_LAB.get()));
    public static final DeferredItem<BlockItem> BASIC_RESEARCH_LAB_ITEM = ModItems.ITEMS.register("basic_research_lab",
            () -> new BlockItem(BASIC_RESEARCH_LAB.get(), new Item.Properties()));

    public static final DeferredBlock<BasicAssemblerBlock> BASIC_ASSEMBLER = BLOCKS.register("basic_assembler", () -> new BasicAssemblerBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> BASIC_ASSEMBLER_ITEM = ModItems.ITEMS.register("basic_assembler",
            () -> new BlockItem(BASIC_ASSEMBLER.get(), new Item.Properties()));

    public static final DeferredBlock<AdvancedAssemblerBlock> ADVANCED_ASSEMBLER = BLOCKS.register("advanced_assembler", () -> new AdvancedAssemblerBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> ADVANCED_ASSEMBLER_ITEM = ModItems.ITEMS.register("advanced_assembler",
            () -> new BlockItem(ADVANCED_ASSEMBLER.get(), new Item.Properties()));

    public static final DeferredBlock<CrystalGrowerBlock> CRYSTAL_GROWER = BLOCKS.register("crystal_grower", () -> new CrystalGrowerBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> CRYSTAL_GROWER_ITEM = ModItems.ITEMS.register("crystal_grower",
            () -> new BlockItem(CRYSTAL_GROWER.get(), new Item.Properties()));

    public static final DeferredBlock<com.wrights.power.CoalGeneratorBlock> COAL_GENERATOR = BLOCKS.register("coal_generator",
            () -> new com.wrights.power.CoalGeneratorBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> COAL_GENERATOR_ITEM = ModItems.ITEMS.register("coal_generator",
            () -> new BlockItem(COAL_GENERATOR.get(), new Item.Properties()));

    public static final DeferredBlock<com.wrights.power.EnergyCableBlock> ENERGY_CABLE = BLOCKS.register("energy_cable",
            () -> new com.wrights.power.EnergyCableBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> ENERGY_CABLE_ITEM = ModItems.ITEMS.register("energy_cable",
            () -> new BlockItem(ENERGY_CABLE.get(), new Item.Properties()));

    /** The cable of the late game: as an Energy Cable, and a run of only these carries a hundred times as much. */
    public static final DeferredBlock<com.wrights.power.ResonanceCableBlock> RESONANCE_CABLE = BLOCKS.register("resonance_cable",
            () -> new com.wrights.power.ResonanceCableBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> RESONANCE_CABLE_ITEM = ModItems.ITEMS.register("resonance_cable",
            () -> new BlockItem(RESONANCE_CABLE.get(), new Item.Properties()));

    public static final DeferredBlock<com.wrights.power.CrystalGeneratorBlock> CRYSTAL_GENERATOR = BLOCKS.register("crystal_generator",
            () -> new com.wrights.power.CrystalGeneratorBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> CRYSTAL_GENERATOR_ITEM = ModItems.ITEMS.register("crystal_generator",
            () -> new BlockItem(CRYSTAL_GENERATOR.get(), new Item.Properties()));

    public static final DeferredBlock<com.wrights.power.BeamLinkBlock> BEAM_LINK = BLOCKS.register("beam_link",
            () -> new com.wrights.power.BeamLinkBlock(BlockBehaviour.Properties.of()));
    public static final DeferredItem<BlockItem> BEAM_LINK_ITEM = ModItems.ITEMS.register("beam_link",
            () -> new BlockItem(BEAM_LINK.get(), new Item.Properties()));

    /** The Solar Panels, in the order of {@link com.wrights.power.SolarTier}, and their items. */
    public static final java.util.List<DeferredBlock<com.wrights.power.SolarPanelBlock>> SOLAR_PANELS = java.util.Arrays.stream(com.wrights.power.SolarTier.values())
            .map(tier -> BLOCKS.register(tier.id(), () -> new com.wrights.power.SolarPanelBlock(tier, BlockBehaviour.Properties.of()))).toList();
    public static final java.util.List<DeferredItem<BlockItem>> SOLAR_PANEL_ITEMS = SOLAR_PANELS.stream()
            .map(block -> ModItems.ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()))).toList();

    public static DeferredBlock<com.wrights.power.SolarPanelBlock> solarPanel(com.wrights.power.SolarTier tier) {
        return SOLAR_PANELS.get(tier.ordinal());
    }

    public static DeferredItem<BlockItem> solarPanelItem(com.wrights.power.SolarTier tier) {
        return SOLAR_PANEL_ITEMS.get(tier.ordinal());
    }

    /** The Dump, Storage, Supply and Request Chests, in the order of {@link com.wrights.logistics.ChestRole}, and their items. */
    public static final java.util.List<DeferredBlock<RoleChestBlock>> ROLE_CHESTS = com.wrights.logistics.ChestRole.CHESTS.stream()
            .map(role -> BLOCKS.register(role.id() + "_chest", () -> new RoleChestBlock(role, BlockBehaviour.Properties.of()))).toList();
    public static final java.util.List<DeferredItem<BlockItem>> ROLE_CHEST_ITEMS = ROLE_CHESTS.stream()
            .map(block -> ModItems.ITEMS.register(block.getId().getPath(), () -> (BlockItem) new com.wrights.item.RoleChestItem(block.get(), new Item.Properties()))).toList();

    public static DeferredBlock<RoleChestBlock> roleChest(com.wrights.logistics.ChestRole role) {
        return ROLE_CHESTS.get(role.ordinal());
    }

    private ModBlocks() {
    }
}
