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

    private ModBlocks() {
    }
}
