package com.wrights.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** An item that a {@link DrawnItem} draws. Its file in {@code items} says which, and which model tells how it is held. */
public final class DrawnItemModel implements ItemModel, SpecialModelRenderer<DrawnItemModel.Shown> {
    private static final Supplier<Vector3fc[]> CORNERS = () -> new Vector3fc[] {new Vector3f(0F, 0F, 0F), new Vector3f(1F, 1F, 1F), new Vector3f(1F, 0F, 0F), new Vector3f(0F, 1F, 0F),
            new Vector3f(0F, 0F, 1F), new Vector3f(1F, 0F, 1F), new Vector3f(0F, 1F, 1F), new Vector3f(1F, 1F, 0F)};
    private static final Map<String, Supplier<DrawnItem>> KINDS = new HashMap<>();

    /** The game compares these to know whether a picture it has is still right. */
    public record Shown(ItemStack stack, ItemDisplayContext context) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Shown shown && context == shown.context && ItemStack.isSameItemSameComponents(stack, shown.stack);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashItemAndComponents(stack) * 31 + context.hashCode();
        }
    }

    private final DrawnItem drawn;
    private final ModelRenderProperties held;
    private final Matrix4fc moved;

    private DrawnItemModel(DrawnItem drawn, ModelRenderProperties held, Matrix4fc moved) {
        this.drawn = drawn;
        this.held = held;
        this.moved = moved;
    }

    public static void add(String kind, Supplier<DrawnItem> made) {
        KINDS.put(kind, made);
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext context, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
        Shown shown = new Shown(stack.copy(), context);
        output.appendModelIdentityElement(this);
        output.appendModelIdentityElement(shown);
        // They have parts that turn or pulse.
        output.setAnimated();
        ItemStackRenderState.LayerRenderState layer = output.newLayer();
        layer.setExtents(CORNERS);
        layer.setLocalTransform(moved);
        layer.setupSpecialModel(this, shown);
        held.applyToLayer(layer, context);
    }

    @Override
    public void submit(@Nullable Shown shown, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        if (shown != null) {
            Recording drawing = new Recording();
            drawn.draw(shown.stack, shown.context, new PoseStack(), drawing, light, overlay);
            drawing.submit(pose, out);
        }
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {
        for (Vector3fc corner : CORNERS.get()) {
            output.accept(corner);
        }
    }

    @Override
    public @Nullable Shown extractArgument(ItemStack stack) {
        return new Shown(stack.copy(), ItemDisplayContext.NONE);
    }

    public record Unbaked(Identifier base, String kind) implements ItemModel.Unbaked {
        public static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(it -> it.group(Identifier.CODEC.fieldOf("base").forGetter(Unbaked::base), Codec.STRING.fieldOf("kind").forGetter(Unbaked::kind))
                .apply(it, Unbaked::new));

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
            resolver.markDependency(base);
        }

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc moved) {
            Supplier<DrawnItem> made = KINDS.get(kind);
            if (made == null) {
                return context.missingItemModel(moved);
            }
            ResolvedModel model = context.blockModelBaker().getModel(base);
            return new DrawnItemModel(made.get(), ModelRenderProperties.fromResolvedModel(context.blockModelBaker(), model, model.getTopTextureSlots()), moved);
        }
    }
}
