package com.wrights;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;

import com.wrights.block.ModBlockEntities;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlock;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.item.ModCreativeTabs;
import com.wrights.item.ModDataComponents;
import com.wrights.item.ModItems;
import com.wrights.entity.ModEntities;
import com.wrights.menu.ModMenus;
import com.wrights.network.BlueprintNetwork;
import com.wrights.recipe.ModRecipes;
import com.wrights.sound.ModSounds;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import top.theillusivec4.curios.api.CuriosApi;

@Mod(WrightsMod.MOD_ID)
public class WrightsMod {
    public static final String MOD_ID = "wrights";
    public static final Logger LOGGER = LogUtils.getLogger();

    public WrightsMod(IEventBus modBus, ModContainer container) {
        ModDataComponents.DATA_COMPONENTS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModBlocks.BLOCKS.register(modBus);
        ModBlockEntities.TYPES.register(modBus);
        ModMenus.MENUS.register(modBus);
        ModEntities.ENTITIES.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        com.wrights.drone.carry.CarryStamps.TYPES.register(modBus);
        ModRecipes.SERIALIZERS.register(modBus);
        ModRecipes.TYPES.register(modBus);
        com.wrights.block.ModParticles.TYPES.register(modBus);
        modBus.addListener(BlueprintNetwork::register);
        modBus.addListener(WrightsMod::commonSetup);
        modBus.addListener(WrightsMod::registerCapabilities);
        container.registerConfig(ModConfig.Type.SERVER, WrightsConfig.SPEC);
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Loading.class, WrightsConfig::onRead);
        modBus.addListener(net.neoforged.fml.event.config.ModConfigEvent.Reloading.class, WrightsConfig::onRead);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            container.registerConfig(ModConfig.Type.CLIENT, WrightsClientConfig.SPEC);
        }
        LOGGER.info("Wrights loaded");
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        // Block-level so Jade / pipes see energy on the upper half too (BE lives on the lower half only).
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> {
                    if (state == null || !(state.getBlock() instanceof WrightportBlock) || !com.wrights.power.PowerFaces.open(state, side)) {
                        return null;
                    }
                    var base = WrightportBlock.base(state, pos);
                    var entity = be != null && base.equals(pos) ? be : level.getBlockEntity(base);
                    return entity instanceof WrightportBlockEntity port ? port.energyStorage() : null;
                },
                ModBlocks.WRIGHTPORT.get());
        // Hoppers and pipes reach the mod's own chests from any side, as they do a vanilla chest.
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.ROLE_CHEST.get(),
                (chest, side) -> chest.pipes());
        // Hoppers and pipes can feed a lab from any side.
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.RESEARCH_LAB.get(),
                (lab, side) -> lab.pipes());
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.RESEARCH_LAB.get(),
                (lab, side) -> lab.power());
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.BASIC_RESEARCH_LAB.get(),
                (lab, side) -> lab.power());
        // New parts go in and finished wrights come out, by pipe or hopper.
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.ADVANCED_ASSEMBLER.get(),
                com.wrights.block.AdvancedAssemblerBlock::pipes);
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.ADVANCED_ASSEMBLER.get(),
                (assembler, side) -> assembler.energy());
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.BASIC_RESEARCH_LAB.get(),
                (lab, side) -> lab.pipes());
        // All that goes into a Crystal Grower or comes out of it goes through its bottom: things and power.
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.CRYSTAL_GROWER.get(),
                (grower, side) -> com.wrights.power.PowerFaces.open(grower.getBlockState(), side) ? grower.pipes() : null);
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.CRYSTAL_GROWER.get(),
                (grower, side) -> com.wrights.power.PowerFaces.open(grower.getBlockState(), side) ? grower.power() : null);
        // A power source hands its power on by itself. Cables of other mods may also take it.
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.COAL_GENERATOR.get(),
                (generator, side) -> generator.buffer());
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                ModBlockEntities.COAL_GENERATOR.get(),
                (generator, side) -> generator.pipes());
        // A Crystal Generator is two blocks; both stand for the one generator.
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> {
                    var generator = com.wrights.power.CrystalGeneratorBlock.at(level, pos, state);
                    return generator == null || !com.wrights.power.PowerFaces.open(state, side) ? null : generator.buffer();
                },
                ModBlocks.CRYSTAL_GENERATOR.get());
        event.registerBlock(
                Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> {
                    var generator = com.wrights.power.CrystalGeneratorBlock.at(level, pos, state);
                    return generator == null ? null : generator.pipes();
                },
                ModBlocks.CRYSTAL_GENERATOR.get());
        // A Send link takes what is pushed into it and beams it on. A Receive link takes nothing, but a cable still joins it.
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.BEAM_LINK.get(),
                (link, side) -> link.socket(side));
        event.registerBlockEntity(
                Capabilities.EnergyStorage.BLOCK,
                ModBlockEntities.SOLAR_PANEL.get(),
                (panel, side) -> panel.buffer());
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> com.wrights.power.EnergyCableBlock.socket(level, pos, side),
                ModBlocks.ENERGY_CABLE.get(), ModBlocks.RESONANCE_CABLE.get());
        event.registerItem(
                Capabilities.EnergyStorage.ITEM,
                (stack, context) -> com.wrights.energy.PortEnergy.itemStorage(stack),
                ModItems.PERSONAL_WRIGHTPORT.get(),
                ModBlocks.WRIGHTPORT_ITEM.get());
        if (net.neoforged.fml.ModList.get().isLoaded("ae2")) {
            call("com.wrights.compat.ae2.Ae2AssemblerMachine", RegisterCapabilitiesEvent.class, event);
        }
    }

    /** Loaded by name, so that without the other mod its classes are never touched. */
    private static void call(String compat, Class<?> type, Object argument) {
        try {
            Class.forName(compat).getMethod("register", type).invoke(null, argument);
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOGGER.warn("{} could not be set up; storage networks cannot start work in the Advanced Assembler", compat, exception);
        }
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> CuriosApi.registerCurioPredicate(
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "wrightport"),
                result -> result.stack().is(ModItems.PERSONAL_WRIGHTPORT.get())));
        event.enqueueWork(WrightsMod::registerAe2Link);
        if (net.neoforged.fml.ModList.get().isLoaded("refinedstorage")) {
            event.enqueueWork(WrightsMod::registerRsSink);
        }
    }

    private static void registerRsSink() {
        try {
            Class.forName("com.wrights.compat.rs.RsAssemblerSink").getMethod("register").invoke(null);
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOGGER.warn("Refined Storage is loaded, but cannot start work in the Advanced Assembler", exception);
        }
    }

    /** Loaded by name so a pack without AE2 never touches its classes. */
    private static void registerAe2Link() {
        if (!net.neoforged.fml.ModList.get().isLoaded("ae2")) {
            return;
        }
        try {
            Class.forName("com.wrights.compat.ae2.Ae2ControllerLink").getMethod("register").invoke(null);
        } catch (ReflectiveOperationException | LinkageError exception) {
            LOGGER.warn("AE2 is loaded, but the controller could not be registered for the wireless access point", exception);
        }
    }
}
