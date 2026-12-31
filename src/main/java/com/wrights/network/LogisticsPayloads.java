package com.wrights.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.crew.CrewChoice;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulKind;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoutes;
import com.wrights.logistics.RouteBook;
import com.wrights.platform.Ids;

/** What the Logistics page is sent and asks for: what is carried by itself, and the player's own routes. */
public final class LogisticsPayloads {
    /** The most chests sent to pick an end of a route from. Any other is picked in the world. */
    public static final int MAX_CHESTS = 256;
    private static final int MAX_NETS = 16;

    private LogisticsPayloads() {
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, name));
    }

    /** A list no longer than it may be. A longer one fails the message, as one that cannot be read does. */
    private static <T> List<T> list(RegistryFriendlyByteBuf buf, int most, Function<RegistryFriendlyByteBuf, T> read) {
        int size = buf.readVarInt();
        if (size < 0 || size > most) {
            throw new io.netty.handler.codec.DecoderException("Too long: " + size + " of " + most);
        }
        List<T> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(read.apply(buf));
        }
        return list;
    }

    private static <T> void list(RegistryFriendlyByteBuf buf, List<T> list, int most, BiConsumer<RegistryFriendlyByteBuf, T> write) {
        int size = Math.min(most, list.size());
        buf.writeVarInt(size);
        for (int i = 0; i < size; i++) {
            write.accept(buf, list.get(i));
        }
    }

    private static HaulKind kind(int index) {
        return HaulKind.values()[Math.clamp(index, 0, HaulKind.values().length - 1)];
    }

    private static void writeEnds(FriendlyByteBuf buf, List<HaulRoute.End> ends) {
        buf.writeByte(ends.size());
        for (HaulRoute.End end : ends) {
            buf.writeGlobalPos(end.pos());
            buf.writeByte(end.sides());
        }
    }

    private static List<HaulRoute.End> readEnds(FriendlyByteBuf buf) {
        int size = buf.readByte();
        if (size < 0 || size > HaulRoute.MAX_ENDS) {
            throw new io.netty.handler.codec.DecoderException("Too many blocks in a route: " + size);
        }
        List<HaulRoute.End> ends = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            ends.add(new HaulRoute.End(buf.readGlobalPos(), buf.readByte()));
        }
        return ends;
    }

    static void writeRoute(FriendlyByteBuf buf, HaulRoute route) {
        buf.writeUUID(route.id());
        buf.writeUUID(route.owner());
        buf.writeUtf(route.name(), ChestTag.MAX_NAME);
        writeEnds(buf, route.sources());
        writeEnds(buf, route.targets());
        buf.writeByte(route.what().size());
        route.what().forEach(rule -> StoragePayloads.writeRule(buf, rule));
        buf.writeByte(route.much().ordinal());
        buf.writeVarInt(route.count());
        route.who().write(buf);
        buf.writeVarInt(route.most());
        buf.writeBoolean(route.paused());
        buf.writeGlobalPos(route.home());
    }

    static HaulRoute readRoute(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        UUID owner = buf.readUUID();
        String name = buf.readUtf(ChestTag.MAX_NAME);
        List<HaulRoute.End> sources = readEnds(buf);
        List<HaulRoute.End> targets = readEnds(buf);
        if (targets.isEmpty()) {
            throw new io.netty.handler.codec.DecoderException("A route that goes nowhere");
        }
        int size = buf.readByte();
        if (size < 0 || size > HaulRoute.MAX_WHAT) {
            throw new io.netty.handler.codec.DecoderException("Too many lines in a route: " + size);
        }
        List<com.wrights.logistics.ChestFilter.Rule> what = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            what.add(StoragePayloads.readRule(buf));
        }
        HaulRoute.Much much = HaulRoute.Much.at(buf.readByte());
        int count = buf.readVarInt();
        CrewChoice who = CrewChoice.read(buf);
        return new HaulRoute(id, owner, name, sources, targets, what, much, count, who, buf.readVarInt(), buf.readBoolean(), buf.readGlobalPos());
    }

    /** Asks for the network of ports that one is in, or the nearest one with chests when empty. */
    public record Ask(Optional<GlobalPos> port) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = LogisticsPayloads.type("logistics_ask");
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeOptional(value.port, (out, at) -> out.writeGlobalPos(at)), buf -> new Ask(buf.readOptional(in -> in.readGlobalPos())));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One kind of carrying that goes on by itself.
     *
     * @param chests  how many chests it is there for
     * @param today   trips made today
     * @param waiting how many of the chests have work that nobody can do
     * @param why     what the first of those lacks, or nothing
     */
    public record KindLine(HaulKind kind, boolean paused, CrewChoice who, int chests, int today, int waiting, Component why) {
        static void write(RegistryFriendlyByteBuf buf, KindLine value) {
            buf.writeByte(value.kind.ordinal());
            buf.writeBoolean(value.paused);
            value.who.write(buf);
            buf.writeVarInt(value.chests);
            buf.writeVarInt(value.today);
            buf.writeVarInt(value.waiting);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, value.why);
        }

        static KindLine read(RegistryFriendlyByteBuf buf) {
            return new KindLine(LogisticsPayloads.kind(buf.readByte()), buf.readBoolean(), CrewChoice.read(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf));
        }
    }

    /** One of the player's own routes, with how it is doing. */
    public record RouteLine(HaulRoute route, Component state, HaulRoutes.Tone tone, int today) {
        static void write(RegistryFriendlyByteBuf buf, RouteLine value) {
            writeRoute(buf, value.route);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, value.state);
            buf.writeByte(value.tone.ordinal());
            buf.writeVarInt(value.today);
        }

        static RouteLine read(RegistryFriendlyByteBuf buf) {
            return new RouteLine(readRoute(buf), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), HaulRoutes.Tone.at(buf.readByte()), buf.readVarInt());
        }
    }

    /** A chest a route can go from or to. */
    public record Chest(GlobalPos pos, Optional<BlockPos> other, ChestRole role, String name, ResourceLocation block) {
        static void write(RegistryFriendlyByteBuf buf, Chest value) {
            buf.writeGlobalPos(value.pos);
            buf.writeOptional(value.other, (out, at) -> out.writeBlockPos(at));
            buf.writeByte(value.role.ordinal());
            buf.writeUtf(value.name, ChestTag.MAX_NAME);
            Ids.write(buf, value.block);
        }

        static Chest read(RegistryFriendlyByteBuf buf) {
            return new Chest(buf.readGlobalPos(), buf.readOptional(in -> in.readBlockPos()), ChestRole.values()[Math.clamp(buf.readByte(), 0, ChestRole.values().length - 1)],
                    buf.readUtf(ChestTag.MAX_NAME), Ids.read(buf));
        }
    }

    /**
     * One network of the player's ports.
     *
     * @param port     the port it is shown by, or empty when no port of theirs has a chest
     * @param nets     such a port of each of their networks, the nearest first
     * @param chests   the player's tagged chests in it, those a route uses first
     * @param carrying wrights of its ports that are out carrying
     * @param wrights  all wrights of its ports that are loaded
     */
    public record View(Optional<GlobalPos> port, List<GlobalPos> nets, List<KindLine> kinds, List<RouteLine> routes, List<Chest> chests, int carrying, int wrights)
            implements CustomPacketPayload {
        public static final Type<View> TYPE = LogisticsPayloads.type("logistics_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, View> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeOptional(value.port, (out, at) -> out.writeGlobalPos(at));
            list(buf, value.nets, MAX_NETS, (out, at) -> out.writeGlobalPos(at));
            list(buf, value.kinds, HaulKind.values().length, KindLine::write);
            list(buf, value.routes, RouteBook.MOST * 2, RouteLine::write);
            list(buf, value.chests, MAX_CHESTS, Chest::write);
            buf.writeVarInt(value.carrying);
            buf.writeVarInt(value.wrights);
        }, buf -> new View(buf.readOptional(in -> in.readGlobalPos()), list(buf, MAX_NETS, in -> in.readGlobalPos()), list(buf, HaulKind.values().length, KindLine::read),
                list(buf, RouteBook.MOST * 2, RouteLine::read), list(buf, MAX_CHESTS, Chest::read), buf.readVarInt(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Pauses or starts one kind of what goes on by itself, and says who does it, for the whole network of that port. */
    public record KindSet(GlobalPos port, HaulKind kind, boolean paused, CrewChoice who) implements CustomPacketPayload {
        public static final Type<KindSet> TYPE = LogisticsPayloads.type("logistics_kind");
        public static final StreamCodec<RegistryFriendlyByteBuf, KindSet> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeGlobalPos(value.port);
            buf.writeByte(value.kind.ordinal());
            buf.writeBoolean(value.paused);
            value.who.write(buf);
        }, buf -> new KindSet(buf.readGlobalPos(), LogisticsPayloads.kind(buf.readByte()), buf.readBoolean(), CrewChoice.read(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** A route as the player wrote it: a new one, or one of theirs changed. Whose it is and where it belongs the server finds out itself. */
    public record RouteSet(HaulRoute route) implements CustomPacketPayload {
        public static final Type<RouteSet> TYPE = LogisticsPayloads.type("logistics_route");
        public static final StreamCodec<RegistryFriendlyByteBuf, RouteSet> STREAM_CODEC = StreamCodec.of((buf, value) -> writeRoute(buf, value.route), buf -> new RouteSet(readRoute(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One thing to do with each of those routes. */
    public record RoutesControl(List<UUID> routes, int action) implements CustomPacketPayload {
        public static final int PAUSE = 0;
        public static final int RESUME = 1;
        public static final int DELETE = 2;
        /** Tried before the one above it, or after the one below it, in the same network. */
        public static final int UP = 3;
        public static final int DOWN = 4;
        public static final Type<RoutesControl> TYPE = LogisticsPayloads.type("logistics_routes_control");
        public static final StreamCodec<RegistryFriendlyByteBuf, RoutesControl> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            list(buf, value.routes, RouteBook.MOST * 2, (out, id) -> UUIDUtil.STREAM_CODEC.encode(out, id));
            buf.writeByte(value.action);
        }, buf -> new RoutesControl(list(buf, RouteBook.MOST * 2, in -> UUIDUtil.STREAM_CODEC.decode(in)), buf.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
