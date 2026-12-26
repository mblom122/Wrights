package com.wrights.network;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.dig.DigMode;
import com.wrights.job.HarvestJobs;

/** What the lists of work that goes on by itself send: harvests and ore orders. */
public final class RoutinePayloads {
    /** The most areas one harvest shows one by one. */
    public static final int AREAS = 64;
    /** The most lines one message can be about. */
    static final int MOST = 1024;
    private static final StreamCodec<io.netty.buffer.ByteBuf, DigMode> MODE = ByteBufCodecs.VAR_INT.map(DigMode::at, DigMode::ordinal);

    private RoutinePayloads() {
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, name));
    }

    // ------------------------------------------------------------------ harvests

    /** Its lowest corner first. */
    public record Box(BlockPos min, BlockPos max) {
        static final StreamCodec<io.netty.buffer.ByteBuf, Box> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Box::min, BlockPos.STREAM_CODEC, Box::max, Box::new);
    }

    /**
     * Where a harvest takes crystals and how it digs them.
     *
     * @param crew  how many wrights the player wants on it, or 0 for as many as there is work for
     * @param chest where the crystals go, or empty for where digging goes without a chest
     */
    public record Zone(UUID job, DigMode mode, List<Box> areas, int crew, Optional<BlockPos> chest) {
        static final StreamCodec<io.netty.buffer.ByteBuf, Zone> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Zone::job, MODE, Zone::mode,
                Box.STREAM_CODEC.apply(ByteBufCodecs.list(AREAS)), Zone::areas, ByteBufCodecs.VAR_INT, Zone::crew, ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Zone::chest, Zone::new);
    }

    /** All the player's harvests that go on. Sent when one of them changes. */
    public record HarvestZones(List<Zone> zones) implements CustomPacketPayload {
        public static final Type<HarvestZones> TYPE = RoutinePayloads.type("harvest_zones");
        public static final StreamCodec<RegistryFriendlyByteBuf, HarvestZones> STREAM_CODEC = StreamCodec.composite(
                Zone.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)), HarvestZones::zones, HarvestZones::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record HarvestName(UUID job, String name) implements CustomPacketPayload {
        public static final Type<HarvestName> TYPE = RoutinePayloads.type("harvest_name");
        public static final StreamCodec<RegistryFriendlyByteBuf, HarvestName> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, HarvestName::job, ByteBufCodecs.stringUtf8(HarvestJobs.MAX_NAME), HarvestName::name, HarvestName::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Another area for that harvest, from corner to corner, in the world the player is in. */
    public record HarvestMove(UUID job, BlockPos one, BlockPos other) implements CustomPacketPayload {
        public static final Type<HarvestMove> TYPE = RoutinePayloads.type("harvest_move");
        public static final StreamCodec<RegistryFriendlyByteBuf, HarvestMove> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, HarvestMove::job, BlockPos.STREAM_CODEC, HarvestMove::one, BlockPos.STREAM_CODEC, HarvestMove::other, HarvestMove::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record HarvestDig(UUID job, DigMode mode) implements CustomPacketPayload {
        public static final Type<HarvestDig> TYPE = RoutinePayloads.type("harvest_dig");
        public static final StreamCodec<RegistryFriendlyByteBuf, HarvestDig> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, HarvestDig::job, MODE, HarvestDig::mode, HarvestDig::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** @param wrights how many wrights it may have, or 0 for as many as there is work for */
    public record HarvestCrew(UUID job, int wrights) implements CustomPacketPayload {
        public static final Type<HarvestCrew> TYPE = RoutinePayloads.type("harvest_crew");
        public static final StreamCodec<RegistryFriendlyByteBuf, HarvestCrew> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, HarvestCrew::job, ByteBufCodecs.VAR_INT, HarvestCrew::wrights, HarvestCrew::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One of {@link BlueprintPayloads.JobControl}'s Pause, Resume and Remove for each of those jobs. */
    public record JobsControl(List<UUID> jobs, int action) implements CustomPacketPayload {
        public static final Type<JobsControl> TYPE = RoutinePayloads.type("jobs_control");
        public static final StreamCodec<RegistryFriendlyByteBuf, JobsControl> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)), JobsControl::jobs, ByteBufCodecs.VAR_INT, JobsControl::action, JobsControl::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------ ore orders

    /** Asks for the player's ore orders. */
    public record OrdersAsk() implements CustomPacketPayload {
        public static final Type<OrdersAsk> TYPE = RoutinePayloads.type("orders_ask");
        public static final StreamCodec<RegistryFriendlyByteBuf, OrdersAsk> STREAM_CODEC = StreamCodec.unit(new OrdersAsk());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** @param name what the port is called, or nothing @param there the port still stands @param paused the player has paused it */
    public record OrderLine(GlobalPos port, String name, boolean there, boolean paused, OrePayloads.Order order) {
        static final StreamCodec<RegistryFriendlyByteBuf, OrderLine> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC, OrderLine::port, ByteBufCodecs.stringUtf8(64), OrderLine::name, ByteBufCodecs.BOOL, OrderLine::there,
                ByteBufCodecs.BOOL, OrderLine::paused, OrePayloads.Order.STREAM_CODEC, OrderLine::order, OrderLine::new);
    }

    /** @param ports how many ports the player has placed @param free the nearest of them without an order, or empty */
    public record OrdersView(List<OrderLine> orders, int ports, Optional<GlobalPos> free) implements CustomPacketPayload {
        public static final Type<OrdersView> TYPE = RoutinePayloads.type("orders");
        public static final StreamCodec<RegistryFriendlyByteBuf, OrdersView> STREAM_CODEC = StreamCodec.composite(
                OrderLine.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)), OrdersView::orders, ByteBufCodecs.VAR_INT, OrdersView::ports,
                ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), OrdersView::free, OrdersView::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Pauses the orders of those ports, lets them go on or ends them. The answer is a new list. */
    public record OrdersControl(List<GlobalPos> ports, int action) implements CustomPacketPayload {
        public static final int PAUSE = 0;
        public static final int RESUME = 1;
        public static final int END = 2;
        public static final Type<OrdersControl> TYPE = RoutinePayloads.type("orders_control");
        public static final StreamCodec<RegistryFriendlyByteBuf, OrdersControl> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)), OrdersControl::ports, ByteBufCodecs.VAR_INT, OrdersControl::action, OrdersControl::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
