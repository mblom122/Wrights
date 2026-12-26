package com.wrights.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.ore.OreChunk;
import com.wrights.ore.SurveyFleet;

/** What the server and the ore filter in the menus tell each other. */
public final class OrePayloads {
    private static final int KINDS = 4096;
    private static final int NAME = 256;
    static final StreamCodec<io.netty.buffer.ByteBuf, List<String>> NAMES = ByteBufCodecs.stringUtf8(NAME).apply(ByteBufCodecs.list(KINDS));

    private OrePayloads() {
    }

    /**
     * What the player can tell apart. An ore they cannot is never in it.
     *
     * @param scanner whether they have the scanner, which the filter is for
     * @param level   the lenses fitted, 0 to 4
     * @param most    how many kinds they can pick at once
     * @param known   the kinds that have a name for them, in the order to show
     * @param picks   the kinds they look for, none for all
     */
    public record Sight(boolean scanner, int level, int most, List<String> known, List<String> picks) implements CustomPacketPayload {
        public static final Type<Sight> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_sight"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sight> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Sight::scanner, ByteBufCodecs.VAR_INT, Sight::level, ByteBufCodecs.VAR_INT, Sight::most,
                NAMES, Sight::known, NAMES, Sight::picks, Sight::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------ the ore map

    /** Asks for the ore map round a port. @param port empty for the player's nearest @param mode how they would dig, for the estimate */
    public record MapAsk(Optional<GlobalPos> port, int mode) implements CustomPacketPayload {
        public static final Type<MapAsk> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_map_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapAsk> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), MapAsk::port, ByteBufCodecs.VAR_INT, MapAsk::mode, MapAsk::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One chunk of the map, that many chunks from the port's. Ores without a name for the player are one lump in it. */
    public record Tile(int x, int z, OreChunk ores) {
    }

    /** A wright over a chunk. @param progress 0 to 1 */
    public record Air(int x, int z, float progress) {
        static final StreamCodec<io.netty.buffer.ByteBuf, Air> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Air::x, ByteBufCodecs.VAR_INT, Air::z, ByteBufCodecs.FLOAT, Air::progress, Air::new);
    }

    /** What the picked ores on the map would take. @param energy and @param ticks -1 when nobody can dig them, {@link #NO_POWER} when those who can have no power */
    public record Plan(int blocks, int veins, long energy, long ticks) {
        public static final long NO_POWER = -2;

        static final StreamCodec<io.netty.buffer.ByteBuf, Plan> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Plan::blocks, ByteBufCodecs.VAR_INT, Plan::veins, ByteBufCodecs.VAR_LONG, Plan::energy, ByteBufCodecs.VAR_LONG, Plan::ticks, Plan::new);
    }

    /**
     * The land that Mine selected takes from: that of the port and of all it works with, each chunk once. Ores without a name
     * for the player are one lump in it.
     *
     * @param ports how many ports
     * @param left  how many of its chunks nobody has looked at
     */
    public record Land(int ports, int left, Map<String, Integer> counts, Map<String, Integer> veins) {
        public static final Land NONE = new Land(0, 0, Map.of(), Map.of());
        private static final StreamCodec<io.netty.buffer.ByteBuf, Map<String, Integer>> NUMBERS = ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.stringUtf8(NAME), ByteBufCodecs.VAR_INT);
        static final StreamCodec<io.netty.buffer.ByteBuf, Land> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Land::ports, ByteBufCodecs.VAR_INT, Land::left, NUMBERS, Land::counts, NUMBERS, Land::veins, Land::new);

        public Land {
            counts = Map.copyOf(counts);
            veins = Map.copyOf(veins);
        }
    }

    /** One kind of a standing order. @param have what is in stock, or -1 when nobody has looked yet @param want how many to keep there */
    public record Want(String kind, int have, int want) {
        static final StreamCodec<io.netty.buffer.ByteBuf, Want> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(NAME), Want::kind, ByteBufCodecs.VAR_INT, Want::have, ByteBufCodecs.VAR_INT, Want::want, Want::new);
        static final StreamCodec<io.netty.buffer.ByteBuf, List<Want>> LIST = STREAM_CODEC.apply(ByteBufCodecs.list(512));
    }

    /** The standing order of a port. @param mode how it digs @param text what it does now or what it waits for */
    public record Order(int mode, List<Want> wants, net.minecraft.network.chat.Component text, boolean waits) {
        static final StreamCodec<RegistryFriendlyByteBuf, Order> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Order::mode, Want.LIST, Order::wants, net.minecraft.network.chat.ComponentSerialization.STREAM_CODEC, Order::text, ByteBufCodecs.BOOL, Order::waits, Order::new);
    }

    /** Makes this the standing order of that port, or ends it when nothing is wanted. */
    public record MapOrder(GlobalPos port, int mode, List<Want> wants) implements CustomPacketPayload {
        public static final Type<MapOrder> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_map_order"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapOrder> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC, MapOrder::port, ByteBufCodecs.VAR_INT, MapOrder::mode, Want.LIST, MapOrder::wants, MapOrder::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * The ore map round one port.
     *
     * @param ports  the player's placed ports, the nearest first
     * @param port   the one this is about, or empty when they have none
     * @param name   what it is called, or nothing
     * @param radius how many chunks out the player can have surveyed, -1 for none
     * @param state  what its survey does, as in {@link SurveyFleet.State}
     * @param mining its wrights are being sent to mine now
     * @param land   what there is to mine from here, also round the ports it works with
     * @param order  its standing order, or empty
     */
    public record MapView(List<GlobalPos> ports, Optional<GlobalPos> port, String name, int radius, SurveyFleet.State state, boolean mining, List<Tile> tiles,
            List<Air> air, Plan plan, Land land, Optional<Order> order) implements CustomPacketPayload {
        public static final Type<MapView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_map"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapView> STREAM_CODEC = StreamCodec.of(MapView::write, MapView::read);
        private static final StreamCodec<io.netty.buffer.ByteBuf, List<GlobalPos>> PORTS = GlobalPos.STREAM_CODEC.apply(ByteBufCodecs.list(256));
        private static final StreamCodec<io.netty.buffer.ByteBuf, List<Air>> AIR = Air.STREAM_CODEC.apply(ByteBufCodecs.list(256));

        private static void write(RegistryFriendlyByteBuf buf, MapView view) {
            PORTS.encode(buf, view.ports);
            buf.writeOptional(view.port, (out, at) -> out.writeGlobalPos(at));
            buf.writeUtf(view.name, 64);
            buf.writeVarInt(view.radius + 1);
            buf.writeEnum(view.state);
            buf.writeBoolean(view.mining);
            // Each kind is written once, and its place in the list everywhere else.
            List<String> kinds = view.tiles.stream().flatMap(tile -> tile.ores.counts().keySet().stream()).distinct().toList();
            NAMES.encode(buf, kinds);
            buf.writeCollection(view.tiles, (out, tile) -> {
                out.writeVarInt(tile.x);
                out.writeVarInt(tile.z);
                out.writeVarLong(tile.ores.time());
                for (var numbers : List.of(tile.ores.counts(), tile.ores.veins(), tile.ores.rich())) {
                    out.writeMap(numbers, (to, kind) -> to.writeVarInt(kinds.indexOf(kind)), (to, number) -> to.writeVarInt(number));
                }
                out.writeCollection(tile.ores.dots(), (to, dot) -> to.writeVarInt(dot.x() | dot.z() << 4 | kinds.indexOf(dot.kind()) << 8));
            });
            AIR.encode(buf, view.air);
            Plan.STREAM_CODEC.encode(buf, view.plan);
            Land.STREAM_CODEC.encode(buf, view.land);
            ByteBufCodecs.optional(Order.STREAM_CODEC).encode(buf, view.order);
        }

        private static MapView read(RegistryFriendlyByteBuf buf) {
            List<GlobalPos> ports = PORTS.decode(buf);
            Optional<GlobalPos> port = buf.readOptional(in -> in.readGlobalPos());
            String name = buf.readUtf(64);
            int radius = buf.readVarInt() - 1;
            SurveyFleet.State state = buf.readEnum(SurveyFleet.State.class);
            boolean mining = buf.readBoolean();
            List<String> kinds = NAMES.decode(buf);
            List<Tile> tiles = buf.readList(in -> {
                int x = in.readVarInt();
                int z = in.readVarInt();
                long time = in.readVarLong();
                List<Map<String, Integer>> numbers = new ArrayList<>();
                for (int i = 0; i < 3; i++) {
                    numbers.add(in.readMap(from -> kinds.get(from.readVarInt()), from -> from.readVarInt()));
                }
                List<OreChunk.Dot> dots = in.readList(from -> {
                    int dot = from.readVarInt();
                    return new OreChunk.Dot(dot & 15, dot >> 4 & 15, kinds.get(dot >> 8));
                });
                return new Tile(x, z, new OreChunk(time, numbers.get(0), numbers.get(1), numbers.get(2), dots));
            });
            return new MapView(ports, port, name, radius, state, mining, tiles, AIR.decode(buf), Plan.STREAM_CODEC.decode(buf), Land.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.optional(Order.STREAM_CODEC).decode(buf));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Starts or stops looking for ore round that port, or the player's nearest when none is named. */
    public record MapSurvey(Optional<GlobalPos> port, boolean on) implements CustomPacketPayload {
        public static final Type<MapSurvey> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_map_survey"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapSurvey> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), MapSurvey::port, ByteBufCodecs.BOOL, MapSurvey::on, MapSurvey::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Mines the ores the player picked, in the land of that port and of those it works with. The server knows the picks. */
    public record MapMine(GlobalPos port, int mode, int drones) implements CustomPacketPayload {
        public static final Type<MapMine> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_map_mine"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapMine> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC, MapMine::port, ByteBufCodecs.VAR_INT, MapMine::mode, ByteBufCodecs.VAR_INT, MapMine::drones, MapMine::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** With the Deep Lens: also looks for the ore in that slot of the player's inventory. */
    public record MapAdd(int slot) implements CustomPacketPayload {
        public static final Type<MapAdd> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_map_add"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapAdd> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MapAdd::slot, MapAdd::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The player clicked a kind in the filter, or All signals with an empty name. */
    public record Pick(String kind) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "ore_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(NAME), Pick::kind, Pick::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
