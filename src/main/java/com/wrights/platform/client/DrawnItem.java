package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
//? if <26.1 {
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

import java.util.function.Supplier;
//?}

/** Draws an item that has no model, one unit wide from the pose's corner. */
public abstract class DrawnItem {
    public abstract void draw(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay);

    //? if <26.1 {
    /** @param made asked for the first time one of them is drawn. Newer versions say it in the item's own file instead. */
    public static void register(RegisterClientExtensionsEvent event, Supplier<DrawnItem> made, Item... items) {
        event.registerItem(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    DrawnItem drawn = made.get();
                    renderer = new BlockEntityWithoutLevelRenderer(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels()) {
                        @Override
                        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
                            drawn.draw(stack, context, pose, buffers, light, overlay);
                        }
                    };
                }
                return renderer;
            }
        }, items);
    }
    //?}
}
