package com.wrights.network;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.wrights.WrightsMod;
import com.wrights.logistics.OwnStorage;
import com.wrights.logistics.PortStorage;
import com.wrights.tidy.InventoryTidy.Result;
import com.wrights.tidy.InventoryTidy.Stay;
import com.wrights.tidy.InventoryTidy.Trouble;
import com.wrights.tidy.InventoryTidy.Went;
import com.wrights.tidy.TidyPort;
import com.wrights.tidy.TidyRules;
import com.wrights.tidy.TidyWait;

/** What the Tidy page of the Personal Wrightport and the server tell each other. */
public final class TidyPayloads {
    private TidyPayloads() {
    }

    static void register(PayloadRegistrar registrar) {
        BlueprintNetwork.change(registrar, Ask.TYPE, Ask.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> TidyPort.ask(player, payload.rules()));
        });
        BlueprintNetwork.change(registrar, Set.TYPE, Set.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> TidyPort.place(player, payload.slot(), payload.place()));
        });
        BlueprintNetwork.change(registrar, Turn.TYPE, Turn.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> TidyPort.turn(player, payload.which(), payload.on()));
        });
        BlueprintNetwork.change(registrar, Now.TYPE, Now.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> TidyPort.now(player));
        });
        registrar.playToServer(Looking.TYPE, Looking.STREAM_CODEC, (payload, context) -> {
            ServerPlayer player = (ServerPlayer) context.player();
            context.enqueueWork(() -> TidyPort.looking(player, payload.now()));
        });
        registrar.playToClient(State.TYPE, State.STREAM_CODEC, (payload, context) -> {
            if (FMLEnvironment.dist == Dist.CLIENT) {
                context.enqueueWork(() -> com.wrights.client.TidyState.hear(payload));
            }
        });
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, id));
    }

    /** Asks how the storage is. @param rules and how each place is kept */
    public record Ask(boolean rules) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = TidyPayloads.type("tidy_ask");
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.of((buf, value) -> buf.writeBoolean(value.rules), buf -> new Ask(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** What one place is for. */
    public record Set(int slot, TidyRules.Place place) implements CustomPacketPayload {
        public static final Type<Set> TYPE = TidyPayloads.type("tidy_set");
        public static final StreamCodec<RegistryFriendlyByteBuf, Set> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.slot);
            TidyRules.writePlace(buf, value.place);
        }, buf -> new Set(buf.readVarInt(), TidyRules.readPlace(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One of the switches. */
    public record Turn(TidyRules.Switch which, boolean on) implements CustomPacketPayload {
        public static final Type<Turn> TYPE = TidyPayloads.type("tidy_switch");
        public static final StreamCodec<RegistryFriendlyByteBuf, Turn> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeEnum(value.which);
            buf.writeBoolean(value.on);
        }, buf -> new Turn(buf.readEnum(TidyRules.Switch.class), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Tidy now. */
    public record Now() implements CustomPacketPayload {
        public static final Type<Now> TYPE = TidyPayloads.type("tidy_now");
        public static final StreamCodec<RegistryFriendlyByteBuf, Now> STREAM_CODEC = StreamCodec.unit(new Now());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Whether the player has their inventory open. Nothing is tidied by itself while they do. */
    public record Looking(boolean now) implements CustomPacketPayload {
        public static final Type<Looking> TYPE = TidyPayloads.type("tidy_looking");
        public static final StreamCodec<RegistryFriendlyByteBuf, Looking> STREAM_CODEC = StreamCodec.of((buf, value) -> buf.writeBoolean(value.now), buf -> new Looking(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * What the page shows.
     *
     * @param rules  how each place is kept, when that was asked for
     * @param done   the player asked for it, and {@code result} is what has come of it so far. Else that only tells how the storage is
     * @param uses   the places the storage is made of now
     * @param ways   what the wrights are out with
     * @param why    why no wright goes
     * @param pile   how many items wait for room in the inventory
     */
    public record State(Optional<TidyRules> rules, boolean done, Result result, List<OwnStorage.Use> uses, List<TidyPort.Way> ways, TidyWait why, int pile) implements CustomPacketPayload {
        private static final StreamCodec<RegistryFriendlyByteBuf, Optional<GlobalPos>> AT = StreamCodec.of((buf, value) -> buf.writeOptional(value, (to, at) -> to.writeGlobalPos(at)),
                buf -> buf.readOptional(from -> from.readGlobalPos()));
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Went>> WENT = StreamCodec.<RegistryFriendlyByteBuf, Went>of((buf, value) -> {
            AT.encode(buf, value.at());
            ComponentSerialization.STREAM_CODEC.encode(buf, value.name());
            buf.writeVarInt(value.stored());
            buf.writeVarInt(value.fetched());
            ComponentSerialization.STREAM_CODEC.encode(buf, value.what());
        }, buf -> new Went(AT.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf))).apply(ByteBufCodecs.list());
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Stay>> STAYS = StreamCodec.<RegistryFriendlyByteBuf, Stay>of((buf, value) -> {
            buf.writeVarInt(value.slot());
            buf.writeEnum(value.why());
        }, buf -> new Stay(buf.readVarInt(), buf.readEnum(Trouble.class))).apply(ByteBufCodecs.list());
        private static final StreamCodec<RegistryFriendlyByteBuf, List<OwnStorage.Use>> USES = StreamCodec.<RegistryFriendlyByteBuf, OwnStorage.Use>of((buf, value) -> {
            buf.writeEnum(value.kind());
            ComponentSerialization.STREAM_CODEC.encode(buf, value.name());
            AT.encode(buf, value.at());
            buf.writeVarInt(value.chests());
            buf.writeEnum(value.problem());
        }, buf -> new OwnStorage.Use(buf.readEnum(OwnStorage.Kind.class), ComponentSerialization.STREAM_CODEC.decode(buf), AT.decode(buf), buf.readVarInt(),
                buf.readEnum(PortStorage.Problem.class))).apply(ByteBufCodecs.list());
        private static final StreamCodec<RegistryFriendlyByteBuf, List<TidyPort.Way>> WAYS = StreamCodec.<RegistryFriendlyByteBuf, TidyPort.Way>of((buf, value) -> {
            buf.writeVarInt(value.slot());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, value.item());
            buf.writeBoolean(value.out());
        }, buf -> new TidyPort.Way(buf.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readBoolean())).apply(ByteBufCodecs.list());
        public static final Type<State> TYPE = TidyPayloads.type("tidy_state");
        public static final StreamCodec<RegistryFriendlyByteBuf, State> STREAM_CODEC = StreamCodec.of((buf, value) -> {
            buf.writeBoolean(value.rules.isPresent());
            value.rules.ifPresent(rules -> rules.write(buf));
            buf.writeBoolean(value.done);
            buf.writeVarInt(value.result.stored());
            buf.writeVarInt(value.result.fetched());
            buf.writeEnum(value.result.trouble());
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, value.result.about());
            WENT.encode(buf, value.result.went());
            STAYS.encode(buf, value.result.stays());
            USES.encode(buf, value.uses);
            WAYS.encode(buf, value.ways);
            buf.writeEnum(value.why);
            buf.writeVarInt(value.pile);
        }, buf -> new State(buf.readBoolean() ? Optional.of(TidyRules.read(buf)) : Optional.empty(), buf.readBoolean(),
                new Result(buf.readVarInt(), buf.readVarInt(), buf.readEnum(Trouble.class), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), WENT.decode(buf), STAYS.decode(buf)), USES.decode(buf), WAYS.decode(buf),
                buf.readEnum(TidyWait.class), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
