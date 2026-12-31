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

import org.jetbrains.annotations.Nullable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.item.Item;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import com.wrights.platform.client.Part;
import com.wrights.platform.client.DrawnItem;

@Mod(value = WrightsMod.MOD_ID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public class WrightsClient {
    public WrightsClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    public static void joinModels(ModelEvent.ModifyBakingResult event) {
        JointBaking.wrap(event);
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

    /** Whether the wrights of a port are out, for the colour of its lamp. */
    static boolean out(java.util.UUID wright) {
        for (var job : WrightsClientState.jobs) {
            if (!job.finished() && !job.saving() && job.crew().contains(wright)) {
                return true;
            }
        }
        return false;
    }

    static int lamp(@Nullable BlockGetter level, @Nullable BlockPos pos) {
        return level != null && pos != null && level.getBlockEntity(pos) instanceof WrightportBlockEntity port ? WrightportRenderer.colorOf(port) : WrightportLamp.RED;
    }

    static int lamp(ItemStack port) { return WrightportLamp.color(Swarm.from(port), WrightsClient::out); }

    /** How full it is, 0 to 1 in steps of one bar. */
    static float bars(ItemStack port) { return com.wrights.energy.PortEnergy.itemBars(port) / (float) com.wrights.energy.EnergyBars.BARS; }

    // Newer versions register these in another way: see ModernClient.
    //? if <26.1 {
    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        Part.register(event, PartModels.ALL);
    }

    @SubscribeEvent
    public static void registerReloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(DroneMeshes.INSTANCE);
    }

    @SubscribeEvent
    public static void registerItemRenderers(RegisterClientExtensionsEvent event) {
        DrawnItem.register(event, WrightItemRenderer::new, ModItems.WRIGHT.get());
        DrawnItem.register(event, PersonalPortItemRenderer::new, ModItems.PERSONAL_WRIGHTPORT.get());
        DrawnItem.register(event, ControllerItemRenderer::new, ModItems.CONTROLLER.get(), ModItems.CREATIVE_CONTROLLER.get());
        DrawnItem.register(event, GearItemRenderer::new,
                ModItems.FUEL_MODULE.get(), ModItems.SOLAR_MODULE.get(), ModItems.KINETIC_MODULE.get(), ModItems.FUSION_CORE_MODULE.get(), ModItems.SCANNING_MODULE.get(), ModItems.CARRY_MODULE.get(),
                ModItems.FORTUNE_MODULE_1.get(), ModItems.FORTUNE_MODULE_2.get(), ModItems.FORTUNE_MODULE_3.get(), ModItems.SILK_TOUCH_MODULE.get(), ModItems.SURVEY_MODULE.get(),
                ModItems.ENERGY_UPGRADE.get(), ModItems.BAY_UPGRADE.get(), ModItems.BLUEPRINT.get(), ModItems.BLUEPRINT_FOLDER.get(),
                ModBlocks.BASIC_ASSEMBLER_ITEM.get(), ModBlocks.ADVANCED_ASSEMBLER_ITEM.get(), ModBlocks.BASIC_RESEARCH_LAB_ITEM.get());
        DrawnItem.register(event, PartItemRenderer::new, java.util.stream.Stream.of(ModItems.CHASSIS, ModItems.ROTORS, ModItems.FABRICATORS, ModItems.CORES)
                .flatMap(java.util.List::stream).map(item -> (Item) item.get()).toArray(Item[]::new));
    }

    @SubscribeEvent
    public static void registerItemProperties(FMLClientSetupEvent event) {
        ResourceLocation energy = ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "energy");
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(ModBlocks.WRIGHTPORT_ITEM.get(), energy,
                (stack, level, entity, seed) -> bars(stack)));
    }

    @SubscribeEvent
    public static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tintIndex) -> lamp(level, pos), ModBlocks.WRIGHTPORT.get());
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> lamp(stack), ModBlocks.WRIGHTPORT_ITEM.get());
    }
    //?}
}
