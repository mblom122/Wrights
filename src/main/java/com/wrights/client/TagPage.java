package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.FilterRules;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.SideClicks;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.TagChoices;
import com.wrights.network.StoragePayloads;
import com.wrights.network.StoragePayloads.FuelEdit;
import com.wrights.network.StoragePayloads.RuleEdit;
import com.wrights.network.StoragePayloads.SetAmount;
import com.wrights.network.StoragePayloads.SideEdit;

/**
 * The settings of a tagged block. To the left the block itself, folded out, with its tags under it: a click on a side gives
 * it to the tag that is shown. To the right what that tag is for in one sentence, the items it is about and how many it keeps
 * of each. Items are named by dragging or clicking them in the player's inventory, from JEI, or from a list to search in;
 * none is used up. Every change is asked of the server, and the page shows what it answers.
 */
final class TagPage implements MenuPage {
    private static final int LEFT = 24;
    private static final int LEFT_W = 150;
    private static final int CELL = 33;
    private static final Area TAGS = new Area(LEFT, 48, LEFT_W - 6, 50);
    private static final int BLOCK_Y = 121;
    private static final int TAG_ROW = 17;
    private static final int X = 184;
    private static final int W = 272;
    private static final int SLOT = 20;
    private static final int COLUMNS = 13;
    private static final int GRID_Y = 92;
    private static final int BAG_X = X;
    private static final int BAG_Y = 193;
    private static final int BAG_CELL = 15;
    private static final int MOST_KEPT = 27 * 64;

    /** What the page needs from the game. A test gives it its own. */
    interface Desk {
        GlobalPos at();

        /** The tag of the block as the server last sent it, or null. */
        @Nullable
        StoragePayloads.TagView tag();

        SidePicture.Block block();

        Component name();

        /** The role built into the block, or null. */
        @Nullable
        ChestRole own();

        /** A machine wrights know. */
        boolean machine();

        /** Whether anything goes in or out at that side. */
        boolean open(Direction side);

        /** Whether the block lets this in at that side, as far as wrights can tell. */
        default boolean lets(Direction side, ResourceLocation item) {
            return true;
        }

        /** Why this type of rule cannot be chosen yet, or null. */
        @Nullable
        default Component locked(ChestRole role) {
            return null;
        }

        /** The player's inventory: the hotbar first, then the rest. */
        List<ItemStack> carried();

        void send(CustomPacketPayload payload);
    }

    /**
     * One item or item tag that a tag names.
     *
     * @param count  how many of it, or 0 for no number
     * @param index  its place among the rules, or -1 when it is no rule
     */
    private record Named(boolean fuel, Rule rule, int count, int index) {
        boolean same(@Nullable Named other) {
            return other != null && fuel == other.fuel && rule.sameThing(other.rule);
        }
    }

    private final Desk desk;
    private final StoragePage.World world;
    /** The number of the tag that is shown. 0 for the one tag of a whole block. */
    private int shown;
    /** The side a new rule is for, once the player has clicked one. */
    @Nullable
    private Direction face;
    /** The types are shown to choose what a new rule does. */
    private boolean adding;
    /** The types are shown to choose another one for the rule that is shown. */
    private boolean changing;
    /** The tags there were when a new one was asked for: the one that comes is shown at once. */
    @Nullable
    private Set<Integer> before;
    /** What is clicked goes to the fuels of a machine. */
    private boolean fuels;
    @Nullable
    private Named picked;
    /** The item tags of the picked item are shown to choose from. */
    private boolean kinds;
    /** The item under the mouse, on its way from the inventory to the slots. */
    @Nullable
    private ItemStack held;
    @Nullable
    private Area heldFrom;
    private boolean sure;
    private int scroll;
    private int tagScroll;
    /** The sides that let a thing in, found once for each: the page is listed anew all the time. */
    private final Map<Rule, Integer> taking = new java.util.HashMap<>();
    @Nullable
    private MenuFrame frame;

    TagPage(Desk desk, StoragePage.World world, int shown) {
        this.desk = desk;
        this.world = world;
        this.shown = shown;
    }

    /** The settings of the block at {@code pos}, as a window of their own. */
    static Screen screen(BlockPos pos) {
        Minecraft game = Minecraft.getInstance();
        StorageSides.Aim aim = game.level == null || StorageTool.fixedRole(game.level, pos) != null ? null : StorageSides.aim(game, pos);
        // The tag of the picked role on the side looked at, else the one that is there.
        TagPage page = new TagPage(live(pos.immutable()), StoragePage.live(), aim == null ? 0 : aim.attack(StorageTool.pick().role()).tag());
        return new MenuFrame(page, page);
    }

    private static Desk live(BlockPos pos) {
        Minecraft game = Minecraft.getInstance();
        return new Desk() {
            @Override
            public GlobalPos at() {
                return GlobalPos.of(game.level.dimension(), pos);
            }

            @Override
            public StoragePayloads.TagView tag() {
                return StorageTool.tagAt(pos);
            }

            @Override
            public SidePicture.Block block() {
                SidePicture.Block block = SidePicture.of(game.level, pos);
                return own() == null ? block : new SidePicture.Block(block.state(), block.front(), false);
            }

            @Override
            public Component name() {
                return game.level.getBlockState(pos).getBlock().getName();
            }

            @Override
            public ChestRole own() {
                return StorageTool.fixedRole(game.level, pos);
            }

            @Override
            public boolean machine() {
                return StorageTool.machine(game.level, pos);
            }

            @Override
            public boolean open(Direction side) {
                return MachineAccess.open(game.level, pos, side);
            }

            @Override
            public boolean lets(Direction side, ResourceLocation item) {
                return MachineAccess.lets(game.level, pos, side, new ItemStack(BuiltInRegistries.ITEM.get(item)));
            }

            @Override
            public Component locked(ChestRole role) {
                return role != ChestRole.MACHINE || BuildModes.known(com.wrights.logistics.StorageEdits.MACHINES) ? null
                        : com.wrights.research.Research.needs(com.wrights.logistics.StorageEdits.MACHINES);
            }

            @Override
            public List<ItemStack> carried() {
                return game.player == null ? List.of() : game.player.getInventory().items;
            }

            @Override
            public void send(CustomPacketPayload payload) {
                PacketDistributor.sendToServer(payload);
            }
        };
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("menu.wrights.tag_" + key, values);
    }

    @Override
    public Component title() {
        return desk.name();
    }

    @Override
    public Component corner() {
        BlockPos at = desk.at().pos();
        return Component.literal(at.getX() + ", " + at.getY() + ", " + at.getZ());
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
    }

    /** JEI needs room beside the window to drag from. */
    @Override
    public boolean besideJei() {
        return true;
    }

    // ------------------------------------------------------------------ the tag that is shown

    /** The tag shown, of the whole block or of some of its sides. */
    @Nullable
    private SideTag now() {
        StoragePayloads.TagView whole = desk.tag();
        if (whole == null) {
            return null;
        }
        if (before != null && whole.tags().size() > before.size()) {
            whole.tags().stream().filter(tag -> !before.contains(tag.id())).findFirst().ifPresent(tag -> shown = tag.id());
            before = null;
        }
        SideTag now = whole.tags().stream().filter(tag -> tag.id() == shown).findFirst().orElse(whole.tags().getFirst());
        shown = now.id();
        return now;
    }

    /** Whether the tag names items at all. A whole Dump or Supply chest is emptied of everything. */
    private static boolean names(SideTag tag) {
        return switch (tag.role()) {
            case REQUEST, MACHINE -> true;
            case STORAGE -> tag.filter().mode() == ChestFilter.Mode.PICK;
            case DUMP, SUPPLY -> tag.id() != 0;
        };
    }

    private static boolean counts(SideTag tag) {
        return tag.role() != ChestRole.STORAGE;
    }

    /** What the tag names, in its order. */
    private static List<Named> named(SideTag tag, boolean fuel) {
        List<Named> all = new ArrayList<>();
        ChestFilter filter = tag.filter();
        if (fuel) {
            List<ResourceLocation> burnt = tag.role() != ChestRole.MACHINE ? List.of() : tag.fuel() == null ? ChestTag.DEFAULT_FUEL : tag.fuel();
            burnt.forEach(item -> all.add(new Named(true, Rule.take(item), filter.amount(false, item), -1)));
        } else if (tag.role() == ChestRole.REQUEST) {
            filter.wanted().forEach((item, count) -> all.add(new Named(false, Rule.take(item), count, -1)));
            filter.amounts().forEach((thing, count) -> all.add(new Named(false, thing, count, -1)));
        } else {
            for (int i = 0; i < filter.rules().size(); i++) {
                Rule rule = filter.rules().get(i);
                all.add(new Named(false, rule, rule.take() ? filter.amount(rule.tag(), rule.id()) : 0, i));
            }
        }
        return all;
    }

    private String called(Rule rule) {
        return rule.tag() ? world.say("menu.wrights.rule_all", world.tagName(rule.id())) : world.itemName(rule.id());
    }

    // ------------------------------------------------------------------ changes

    private void add(SideTag tag, boolean fuel, Rule rule) {
        Named old = named(tag, fuel).stream().filter(one -> one.rule().sameThing(rule)).findFirst().orElse(null);
        picked = old != null ? old : new Named(fuel, rule, 0, -1);
        kinds = false;
        if (old != null) {
            return;
        }
        if (fuel) {
            desk.send(new FuelEdit(desk.at(), FuelEdit.ADD, Optional.of(rule.id()), tag.id()));
        } else if (tag.role() == ChestRole.REQUEST) {
            count(tag, picked, rule.tag() ? 64 : stack(rule.id()));
        } else {
            desk.send(RuleEdit.add(desk.at(), rule).on(tag.id()));
        }
    }

    private static int stack(ResourceLocation item) {
        return BuiltInRegistries.ITEM.get(item).getDefaultMaxStackSize();
    }

    private void drop(SideTag tag, Named one) {
        if (one.same(picked)) {
            picked = null;
            kinds = false;
        }
        if (one.fuel()) {
            desk.send(new FuelEdit(desk.at(), FuelEdit.REMOVE, Optional.of(one.rule().id()), tag.id()));
        } else if (tag.role() == ChestRole.REQUEST) {
            count(tag, one, 0);
        } else {
            desk.send(RuleEdit.remove(desk.at(), one.index()).on(tag.id()));
        }
    }

    private void count(SideTag tag, Named one, int count) {
        desk.send(new SetAmount(desk.at(), tag.id(), one.rule().tag(), one.rule().id(), count));
    }

    /** The item gives its place to one of its item tags. */
    private void widen(SideTag tag, Named one, ResourceLocation to) {
        kinds = false;
        picked = new Named(false, Rule.takeTag(to), one.count(), -1);
        if (tag.role() == ChestRole.REQUEST) {
            desk.send(new SetAmount(desk.at(), tag.id(), true, to, Math.max(1, one.count())));
            count(tag, one, 0);
        } else {
            desk.send(RuleEdit.toTag(desk.at(), one.index(), to).on(tag.id()));
        }
    }

    /** What can be named in this list, or why not, or null. */
    @Nullable
    private static Component full(SideTag tag, boolean fuel) {
        int most = fuel ? ChestTag.MAX_FUELS : ChestFilter.MAX_RULES;
        return named(tag, fuel).size() >= most ? text("full", most) : null;
    }

    private void put(@Nullable SideTag tag, boolean fuel, @Nullable ItemStack stack) {
        if (tag == null || stack == null || stack.isEmpty() || !names(tag) || full(tag, fuel) != null) {
            return;
        }
        fuels = fuel;
        add(tag, fuel, Rule.take(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    // ------------------------------------------------------------------ in words

    /** "the top side", "the top, left sides", "it". */
    private Component where(SideTag tag) {
        return tag.everySide() ? text("where_all") : text(Integer.bitCount(tag.sides()) == 1 ? "where_one" : "where_many", desk.block().names(tag.sides()));
    }

    private String list(List<String> names) {
        String all = String.join(", ", names.subList(0, Math.min(3, names.size())));
        return names.size() > 3 ? world.say("menu.wrights.rule_more", all, names.size() - 3) : all;
    }

    /** What the tag does, in one plain sentence: "Keeps 32 Coal in the top side." */
    Component says(SideTag tag) {
        List<Named> named = named(tag, false);
        Component where = where(tag);
        if (tag.role() == ChestRole.STORAGE) {
            return switch (tag.filter().mode()) {
                case ANY -> text("says_any");
                case REMEMBER -> tag.filter().items().isEmpty() ? text("says_remember") : text("says_remembers", list(tag.filter().items().stream().map(world::itemName).toList()));
                case PICK -> StoragePage.plain(tag.filter(), world);
            };
        }
        if (tag.role() == ChestRole.REQUEST) {
            return named.isEmpty() ? text("says_request_none", where) : text("says_request", list(named.stream().map(one -> world.say("menu.wrights.tag_so_many", one.count(), called(one.rule()))).toList()), where);
        }
        if (tag.role() == ChestRole.MACHINE) {
            MutableComponent all = Component.empty();
            List<String> takes = named.stream().filter(one -> one.rule().take()).map(one -> one.count() > 0 ? world.say("menu.wrights.tag_so_many", one.count(), called(one.rule())) : called(one.rule())).toList();
            all.append(takes.isEmpty() ? text("says_machine_none") : text("says_machine", list(takes)));
            List<String> burnt = named(tag, true).stream().map(one -> one.count() > 0 ? world.say("menu.wrights.tag_so_many", one.count(), called(one.rule())) : called(one.rule())).toList();
            if ((tag.sides() & SideTag.AROUND) != 0) {
                all.append(" ").append(burnt.isEmpty() ? text("says_fuel_none") : text("says_fuel", list(burnt)));
            }
            if (tag.on(Direction.DOWN)) {
                all.append(" ").append(text("says_machine_out"));
            }
            return all;
        }
        List<String> takes = named.stream().filter(one -> one.rule().take()).map(one -> one.count() > 0 ? world.say("menu.wrights.tag_leaves", called(one.rule()), one.count()) : called(one.rule())).toList();
        List<String> nots = named.stream().filter(one -> !one.rule().take()).map(one -> called(one.rule())).toList();
        String role = tag.role() == ChestRole.DUMP ? "says_dump" : "says_supply";
        String what = takes.isEmpty() && nots.isEmpty() ? world.say("menu.wrights.tag_everything") : takes.isEmpty() ? world.say("menu.wrights.tag_all_but", list(nots))
                : nots.isEmpty() ? list(takes) : world.say("menu.wrights.tag_but_not", list(takes), list(nots));
        return text(role, what, where);
    }

    /** That something the rule puts in cannot go in at any of its sides, and which sides take it. Null when all is well. */
    @Nullable
    Component wrong(SideTag tag) {
        if (tag.role() != ChestRole.REQUEST || !desk.block().sided()) {
            return null;
        }
        for (Named one : named(tag, false)) {
            int takes = takes(one.rule());
            if ((takes & tag.sides()) == 0) {
                return takes == 0 ? text("wrong_block", called(one.rule())) : text("wrong_side", called(one.rule()), desk.block().names(takes));
            }
        }
        return null;
    }

    /** The sides that let this in, or for a group something in it. */
    private int takes(Rule rule) {
        Integer known = taking.get(rule);
        if (known != null) {
            return known;
        }
        int takes = 0;
        for (Direction side : Direction.values()) {
            if (desk.open(side) && (rule.tag() ? world.tagItems(rule.id()).stream().anyMatch(item -> desk.lets(side, item)) : desk.lets(side, rule.id()))) {
                takes |= SideTag.bit(side);
            }
        }
        taking.put(rule, takes);
        return takes;
    }

    // ------------------------------------------------------------------ the page

    @Override
    public void parts(MenuParts parts) {
        SideTag tag = now();
        if (tag == null) {
            // Its rules were taken away while the page was open: then the choice is about the first one again.
            adding = false;
            changing = false;
        }
        block(parts, tag);
        if (tag == null || adding || changing) {
            types(parts, tag);
            return;
        }
        head(parts, tag);
        Component wrong = wrong(tag);
        Component says = wrong != null ? wrong : says(tag);
        parts.wrapped(new Area(X, 58, W, 20), says, 0.9F, wrong != null ? StorageTool.WAIT_WARN : HoloStyle.TEXT).tip(says);
        if (tag.role() == ChestRole.STORAGE) {
            ChestFilter.Mode[] modes = {ChestFilter.Mode.ANY, ChestFilter.Mode.REMEMBER, ChestFilter.Mode.PICK};
            List<Area> places = QuickEditLayout.split(new Area(X, 79, W, 18), modes.length, 3);
            for (int i = 0; i < modes.length; i++) {
                ChestFilter.Mode mode = modes[i];
                parts.button("mode/" + mode.id(), places.get(i), text("mode_" + mode.id()), tag.filter().mode() == mode, () -> desk.send(StoragePayloads.PageSet.mode(desk.at(), mode)))
                        .tip(text("mode_" + mode.id() + "_tip"));
            }
        }
        if (names(tag)) {
            slots(parts, tag);
            details(parts, tag);
            if (kinds) {
                kinds(parts, tag);
            } else {
                bag(parts, tag);
            }
        } else if (tag.role() != ChestRole.STORAGE) {
            parts.wrapped(new Area(X, GRID_Y, W, 40), text("whole_" + tag.role().id()), 0.9F, HoloStyle.MUTED);
        }
        if (!kinds) {
            other(parts, tag);
        }
        if (held != null) {
            // Last, so that it is over everything else.
            ItemStack stack = held;
            parts.clip(null);
            parts.add("held", new Area(Mth.clamp((int) parts.mouseX() - 8, MenuLayout.WINDOW.x(), MenuLayout.WINDOW.x() + MenuLayout.WINDOW.w() - 16),
                    Mth.clamp((int) parts.mouseY() - 8, MenuLayout.WINDOW.y(), MenuLayout.WINDOW.y() + MenuLayout.WINDOW.h() - 16), 16, 16),
                    (draw, at, hover) -> MenuParts.overItems(draw, () -> draw.item(stack, (float) parts.mouseX(), (float) parts.mouseY(), 16)));
        }
    }

    /** The types that can be chosen now: for a rule of some sides all but Storage, which is always the whole block. The easiest for a machine comes first. */
    private List<ChestRole> offered() {
        StoragePayloads.TagView whole = desk.tag();
        List<ChestRole> roles = StorageClicks.roles(desk.own(), desk.machine());
        if (desk.block().sided() && desk.own() == null) {
            List<ChestRole> order = easy() ? List.of(ChestRole.MACHINE, ChestRole.REQUEST, ChestRole.DUMP, ChestRole.SUPPLY, ChestRole.STORAGE)
                    : List.of(ChestRole.REQUEST, ChestRole.DUMP, ChestRole.SUPPLY, ChestRole.STORAGE, ChestRole.MACHINE);
            List<ChestRole> can = roles;
            roles = order.stream().filter(can::contains).toList();
        }
        return adding || whole != null && whole.sided() ? roles.stream().filter(role -> role != ChestRole.STORAGE).toList() : roles;
    }

    /** One rule that does all of it is the first thing to offer: the machine has none yet, and the player may use it. */
    private boolean easy() {
        return desk.machine() && desk.tag() == null && desk.locked(ChestRole.MACHINE) == null;
    }

    /** What a type of rule does, in a sentence, and an example of it. */
    private Component about(ChestRole role) {
        boolean side = desk.block().sided() && role != ChestRole.STORAGE;
        return Component.translatable((side ? "hud.wrights.side_tip_" : "hud.wrights.storage_role_tip_") + role.id()).append("\n").append(text((side ? "side_example_" : "example_") + role.id()));
    }

    /** What the rule shown is, and the button that changes it. */
    private void head(MenuParts parts, SideTag tag) {
        boolean fixed = desk.own() != null;
        int number = desk.block().sided() ? number(tag) : 0;
        int color = StorageTool.color(tag.role());
        parts.add("type", new Area(X, 36, W - 84, 18), (draw, at, hover) -> {
            int left = at.x();
            if (number > 0) {
                badge(draw, left, at.y() + 1, 16, number, color);
            } else {
                draw.rect(left, at.y() + 1, 4, 16, color);
            }
            left += number > 0 ? 22 : 9;
            draw.text(Component.translatable(StorageTool.nameKey(tag.role())), left, at.y() + 4, at.x() + at.w() - left, 1.25F, color);
        }).tip(fixed ? Component.translatable("commands.wrights.storage.role_fixed_named", desk.name()) : about(tag.role()));
        if (!fixed) {
            parts.button("change", new Area(X + W - 80, 36, 76, 18), text("change"), false, () -> {
                changing = true;
                forget();
            }).tip(text("change_tip"));
        }
    }

    /** The number of a rule in a square of its colour. */
    private static void badge(HoloDraw draw, float x, float y, float size, int number, int color) {
        draw.rect(x, y, size, size, color);
        draw.graphics.flush();
        draw.centered(Component.literal(Integer.toString(number)), x + size / 2F, y + size / 2F - 4, size, 1F, HoloStyle.DARK_TEXT);
    }

    /** What a rule can do, one line for each type: its picture, its name and what it does. */
    private void types(MenuParts parts, @Nullable SideTag tag) {
        parts.text(new Area(X, 40, tag == null ? W : W - 84, 11), adding ? text("types_new", rules().size() + 1) : text(desk.block().sided() ? "types_block" : "types_chest"), 1F, HoloStyle.TEXT);
        if (tag != null) {
            parts.button("cancel", new Area(X + W - 80, 36, 76, 18), text("cancel"), false, () -> {
                adding = false;
                changing = false;
            });
        }
        boolean easy = easy();
        List<ChestRole> roles = offered();
        for (int i = 0; i < roles.size(); i++) {
            ChestRole role = roles.get(i);
            boolean on = !adding && tag != null && tag.role() == role;
            Component locked = desk.locked(role);
            Component line = text((desk.block().sided() && role != ChestRole.STORAGE ? "side_line_" : "line_") + role.id());
            parts.add("role/" + role.id(), new Area(X, 58 + i * 33, W, 31), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on, hover && locked == null);
                draw.rect(at.x() + 2, at.y() + 3, 3, at.h() - 6, StorageTool.color(role));
                draw.icon(StorageTool.icon(role) + (locked == null ? "_c" : "_g"), at.x() + 9, at.y() + 5, 26, 21, on ? 1.3F : 1F);
                int left = at.x() + 41;
                if (locked != null) {
                    draw.lock(left, at.y() + 5);
                    left += 11;
                }
                draw.text(Component.translatable(StorageTool.nameKey(role)), left, at.y() + 6, 120, 1F, locked != null ? HoloStyle.MUTED : HoloStyle.TEXT);
                draw.text(line, at.x() + 41, at.y() + 18, at.w() - 47, 0.9F, locked != null ? HoloStyle.MUTED : HoloStyle.LIGHT_CYAN);
                if (easy && role == ChestRole.MACHINE) {
                    Component easiest = text("easiest");
                    float wide = Math.min(90F, draw.font.width(easiest) * 0.9F);
                    draw.text(easiest, at.x() + at.w() - 6 - wide, at.y() + 6, wide, 0.9F, HoloStyle.NOTE);
                }
            }).click(() -> role(tag, role)).tip(about(role)).lock(locked);
        }
    }

    private void role(@Nullable SideTag tag, ChestRole role) {
        forget();
        BlockPos pos = desk.at().pos();
        StoragePayloads.TagView whole = desk.tag();
        boolean add = adding;
        adding = false;
        changing = false;
        if (add && whole != null) {
            before = whole.tags().stream().map(SideTag::id).collect(Collectors.toSet());
            Direction side = side(role);
            desk.send(SideEdit.add(pos, role, SideClicks.sides(role, side, desk.machine(), desk.open(side))));
        } else if (tag != null && tag.role() == role) {
            return;
        } else if (tag != null && whole.sided()) {
            desk.send(SideEdit.role(pos, tag.id(), role));
        } else if (desk.block().sided() && tag == null && role != ChestRole.STORAGE && role != ChestRole.MACHINE) {
            desk.send(SideEdit.click(pos, role, side(role)));
        } else {
            // Storage is always the whole block, and a machine knows its sides.
            desk.send(new StoragePayloads.SetRole(pos, role));
        }
        face = null;
    }

    /** The side a new rule starts on: the one the player clicked, else the first that suits it and has no rule yet. */
    private Direction side(ChestRole role) {
        return face != null ? face : SideClicks.start(rules(), role, desk.block().front(), desk::open);
    }

    /** The rules of the block, in the order of their numbers. */
    private List<SideTag> rules() {
        StoragePayloads.TagView whole = desk.tag();
        return whole == null ? List.of() : whole.tags();
    }

    /** The number a player knows the rule by: its place in the list, from 1. */
    private int number(SideTag tag) {
        return StorageTool.number(rules(), tag.id());
    }

    /** Nothing is picked any more. */
    private void forget() {
        picked = null;
        kinds = false;
        sure = false;
        scroll = 0;
    }

    /** The rules the block has, and under them the block with the sides of the one that is shown. */
    private void block(MenuParts parts, @Nullable SideTag tag) {
        SidePicture.Block block = desk.block();
        BlockPos pos = desk.at().pos();
        if (!block.sided()) {
            parts.add("block", new Area(LEFT, 40, LEFT_W, 76), (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 3, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.INNER_EDGE);
                if (block.state() != null) {
                    draw.item(new ItemStack(block.state().getBlock()), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 48);
                }
            });
            parts.wrapped(new Area(LEFT, 122, LEFT_W, 50), text("no_sides"), 0.85F, HoloStyle.MUTED);
            if (tag != null && desk.own() == null) {
                remove(parts, new Area(LEFT, 184, LEFT_W, 20), tag);
            }
            return;
        }
        list(parts, tag);
        // Only the sides of the rule that is shown are lit. Those of the others have their number, and no more.
        boolean fresh = tag == null || adding;
        boolean storage = !fresh && tag.role() == ChestRole.STORAGE;
        List<SideTag> rules = rules();
        SidePicture.add(parts, LEFT + (LEFT_W - SidePicture.width(CELL)) / 2, BLOCK_Y, CELL, block, side -> {
            boolean on = fresh ? side == face : tag.on(side);
            MutableComponent tip = block.title(side).copy();
            List<String> others = new ArrayList<>();
            for (SideTag one : rules) {
                if (one.on(side) && one.role() != ChestRole.STORAGE) {
                    boolean own = !fresh && one.id() == tag.id();
                    if (!own) {
                        others.add(Integer.toString(number(one)));
                    }
                    tip.append("\n").append(text(own ? "side_own" : "side_other", number(one), Component.translatable(StorageTool.nameKey(one.role()))));
                }
            }
            if (!desk.open(side)) {
                tip.append("\n").append(text("side_shut"));
            }
            if (fresh) {
                tip.append("\n").append(text("side_new", block.name(side)));
            } else if (!storage) {
                tip.append("\n").append(text(tag.everySide() ? "side_only" : tag.on(side) ? "side_less" : "side_more", block.name(side)));
            }
            return new SidePicture.Face(on, on && !fresh ? List.of(StorageTool.color(tag.role())) : List.of(), on && !fresh && !storage ? word(tag, side) : null, tip,
                    others.isEmpty() ? null : Component.literal(String.join(" ", others)));
        }, storage ? null : side -> {
            if (fresh) {
                face = side;
                return;
            }
            int next = SideClicks.pick(tag.sides(), side);
            if (next == 0) {
                // A rule is taken away with its own button, not by its last side here.
                if (frame != null) {
                    frame.say(Component.translatable("menu.wrights.side_last"));
                }
            } else {
                desk.send(SideEdit.sides(pos, tag.id(), next));
            }
        });
        if (!fresh && !storage) {
            int x = LEFT + (LEFT_W - SidePicture.width(CELL)) / 2 + 2 * (CELL + SidePicture.GAP);
            parts.button("side_all", new Area(x, BLOCK_Y, LEFT + LEFT_W - x, 18), Component.translatable("menu.wrights.side_face_all"), tag.everySide(),
                    () -> desk.send(SideEdit.sides(pos, tag.id(), SideTag.ALL))).tip(text("side_all_tip"));
        }
    }

    /** The rules by their numbers. A click shows one of them, with its own sides and items. */
    private void list(MenuParts parts, @Nullable SideTag tag) {
        if (tag == null) {
            parts.wrapped(new Area(LEFT, 38, LEFT_W, 78), text("none_yet"), 0.9F, HoloStyle.MUTED);
            return;
        }
        SidePicture.Block block = desk.block();
        List<SideTag> rules = rules();
        int rows = rules.size() + (adding ? 1 : 0);
        int content = rows * TAG_ROW - 1;
        // With more than there is room for, the line says that there are more.
        parts.text(new Area(LEFT, 37, LEFT_W, 9), content > TAGS.h() ? text("rules_many", rows) : text("rules"), 0.9F, HoloStyle.LIGHT_CYAN);
        tagScroll = Mth.clamp(tagScroll, 0, Math.max(0, content - TAGS.h()));
        parts.scroll(TAGS, content, tagScroll, TAG_ROW, value -> tagScroll = value);
        for (int i = 0; i < rows; i++) {
            SideTag one = i < rules.size() ? rules.get(i) : null;
            boolean on = one == null || one.id() == tag.id() && !adding;
            int number = i + 1;
            int color = one == null ? HoloStyle.LIGHT_CYAN : StorageTool.color(one.role());
            Component name = one == null ? text("new") : Component.translatable("hud.wrights.side_tag", Component.translatable(StorageTool.nameKey(one.role())), block.names(one.sides()));
            MenuParts.Part row = parts.add(one == null ? "tag/new" : "tag/" + one.id(), new Area(TAGS.x(), TAGS.y() + i * TAG_ROW - tagScroll, TAGS.w(), TAG_ROW - 1), (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), on, hover);
                badge(draw, at.x() + 2, at.y() + 2, 12, number, color);
                draw.text(draw.cut(name.getString(), at.w() - 22, 0.9F), at.x() + 18, at.y() + 4, at.w() - 22, 0.9F, on ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            });
            if (one != null) {
                row.click(() -> {
                    shown = one.id();
                    adding = false;
                    changing = false;
                    forget();
                }).tip(name.copy().append("\n").append(says(one)));
            }
        }
        parts.clip(null);
        parts.button("add", new Area(LEFT, 101, 73, 17), Component.translatable("menu.wrights.side_add"), adding, () -> {
            adding = !adding;
            changing = false;
            face = null;
            forget();
            // The new one is last.
            tagScroll = Integer.MAX_VALUE;
        }).tip(Component.translatable("menu.wrights.side_add_tip"))
                .lock(rules.size() >= SideTag.MOST ? text("tags_full", SideTag.MOST) : tag.role() == ChestRole.STORAGE ? text("storage_alone") : null);
        remove(parts, new Area(LEFT + 77, 101, 73, 17), tag);
    }

    /** Takes the tag away, with one more click when it was told something. */
    private void remove(MenuParts parts, Area at, SideTag tag) {
        parts.button("remove", at, Component.translatable(sure ? "menu.wrights.storage_remove_sure" : "menu.wrights.storage_remove"), sure, () -> {
            if (tag.told() && !sure) {
                sure = true;
                return;
            }
            forget();
            adding = false;
            changing = false;
            desk.send(tag.id() == 0 ? new StoragePayloads.SetRole(desk.at().pos(), null) : SideEdit.remove(desk.at().pos(), tag.id()));
        }).tip(Component.translatable("menu.wrights.storage_remove_tip"));
    }

    /** What goes on at a side of the tag that is shown. */
    private Component word(SideTag tag, Direction side) {
        String key = switch (tag.role()) {
            case REQUEST -> "in";
            case MACHINE -> side == Direction.UP ? "in" : side == Direction.DOWN ? "out" : "fuel";
            default -> "out";
        };
        return Component.translatable("menu.wrights.side_" + key);
    }

    // ------------------------------------------------------------------ its items

    private Area grid(SideTag tag, boolean fuel) {
        return tag.role() == ChestRole.MACHINE ? new Area(X, fuel ? GRID_Y + 33 : GRID_Y, COLUMNS * SLOT, SLOT) : new Area(X, tag.role() == ChestRole.STORAGE ? 109 : GRID_Y, COLUMNS * SLOT, 2 * SLOT);
    }

    private void slots(MenuParts parts, SideTag tag) {
        slots(parts, tag, false);
        if (tag.role() == ChestRole.MACHINE) {
            slots(parts, tag, true);
        }
    }

    private void slots(MenuParts parts, SideTag tag, boolean fuel) {
        Area grid = grid(tag, fuel);
        boolean machine = tag.role() == ChestRole.MACHINE;
        List<Named> named = named(tag, fuel);
        // A machine has two lists, and what is clicked goes to one of them: each says whether it is that one.
        Component label = machine ? text((fuel ? "slots_fuel" : "slots_machine") + (fuels == fuel ? "_on" : "")) : text("slots_" + tag.role().id());
        if (machine) {
            parts.add("into/" + (fuel ? "fuel" : "feed"), new Area(X, grid.y() - 12, W - 8, 11), (draw, at, hover) -> {
                draw.rect(at.x(), at.y() + 2, 7, 7, HoloStyle.EDGE);
                draw.rect(at.x() + 1, at.y() + 3, 5, 5, fuels == fuel ? HoloStyle.CYAN : HoloStyle.PANEL_BOTTOM);
                draw.text(label, at.x() + 11, at.y() + 2, at.w() - 12, 0.9F, fuels == fuel || hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            }).click(() -> fuels = fuel).tip(text(fuel ? "into_fuel_tip" : "into_feed_tip"));
        } else {
            parts.text(new Area(X, grid.y() - 10, W - 8, 9), label, 0.9F, HoloStyle.LIGHT_CYAN);
        }
        // Always an empty slot at the end, so that it is seen where the next item goes.
        int rows = Math.max(grid.h() / SLOT, Math.ceilDiv(named.size() + 1, COLUMNS));
        int content = rows * SLOT;
        int down = fuel ? 0 : Mth.clamp(scroll, 0, content - grid.h());
        if (fuel) {
            parts.clip(grid);
        } else {
            parts.scroll(grid, content, down, SLOT, value -> scroll = value / SLOT * SLOT);
        }
        boolean[] dead = fuel || tag.role() == ChestRole.REQUEST ? new boolean[named.size()] : FilterRules.neverReached(tag.filter().rules(), world::tagItems);
        for (int i = 0; i < rows * COLUMNS; i++) {
            Area cell = new Area(grid.x() + i % COLUMNS * SLOT, grid.y() + i / COLUMNS * SLOT - down, SLOT - 1, SLOT - 1);
            if (i < named.size()) {
                named(parts, tag, named.get(i), dead[i], cell, i);
            } else {
                parts.add("empty", cell, (draw, at, hover) -> draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                        held != null ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE)).tip(text("empty_tip"));
            }
        }
        parts.clip(null);
    }

    private void named(MenuParts parts, SideTag tag, Named one, boolean dead, Area cell, int i) {
        boolean on = one.same(picked);
        String name = called(one.rule());
        MutableComponent tip = Component.literal(name);
        if (!one.rule().take()) {
            tip.append("\n").append(text("not_tip"));
        } else if (counts(tag)) {
            tip.append("\n").append(kept(tag, one));
        }
        if (dead) {
            tip.append("\n").append(Component.translatable("menu.wrights.rule_never"));
        }
        parts.add((one.fuel() ? "fuel/" : "slot/") + i, cell, (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), at.w(), at.h(), 2, on ? HoloStyle.ITEM_ON_TOP : HoloStyle.ITEM_TOP, on ? HoloStyle.ITEM_ON_BOTTOM : HoloStyle.ITEM_BOTTOM,
                    on ? HoloStyle.CYAN : !one.rule().take() ? MenuParts.BAD : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.item(StorageTool.ruleIcon(one.rule()), at.x() + at.w() / 2F, at.y() + at.h() / 2F, 15);
            MenuParts.overItems(draw, () -> {
                if (one.rule().tag()) {
                    draw.text(Component.literal("#"), at.x() + 2, at.y() + 1, 6, 0.8F, HoloStyle.NOTE);
                }
                if (!one.rule().take()) {
                    draw.line(at.x() + 3, at.y() + 3, at.x() + at.w() - 3, at.y() + at.h() - 3, 1.5F, MenuParts.BAD);
                }
                if (one.count() > 0) {
                    Component many = Component.literal(StoragePage.shortCount(one.count()));
                    float wide = Math.min(at.w() - 2, draw.font.width(many) * 0.75F);
                    draw.text(many, at.x() + at.w() - 1 - wide, at.y() + at.h() - 7, wide, 0.75F, HoloStyle.TEXT);
                }
            });
        }).click(() -> {
            // A new item is picked already, so a click on it must not let go of it.
            picked = one;
            kinds = false;
        }).tip(tip);
    }

    /** "Keeps 32 there", "Leaves 8 behind". */
    private static Component kept(SideTag tag, Named one) {
        boolean brings = tag.brings();
        return one.count() > 0 ? text(brings ? "keeps" : "leaves_behind", one.count()) : text(brings ? "keeps_stack" : "leaves_none");
    }

    /** What to do when no item is picked: add the first one, or with some in the list that clicks go to, pick one of them. */
    static String help(SideTag tag, boolean fuels) {
        if (!named(tag, fuels && tag.role() == ChestRole.MACHINE).isEmpty()) {
            return "pick_help_slot";
        }
        return tag.role() == ChestRole.STORAGE ? "pick_help_storage" : tag.brings() ? "pick_help" : "pick_help_out";
    }

    /** The slot that is picked: its number, whether it is taken or not, and its place. */
    private void details(MenuParts parts, SideTag tag) {
        Named one = picked == null ? null : named(tag, picked.fuel()).stream().filter(picked::same).findFirst().orElse(null);
        boolean storage = tag.role() == ChestRole.STORAGE;
        if (one == null) {
            parts.wrapped(new Area(X, storage ? 158 : 152, W, 20), text(help(tag, fuels)), 0.9F, HoloStyle.MUTED);
            return;
        }
        Rule rule = one.rule();
        String name = called(rule);
        parts.name(new Area(X, 155, storage ? 180 : 96, 9), name, 1F, HoloStyle.TEXT).tip(Component.literal(name));
        if (counts(tag) && rule.take()) {
            parts.text(new Area(X + 100, 155, 74, 9), text(!tag.brings() ? "leave" : one.count() == 0 ? "keep_stack" : "keep"), 0.9F, HoloStyle.LIGHT_CYAN).tip(text(tag.brings() ? "keep_tip" : "leave_tip"));
            boolean request = tag.role() == ChestRole.REQUEST;
            parts.count(X + 174, 150, new MenuNumber("amount", "", null, request ? 1 : 0, MOST_KEPT, () -> current(one), value -> count(tag, one, value)), WrightsUi.nudgeStep());
        }
        int y = 172;
        boolean ruled = one.index() >= 0;
        // Only what names one item can be widened, and a whole Request chest asks for items by name.
        Component stays = one.fuel() ? text("kinds_fuel") : rule.tag() ? text("kinds_is") : tag.role() == ChestRole.REQUEST && tag.id() == 0 ? text("kinds_whole") : !rule.take() ? text("kinds_not") : null;
        parts.button("kinds", new Area(X, y, 96, 18), text("kinds"), kinds, () -> kinds = !kinds).tip(text("kinds_tip", name)).lock(stays);
        if (ruled) {
            parts.button("flip", new Area(X + 99, y, 56, 18), text(rule.take() ? "takes" : "never"), !rule.take(), () -> {
                picked = new Named(false, rule.flipped(), 0, one.index());
                desk.send(RuleEdit.flip(desk.at(), one.index()).on(tag.id()));
            }).tip(text(rule.take() ? "takes_tip" : "never_tip", name));
        }
        if (ruled && tag.filter().rules().size() > 1) {
            parts.button("sooner", new Area(X + 158, y, 20, 18), Component.literal("<"), false, () -> desk.send(RuleEdit.move(desk.at(), one.index(), one.index() - 1).on(tag.id())))
                    .tip(text("sooner_tip")).lock(one.index() == 0 ? Component.translatable("menu.wrights.rule_first") : null);
            parts.button("later", new Area(X + 181, y, 20, 18), Component.literal(">"), false, () -> desk.send(RuleEdit.move(desk.at(), one.index(), one.index() + 1).on(tag.id())))
                    .tip(text("later_tip")).lock(one.index() == tag.filter().rules().size() - 1 ? Component.translatable("menu.wrights.rule_last") : null);
        }
        parts.button("drop", new Area(X + 204, y, W - 204 - 4, 18), text("drop"), false, () -> drop(tag, one)).tip(text("drop_tip", name));
    }

    /** The number as it is now: the server may have answered since the page was listed. */
    private int current(Named one) {
        SideTag tag = now();
        return tag == null ? one.count() : named(tag, one.fuel()).stream().filter(one::same).mapToInt(Named::count).findFirst().orElse(0);
    }

    /** The item tags of the picked item, in the place of the inventory. */
    private void kinds(MenuParts parts, SideTag tag) {
        Named one = picked == null ? null : named(tag, false).stream().filter(picked::same).findFirst().orElse(null);
        if (one == null || one.rule().tag()) {
            kinds = false;
            return;
        }
        List<TagChoices.Choice> offered = world.tagsOf(one.rule().id());
        if (offered.isEmpty()) {
            parts.wrapped(new Area(X, BAG_Y + 4, W, 30), text("kinds_none", called(one.rule())), 0.9F, HoloStyle.MUTED);
            return;
        }
        for (int i = 0; i < offered.size() && i < 6; i++) {
            TagChoices.Choice choice = offered.get(i);
            parts.button("kind/" + i, new Area(X + i % 2 * 137, BAG_Y + 1 + i / 2 * 21, 134, 19), Component.translatable("menu.wrights.rule_all_count", world.tagName(choice.tag()), choice.count()), false,
                    () -> widen(tag, one, choice.tag()));
        }
    }

    // ------------------------------------------------------------------ where items come from

    /** The inventory as it lies: the hotbar at the bottom. Nothing leaves it. */
    private void bag(MenuParts parts, SideTag tag) {
        List<ItemStack> carried = desk.carried();
        boolean fuel = tag.role() == ChestRole.MACHINE && fuels;
        Component full = full(tag, fuel);
        List<Named> named = named(tag, fuel);
        for (int i = 0; i < 36; i++) {
            int row = i < 9 ? 3 : i / 9 - 1;
            Area cell = new Area(BAG_X + i % 9 * BAG_CELL, BAG_Y + row * BAG_CELL + (row == 3 ? 2 : 0), BAG_CELL - 1, BAG_CELL - 1);
            ItemStack stack = i < carried.size() ? carried.get(i) : null;
            boolean any = stack != null && !stack.isEmpty();
            boolean there = any && named.stream().anyMatch(one -> !one.rule().tag() && one.rule().id().equals(BuiltInRegistries.ITEM.getKey(stack.getItem())));
            MenuParts.Part part = parts.add("bag/" + i, cell, (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), at.w(), at.h(), 1, any ? HoloStyle.ITEM_TOP : HoloStyle.PANEL_TOP, any ? HoloStyle.ITEM_BOTTOM : HoloStyle.PANEL_BOTTOM, there ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE);
                if (any) {
                    draw.item(stack, at.x() + at.w() / 2F, at.y() + at.h() / 2F, 12);
                }
            });
            if (any) {
                part.drag((x, y, start) -> {
                    if (start) {
                        held = stack.copyWithCount(1);
                        heldFrom = cell;
                    }
                }).tip(stack.getHoverName().copy().append("\n").append(text("bag_tip"))).lock(full);
            }
        }
    }

    @Override
    public void released(double x, double y) {
        ItemStack stack = held;
        held = null;
        SideTag tag = now();
        if (stack == null || tag == null || adding || changing || !names(tag)) {
            return;
        }
        boolean machine = tag.role() == ChestRole.MACHINE;
        if (machine && grid(tag, true).has(x, y)) {
            put(tag, true, stack);
        } else if (grid(tag, false).has(x, y)) {
            put(tag, false, stack);
        } else if (heldFrom != null && heldFrom.has(x, y)) {
            // Let go where it was taken: that is a click.
            put(tag, machine && fuels, stack);
        }
    }

    /** Where JEI can drop an item, on the canvas. */
    @Override
    public Map<Area, java.util.function.Consumer<ItemStack>> ghosts() {
        SideTag tag = adding || changing ? null : now();
        if (tag == null || !names(tag)) {
            return Map.of();
        }
        Map<Area, java.util.function.Consumer<ItemStack>> spots = new java.util.LinkedHashMap<>();
        spots.put(grid(tag, false), stack -> put(now(), false, stack));
        if (tag.role() == ChestRole.MACHINE) {
            spots.put(grid(tag, true), stack -> put(now(), true, stack));
        }
        return spots;
    }

    /** The list of all items, and what is the same for every tag of the block. */
    private void other(MenuParts parts, SideTag tag) {
        int x = BAG_X + 9 * BAG_CELL + 8;
        int w = X + W - x;
        if (names(tag)) {
            boolean fuel = tag.role() == ChestRole.MACHINE && fuels;
            parts.button("search", new Area(x, BAG_Y, w, 18), text("search"), false, () -> search(fuel, false)).tip(text("search_tip"));
            parts.button("groups", new Area(x, BAG_Y + 20, w, 18), text("groups"), false, () -> search(fuel, true)).tip(text("groups_tip"))
                    .lock(fuel ? text("kinds_fuel") : tag.role() == ChestRole.REQUEST && tag.id() == 0 ? text("kinds_whole") : null);
        }
        StoragePayloads.TagView whole = desk.tag();
        if (whole != null) {
            Component tip = Component.translatable("menu.wrights.storage_priority_tip");
            parts.text(new Area(x, BAG_Y + 48, 42, 9), Component.translatable("menu.wrights.storage_priority"), 0.9F, HoloStyle.LIGHT_CYAN).tip(tip);
            int step = WrightsUi.nudgeStep();
            parts.button("priority/less", new Area(x + 46, BAG_Y + 42, 20, 20), Component.literal("-"), false, () -> priority(whole.priority() - step)).tip(tip);
            parts.centered(new Area(x + 68, BAG_Y + 48, 28, 9), Component.literal(Integer.toString(whole.priority())), 1F, HoloStyle.TEXT).tip(tip);
            parts.button("priority/more", new Area(x + 98, BAG_Y + 42, 20, 20), Component.literal("+"), false, () -> priority(whole.priority() + step)).tip(tip);
        }
    }

    private void priority(int next) {
        desk.send(new StoragePayloads.SetPriority(desk.at().pos(), Math.clamp(next, -99, 99)));
    }

    private void search(boolean fuel, boolean groups) {
        if (frame == null) {
            return;
        }
        frame.open(new RouteItemsPage(RoutineWorld.live(), new ItemPicks() {
            @Override
            public Component title() {
                return text(fuel ? "search_fuel" : "search_title");
            }

            @Override
            public List<Rule> picked() {
                SideTag tag = now();
                return tag == null ? List.of() : named(tag, fuel).stream().map(Named::rule).toList();
            }

            @Override
            public boolean has(Rule rule) {
                return picked().stream().anyMatch(rule::sameThing);
            }

            @Override
            public void toggle(Rule rule) {
                SideTag tag = now();
                if (tag != null) {
                    named(tag, fuel).stream().filter(one -> one.rule().sameThing(rule)).findFirst().ifPresentOrElse(one -> drop(tag, one), () -> add(tag, fuel, rule));
                }
            }

            @Override
            public int most() {
                return fuel ? ChestTag.MAX_FUELS : ChestFilter.MAX_RULES;
            }

            @Override
            public GlobalPos near() {
                return null;
            }
        }, groups));
    }
}
