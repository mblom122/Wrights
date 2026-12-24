package com.wrights.network;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;

/** Tagging chests with the controller, and the player's tags near them sent back so they can be drawn. */
public final class StoragePayloads {
    /** The most names one filter carries over the wire, and the most tags one sync does. */
    public static final int MAX_NAMES = 64;
    public static final int MAX_TAGS = 128;
    public static final int MAX_COUNT = 1_000_000;

    private StoragePayloads() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, path);
    }

    /** Sets the role of the chest at {@code pos}. A null role takes the tag away. */
    public record SetRole(BlockPos pos, ChestRole role) implements CustomPacketPayload {
        public static final Type<SetRole> TYPE = new Type<>(id("storage_set_role"));
        public static final StreamCodec<FriendlyByteBuf, SetRole> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.pos);
                    buf.writeByte(value.role == null ? -1 : value.role.ordinal());
                },
                buf -> new SetRole(buf.readBlockPos(), roleOf(buf.readByte())));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** What a storage chest takes: anything, what it has seen, or the picked items and item tags. */
    public record SetFilter(BlockPos pos, ChestFilter.Mode mode, List<ResourceLocation> items, List<ResourceLocation> tags) implements CustomPacketPayload {
        public static final Type<SetFilter> TYPE = new Type<>(id("storage_set_filter"));
        public static final StreamCodec<FriendlyByteBuf, SetFilter> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.pos);
                    buf.writeByte(value.mode.ordinal());
                    writeNames(buf, value.items);
                    writeNames(buf, value.tags);
                },
                buf -> new SetFilter(buf.readBlockPos(), modeOf(buf.readByte()), readNames(buf), readNames(buf)));

        public SetFilter {
            items = List.copyOf(items);
            tags = List.copyOf(tags);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One line of a request chest: keep {@code count} of {@code item}. Zero takes the line away. */
    public record SetWant(BlockPos pos, ResourceLocation item, int count) implements CustomPacketPayload {
        public static final Type<SetWant> TYPE = new Type<>(id("storage_set_want"));
        public static final StreamCodec<FriendlyByteBuf, SetWant> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.pos);
                    buf.writeResourceLocation(value.item);
                    buf.writeVarInt(value.count);
                },
                buf -> new SetWant(buf.readBlockPos(), buf.readResourceLocation(), Math.clamp(buf.readVarInt(), 0, MAX_COUNT)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SetPriority(BlockPos pos, int priority) implements CustomPacketPayload {
        public static final Type<SetPriority> TYPE = new Type<>(id("storage_set_priority"));
        public static final StreamCodec<FriendlyByteBuf, SetPriority> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.pos);
                    buf.writeVarInt(value.priority);
                },
                buf -> new SetPriority(buf.readBlockPos(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One tagged chest as the client draws it.
     *
     * @param other the second half of a double chest, when it has one
     */
    public record TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority) {
        static void write(FriendlyByteBuf buf, TagView value) {
            buf.writeBlockPos(value.pos);
            buf.writeOptional(value.other, (out, at) -> out.writeBlockPos(at));
            buf.writeByte(value.role.ordinal());
            writeFilter(buf, value.filter);
            buf.writeVarInt(value.priority);
        }

        static TagView read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            Optional<BlockPos> other = buf.readOptional(in -> in.readBlockPos());
            ChestRole role = roleOf(buf.readByte());
            return new TagView(pos, other, role == null ? ChestRole.STORAGE : role, readFilter(buf), buf.readVarInt());
        }
    }

    /** The player's own tagged chests near them, all of them each time. */
    public record Tags(List<TagView> tags) implements CustomPacketPayload {
        public static final Type<Tags> TYPE = new Type<>(id("storage_tags"));
        public static final StreamCodec<FriendlyByteBuf, Tags> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    int count = Math.min(MAX_TAGS, value.tags.size());
                    buf.writeVarInt(count);
                    for (int i = 0; i < count; i++) {
                        TagView.write(buf, value.tags.get(i));
                    }
                },
                buf -> {
                    int count = Math.min(MAX_TAGS, buf.readVarInt());
                    List<TagView> tags = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        tags.add(TagView.read(buf));
                    }
                    return new Tags(tags);
                });

        public Tags {
            tags = List.copyOf(tags);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static ChestRole roleOf(int ordinal) {
        return ordinal < 0 || ordinal >= ChestRole.values().length ? null : ChestRole.values()[ordinal];
    }

    private static ChestFilter.Mode modeOf(int ordinal) {
        return ordinal < 0 || ordinal >= ChestFilter.Mode.values().length ? ChestFilter.Mode.ANY : ChestFilter.Mode.values()[ordinal];
    }

    private static void writeNames(FriendlyByteBuf buf, java.util.Collection<ResourceLocation> names) {
        int count = Math.min(MAX_NAMES, names.size());
        buf.writeVarInt(count);
        int written = 0;
        for (ResourceLocation name : names) {
            if (written++ == count) {
                break;
            }
            buf.writeResourceLocation(name);
        }
    }

    private static List<ResourceLocation> readNames(FriendlyByteBuf buf) {
        int count = Math.min(MAX_NAMES, buf.readVarInt());
        List<ResourceLocation> names = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            names.add(buf.readResourceLocation());
        }
        return names;
    }

    static void writeFilter(FriendlyByteBuf buf, ChestFilter filter) {
        buf.writeByte(filter.mode().ordinal());
        writeNames(buf, filter.items());
        writeNames(buf, filter.tags());
        int lines = Math.min(MAX_NAMES, filter.wanted().size());
        buf.writeVarInt(lines);
        int written = 0;
        for (Map.Entry<ResourceLocation, Integer> line : filter.wanted().entrySet()) {
            if (written++ == lines) {
                break;
            }
            buf.writeResourceLocation(line.getKey());
            buf.writeVarInt(line.getValue());
        }
    }

    static ChestFilter readFilter(FriendlyByteBuf buf) {
        ChestFilter.Mode mode = modeOf(buf.readByte());
        List<ResourceLocation> items = readNames(buf);
        List<ResourceLocation> tags = readNames(buf);
        int lines = Math.min(MAX_NAMES, buf.readVarInt());
        Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
        for (int i = 0; i < lines; i++) {
            wanted.put(buf.readResourceLocation(), buf.readVarInt());
        }
        if (!wanted.isEmpty()) {
            return ChestFilter.request(wanted);
        }
        return switch (mode) {
            case ANY -> ChestFilter.any();
            case REMEMBER -> ChestFilter.remember(items);
            // A request chest with no lines yet is a pick of nothing, and stays one.
            case PICK -> ChestFilter.pick(items, tags);
        };
    }
}
