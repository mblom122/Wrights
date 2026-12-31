package com.wrights.client;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

import com.wrights.WrightsMod;
import com.wrights.item.WrightportBlockItem;
import com.wrights.network.PortPayloads;
import com.wrights.network.PortPayloads.Spot;
import com.wrights.platform.Ids;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.ToServer;

/** While the player holds a Wrightport: where it would stand, how far it would reach and which ports it would connect to. */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class PortPlacing {
    private static final int ASK_TICKS = 40;

    /**
     * @param connects the ports it would be directly connected to
     * @param closest  of those, the closest to the north, the east, the south and the west, as many as there are. None is there twice
     */
    record Plan(BlockPos pos, List<Spot> connects, List<Spot> closest) {
        Component text() {
            return connects.isEmpty() ? Component.translatable("hud.wrights.port_alone") : Component.translatable("hud.wrights.port_connects", PortSpots.called(connects));
        }
    }

    @Nullable
    private static Plan plan;
    private static int wait;
    /** What the plan was made of. It is made anew only when one of these is another. */
    @Nullable
    private static List<Spot> madeOf;
    private static String madeIn = "";

    private PortPlacing() {
    }

    @Nullable
    static Plan plan() {
        return plan;
    }

    static Plan at(BlockPos pos, List<Spot> ports) {
        List<Spot> connects = PortSpots.networks(ports).around(pos).stream()
                .map(other -> ports.stream().filter(port -> port.pos().equals(other)).findFirst().orElseThrow()).toList();
        return new Plan(pos, connects, closest(pos, connects));
    }

    /** The closest one on each of the four sides. Each port is on one side only: the one it is furthest out to. */
    static List<Spot> closest(BlockPos pos, List<Spot> ports) {
        Map<Direction, Spot> sides = new EnumMap<>(Direction.class);
        for (Spot port : ports) {
            int x = port.pos().getX() - pos.getX();
            int z = port.pos().getZ() - pos.getZ();
            if (x == 0 && z == 0) {
                // Right above or below: no side at all.
                continue;
            }
            Direction side = Math.abs(x) > Math.abs(z) ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH;
            sides.merge(side, port, (one, two) -> flat(pos, two.pos()) < flat(pos, one.pos()) ? two : one);
        }
        return Stream.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST).map(sides::get).filter(Objects::nonNull).toList();
    }

    private static double flat(BlockPos one, BlockPos two) {
        double x = one.getX() - two.getX();
        double z = one.getZ() - two.getZ();
        return x * x + z * z;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        InteractionHand hand = held(game);
        if (hand == null) {
            plan = null;
            madeOf = null;
            wait = 0;
            return;
        }
        if (--wait <= 0) {
            wait = ASK_TICKS;
            ToServer.send(new PortPayloads.MapAsk());
        }
        BlockPos pos = spot(game, hand);
        if (pos == null) {
            pos = ahead(game);
        }
        if (!PortSpots.known()) {
            plan = null;
            return;
        }
        String here = Ids.of(game.level.dimension()).toString();
        if (plan == null || !plan.pos().equals(pos) || madeOf != PortSpots.all() || !madeIn.equals(here)) {
            plan = at(pos, PortSpots.in(here));
            madeOf = PortSpots.all();
            madeIn = here;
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

    /** Where the player looks, no further than they reach. For when a click there would place nothing, such as in the air. */
    private static BlockPos ahead(Minecraft game) {
        var player = game.player;
        return BlockPos.containing(game.hitResult != null && game.hitResult.getType() == HitResult.Type.BLOCK ? game.hitResult.getLocation()
                : player.getEyePosition().add(player.getLookAngle().scale(player.blockInteractionRange())));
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
        Draw.text(graphics, game.font, text, x, y, plan.connects().isEmpty() ? HoloStyle.MUTED : HoloStyle.LIGHT_CYAN, false);
    }
}
