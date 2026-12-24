package com.wrights.block;

import com.wrights.WrightsMod;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, WrightsMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WrightportBlockEntity>> WRIGHTPORT = TYPES.register("wrightport",
            () -> BlockEntityType.Builder.of(WrightportBlockEntity::new, ModBlocks.WRIGHTPORT.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ResearchLabBlockEntity>> RESEARCH_LAB = TYPES.register("research_lab",
            () -> BlockEntityType.Builder.of(ResearchLabBlockEntity::new, ModBlocks.RESEARCH_LAB.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ResearchLabBlockEntity>> BASIC_RESEARCH_LAB = TYPES.register("basic_research_lab",
            () -> BlockEntityType.Builder.of(ResearchLabBlockEntity::new, ModBlocks.BASIC_RESEARCH_LAB.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BasicAssemblerBlockEntity>> BASIC_ASSEMBLER = TYPES.register("basic_assembler",
            () -> BlockEntityType.Builder.of(BasicAssemblerBlockEntity::new, ModBlocks.BASIC_ASSEMBLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AdvancedAssemblerBlockEntity>> ADVANCED_ASSEMBLER = TYPES.register("advanced_assembler",
            () -> BlockEntityType.Builder.of(AdvancedAssemblerBlockEntity::new, ModBlocks.ADVANCED_ASSEMBLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CrystalGrowerBlockEntity>> CRYSTAL_GROWER = TYPES.register("crystal_grower",
            () -> BlockEntityType.Builder.of(CrystalGrowerBlockEntity::new, ModBlocks.CRYSTAL_GROWER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.CoalGeneratorBlockEntity>> COAL_GENERATOR = TYPES.register("coal_generator",
            () -> BlockEntityType.Builder.of(com.wrights.power.CoalGeneratorBlockEntity::new, ModBlocks.COAL_GENERATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.SolarPanelBlockEntity>> SOLAR_PANEL = TYPES.register("solar_panel",
            () -> BlockEntityType.Builder.of(com.wrights.power.SolarPanelBlockEntity::new,
                    ModBlocks.SOLAR_PANELS.stream().map(net.neoforged.neoforge.registries.DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.CrystalGeneratorBlockEntity>> CRYSTAL_GENERATOR = TYPES.register("crystal_generator",
            () -> BlockEntityType.Builder.of(com.wrights.power.CrystalGeneratorBlockEntity::new, ModBlocks.CRYSTAL_GENERATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RoleChestBlockEntity>> ROLE_CHEST = TYPES.register("role_chest",
            () -> BlockEntityType.Builder.of(RoleChestBlockEntity::new,
                    ModBlocks.ROLE_CHESTS.stream().map(net.neoforged.neoforge.registries.DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.BeamLinkBlockEntity>> BEAM_LINK = TYPES.register("beam_link",
            () -> BlockEntityType.Builder.of(com.wrights.power.BeamLinkBlockEntity::new, ModBlocks.BEAM_LINK.get()).build(null));

    private ModBlockEntities() {
    }
}
