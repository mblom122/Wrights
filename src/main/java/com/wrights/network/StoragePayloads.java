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
import com.wrights.logistics.ChestSort;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.StorageBoard;

/** Tagging chests with the controller, and the player's tags near them sent back so they can be drawn. */
public final class StoragePayloads {
    /** The most names one filter carries over the wire, and the most tags one sync does. */
    public static final int MAX_NAMES = 64;
    /**
     * The rules of one filter that are sent. Far above {@link ChestFilter#MAX_RULES}, since a filter from an older
     * world can be longer than a player can make one. Each rule is some 30 bytes.
     */
    public static final int MAX_WIRE_RULES = 1024;
    /** The rules sent in one list of chests, all its filters together, so the packet stays well under its limit of a megabyte. */
    public static final int MAX_WIRE_RULES_IN_ALL = 12_000;
    public static final int MAX_TAGS = 128;
    public static final int MAX_COUNT = 1_000_000;
    /**
     * The longest id of an item or a tag that is read. The game itself would read one of 32767 signs, and whatever a
     * client sends as a name could then be kept with a chest. No item or tag of any mod comes near this.
     */
    public static final int MAX_ID = 256;

    private StoragePayloads() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, path);
    }

    /**
     * One change to the tags of a block that has sides: see {@link com.wrights.logistics.SideTag}.
     *
     * @param action what to do; see the constants
     * @param part   the number of the tag it is about, 0 for the one tag of a whole block
     * @param role   the role, for {@link #CLICK}, {@link #ADD} and {@link #ROLE}, else null
     * @param sides  one bit for each side; for {@link #CLICK} the one that is clicked
     */
    public record SideEdit(BlockPos pos, int action, int part, @javax.annotation.Nullable ChestRole role, int sides) implements CustomPacketPayload {
        /** A right-click in the world with a role picked: see {@link com.wrights.logistics.SideClicks#use}. */
        public static final int CLICK = 0;
        /** Takes sides away from a tag, and the tag with its last one. */
        public static final int LESS = 1;
        /** One more tag, also when the block has one with that role. */
        public static final int ADD = 2;
        /** The tag has these sides from now on. */
        public static final int SIDES = 3;
        public static final int REMOVE = 4;
        public static final int ROLE = 5;
        public static final Type<SideEdit> TYPE = new Type<>(id("storage_side_edit"));
        public static final StreamCodec<FriendlyByteBuf, SideEdit> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.pos);
                    buf.writeByte(value.action);
                    buf.writeVarInt(value.part);
                    buf.writeByte(value.role == null ? -1 : value.role.ordinal());
                    buf.writeByte(value.sides);
                },
                buf -> new SideEdit(buf.readBlockPos(), buf.readByte(), buf.readVarInt(), roleOf(buf.readByte()), buf.readByte()));

        public SideEdit {
            sides &= SideTag.ALL;
        }

        public static SideEdit click(BlockPos pos, ChestRole role, net.minecraft.core.Direction side) {
            return new SideEdit(pos, CLICK, 0, role, SideTag.bit(side));
        }

        public static SideEdit less(BlockPos pos, int part, int sides) {
            return new SideEdit(pos, LESS, part, null, sides);
        }

        public static SideEdit add(BlockPos pos, ChestRole role, int sides) {
            return new SideEdit(pos, ADD, 0, role, sides);
        }

        public static SideEdit sides(BlockPos pos, int part, int sides) {
            return new SideEdit(pos, SIDES, part, null, sides);
        }

        public static SideEdit remove(BlockPos pos, int part) {
            return new SideEdit(pos, REMOVE, part, null, 0);
        }

        public static SideEdit role(BlockPos pos, int part, ChestRole role) {
            return new SideEdit(pos, ROLE, part, role, 0);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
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

    /**
     * One line of a request chest: keep {@code count} of {@code item}. Zero takes the line away.
     *
     * @param part the block's tag it is for, 0 for the one tag of a whole block
     */
    public record SetWant(BlockPos pos, ResourceLocation item, int count, int part) implements CustomPacketPayload {
        public static final Type<SetWant> TYPE = new Type<>(id("storage_set_want"));
        public static final StreamCodec<FriendlyByteBuf, SetWant> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeBlockPos(value.pos);
                    buf.writeResourceLocation(value.item);
                    buf.writeVarInt(value.count);
                    buf.writeVarInt(value.part);
                },
                buf -> new SetWant(buf.readBlockPos(), readId(buf), Math.clamp(buf.readVarInt(), 0, MAX_COUNT), buf.readVarInt()));

        public SetWant(BlockPos pos, ResourceLocation item, int count) {
            this(pos, item, count, 0);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * How many of an item, or of all that is in an item tag, one of a block's tags keeps. Zero is no number.
     *
     * @param part the block's tag it is for, 0 for the one tag of a whole block
     * @param tag  the id names an item tag
     */
    public record SetAmount(GlobalPos pos, int part, boolean tag, ResourceLocation id, int count) implements CustomPacketPayload {
        public static final Type<SetAmount> TYPE = new Type<>(StoragePayloads.id("storage_set_amount"));
        public static final StreamCodec<FriendlyByteBuf, SetAmount> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeVarInt(value.part);
                    buf.writeBoolean(value.tag);
                    buf.writeResourceLocation(value.id);
                    buf.writeVarInt(value.count);
                },
                buf -> new SetAmount(buf.readGlobalPos(), buf.readVarInt(), buf.readBoolean(), readId(buf), Math.clamp(buf.readVarInt(), 0, MAX_COUNT)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One change to how a tag takes things out: see {@link ChestFilter.Taking}.
     *
     * @param part   the block's tag it is for, 0 for the one tag of a whole block
     * @param thing  the pick it is about, for {@link #PICK_WAIT}
     */
    public record TakingEdit(GlobalPos pos, int part, int action, Optional<ChestFilter.Rule> thing, int count) implements CustomPacketPayload {
        /** Everything with 1, the picks with 0. */
        public static final int ALL = 0;
        /** How many must lie there first. 1 is right away. */
        public static final int WAIT = 1;
        /** With everything, how many of each kind stay. */
        public static final int LEAVE = 2;
        /** {@link #WAIT} for one pick. 0 is what the others have. */
        public static final int PICK_WAIT = 3;
        public static final Type<TakingEdit> TYPE = new Type<>(id("storage_taking_edit"));
        public static final StreamCodec<FriendlyByteBuf, TakingEdit> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeVarInt(value.part);
                    buf.writeByte(value.action);
                    buf.writeOptional(value.thing, StoragePayloads::writeRule);
                    buf.writeVarInt(value.count);
                },
                buf -> new TakingEdit(buf.readGlobalPos(), buf.readVarInt(), buf.readByte(), buf.readOptional(StoragePayloads::readRule), Math.clamp(buf.readVarInt(), 0, MAX_COUNT)));

        public static TakingEdit all(GlobalPos pos, int part, boolean all) {
            return new TakingEdit(pos, part, ALL, Optional.empty(), all ? 1 : 0);
        }

        public static TakingEdit waits(GlobalPos pos, int part, int count) {
            return new TakingEdit(pos, part, WAIT, Optional.empty(), count);
        }

        public static TakingEdit leaves(GlobalPos pos, int part, int count) {
            return new TakingEdit(pos, part, LEAVE, Optional.empty(), count);
        }

        public static TakingEdit waits(GlobalPos pos, int part, ChestFilter.Rule pick, int count) {
            return new TakingEdit(pos, part, PICK_WAIT, Optional.of(pick), count);
        }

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
     * @param parts its tags when they are for some of its sides, or several: see {@link ChestTag#parts}
     * @param out   what a whole Dump or Supply chest gives, empty for all of it: see {@link ChestTag#out}
     */
    public record TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority, String name, boolean more,
            List<ResourceLocation> fuel, List<SideTag> parts, Optional<ChestFilter> out) {
        public TagView {
            name = name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
            // Only a machine has fuels. They are sent as they are used, the usual ones named too.
            fuel = role != ChestRole.MACHINE ? List.of() : List.copyOf(fuel.size() > ChestTag.MAX_FUELS ? fuel.subList(0, ChestTag.MAX_FUELS) : fuel);
            parts = List.copyOf(parts);
            out = role != ChestRole.DUMP && role != ChestRole.SUPPLY ? Optional.empty() : out;
        }

        public TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority, String name, boolean more,
                List<ResourceLocation> fuel, List<SideTag> parts) {
            this(pos, other, role, filter, priority, name, more, fuel, parts, Optional.empty());
        }

        private boolean gives() {
            return !sided() && (role == ChestRole.DUMP || role == ChestRole.SUPPLY);
        }

        /** A block with one tag for all of it. */
        public TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority, String name, boolean more,
                List<ResourceLocation> fuel) {
            this(pos, other, role, filter, priority, name, more, fuel, List.of());
        }

        public boolean sided() {
            return !parts.isEmpty();
        }

        /** The tags of the block: those for its sides, or the one for all of it with the number 0. */
        public List<SideTag> tags() {
            return sided() ? parts : List.of(new SideTag(0, SideTag.ALL, role, gives() ? out.orElse(null) : filter, null, null, fuel));
        }

        /** One of its tags as a tag of its own, for what shows one role at a time. */
        public TagView view(SideTag part) {
            return part.id() == 0 && !gives() ? this : new TagView(pos, other, part.role(), part.filter(), priority, name, false,
                    part.fuel() == null ? ChestTag.DEFAULT_FUEL : part.fuel(), List.of(), Optional.of(part.filter()));
        }

        /** A tag of a chest, which has no fuels. */
        public TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority, String name, boolean more) {
            this(pos, other, role, filter, priority, name, more, List.of());
        }

        /** The tag as the client is sent it. */
        public static TagView of(ChestTag tag) {
            return new TagView(tag.pos().pos(), Optional.ofNullable(tag.other()), tag.role(), tag.filter(), tag.priority(), tag.name(), more(tag), tag.fuels(), tag.parts(), Optional.ofNullable(tag.out()));
        }

        /** A tag with nothing set beyond what is sent: no rules or lines kept unused from another role, and a plain label. */
        public TagView(BlockPos pos, Optional<BlockPos> other, ChestRole role, ChestFilter filter, int priority, String name) {
            this(pos, other, role, filter, priority, name, false);
        }

        /**
         * Whether a tag holds more that the player set than is sent with it, and would lose with the tag: rules or
         * request lines kept unused from another role, or a label with its own colour, icon or glow.
         */
        public static boolean more(ChestTag tag) {
            return tag.restRules() != null || tag.restLines() != null || tag.fuel() != null || !tag.label().equals(com.wrights.logistics.ChestLabel.DEFAULT);
        }

        /** @param side the rules, and the lines, that each tag for some of a block's sides may send */
        static void write(FriendlyByteBuf buf, TagView value, int rules, int side) {
            buf.writeBlockPos(value.pos);
            buf.writeOptional(value.other, (out, at) -> out.writeBlockPos(at));
            buf.writeByte(value.role.ordinal());
            writeFilter(buf, value.filter, rules);
            buf.writeVarInt(value.priority);
            buf.writeUtf(value.name, ChestTag.MAX_NAME);
            buf.writeBoolean(value.more);
            if (value.role == ChestRole.DUMP || value.role == ChestRole.SUPPLY) {
                buf.writeBoolean(value.out.isPresent());
                if (value.out.isPresent()) {
                    writeFilter(buf, value.out.get(), side, side);
                }
            }
            if (value.role == ChestRole.MACHINE) {
                buf.writeCollection(value.fuel, (out, item) -> out.writeResourceLocation(item));
                buf.writeVarInt(value.parts.size());
                for (SideTag part : value.parts) {
                    buf.writeVarInt(part.id());
                    buf.writeByte(part.sides());
                    buf.writeByte(part.role().ordinal());
                    writeFilter(buf, part.filter(), side, side);
                    buf.writeOptional(Optional.ofNullable(part.fuel()), (out, fuels) -> out.writeCollection(fuels, (to, item) -> to.writeResourceLocation(item)));
                }
            }
        }

        static TagView read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            Optional<BlockPos> other = buf.readOptional(in -> in.readBlockPos());
            ChestRole role = roleOf(buf.readByte());
            ChestFilter filter = readFilter(buf);
            int priority = buf.readVarInt();
            String name = buf.readUtf(ChestTag.MAX_NAME);
            boolean more = buf.readBoolean();
            Optional<ChestFilter> out = (role == ChestRole.DUMP || role == ChestRole.SUPPLY) && buf.readBoolean() ? Optional.of(readFilter(buf)) : Optional.empty();
            List<ResourceLocation> fuel = role != ChestRole.MACHINE ? List.of() : buf.readList(in -> in.readResourceLocation());
            List<SideTag> parts = new ArrayList<>();
            int count = role != ChestRole.MACHINE ? 0 : buf.readVarInt();
            for (int i = 0; i < count; i++) {
                int id = buf.readVarInt();
                int sides = buf.readByte();
                ChestRole does = roleOf(buf.readByte());
                ChestFilter told = readFilter(buf);
                List<ResourceLocation> burns = buf.readOptional(in -> in.readList(from -> from.readResourceLocation())).orElse(null);
                if (does != null && parts.size() < SideTag.MOST) {
                    parts.add(new SideTag(id, sides, does, told, null, null, burns));
                }
            }
            return new TagView(pos, other, role == null ? ChestRole.STORAGE : role, filter, priority, name, more, fuel, parts, out);
        }
    }

    /**
     * One of the player's chests that has work waiting and nobody doing it, and why.
     *
     * @param item    the item the sentence names, for a reason that names one
     * @param minutes in how many minutes wrights try again, for a reason that tells it, else 0
     */
    public record WaitView(GlobalPos pos, com.wrights.logistics.WaitReason reason, Optional<ResourceLocation> item, int minutes) {
        public WaitView(GlobalPos pos, com.wrights.logistics.WaitReason reason, Optional<ResourceLocation> item) {
            this(pos, reason, item, 0);
        }
    }

    /** The player's own chests that wait, all of them each time. */
    public record Waits(List<WaitView> waits) implements CustomPacketPayload {
        public static final Type<Waits> TYPE = new Type<>(id("storage_waits"));
        public static final StreamCodec<FriendlyByteBuf, Waits> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.waits.size());
                    for (WaitView wait : value.waits) {
                        buf.writeGlobalPos(wait.pos());
                        buf.writeByte(wait.reason().ordinal());
                        buf.writeOptional(wait.item(), (out, item) -> out.writeResourceLocation(item));
                        buf.writeVarInt(wait.minutes());
                    }
                },
                buf -> {
                    int count = buf.readVarInt();
                    List<WaitView> waits = new ArrayList<>(Math.min(count, com.wrights.logistics.StorageWaits.MAX_SENT));
                    for (int i = 0; i < count; i++) {
                        GlobalPos pos = buf.readGlobalPos();
                        com.wrights.logistics.WaitReason reason = com.wrights.logistics.WaitReason.byOrdinal(buf.readByte());
                        Optional<ResourceLocation> item = buf.readOptional(in -> in.readResourceLocation());
                        int minutes = buf.readVarInt();
                        // A reason this version does not know is left out, and so is what is past the most that is sent.
                        if (reason != null && waits.size() < com.wrights.logistics.StorageWaits.MAX_SENT) {
                            waits.add(new WaitView(pos, reason, item, minutes));
                        }
                    }
                    return new Waits(waits);
                });

        public Waits {
            waits = List.copyOf(waits.size() > com.wrights.logistics.StorageWaits.MAX_SENT ? waits.subList(0, com.wrights.logistics.StorageWaits.MAX_SENT) : waits);
        }

        @Override
        public Type<Waits> type() {
            return TYPE;
        }
    }

    /** The player's own tagged chests near them, all of them each time. */
    public record Tags(List<TagView> tags) implements CustomPacketPayload {
        public static final Type<Tags> TYPE = new Type<>(id("storage_tags"));
        public static final StreamCodec<FriendlyByteBuf, Tags> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    int count = Math.min(MAX_TAGS, value.tags.size());
                    buf.writeVarInt(count);
                    List<TagView> sent = value.tags.subList(0, count);
                    int rules = rulesEach(sent.stream().map(TagView::filter).toList());
                    int side = sideRules(sent);
                    for (TagView tag : sent) {
                        TagView.write(buf, tag, rules, side);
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
                    buf.readOptional(StoragePayloads::readId));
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
            Optional<ResourceLocation> proposed, ChestSort sort) implements CustomPacketPayload {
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
                    buf.writeByte(value.sort.ordinal());
                },
                buf -> {
                    int container = buf.readVarInt();
                    GlobalPos pos = buf.readGlobalPos();
                    ChestRole role = roleOf(buf.readByte());
                    return new OpenLabel(container, pos, role == null ? ChestRole.STORAGE : role, buf.readUtf(ChestTag.MAX_NAME), buf.readBoolean(), buf.readByte(),
                            buf.readOptional(StoragePayloads::readId), buf.readOptional(StoragePayloads::readId), ChestSort.byIndex(buf.readByte()));
                });

        public OpenLabel {
            name = name.length() > ChestTag.MAX_NAME ? name.substring(0, ChestTag.MAX_NAME) : name;
        }

        /** The label of a chest that sorts by type. */
        public OpenLabel(int container, GlobalPos pos, ChestRole role, String name, boolean glow, int color, Optional<ResourceLocation> icon, Optional<ResourceLocation> proposed) {
            this(container, pos, role, name, glow, color, icon, proposed, ChestSort.TYPE);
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
                buf -> new LabelSet(buf.readGlobalPos(), buf.readByte(), buf.readVarInt() - 1, buf.readOptional(StoragePayloads::readId)));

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

    /**
     * One change to the rules of a storage chest's picked filter, from the Storage page or the quick menu.
     *
     * @param action what to do; see the constants
     * @param index  the rule's place in the list, for all but {@link #ADD} and {@link #NOT_THIS}
     * @param to     where {@link #MOVE} puts the rule
     * @param rule   the new rule for {@link #ADD}; the item or tag for {@link #NOT_THIS}; the tag for {@link #TO_TAG}
     * @param part   the block's tag it is for, 0 for the one tag of a whole block
     */
    public record RuleEdit(GlobalPos pos, int action, int index, int to, Optional<ChestFilter.Rule> rule, int part) implements CustomPacketPayload {
        /** A new rule at the bottom. */
        public static final int ADD = 0;
        /** A "Not" rule for an item or an item tag at the top. */
        public static final int NOT_THIS = 1;
        public static final int REMOVE = 2;
        /** "Take" becomes "Not" and back. */
        public static final int FLIP = 3;
        public static final int MOVE = 4;
        /** The rule names an item tag instead of its item. */
        public static final int TO_TAG = 5;
        public static final Type<RuleEdit> TYPE = new Type<>(id("storage_rule_edit"));
        public static final StreamCodec<FriendlyByteBuf, RuleEdit> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeByte(value.action);
                    buf.writeVarInt(value.index);
                    buf.writeVarInt(value.to);
                    buf.writeOptional(value.rule, StoragePayloads::writeRule);
                    buf.writeVarInt(value.part);
                },
                buf -> new RuleEdit(buf.readGlobalPos(), buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readOptional(StoragePayloads::readRule), buf.readVarInt()));

        public RuleEdit(GlobalPos pos, int action, int index, int to, Optional<ChestFilter.Rule> rule) {
            this(pos, action, index, to, rule, 0);
        }

        /** The same change to one of the block's tags. */
        public RuleEdit on(int tag) {
            return new RuleEdit(pos, action, index, to, rule, tag);
        }

        public static RuleEdit add(GlobalPos pos, ChestFilter.Rule rule) {
            return new RuleEdit(pos, ADD, 0, 0, Optional.of(rule));
        }

        public static RuleEdit notThis(GlobalPos pos, ResourceLocation item) {
            return new RuleEdit(pos, NOT_THIS, 0, 0, Optional.of(ChestFilter.Rule.not(item)));
        }

        public static RuleEdit notTag(GlobalPos pos, ResourceLocation tag) {
            return new RuleEdit(pos, NOT_THIS, 0, 0, Optional.of(ChestFilter.Rule.notTag(tag)));
        }

        public static RuleEdit remove(GlobalPos pos, int index) {
            return new RuleEdit(pos, REMOVE, index, 0, Optional.empty());
        }

        public static RuleEdit flip(GlobalPos pos, int index) {
            return new RuleEdit(pos, FLIP, index, 0, Optional.empty());
        }

        public static RuleEdit move(GlobalPos pos, int from, int to) {
            return new RuleEdit(pos, MOVE, from, to, Optional.empty());
        }

        public static RuleEdit toTag(GlobalPos pos, int index, ResourceLocation tag) {
            return new RuleEdit(pos, TO_TAG, index, 0, Optional.of(ChestFilter.Rule.takeTag(tag)));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One change to what a machine is given as fuel.
     *
     * @param action what to do; see the constants
     * @param item   the fuel to add or to take away; none for {@link #USUAL}
     * @param part   the block's tag it is for, 0 for the one tag of a whole block
     */
    public record FuelEdit(GlobalPos pos, int action, Optional<ResourceLocation> item, int part) implements CustomPacketPayload {
        public static final int ADD = 0;
        public static final int REMOVE = 1;
        /** Back to the fuels a machine has before the player marks any. */
        public static final int USUAL = 2;
        public static final Type<FuelEdit> TYPE = new Type<>(id("storage_fuel_edit"));
        public static final StreamCodec<FriendlyByteBuf, FuelEdit> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeByte(value.action);
                    buf.writeOptional(value.item, (out, item) -> out.writeResourceLocation(item));
                    buf.writeVarInt(value.part);
                },
                buf -> new FuelEdit(buf.readGlobalPos(), buf.readByte(), buf.readOptional(in -> in.readResourceLocation()), buf.readVarInt()));

        public FuelEdit(GlobalPos pos, int action, Optional<ResourceLocation> item) {
            this(pos, action, item, 0);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** From the bar over an open chest: sort the chest now, or change the way it sorts. */
    public record SortAsk(GlobalPos pos, boolean change) implements CustomPacketPayload {
        public static final Type<SortAsk> TYPE = new Type<>(id("storage_sort"));
        public static final StreamCodec<FriendlyByteBuf, SortAsk> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeBoolean(value.change);
                },
                buf -> new SortAsk(buf.readGlobalPos(), buf.readBoolean()));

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
     * @param held     what waits at a port itself: a wright carried it and no chest took it
     * @param heldPort the port it waits at: the one shown, or when nothing waits there another of the player's
     * @param heldMore how many more of the player's ports something waits at
     * @param sharing  how many other ports the port shown shares its chests with
     */
    public record PageView(Optional<GlobalPos> port, boolean personal, List<GlobalPos> nets, List<StorageBoard.Row> rows, int carrying, int wrights,
            List<StorageBoard.Total> totals, int page, int pages, List<StorageBoard.Stuck> noRoom, Optional<StorageBoard.Digital> digital,
            List<StorageBoard.Stuck> held, Optional<GlobalPos> heldPort, int heldMore, int sharing) implements CustomPacketPayload {
        public static final Type<PageView> TYPE = new Type<>(id("storage_page_view"));
        public static final StreamCodec<FriendlyByteBuf, PageView> STREAM_CODEC = StreamCodec.of(PageView::write, PageView::read);

        public PageView {
            nets = List.copyOf(nets.subList(0, Math.min(StorageBoard.MAX_NETS, nets.size())));
            rows = List.copyOf(rows.subList(0, Math.min(StorageBoard.MAX_ROWS, rows.size())));
            totals = List.copyOf(totals.subList(0, Math.min(StorageBoard.TOTALS_PER_PAGE, totals.size())));
            noRoom = List.copyOf(noRoom.subList(0, Math.min(StorageBoard.MAX_NO_ROOM, noRoom.size())));
            held = List.copyOf(held.subList(0, Math.min(StorageBoard.MAX_NO_ROOM, held.size())));
        }

        /** What waits is at the port shown, and at no other. */
        public PageView(Optional<GlobalPos> port, boolean personal, List<GlobalPos> nets, List<StorageBoard.Row> rows, int carrying, int wrights,
                List<StorageBoard.Total> totals, int page, int pages, List<StorageBoard.Stuck> noRoom, Optional<StorageBoard.Digital> digital,
                List<StorageBoard.Stuck> held) {
            this(port, personal, nets, rows, carrying, wrights, totals, page, pages, noRoom, digital, held, held.isEmpty() ? Optional.empty() : port, 0, 0);
        }

        /** A net with nothing waiting at its port. */
        public PageView(Optional<GlobalPos> port, boolean personal, List<GlobalPos> nets, List<StorageBoard.Row> rows, int carrying, int wrights,
                List<StorageBoard.Total> totals, int page, int pages, List<StorageBoard.Stuck> noRoom, Optional<StorageBoard.Digital> digital) {
            this(port, personal, nets, rows, carrying, wrights, totals, page, pages, noRoom, digital, List.of());
        }

        /** A net without a digital storage network. */
        public PageView(Optional<GlobalPos> port, boolean personal, List<GlobalPos> nets, List<StorageBoard.Row> rows, int carrying, int wrights,
                List<StorageBoard.Total> totals, int page, int pages, List<StorageBoard.Stuck> noRoom) {
            this(port, personal, nets, rows, carrying, wrights, totals, page, pages, noRoom, Optional.empty());
        }

        private static void write(FriendlyByteBuf buf, PageView value) {
            buf.writeOptional(value.port, (out, at) -> out.writeGlobalPos(at));
            buf.writeBoolean(value.personal);
            buf.writeVarInt(value.nets.size());
            value.nets.forEach(buf::writeGlobalPos);
            buf.writeVarInt(value.rows.size());
            int rules = rulesEach(value.rows.stream().map(StorageBoard.Row::filter).toList());
            for (StorageBoard.Row row : value.rows) {
                buf.writeGlobalPos(row.pos());
                buf.writeByte(row.role().ordinal());
                writeFilter(buf, row.filter(), rules);
                buf.writeVarInt(row.priority());
                buf.writeUtf(row.name(), ChestTag.MAX_NAME);
                buf.writeResourceLocation(row.block());
                buf.writeVarInt(row.used());
                buf.writeVarInt(row.slots());
                buf.writeByte((row.reachable() ? 1 : 0) | (row.digital() ? 2 : 0) | (row.stopped() ? 4 : 0) | (row.machine() ? 8 : 0));
                buf.writeByte(row.color());
                buf.writeOptional(Optional.ofNullable(row.icon()), (out, item) -> out.writeResourceLocation(item));
                buf.writeCollection(row.roles(), (out, does) -> out.writeByte(does.ordinal()));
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
            buf.writeOptional(value.digital, (out, digital) -> {
                out.writeGlobalPos(digital.pos());
                out.writeResourceLocation(digital.block());
                out.writeBoolean(digital.on());
                out.writeVarInt(digital.priority());
                out.writeBoolean(digital.reachable());
                out.writeBoolean(digital.ticked());
            });
            buf.writeOptional(value.heldPort, (out, at) -> out.writeGlobalPos(at));
            buf.writeVarInt(value.heldMore);
            buf.writeVarInt(value.sharing);
            buf.writeVarInt(value.held.size());
            for (StorageBoard.Stuck stuck : value.held) {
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
                ChestFilter filter = readFilter(buf);
                int priority = buf.readVarInt();
                String name = buf.readUtf(ChestTag.MAX_NAME);
                ResourceLocation block = readId(buf);
                int used = buf.readVarInt();
                int slots = buf.readVarInt();
                int flags = buf.readByte();
                rows.add(new StorageBoard.Row(pos, role == null ? ChestRole.STORAGE : role, filter, priority, name, block, used, slots, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0,
                        buf.readByte(), buf.readOptional(StoragePayloads::readId).orElse(null), (flags & 8) != 0,
                        buf.readList(in -> roleOf(in.readByte())).stream().filter(java.util.Objects::nonNull).limit(SideTag.MOST).toList()));
            }
            int carrying = buf.readVarInt();
            int wrights = buf.readVarInt();
            count = Math.min(StorageBoard.TOTALS_PER_PAGE, buf.readVarInt());
            List<StorageBoard.Total> totals = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                totals.add(new StorageBoard.Total(readId(buf), buf.readVarLong()));
            }
            int page = buf.readVarInt();
            int pages = Math.clamp(buf.readVarInt(), 1, StorageBoard.MAX_PAGES);
            count = Math.min(StorageBoard.MAX_NO_ROOM, buf.readVarInt());
            List<StorageBoard.Stuck> noRoom = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                noRoom.add(new StorageBoard.Stuck(readId(buf), buf.readVarLong()));
            }
            Optional<StorageBoard.Digital> digital = buf.readOptional(in -> new StorageBoard.Digital(in.readGlobalPos(), in.readResourceLocation(),
                    in.readBoolean(), in.readVarInt(), in.readBoolean(), in.readBoolean()));
            Optional<GlobalPos> heldPort = buf.readOptional(in -> in.readGlobalPos());
            int heldMore = buf.readVarInt();
            int sharing = buf.readVarInt();
            count = Math.min(StorageBoard.MAX_NO_ROOM, buf.readVarInt());
            List<StorageBoard.Stuck> held = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                held.add(new StorageBoard.Stuck(readId(buf), buf.readVarLong()));
            }
            return new PageView(port, personal, nets, rows, carrying, wrights, totals, page, pages, noRoom, digital, held, heldPort, heldMore, sharing);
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
     * @param action {@link #PRIORITY} with the new priority, {@link #REMOVE}, {@link #MODE} with what a storage chest takes, or {@link #ROLE} with the new role
     */
    public record PageSet(GlobalPos pos, int action, int value) implements CustomPacketPayload {
        public static final int PRIORITY = 0;
        public static final int REMOVE = 1;
        public static final int MODE = 2;
        public static final int ROLE = 3;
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

        public static PageSet role(GlobalPos pos, ChestRole role) {
            return new PageSet(pos, ROLE, role.ordinal());
        }

        /** The new role, for {@link #ROLE}, or null when there is none like it. */
        @javax.annotation.Nullable
        public ChestRole role() {
            return roleOf(value);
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

    /**
     * One change to how the player's wrights use their digital storage network. It is one switch for all their ports.
     *
     * @param port   the placed port whose net is shown, or null for the personal net
     * @param action {@link #SWITCH} with 1 for on and 0 for off, or {@link #PRIORITY} with the new priority
     */
    public record PageDigital(@javax.annotation.Nullable GlobalPos port, int action, int value) implements CustomPacketPayload {
        public static final int SWITCH = 0;
        public static final int PRIORITY = 1;
        public static final Type<PageDigital> TYPE = new Type<>(id("storage_page_digital"));
        public static final StreamCodec<FriendlyByteBuf, PageDigital> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeOptional(Optional.ofNullable(value.port), (out, at) -> out.writeGlobalPos(at));
                    buf.writeByte(value.action);
                    buf.writeVarInt(value.value);
                },
                buf -> new PageDigital(buf.readOptional(in -> in.readGlobalPos()).orElse(null), buf.readByte(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Asks how many chests the player has and how many things are wrong with them. */
    public record CountAsk() implements CustomPacketPayload {
        public static final Type<CountAsk> TYPE = new Type<>(id("storage_count_ask"));
        public static final StreamCodec<FriendlyByteBuf, CountAsk> STREAM_CODEC = StreamCodec.unit(new CountAsk());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record CountView(StorageBoard.Counts counts) implements CustomPacketPayload {
        public static final Type<CountView> TYPE = new Type<>(id("storage_counts"));
        public static final StreamCodec<FriendlyByteBuf, CountView> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.counts.nets());
                    buf.writeVarInt(value.counts.problems());
                    buf.writeBoolean(value.counts.digitalOut());
                    buf.writeCollection(value.counts.roles(), FriendlyByteBuf::writeVarInt);
                },
                buf -> new CountView(new StorageBoard.Counts(buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readList(FriendlyByteBuf::readVarInt))));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Asks for what the player's own digital storage network holds, one page of kinds at a time. The first page reads the
     * network, once; the others come out of what was read then.
     */
    public record DigitalAsk(int page) implements CustomPacketPayload {
        public static final Type<DigitalAsk> TYPE = new Type<>(id("storage_digital_ask"));
        public static final StreamCodec<FriendlyByteBuf, DigitalAsk> STREAM_CODEC = StreamCodec.of((buf, value) -> buf.writeVarInt(value.page),
                buf -> new DigitalAsk(Math.max(0, buf.readVarInt())));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * One page of what the player's digital storage network holds.
     *
     * @param stamp which reading of the network it is from. Pages of two readings do not go together
     */
    public record DigitalView(int stamp, com.wrights.logistics.DigitalItems.State state, int page, int pages, List<StorageBoard.Total> totals) implements CustomPacketPayload {
        public static final Type<DigitalView> TYPE = new Type<>(id("storage_digital_view"));
        public static final StreamCodec<FriendlyByteBuf, DigitalView> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.stamp);
                    buf.writeEnum(value.state);
                    buf.writeVarInt(value.page);
                    buf.writeVarInt(value.pages);
                    buf.writeVarInt(value.totals.size());
                    for (StorageBoard.Total total : value.totals) {
                        buf.writeResourceLocation(total.item());
                        buf.writeVarLong(total.count());
                    }
                },
                buf -> {
                    int stamp = buf.readVarInt();
                    com.wrights.logistics.DigitalItems.State state = buf.readEnum(com.wrights.logistics.DigitalItems.State.class);
                    int page = buf.readVarInt();
                    int pages = buf.readVarInt();
                    int count = Math.min(StorageBoard.TOTALS_PER_PAGE, buf.readVarInt());
                    List<StorageBoard.Total> totals = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        totals.add(new StorageBoard.Total(readId(buf), buf.readVarLong()));
                    }
                    return new DigitalView(stamp, state, page, pages, totals);
                });

        public DigitalView {
            totals = List.copyOf(totals.subList(0, Math.min(StorageBoard.TOTALS_PER_PAGE, totals.size())));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Asks for what waits at one of the player's placed ports, into their inventory as far as it has room. */
    public record PageHeld(GlobalPos port) implements CustomPacketPayload {
        public static final Type<PageHeld> TYPE = new Type<>(id("storage_page_held"));
        public static final StreamCodec<FriendlyByteBuf, PageHeld> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> buf.writeGlobalPos(value.port),
                buf -> new PageHeld(buf.readGlobalPos()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Puts an item on the list of a storage chest that takes picked items, or takes it off when it is there.
     *
     * @param part the block's tag it is for, 0 for the one tag of a whole block
     */
    public record PageToggle(GlobalPos pos, ResourceLocation item, int part) implements CustomPacketPayload {
        public static final Type<PageToggle> TYPE = new Type<>(id("storage_page_toggle"));
        public static final StreamCodec<FriendlyByteBuf, PageToggle> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeGlobalPos(value.pos);
                    buf.writeResourceLocation(value.item);
                    buf.writeVarInt(value.part);
                },
                buf -> new PageToggle(buf.readGlobalPos(), readId(buf), buf.readVarInt()));

        public PageToggle(GlobalPos pos, ResourceLocation item) {
            this(pos, item, 0);
        }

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
                buf -> new PageWant(buf.readGlobalPos(), readId(buf), buf.readVarInt()));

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
            names.add(readId(buf));
        }
        return names;
    }

    /**
     * An item or tag id of at most {@link #MAX_ID} signs. A longer one, or one that is no id, fails the whole message,
     * as the game does with any message it cannot read.
     */
    static ResourceLocation readId(FriendlyByteBuf buf) {
        return ResourceLocation.parse(buf.readUtf(MAX_ID));
    }

    static void writeRule(FriendlyByteBuf buf, ChestFilter.Rule rule) {
        buf.writeByte((rule.take() ? 1 : 0) | (rule.tag() ? 2 : 0));
        buf.writeResourceLocation(rule.id());
    }

    static ChestFilter.Rule readRule(FriendlyByteBuf buf) {
        int bits = buf.readByte();
        return new ChestFilter.Rule((bits & 1) != 0, (bits & 2) != 0, readId(buf));
    }

    static void writeFilter(FriendlyByteBuf buf, ChestFilter filter) {
        writeFilter(buf, filter, MAX_WIRE_RULES);
    }

    /** How many rules each filter of a list may send, so that all of them together stay under {@link #MAX_WIRE_RULES_IN_ALL}. */
    static int rulesEach(java.util.Collection<ChestFilter> filters) {
        long all = 0L;
        for (ChestFilter filter : filters) {
            all += Math.min(MAX_WIRE_RULES, filter.rules().size());
        }
        return all <= MAX_WIRE_RULES_IN_ALL ? MAX_WIRE_RULES : Math.max(ChestFilter.MAX_RULES, MAX_WIRE_RULES_IN_ALL / Math.max(1, filters.size()));
    }

    /**
     * As {@link #rulesEach}, for the tags for blocks' sides, of which there can be many more than chests: the rules, or the
     * request lines, that each of them may send.
     */
    static int sideRules(java.util.Collection<TagView> tags) {
        long all = 0L;
        int filters = 0;
        for (TagView tag : tags) {
            for (ChestFilter filter : tag.sided() ? tag.parts().stream().map(SideTag::filter).toList() : tag.out().stream().toList()) {
                all += Math.max(Math.min(MAX_WIRE_RULES, filter.rules().size()), Math.min(MAX_NAMES, filter.wanted().size())) + Math.min(MAX_WIRE_RULES, filter.amounts().size());
                filters++;
            }
        }
        return all <= MAX_WIRE_RULES_IN_ALL ? MAX_WIRE_RULES : Math.max(1, MAX_WIRE_RULES_IN_ALL / filters);
    }

    /** @param most the rules sent at most, from the top; the screen is shown that many, and the server keeps them all */
    static void writeFilter(FriendlyByteBuf buf, ChestFilter filter, int most) {
        writeFilter(buf, filter, most, MAX_NAMES);
    }

    private static void writeFilter(FriendlyByteBuf buf, ChestFilter filter, int most, int mostLines) {
        buf.writeByte(filter.mode().ordinal());
        // A picked filter is its rules; the items and tags it takes by name follow from them.
        int sent = Math.min(Math.min(most, MAX_WIRE_RULES), filter.rules().size());
        buf.writeVarInt(sent);
        for (int i = 0; i < sent; i++) {
            writeRule(buf, filter.rules().get(i));
        }
        writeNames(buf, filter.ruled() ? List.of() : filter.items());
        writeNames(buf, List.of());
        int lines = Math.min(Math.min(mostLines, MAX_NAMES), filter.wanted().size());
        buf.writeVarInt(lines);
        int written = 0;
        for (Map.Entry<ResourceLocation, Integer> line : filter.wanted().entrySet()) {
            if (written++ == lines) {
                break;
            }
            buf.writeResourceLocation(line.getKey());
            buf.writeVarInt(line.getValue());
        }
        List<Map.Entry<ChestFilter.Rule, Integer>> amounts = filter.amounts().entrySet().stream().limit(Math.min(most, MAX_WIRE_RULES)).toList();
        buf.writeVarInt(amounts.size());
        for (Map.Entry<ChestFilter.Rule, Integer> amount : amounts) {
            writeRule(buf, amount.getKey());
            buf.writeVarInt(amount.getValue());
        }
        ChestFilter.Taking taking = filter.taking();
        buf.writeBoolean(!taking.equals(ChestFilter.Taking.NONE));
        if (!taking.equals(ChestFilter.Taking.NONE)) {
            buf.writeByte(taking.all() == null ? 0 : taking.all() ? 2 : 1);
            buf.writeVarInt(taking.least());
            buf.writeVarInt(taking.leave());
            // Only for rules that are sent, by their place, which is a few bytes for each.
            List<int[]> waits = new ArrayList<>();
            for (int i = 0; i < sent && !taking.waits().isEmpty(); i++) {
                ChestFilter.Rule rule = filter.rules().get(i);
                Integer wait = rule.take() ? taking.waits().get(rule) : null;
                if (wait != null) {
                    waits.add(new int[] {i, wait});
                }
            }
            buf.writeVarInt(waits.size());
            waits.forEach(wait -> buf.writeVarInt(wait[0]).writeVarInt(wait[1]));
        }
    }

    static ChestFilter readFilter(FriendlyByteBuf buf) {
        ChestFilter.Mode mode = modeOf(buf.readByte());
        // As many as were written: reading fewer would leave the rest in the way of what follows.
        int count = Math.min(MAX_WIRE_RULES, buf.readVarInt());
        List<ChestFilter.Rule> rules = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rules.add(readRule(buf));
        }
        List<ResourceLocation> items = readNames(buf);
        List<ResourceLocation> tags = readNames(buf);
        int lines = Math.min(MAX_NAMES, buf.readVarInt());
        Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
        for (int i = 0; i < lines; i++) {
            wanted.put(readId(buf), buf.readVarInt());
        }
        Map<ChestFilter.Rule, Integer> amounts = new LinkedHashMap<>();
        int numbers = Math.min(MAX_WIRE_RULES, buf.readVarInt());
        for (int i = 0; i < numbers; i++) {
            amounts.put(readRule(buf), buf.readVarInt());
        }
        ChestFilter filter = !wanted.isEmpty() ? ChestFilter.request(wanted) : switch (mode) {
            case ANY -> ChestFilter.any();
            case REMEMBER -> ChestFilter.remember(items);
            // A request chest with no lines yet is a pick of nothing, and stays one.
            case PICK -> ChestFilter.rules(rules);
        };
        for (Map.Entry<ChestFilter.Rule, Integer> amount : amounts.entrySet()) {
            filter = filter.withAmount(amount.getKey().tag(), amount.getKey().id(), amount.getValue());
        }
        if (buf.readBoolean()) {
            int all = buf.readByte();
            int wait = buf.readVarInt();
            int leave = buf.readVarInt();
            Map<ChestFilter.Rule, Integer> waits = new LinkedHashMap<>();
            int own = Math.min(MAX_WIRE_RULES, buf.readVarInt());
            for (int i = 0; i < own; i++) {
                int index = buf.readVarInt();
                int least = buf.readVarInt();
                if (index >= 0 && index < rules.size()) {
                    waits.put(rules.get(index), least);
                }
            }
            filter = filter.withTaking(new ChestFilter.Taking(all == 0 ? null : all == 2, wait, leave, waits));
        }
        return filter;
    }
}
