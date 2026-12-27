package com.wrights.client;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlockEntities;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.block.WrightportLamp;
import com.wrights.drone.Swarm;
import com.wrights.entity.ModEntities;
import com.wrights.item.ModItems;
import com.wrights.menu.ModMenus;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import top.theillusivec4.curios.api.client.CuriosRendererRegistry;

@Mod(value = WrightsMod.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public class WrightsClient {
    public WrightsClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        PartModels.ALL.forEach(event::register);
    }

    @SubscribeEvent
    public static void joinModels(ModelEvent.ModifyBakingResult event) {
        JointModels.wrap(event);
    }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(DroneMeshes.INSTANCE);
    }

    @SubscribeEvent
    public static void registerItemRenderers(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            private WrightItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new WrightItemRenderer();
                }
                return renderer;
            }
        }, ModItems.WRIGHT.get());

        event.registerItem(new IClientItemExtensions() {
            private PersonalPortItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new PersonalPortItemRenderer();
                }
                return renderer;
            }
        }, ModItems.PERSONAL_WRIGHTPORT.get());

        event.registerItem(new IClientItemExtensions() {
            private ControllerItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new ControllerItemRenderer();
                }
                return renderer;
            }
        }, ModItems.CONTROLLER.get(), ModItems.CREATIVE_CONTROLLER.get());

        event.registerItem(new IClientItemExtensions() {
            private GearItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new GearItemRenderer();
                }
                return renderer;
            }
        }, ModItems.FUEL_MODULE.get(), ModItems.SOLAR_MODULE.get(), ModItems.KINETIC_MODULE.get(), ModItems.FUSION_CORE_MODULE.get(), ModItems.SCANNING_MODULE.get(), ModItems.CARRY_MODULE.get(),
                ModItems.FORTUNE_MODULE_1.get(), ModItems.FORTUNE_MODULE_2.get(), ModItems.FORTUNE_MODULE_3.get(), ModItems.SILK_TOUCH_MODULE.get(), ModItems.SURVEY_MODULE.get(),
                ModItems.ENERGY_UPGRADE.get(), ModItems.BAY_UPGRADE.get(), ModItems.BLUEPRINT.get(), ModItems.BLUEPRINT_FOLDER.get(),
                ModBlocks.BASIC_ASSEMBLER_ITEM.get(), ModBlocks.ADVANCED_ASSEMBLER_ITEM.get(), ModBlocks.BASIC_RESEARCH_LAB_ITEM.get());

        IClientItemExtensions parts = new IClientItemExtensions() {
            private PartItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new PartItemRenderer();
                }
                return renderer;
            }
        };
        for (var list : java.util.List.of(ModItems.CHASSIS, ModItems.ROTORS, ModItems.FABRICATORS, ModItems.CORES)) {
            for (var item : list) {
                event.registerItem(parts, item.get());
            }
        }
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.DRONE.get(), DroneRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.WRIGHTPORT.get(), WrightportRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.RESEARCH_LAB.get(), ResearchLabRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BASIC_RESEARCH_LAB.get(), BasicLabRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BASIC_ASSEMBLER.get(), BasicAssemblerRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.ADVANCED_ASSEMBLER.get(), AdvancedAssemblerRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CRYSTAL_GROWER.get(), CrystalGrowerRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CRYSTAL_GENERATOR.get(), CrystalGeneratorRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BEAM_LINK.get(), BeamLinkRenderer::new);
        // Curios copies this map at the end of AddLayers. Registering there is too late, so the back model never draws.
        CuriosRendererRegistry.register(ModItems.PERSONAL_WRIGHTPORT.get(), PersonalWrightportRenderer::new);
    }

    @SubscribeEvent
    public static void registerItemProperties(FMLClientSetupEvent event) {
        ResourceLocation energy = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "energy");
        event.enqueueWork(() -> ItemProperties.register(ModBlocks.WRIGHTPORT_ITEM.get(), energy,
                (stack, level, entity, seed) -> com.wrights.energy.PortEnergy.itemBars(stack) / (float) com.wrights.energy.EnergyBars.BARS));
    }

    @SubscribeEvent
    public static void registerParticles(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(com.wrights.block.ModParticles.CRYSTAL_SPLINTER.get(), SplinterParticle.Provider::new);
        event.registerSpriteSet(com.wrights.block.ModParticles.AMETHYST_SPLINTER.get(), SplinterParticle.Amethyst::new);
    }

    @SubscribeEvent
    public static void registerTooltips(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(BlueprintTip.class, BlueprintTip.Renderer::new);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.WRIGHTPORT.get(), WrightportScreen::new);
        event.register(ModMenus.PERSONAL_HANGAR.get(), PersonalHangarScreen::new);
        event.register(ModMenus.RESEARCH_LAB.get(), ResearchLabScreen::new);
        event.register(ModMenus.BASIC_ASSEMBLER.get(), BasicAssemblerScreen::new);
        event.register(ModMenus.ADVANCED_ASSEMBLER.get(), AdvancedAssemblerScreen::new);
        event.register(ModMenus.CRYSTAL_GROWER.get(), CrystalGrowerScreen::new);
        event.register(ModMenus.COAL_GENERATOR.get(), CoalGeneratorScreen::new);
        event.register(ModMenus.SOLAR_PANEL.get(), SolarPanelScreen::new);
        event.register(ModMenus.ROLE_CHEST.get(), RoleChestScreen::new);
        event.register(ModMenus.CRYSTAL_GENERATOR.get(), CrystalGeneratorScreen::new);
    }

    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tintIndex) -> {
            if (level == null || pos == null) {
                return WrightportLamp.RED;
            }
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity instanceof WrightportBlockEntity port) {
                return WrightportRenderer.colorOf(port);
            }
            return WrightportLamp.RED;
        }, ModBlocks.WRIGHTPORT.get());
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> WrightportLamp.color(Swarm.from(stack), id -> {
            for (var job : WrightsClientState.jobs) {
                if (job.finished() || job.saving()) {
                    continue;
                }
                if (job.crew().contains(id)) {
                    return true;
                }
            }
            return false;
        }), ModBlocks.WRIGHTPORT_ITEM.get());
    }
}
