package com.wrights.client;

import com.mojang.serialization.MapCodec;
import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.platform.client.DrawnItemModel;
import com.wrights.platform.client.Layers;
import com.wrights.platform.client.Part;
import com.wrights.platform.client.ScenePicture;

import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterItemModelsEvent;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** What the client registers in the way that began after 1.21.1. The rest is in {@link WrightsClient}. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class ModernClient {
    private ModernClient() {
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(WrightsMod.MOD_ID, name);
    }

    @SubscribeEvent
    public static void pipelines(RegisterRenderPipelinesEvent event) {
        Layers.register(event);
    }

    @SubscribeEvent
    public static void scenes(RegisterPictureInPictureRenderersEvent event) {
        event.register(ScenePicture.class, ScenePicture.Renderer::new);
    }

    @SubscribeEvent
    public static void parts(ModelEvent.RegisterStandalone event) {
        Part.register(event, PartModels.ALL);
    }

    @SubscribeEvent
    public static void reload(AddClientReloadListenersEvent event) {
        event.addListener(id("drone_meshes"), DroneMeshes.INSTANCE);
    }

    /** The names are those the files in {@code items} use. */
    @SubscribeEvent
    public static void items(RegisterItemModelsEvent event) {
        DrawnItemModel.add("wright", WrightItemRenderer::new);
        DrawnItemModel.add("personal_port", PersonalPortItemRenderer::new);
        DrawnItemModel.add("controller", ControllerItemRenderer::new);
        DrawnItemModel.add("gear", GearItemRenderer::new);
        DrawnItemModel.add("part", PartItemRenderer::new);
        event.register(id("drawn"), DrawnItemModel.Unbaked.CODEC);
    }

    @SubscribeEvent
    public static void properties(RegisterRangeSelectItemModelPropertyEvent event) {
        event.register(id("energy"), Bars.CODEC);
    }

    @SubscribeEvent
    public static void itemColours(RegisterColorHandlersEvent.ItemTintSources event) {
        event.register(id("port_lamp"), Lamp.CODEC);
    }

    @SubscribeEvent
    public static void blockColours(RegisterColorHandlersEvent.BlockTintSources event) {
        event.register(List.of(new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                return WrightsClient.lamp(null, null);
            }

            @Override
            public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                return WrightsClient.lamp(level, pos);
            }
        }), ModBlocks.WRIGHTPORT.get());
    }

    /** How full a Wrightport in a slot is. */
    record Bars() implements RangeSelectItemModelProperty {
        static final MapCodec<Bars> CODEC = MapCodec.unit(new Bars());

        @Override
        public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
            return WrightsClient.bars(stack);
        }

        @Override
        public MapCodec<Bars> type() {
            return CODEC;
        }
    }

    /** The colour of the lamp on a Wrightport in a slot. */
    record Lamp() implements ItemTintSource {
        static final MapCodec<Lamp> CODEC = MapCodec.unit(new Lamp());

        @Override
        public int calculate(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity owner) {
            return WrightsClient.lamp(stack) | 0xFF000000;
        }

        @Override
        public MapCodec<Lamp> type() {
            return CODEC;
        }
    }
}
