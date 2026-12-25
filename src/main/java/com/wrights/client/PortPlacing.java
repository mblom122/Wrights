package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsMod;
import com.wrights.item.WrightportBlockItem;
import com.wrights.network.PortPayloads;
import com.wrights.network.PortPayloads.Spot;

/** While the player holds a Wrightport: where it would stand, how far it would reach and which ports it would connect to. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class PortPlacing {
    private static final int ASK_TICKS = 40;

    /** @param connects the ports it would be directly connected to */
    record Plan(BlockPos pos, List<Spot> connects) {
        Component text() {
            return connects.isEmpty() ? Component.translatable("hud.wrights.port_alone") : Component.translatable("hud.wrights.port_connects", PortSpots.called(connects));
        }
    }

    @Nullable
    private static Plan plan;
    private static int wait;

    private PortPlacing() {
    }

    @Nullable
    static Plan plan() {
        return plan;
    }

    static Plan at(BlockPos pos, List<Spot> ports) {
        return new Plan(pos, PortSpots.networks(ports).around(pos).stream()
                .map(other -> ports.stream().filter(port -> port.pos().equals(other)).findFirst().orElseThrow()).toList());
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        plan = null;
        InteractionHand hand = held(game);
        if (hand == null) {
            wait = 0;
            return;
        }
        if (--wait <= 0) {
            wait = ASK_TICKS;
            PacketDistributor.sendToServer(new PortPayloads.MapAsk());
        }
        BlockPos pos = spot(game, hand);
        if (pos != null && PortSpots.known()) {
            plan = at(pos, PortSpots.in(game.level.dimension().location().toString()));
        }
    }

    @Nullable
    private static InteractionHand held(Minecraft game) {
        if (game.player == null || game.level == null || game.player.isSpectator()) {
            return null;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = game.player.getItemInHand(hand);
            if (stack.getItem() instanceof WrightportBlockItem) {
                return hand;
            }
        }
        return null;
    }

    /** Where a click would put it, or null when it has no room there. */
    @Nullable
    private static BlockPos spot(Minecraft game, InteractionHand hand) {
        if (!(game.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPlaceContext place = new BlockPlaceContext(game.player, hand, game.player.getItemInHand(hand), hit);
        BlockPos pos = place.getClickedPos();
        return place.canPlace() && game.level.getBlockState(pos.above()).canBeReplaced(place) ? pos.immutable() : null;
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        if (plan == null || game.options.hideGui || game.screen != null) {
            return;
        }
        Component text = plan.text();
        var graphics = event.getGuiGraphics();
        int wide = Math.min(graphics.guiWidth() - 20, game.font.width(text));
        int x = (graphics.guiWidth() - wide) / 2;
        int y = graphics.guiHeight() / 2 + 14;
        graphics.fill(x - 5, y - 3, x + wide + 5, y + 11, 0xC0101822);
        graphics.drawString(game.font, text, x, y, plan.connects().isEmpty() ? HoloStyle.MUTED : HoloStyle.LIGHT_CYAN, false);
    }
}
