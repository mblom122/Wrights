package com.wrights.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;

/** What the Learn page and the server tell each other. */
public final class LearnPayloads {
    private LearnPayloads() {
    }

    /** The player starts a lesson, or stops the one going on with -1. */
    public record LessonStart(int lesson) implements CustomPacketPayload {
        public static final Type<LessonStart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "lesson_start"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LessonStart> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeVarInt(value.lesson), buf -> new LessonStart(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The player has opened the Learn page. */
    public record LessonsSeen() implements CustomPacketPayload {
        public static final Type<LessonsSeen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "lessons_seen"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LessonsSeen> STREAM_CODEC = StreamCodec.unit(new LessonsSeen());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * @param done     the finished lessons, one bit each
     * @param active   the lesson going on, or -1
     * @param seen     the lessons the player has looked at, one bit each
     * @param percent  how much of its normal experience a lesson gives
     * @param finished the lesson that ended just now, or -1
     * @param got      the experience given just now
     */
    public record LessonSync(int done, int active, int seen, int percent, int finished, int got) implements CustomPacketPayload {
        public static final Type<LessonSync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "lesson_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LessonSync> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeVarInt(value.done).writeVarInt(value.active).writeVarInt(value.seen).writeVarInt(value.percent).writeVarInt(value.finished).writeVarInt(value.got),
                buf -> new LessonSync(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
