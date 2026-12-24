package com.wrights.network;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestLabel;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.StorageBoard;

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
     * @param name  the name the player gave it, or empty
     */
    public record TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority, String name) {
        public TagView {
            name = name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
        }

        static void write(FriendlyByteBuf buf, TagView value) {
            buf.writeBlockPos(value.pos);
            buf.writeOptional(value.other, (out, at) -> out.writeBlockPos(at));
            buf.writeByte(value.role.ordinal());
            writeFilter(buf, value.filter);
            buf.writeVarInt(value.priority);
            buf.writeUtf(value.name, ChestTag.MAX_NAME);
        }

        static TagView read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            Optional<BlockPos> other = buf.readOptional(in -> in.readBlockPos());
            ChestRole role = roleOf(buf.readByte());
            return new TagView(pos, other, role == null ? ChestRole.STORAGE : role, readFilter(buf), buf.readVarInt(), buf.readUtf(ChestTag.MAX_NAME));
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

    // The plate on a chest's front, and the label bar over an open chest.

    /**
     * One named chest as every player near it sees it: the plate on its front.
     *
     * @param other the second half of a double chest, when it has one
     * @param color the dye colour of the text, or {@link ChestLabel#ROLE_COLOR}
     * @param icon  the item drawn beside the name, or empty for none
     */
    public record PlateView(BlockPos pos, Optional<BlockPos> other, ChestRole role, String name, boolean glow, int color, Optional<ResourceLocation> icon) {
        public PlateView {
            name = name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
        }

        static void write(FriendlyByteBuf buf, PlateView value) {
            buf.writeBlockPos(value.pos);
            buf.writeOptional(value.other, (out, at) -> out.writeBlockPos(at));
            buf.writeByte(value.role.ordinal());
            buf.writeUtf(value.name, ChestTag.MAX_NAME);
            buf.writeBoolean(value.glow);
            buf.writeByte(value.color);
            buf.writeOptional(value.icon, (out, item) -> out.writeResourceLocation(item));
        }

        static PlateView read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            Optional<BlockPos> other = buf.readOptional(in -> in.readBlockPos());
            ChestRole role = roleOf(buf.readByte());
            return new PlateView(pos, other, role == null ? ChestRole.STORAGE : role, buf.readUtf(ChestTag.MAX_NAME), buf.readBoolean(), buf.readByte(),
                    buf.readOptional(in -> in.readResourceLocation()));
        }
    }

    /** The named chests near a player, whoever owns them; all of them each time, and only when something changed. */
    public record Plates(List<PlateView> plates) implements CustomPacketPayload {
        public static final Type<Plates> TYPE = new Type<>(id("storage_plates"));
        public static final StreamCodec<FriendlyByteBuf, Plates> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    int count = Math.min(MAX_TAGS, value.plates.size());
                    buf.writeVarInt(count);
                    for (int i = 0; i < count; i++) {
                        PlateView.write(buf, value.plates.get(i));
                    }
                },
                buf -> {
                    int count = Math.min(MAX_TAGS, buf.readVarInt());
                    List<PlateView> plates = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        plates.add(PlateView.read(buf));
                    }
                    return new Plates(plates);
                });

        public Plates {
            plates = List.copyOf(plates);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Tells the owner who just opened one of their tagged chests what its label is, so the client can lay the label
     * bar over the open chest. Sent again after each change the owner makes there.
     *
     * @param container the id of the open container the bar belongs to
     * @param icon      the item the player picked as the chest's picture, or empty
     * @param proposed  the item the chest shows when the player picked none, or empty
     */
    public record OpenLabel(int container, GlobalPos pos, ChestRole role, String name, boolean glow, int color, Optional<ResourceLocation> icon,
            Optional<ResourceLocation> proposed) implements CustomPacketPayload {
        public static final Type<OpenLabel> TYPE = new Type<>(id("storage_open_label"));
        public static final StreamCodec<FriendlyByteBuf, OpenLabel> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.container);
                    buf.writeGlobalPos(value.pos);
                    buf.writeByte(value.role.ordinal());
                    buf.writeUtf(value.name, ChestTag.MAX_NAME);
                    buf.writeBoolean(value.glow);
                    buf.writeByte(value.color);
                    buf.writeOptional(value.icon, (out, item) -> out.writeResourceLocation(item));
                    buf.writeOptional(value.proposed, (out, item) -> out.writeResourceLocation(item));
                },
                buf -> {
                    int container = buf.readVarInt();
                    GlobalPos pos = buf.readGlobalPos();
                    ChestRole role = roleOf(buf.readByte());
                    return new OpenLabel(container, pos, role == null ? ChestRole.STORAGE : role, buf.readUtf(ChestTag.MAX_NAME), buf.readBoolean(), buf.readByte(),
                            buf.readOptional(in -> in.readResourceLocation()), buf.readOptional(in -> in.readResourceLocation()));
                });

        public OpenLabel {
            name = name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One change to a tagged chest's label, from the bar over the open chest.
     *
     * @param action {@link #GLOW} with 1 or 0, {@link #COLOR} with a dye colour or {@link ChestLabel#ROLE_COLOR}, or {@link #ICON} with the item, empty to clear
     */
    public record LabelSet(GlobalPos pos, int action, int value, Optional<ResourceLocation> item) implements CustomPacketPayload {
        public static final int GLOW = 0;
        public static final int COLOR = 1;
        public static final int ICON = 2;
        public static final Type<LabelSet> TYPE = new Type<>(id("storage_label_set"));
        public static final StreamCodec<FriendlyByteBuf, LabelSet> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeByte(value.action);
                    buf.writeVarInt(value.value + 1);
                    buf.writeOptional(value.item, (out, item) -> out.writeResourceLocation(item));
                },
                buf -> new LabelSet(buf.readGlobalPos(), buf.readByte(), buf.readVarInt() - 1, buf.readOptional(in -> in.readResourceLocation())));

        public static LabelSet glow(GlobalPos pos, boolean on) {
            return new LabelSet(pos, GLOW, on ? 1 : 0, Optional.empty());
        }

        public static LabelSet color(GlobalPos pos, int color) {
            return new LabelSet(pos, COLOR, color, Optional.empty());
        }

        public static LabelSet icon(GlobalPos pos, @javax.annotation.Nullable ResourceLocation item) {
            return new LabelSet(pos, ICON, 0, Optional.ofNullable(item));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // The Storage page.

    /**
     * Asks for one net as the Storage page shows it.
     *
     * @param port the placed port whose net is asked for, or empty for the player's personal net
     * @param auto let the server pick: the player's nearest port with tagged chests, else the personal net
     * @param page which page of the item totals
     */
    public record PageAsk(Optional<GlobalPos> port, boolean auto, int page) implements CustomPacketPayload {
        public static final Type<PageAsk> TYPE = new Type<>(id("storage_page_ask"));
        public static final StreamCodec<FriendlyByteBuf, PageAsk> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeOptional(value.port, (out, at) -> out.writeGlobalPos(at));
                    buf.writeBoolean(value.auto);
                    buf.writeVarInt(value.page);
                },
                buf -> new PageAsk(buf.readOptional(in -> in.readGlobalPos()), buf.readBoolean(), Math.clamp(buf.readVarInt(), 0, StorageBoard.MAX_PAGES - 1)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One net for the Storage page.
     *
     * @param port     the net this is: a placed port, or empty for the personal net
     * @param personal the player has chests in their personal net
     * @param nets     the player's placed ports with tagged chests, nearest first
     * @param carrying wrights of the port out with items now
     * @param wrights  wrights of the port
     * @param totals   one page of the net's items counted together
     * @param noRoom   what waits in a dump chest and no chest takes
     */
    public record PageView(Optional<GlobalPos> port, boolean personal, List<GlobalPos> nets, List<StorageBoard.Row> rows, int carrying, int wrights,
            List<StorageBoard.Total> totals, int page, int pages, List<StorageBoard.Stuck> noRoom) implements CustomPacketPayload {
        public static final Type<PageView> TYPE = new Type<>(id("storage_page_view"));
        public static final StreamCodec<FriendlyByteBuf, PageView> STREAM_CODEC = StreamCodec.of(PageView::write, PageView::read);

        public PageView {
            nets = List.copyOf(nets.subList(0, Math.min(StorageBoard.MAX_NETS, nets.size())));
            rows = List.copyOf(rows.subList(0, Math.min(StorageBoard.MAX_ROWS, rows.size())));
            totals = List.copyOf(totals.subList(0, Math.min(StorageBoard.TOTALS_PER_PAGE, totals.size())));
            noRoom = List.copyOf(noRoom.subList(0, Math.min(StorageBoard.MAX_NO_ROOM, noRoom.size())));
        }

        private static void write(FriendlyByteBuf buf, PageView value) {
            buf.writeOptional(value.port, (out, at) -> out.writeGlobalPos(at));
            buf.writeBoolean(value.personal);
            buf.writeVarInt(value.nets.size());
            value.nets.forEach(buf::writeGlobalPos);
            buf.writeVarInt(value.rows.size());
            for (StorageBoard.Row row : value.rows) {
                buf.writeGlobalPos(row.pos());
                buf.writeByte(row.role().ordinal());
                writeFilter(buf, row.filter());
                buf.writeVarInt(row.priority());
                buf.writeUtf(row.name(), ChestTag.MAX_NAME);
                buf.writeResourceLocation(row.block());
                buf.writeVarInt(row.used());
                buf.writeVarInt(row.slots());
                buf.writeBoolean(row.reachable());
            }
            buf.writeVarInt(value.carrying);
            buf.writeVarInt(value.wrights);
            buf.writeVarInt(value.totals.size());
            for (StorageBoard.Total total : value.totals) {
                buf.writeResourceLocation(total.item());
                buf.writeVarLong(total.count());
            }
            buf.writeVarInt(value.page);
            buf.writeVarInt(value.pages);
            buf.writeVarInt(value.noRoom.size());
            for (StorageBoard.Stuck stuck : value.noRoom) {
                buf.writeResourceLocation(stuck.item());
                buf.writeVarLong(stuck.count());
            }
        }

        private static PageView read(FriendlyByteBuf buf) {
            Optional<GlobalPos> port = buf.readOptional(in -> in.readGlobalPos());
            boolean personal = buf.readBoolean();
            int count = Math.min(StorageBoard.MAX_NETS, buf.readVarInt());
            List<GlobalPos> nets = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                nets.add(buf.readGlobalPos());
            }
            count = Math.min(StorageBoard.MAX_ROWS, buf.readVarInt());
            List<StorageBoard.Row> rows = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                GlobalPos pos = buf.readGlobalPos();
                ChestRole role = roleOf(buf.readByte());
                rows.add(new StorageBoard.Row(pos, role == null ? ChestRole.STORAGE : role, readFilter(buf), buf.readVarInt(), buf.readUtf(ChestTag.MAX_NAME),
                        buf.readResourceLocation(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
            }
            int carrying = buf.readVarInt();
            int wrights = buf.readVarInt();
            count = Math.min(StorageBoard.TOTALS_PER_PAGE, buf.readVarInt());
            List<StorageBoard.Total> totals = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                totals.add(new StorageBoard.Total(buf.readResourceLocation(), buf.readVarLong()));
            }
            int page = buf.readVarInt();
            int pages = Math.clamp(buf.readVarInt(), 1, StorageBoard.MAX_PAGES);
            count = Math.min(StorageBoard.MAX_NO_ROOM, buf.readVarInt());
            List<StorageBoard.Stuck> noRoom = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                noRoom.add(new StorageBoard.Stuck(buf.readResourceLocation(), buf.readVarLong()));
            }
            return new PageView(port, personal, nets, rows, carrying, wrights, totals, page, pages, noRoom);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Gives a tagged chest a name. An empty name gives it back the name of its block. */
    public record PageRename(GlobalPos pos, String name) implements CustomPacketPayload {
        public static final Type<PageRename> TYPE = new Type<>(id("storage_page_rename"));
        public static final StreamCodec<FriendlyByteBuf, PageRename> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeUtf(value.name.length() > ChestTag.MAX_NAME ? value.name.substring(0, ChestTag.MAX_NAME) : value.name, ChestTag.MAX_NAME);
                },
                buf -> new PageRename(buf.readGlobalPos(), buf.readUtf(ChestTag.MAX_NAME)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One change to a tagged chest from the Storage page.
     *
     * @param action {@link #PRIORITY} with the new priority, {@link #REMOVE}, or {@link #MODE} with what a storage chest takes
     */
    public record PageSet(GlobalPos pos, int action, int value) implements CustomPacketPayload {
        public static final int PRIORITY = 0;
        public static final int REMOVE = 1;
        public static final int MODE = 2;
        public static final Type<PageSet> TYPE = new Type<>(id("storage_page_set"));
        public static final StreamCodec<FriendlyByteBuf, PageSet> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeByte(value.action);
                    buf.writeVarInt(value.value);
                },
                buf -> new PageSet(buf.readGlobalPos(), buf.readByte(), buf.readVarInt()));

        public static PageSet mode(GlobalPos pos, ChestFilter.Mode mode) {
            return new PageSet(pos, MODE, mode.ordinal());
        }

        /** What a storage chest is asked to take, for {@link #MODE}. */
        public ChestFilter.Mode mode() {
            return modeOf(value);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Puts an item on the list of a storage chest that takes picked items, or takes it off when it is there. */
    public record PageToggle(GlobalPos pos, ResourceLocation item) implements CustomPacketPayload {
        public static final Type<PageToggle> TYPE = new Type<>(id("storage_page_toggle"));
        public static final StreamCodec<FriendlyByteBuf, PageToggle> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeResourceLocation(value.item);
                },
                buf -> new PageToggle(buf.readGlobalPos(), buf.readResourceLocation()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One line of a request chest, set from the page: keep {@code count} of {@code item}. Zero takes the line away. */
    public record PageWant(GlobalPos pos, ResourceLocation item, int count) implements CustomPacketPayload {
        public static final Type<PageWant> TYPE = new Type<>(id("storage_page_want"));
        public static final StreamCodec<FriendlyByteBuf, PageWant> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeResourceLocation(value.item);
                    buf.writeVarInt(value.count);
                },
                buf -> new PageWant(buf.readGlobalPos(), buf.readResourceLocation(), buf.readVarInt()));

        public PageWant {
            count = Math.clamp(count, 0, MAX_COUNT);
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
