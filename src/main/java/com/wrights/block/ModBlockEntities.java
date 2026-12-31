package com.wrights.block;

import com.wrights.WrightsMod;
import com.wrights.platform.Registering;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, WrightsMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WrightportBlockEntity>> WRIGHTPORT = TYPES.register("wrightport",
            () -> Registering.blockEntity(WrightportBlockEntity::new, ModBlocks.WRIGHTPORT.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ResearchLabBlockEntity>> RESEARCH_LAB = TYPES.register("research_lab",
            () -> Registering.blockEntity(ResearchLabBlockEntity::new, ModBlocks.RESEARCH_LAB.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ResearchLabBlockEntity>> BASIC_RESEARCH_LAB = TYPES.register("basic_research_lab",
            () -> Registering.blockEntity(ResearchLabBlockEntity::new, ModBlocks.BASIC_RESEARCH_LAB.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BasicAssemblerBlockEntity>> BASIC_ASSEMBLER = TYPES.register("basic_assembler",
            () -> Registering.blockEntity(BasicAssemblerBlockEntity::new, ModBlocks.BASIC_ASSEMBLER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AdvancedAssemblerBlockEntity>> ADVANCED_ASSEMBLER = TYPES.register("advanced_assembler",
            () -> Registering.blockEntity(AdvancedAssemblerBlockEntity::new, ModBlocks.ADVANCED_ASSEMBLER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CrystalGrowerBlockEntity>> CRYSTAL_GROWER = TYPES.register("crystal_grower",
            () -> Registering.blockEntity(CrystalGrowerBlockEntity::new, ModBlocks.CRYSTAL_GROWER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.CoalGeneratorBlockEntity>> COAL_GENERATOR = TYPES.register("coal_generator",
            () -> Registering.blockEntity(com.wrights.power.CoalGeneratorBlockEntity::new, ModBlocks.COAL_GENERATOR.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.SolarPanelBlockEntity>> SOLAR_PANEL = TYPES.register("solar_panel",
            () -> Registering.blockEntity(com.wrights.power.SolarPanelBlockEntity::new,
                    ModBlocks.SOLAR_PANELS.stream().map(net.neoforged.neoforge.registries.DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.CrystalGeneratorBlockEntity>> CRYSTAL_GENERATOR = TYPES.register("crystal_generator",
            () -> Registering.blockEntity(com.wrights.power.CrystalGeneratorBlockEntity::new, ModBlocks.CRYSTAL_GENERATOR.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RoleChestBlockEntity>> ROLE_CHEST = TYPES.register("role_chest",
            () -> Registering.blockEntity(RoleChestBlockEntity::new,
                    ModBlocks.ROLE_CHESTS.stream().map(net.neoforged.neoforge.registries.DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.wrights.power.BeamLinkBlockEntity>> BEAM_LINK = TYPES.register("beam_link",
            () -> Registering.blockEntity(com.wrights.power.BeamLinkBlockEntity::new, ModBlocks.BEAM_LINK.get()));

    private ModBlockEntities() {
    }
}
