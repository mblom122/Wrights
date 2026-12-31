package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.ToIntFunction;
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
import com.wrights.network.StoragePayloads.TakingEdit;
import com.wrights.platform.Players;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.ToServer;

/**
 * The settings of a tagged block. To the left the block itself, folded out, with its tags under it: a click on a side gives
 * it to the tag that is shown. To the right what that tag is for in one sentence, and the list of the items it is about, each on
 * a line with its numbers. What takes things out has a switch over the list: everything, or the player's picks. Items are named by dragging or clicking them in the player's inventory, from JEI, or from a list to search in;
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
    /** The first of the lines over the list. */
    private static final int TOP_Y = 79;
    private static final int LINE_H = 14;
    /** A line of the list. */
    private static final int ROW = 15;
    private static final int LIST_W = W - 8;
    private static final int LIST_END = 171;
    /** What goes for the picked item stands under the list. */
    private static final int STRIP_Y = 174;
    /** Where the numbers of a line are, counted from the left of the list. */
    private static final int FIRST = 126;
    private static final int LAST = 188;
    private static final int NUMBER_W = 58;
    private static final int DROP = 249;
    /** "A stack" where no kind of item says how many that is. */
    private static final int STACK = 64;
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

        /** How many of it are a full stack. */
        default int stack(ResourceLocation item) {
            return BuiltInRegistries.ITEM.get(item).getDefaultMaxStackSize();
        }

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
    /** The item under the mouse, on its way from the inventory to the list. */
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
                return game.player == null ? List.of() : Players.items(game.player.getInventory());
            }

            @Override
            public void send(CustomPacketPayload payload) {
                ToServer.send(payload);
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

    /** Whether the tag has a list of items at all. */
    private static boolean names(SideTag tag) {
        return tag.role() != ChestRole.STORAGE || tag.filter().mode() == ChestFilter.Mode.PICK;
    }

    /** Whether the player chooses between everything and what they pick: only for what is taken out. */
    private static boolean chooses(SideTag tag) {
        return tag.role() == ChestRole.DUMP || tag.role() == ChestRole.SUPPLY;
    }

    /** Whether everything is taken now. */
    private static boolean everything(SideTag tag) {
        return chooses(tag) && tag.filter().everything();
    }

    /** Whether wrights come by themselves for something here, so that the player says how much must lie there first. */
    private static boolean fetches(SideTag tag) {
        return tag.role() == ChestRole.DUMP || tag.role() == ChestRole.MACHINE && tag.on(Direction.DOWN);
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

    /** What the rule names as a player reads it: by name, but for a Storage chest, where the first that fits decides. */
    private List<Named> sorted(SideTag tag, boolean fuel) {
        List<Named> all = named(tag, fuel);
        if (tag.role() != ChestRole.STORAGE) {
            all.sort(java.util.Comparator.comparing(one -> called(one.rule()), com.wrights.logistics.FilterSummary.BY_NAME));
        }
        return all;
    }

    /** The lines of the list as they are shown. */
    private List<Named> listed(SideTag tag, boolean fuel) {
        List<Named> all = sorted(tag, fuel);
        // With everything the picks are only remembered. What is never taken still counts.
        return everything(tag) ? all.stream().filter(one -> !one.rule().take()).toList() : all;
    }

    private String called(Rule rule) {
        return rule.tag() ? world.say("menu.wrights.rule_all", world.tagName(rule.id())) : world.itemName(rule.id());
    }

    // ------------------------------------------------------------------ changes

    private void add(SideTag tag, boolean fuel, Rule rule) {
        Named old = named(tag, fuel).stream().filter(one -> one.rule().sameThing(rule)).findFirst().orElse(null);
        picked = old != null ? old : new Named(fuel, rule, 0, -1);
        kinds = false;
        // With everything on, a click on something is the wish to pick: the server turns the picks on again, also for one that is there already.
        if (old != null && !(everything(tag) && old.rule().take())) {
            return;
        }
        if (fuel) {
            desk.send(new FuelEdit(desk.at(), FuelEdit.ADD, Optional.of(rule.id()), tag.id()));
        } else if (tag.role() == ChestRole.REQUEST) {
            count(tag, picked, stack(rule));
        } else {
            desk.send(RuleEdit.add(desk.at(), rule).on(tag.id()));
        }
    }

    /** A full stack of it: 64, 16 or 1. */
    private int stack(Rule rule) {
        return rule.tag() ? STACK : desk.stack(rule.id());
    }

    /** How many are kept of what is put in. Without a number of its own that is a full stack, and the page says how many that is. */
    private int keeps(Named one) {
        return one.count() > 0 ? one.count() : stack(one.rule());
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

    private String list(List<String> names, int most) {
        String all = String.join(", ", names.subList(0, Math.min(most, names.size())));
        return names.size() > most ? world.say("menu.wrights.rule_more", all, names.size() - most) : all;
    }

    /** What the tag does, in one plain sentence: "Keeps 32 Coal in the top side." */
    Component says(SideTag tag) {
        return says(tag, 3, true);
    }

    /**
     * @param most  so many items are named, and the rest are counted
     * @param waits also says what it waits for, which stands on the line under it too
     */
    private Component says(SideTag tag, int most, boolean waits) {
        List<Named> named = sorted(tag, false);
        Component where = where(tag);
        if (tag.role() == ChestRole.STORAGE) {
            return switch (tag.filter().mode()) {
                case ANY -> text("says_any");
                case REMEMBER -> tag.filter().items().isEmpty() ? text("says_remember") : text("says_remembers", list(tag.filter().items().stream().map(world::itemName).toList(), most));
                case PICK -> StoragePage.plain(tag.filter(), world);
            };
        }
        if (tag.role() == ChestRole.REQUEST) {
            return named.isEmpty() ? text("says_request_none", where) : text("says_request", list(named.stream().map(one -> world.say("menu.wrights.tag_so_many", one.count(), called(one.rule()))).toList(), most), where);
        }
        if (tag.role() == ChestRole.MACHINE) {
            MutableComponent all = Component.empty();
            List<String> takes = named.stream().filter(one -> one.rule().take()).map(one -> one.count() > 0 ? world.say("menu.wrights.tag_so_many", one.count(), called(one.rule())) : called(one.rule())).toList();
            all.append(takes.isEmpty() ? text("says_machine_none") : text("says_machine", list(takes, most)));
            List<String> burnt = sorted(tag, true).stream().map(one -> one.count() > 0 ? world.say("menu.wrights.tag_so_many", one.count(), called(one.rule())) : called(one.rule())).toList();
            if ((tag.sides() & SideTag.AROUND) != 0) {
                all.append(" ").append(burnt.isEmpty() ? text("says_fuel_none") : text("says_fuel", list(burnt, most)));
            }
            if (tag.on(Direction.DOWN)) {
                all.append(" ").append(text("says_machine_out"));
                if (waits) {
                    waits(all, tag);
                }
            }
            return all;
        }
        boolean everything = everything(tag);
        List<String> takes = named.stream().filter(one -> one.rule().take() && !everything).map(one -> one.count() > 0 ? world.say("menu.wrights.tag_leaves", called(one.rule()), one.count()) : called(one.rule())).toList();
        List<String> nots = named.stream().filter(one -> !one.rule().take()).map(one -> called(one.rule())).toList();
        if (!everything && takes.isEmpty()) {
            return text(tag.role() == ChestRole.DUMP ? "says_dump_none" : "says_supply_none");
        }
        int leave = tag.filter().taking().leave();
        String all = leave > 0 ? world.say("menu.wrights.tag_everything_leaves", leave) : world.say("menu.wrights.tag_everything");
        String what = everything ? nots.isEmpty() ? all : leave > 0 ? world.say("menu.wrights.tag_but_not", all, list(nots, most)) : world.say("menu.wrights.tag_all_but", list(nots, most)) : nots.isEmpty() ? list(takes, most) : world.say("menu.wrights.tag_but_not", list(takes, most), list(nots, most));
        MutableComponent says = text(tag.role() == ChestRole.DUMP ? "says_dump" : "says_supply", what, where).copy();
        if (waits && tag.role() == ChestRole.DUMP) {
            waits(says, tag);
        }
        return says;
    }

    /** "Waits for 64 first.", when it does not come right away. */
    private static void waits(MutableComponent says, SideTag tag) {
        int wait = tag.filter().taking().least();
        if (wait > 1) {
            says.append(" ").append(text("says_wait", wait));
        }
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
        // With long names it says less, so that the sentence has an end. All of it is under the pointer.
        parts.wrapped(new Area(X, 58, W, 20), wrong != null ? List.of(wrong) : List.of(says, says(tag, 3, false), says(tag, 2, false), says(tag, 1, false)), 0.9F,
                wrong != null ? StorageTool.WAIT_WARN : HoloStyle.TEXT).tip(says);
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
            fetch(parts, tag);
            over(parts, tag);
            rows(parts, tag);
            strip(parts, tag);
            if (kinds) {
                kinds(parts, tag);
            } else {
                bag(parts, tag);
            }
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
        Draw.flush(draw.graphics);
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

    /** Whether the list shows what a machine burns. */
    private boolean fuel(SideTag tag) {
        return tag.role() == ChestRole.MACHINE && fuels;
    }

    /** Where the line is that says what the list is, right over it. */
    private static int over(SideTag tag) {
        return tag.role() == ChestRole.STORAGE || fetches(tag) ? TOP_Y + 16 : TOP_Y;
    }

    /** The list. An item can be dropped anywhere on it. */
    private static Area view(SideTag tag) {
        int y = over(tag) + 16;
        return new Area(X, y, LIST_W, (LIST_END - y) / ROW * ROW);
    }

    /** One of the two lists of a machine: a click shows it, and an item dropped on it goes there. */
    private static Area into(SideTag tag, boolean fuel) {
        return new Area(fuel ? X + 62 : X, over(tag), 60, LINE_H);
    }

    /** A number that is read anew each time: the server may have answered since the page was listed. */
    private IntSupplier live(SideTag tag, ToIntFunction<SideTag> number) {
        return () -> {
            SideTag now = now();
            return number.applyAsInt(now == null ? tag : now);
        };
    }

    private MenuNumber number(String id, int min, IntSupplier value, IntConsumer set) {
        return new MenuNumber(id, "", null, min, MOST_KEPT, value, set);
    }

    /** When a wright comes for what lies there: right away, or when there is so much of it. */
    private void fetch(MenuParts parts, SideTag tag) {
        if (!fetches(tag)) {
            return;
        }
        int wait = tag.filter().taking().least();
        parts.text(new Area(X, TOP_Y + 3, 58, 9), text(tag.role() == ChestRole.DUMP ? "fetch" : "fetch_made"), 0.9F, HoloStyle.LIGHT_CYAN).tip(text("fetch_tip"));
        parts.button("fetch/now", new Area(X + 60, TOP_Y, 62, LINE_H), text("right_away"), wait == 1, () -> waits(tag, 1)).tip(text("right_away_tip"));
        parts.button("fetch/wait", new Area(X + 124, TOP_Y, 50, LINE_H), text("wait_for"), wait > 1, () -> {
            if (wait == 1) {
                waits(tag, STACK);
            }
        }).tip(text("wait_for_tip"));
        if (wait > 1) {
            parts.small(new Area(X + 177, TOP_Y, NUMBER_W, LINE_H), number("fetch/count", 1, live(tag, now -> now.filter().taking().least()), value -> waits(tag, value)), WrightsUi.nudgeStep(), HoloStyle.TEXT, text("wait_for_tip"));
            parts.button("fetch/stack", new Area(X + 238, TOP_Y, W - 238, LINE_H), text("stack"), wait == STACK, () -> waits(tag, STACK)).tip(text("stack_tip", STACK));
        }
    }

    private void waits(SideTag tag, int count) {
        desk.send(TakingEdit.waits(desk.at(), tag.id(), count));
    }

    /** The line over the list: the switch between everything and the picks, or which list it is, and what the numbers in it are. */
    private void over(MenuParts parts, SideTag tag) {
        int y = over(tag);
        boolean everything = everything(tag);
        if (chooses(tag)) {
            parts.button("all", new Area(X, y, 68, LINE_H), Component.literal(StorageTags.EVERYTHING + " ").append(text("all")), everything, () -> all(tag, true)).tip(text("all_tip"));
            parts.button("picks", new Area(X + 70, y, 52, LINE_H), text("picks"), !everything, () -> all(tag, false)).tip(text("picks_tip"));
        } else if (tag.role() == ChestRole.MACHINE) {
            for (boolean fuel : new boolean[] {false, true}) {
                parts.button("into/" + (fuel ? "fuel" : "feed"), into(tag, fuel), text(fuel ? "into_fuel" : "into_feed"), fuels == fuel, () -> {
                    fuels = fuel;
                    forget();
                }).tip(text(fuel ? "into_fuel_tip" : "into_feed_tip"));
            }
        } else {
            parts.text(new Area(X, y + 5, LIST_W - (tag.role() == ChestRole.STORAGE ? 0 : 80), 9), text("slots_" + tag.role().id()), 0.9F, HoloStyle.LIGHT_CYAN);
        }
        if (tag.role() == ChestRole.DUMP && !everything) {
            head(parts, FIRST, y, "wait_for", "wait_one_tip");
        }
        if (tag.role() != ChestRole.STORAGE) {
            head(parts, LAST, y, tag.brings() ? "keep" : "leave", tag.brings() ? "keep_tip" : "leave_tip");
        }
    }

    private static void head(MenuParts parts, int x, int y, String key, String tip) {
        parts.centered(new Area(X + x, y + 5, NUMBER_W, 8), text(key), 0.8F, HoloStyle.LIGHT_CYAN).tip(text(tip));
    }

    private void all(SideTag tag, boolean next) {
        if (everything(tag) != next) {
            forget();
            desk.send(TakingEdit.all(desk.at(), tag.id(), next));
        }
    }

    private void rows(MenuParts parts, SideTag tag) {
        Area view = view(tag);
        boolean fuel = fuel(tag);
        boolean everything = everything(tag);
        List<Named> named = listed(tag, fuel);
        parts.add("list", view, (draw, at, hover) -> draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                held != null ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE)).tip(text(everything ? "empty_all_tip" : "empty_tip"));
        if (named.isEmpty() && !everything) {
            parts.wrapped(new Area(X + 8, view.y() + 8, view.w() - 16, view.h() - 12), text(chooses(tag) ? "list_none_out" : "list_none"), 0.9F, HoloStyle.MUTED);
        }
        int first = everything ? 1 : 0;
        int content = (first + named.size()) * ROW;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - view.h()));
        parts.scroll(view, content, scroll, ROW, value -> scroll = value / ROW * ROW);
        if (everything) {
            Area line = new Area(X + 1, view.y() - scroll, LAST - 4, LINE_H);
            parts.add("everything", line, (draw, at, hover) -> {
                draw.framed(at.x(), at.y(), view.w() - 2, at.h(), 2, HoloStyle.ITEM_TOP, HoloStyle.ITEM_BOTTOM, HoloStyle.EDGE);
                draw.text(Component.literal(StorageTags.EVERYTHING), at.x() + 4, at.y() + 3, 10, 1F, StorageTags.STAR);
                draw.text(text("all"), at.x() + 17, at.y() + 3, at.w() - 18, 1F, HoloStyle.TEXT);
            }).tip(text("all_tip"));
            parts.small(new Area(X + LAST, line.y(), NUMBER_W, 13), number("all/leave", 0, live(tag, now -> now.filter().taking().leave()), value -> desk.send(TakingEdit.leaves(desk.at(), tag.id(), value))),
                    WrightsUi.nudgeStep(), HoloStyle.TEXT, text("leave_tip"));
        }
        boolean[] dead = fuel || tag.role() == ChestRole.REQUEST || everything ? null : FilterRules.neverReached(tag.filter().rules(), world::tagItems);
        for (int i = 0; i < named.size(); i++) {
            Named one = named.get(i);
            row(parts, tag, one, dead != null && dead[one.index()], view.y() + (first + i) * ROW - scroll, i);
        }
        parts.clip(null);
    }

    /** One item of the list: its picture and its name, what is set for it, and a cross that takes it off. */
    private void row(MenuParts parts, SideTag tag, Named one, boolean dead, int y, int i) {
        Rule rule = one.rule();
        boolean on = one.same(picked);
        boolean waits = tag.role() == ChestRole.DUMP && rule.take();
        boolean counts = counts(tag) && rule.take();
        String name = called(rule);
        int room = (waits ? FIRST : counts || !rule.take() ? LAST : DROP) - 4;
        MenuParts.Part line = parts.add((one.fuel() ? "fuel/" : "slot/") + i, new Area(X + 1, y, room, LINE_H), (draw, at, hover) -> {
            draw.framed(at.x(), at.y(), LIST_W - 2, at.h(), 2, on ? HoloStyle.ITEM_ON_TOP : HoloStyle.ITEM_TOP, on ? HoloStyle.ITEM_ON_BOTTOM : HoloStyle.ITEM_BOTTOM,
                    on ? HoloStyle.CYAN : !rule.take() ? MenuParts.BAD : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE);
            draw.item(StorageTool.ruleIcon(rule), at.x() + 8, at.y() + 7, 12);
            draw.text(draw.cut(name, at.w() - 18, 0.9F), at.x() + 17, at.y() + 4, at.w() - 18, 0.9F, !rule.take() ? MenuParts.BAD : dead ? HoloStyle.MUTED : HoloStyle.TEXT);
            if (!rule.take()) {
                draw.centered(text("never"), X + LAST + NUMBER_W / 2F, at.y() + 4, NUMBER_W, 0.9F, MenuParts.BAD);
            }
        }).tip(tip(tag, one, dead));
        if (!everything(tag)) {
            line.click(() -> {
                // A new item is picked already, so a click on it must not let go of it.
                picked = one;
                kinds = false;
            });
        }
        if (waits) {
            Area cell = new Area(X + FIRST, y, NUMBER_W, 13);
            int wait = tag.filter().taking().least(rule);
            if (wait == 1) {
                parts.button("wait/" + i, cell, text("right_away"), false, () -> waits(tag, one, stack(rule))).tip(text("wait_one_tip"));
            } else {
                // One that waits as the rule says is paler than one with a number of its own.
                parts.small(cell, number("wait/" + i, 1, live(tag, now -> now.filter().taking().least(rule)), value -> waits(tag, one, value)), WrightsUi.nudgeStep(),
                        tag.filter().taking().waits().containsKey(rule) ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN, text("wait_one_tip"));
            }
        }
        if (counts) {
            boolean brings = tag.brings();
            parts.small(new Area(X + LAST, y, NUMBER_W, 13), number((brings ? "keep/" : "leave/") + i, brings ? 1 : 0, live(tag, now -> {
                Named fresh = named(now, one.fuel()).stream().filter(one::same).findFirst().orElse(one);
                return brings ? keeps(fresh) : fresh.count();
            }), value -> count(tag, one, value)), WrightsUi.nudgeStep(), HoloStyle.TEXT, text(brings ? "keep_tip" : "leave_tip"));
        }
        parts.button("drop/" + i, new Area(X + DROP, y, 13, 13), Component.literal("\u00D7"), false, () -> drop(tag, one)).tip(text("drop_tip", name));
    }

    private void waits(SideTag tag, Named one, int count) {
        desk.send(TakingEdit.waits(desk.at(), tag.id(), one.rule(), count));
    }

    /** All that is set for an item, in words. */
    private Component tip(SideTag tag, Named one, boolean dead) {
        MutableComponent tip = Component.literal(called(one.rule()));
        if (!one.rule().take()) {
            tip.append("\n").append(text("not_tip"));
        } else if (counts(tag)) {
            if (tag.role() == ChestRole.DUMP) {
                int wait = tag.filter().taking().least(one.rule());
                tip.append("\n").append(wait == 1 ? text("fetched_now") : text("fetched_at", wait));
            }
            tip.append("\n").append(tag.brings() ? text("keeps", keeps(one)) : one.count() > 0 ? text("leaves_behind", one.count()) : text("leaves_none"));
        }
        if (dead) {
            tip.append("\n").append(Component.translatable("menu.wrights.rule_never"));
        }
        return tip;
    }

    /** What to do when no item is picked: add the first one, or with some in the list that clicks go to, pick one of them. */
    static String help(SideTag tag, boolean fuels) {
        if (!named(tag, fuels && tag.role() == ChestRole.MACHINE).isEmpty()) {
            return "pick_help_slot";
        }
        return tag.role() == ChestRole.STORAGE ? "pick_help_storage" : tag.brings() ? "pick_help" : "pick_help_out";
    }

    /** Under the list: what else can be set for the item that is picked. With everything, what is never taken and how many picks are remembered. */
    private void strip(MenuParts parts, SideTag tag) {
        int y = STRIP_Y;
        if (everything(tag)) {
            parts.button("except", new Area(X, y, 86, ROW), text("except"), false, this::except).tip(text("except_tip"))
                    .lock(tag.filter().rules().size() >= ChestFilter.MAX_RULES ? text("full", ChestFilter.MAX_RULES) : null);
            long kept = tag.filter().rules().stream().filter(Rule::take).count();
            parts.text(new Area(X + 92, y + 4, W - 92, 9), kept == 0 ? text("all_line") : text(kept == 1 ? "remembered_one" : "remembered", kept), 0.9F, HoloStyle.MUTED).tip(text("picks_tip"));
            return;
        }
        Named one = picked == null || picked.fuel() != fuel(tag) ? null : named(tag, picked.fuel()).stream().filter(picked::same).findFirst().orElse(null);
        if (one == null) {
            parts.wrapped(new Area(X, y + 3, W, 11), text(help(tag, fuels)), 0.9F, HoloStyle.MUTED);
            return;
        }
        Rule rule = one.rule();
        String name = called(rule);
        boolean ruled = one.index() >= 0;
        // Only what names one item can be widened, and a whole Request chest asks for items by name.
        Component stays = one.fuel() ? text("kinds_fuel") : rule.tag() ? text("kinds_is") : tag.role() == ChestRole.REQUEST && tag.id() == 0 ? text("kinds_whole") : !rule.take() ? text("kinds_not") : null;
        parts.button("kinds", new Area(X, y, 94, ROW), text("kinds"), kinds, () -> kinds = !kinds).tip(text("kinds_tip", name)).lock(stays);
        if (ruled) {
            parts.button("flip", new Area(X + 97, y, 52, ROW), text("never"), !rule.take(), () -> {
                picked = new Named(false, rule.flipped(), 0, one.index());
                desk.send(RuleEdit.flip(desk.at(), one.index()).on(tag.id()));
            }).tip(text(rule.take() ? "takes_tip" : "never_tip", name));
        }
        if (tag.role() == ChestRole.STORAGE) {
            if (tag.filter().rules().size() > 1) {
                parts.button("sooner", new Area(X + 152, y, 20, ROW), Component.literal("\u25B2"), false, () -> desk.send(RuleEdit.move(desk.at(), one.index(), one.index() - 1).on(tag.id())))
                        .tip(text("sooner_tip")).lock(one.index() == 0 ? Component.translatable("menu.wrights.rule_first") : null);
                parts.button("later", new Area(X + 175, y, 20, ROW), Component.literal("\u25BC"), false, () -> desk.send(RuleEdit.move(desk.at(), one.index(), one.index() + 1).on(tag.id())))
                        .tip(text("later_tip")).lock(one.index() == tag.filter().rules().size() - 1 ? Component.translatable("menu.wrights.rule_last") : null);
            }
        } else if (rule.take()) {
            int stack = stack(rule);
            if (tag.role() == ChestRole.DUMP) {
                int wait = tag.filter().taking().least(rule);
                parts.button("pick/now", new Area(X + 152, y, 62, ROW), text("right_away"), wait == 1, () -> waits(tag, one, 1)).tip(text("right_away_tip"));
                parts.button("pick/stack", new Area(X + 217, y, W - 217, ROW), text("wait_stack"), wait == stack && wait > 1, () -> waits(tag, one, stack)).tip(text("wait_stack_tip", stack));
            } else if (tag.brings()) {
                parts.button("pick/stack", new Area(X + 217, y, W - 217, ROW), text("stack"), keeps(one) == stack, () -> count(tag, one, stack)).tip(text("keep_stack_tip", stack));
            }
        }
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
        boolean fuel = fuel(tag);
        Component full = full(tag, fuel);
        // Those in the list that is shown have a light edge: with everything on, the remembered picks are not in use.
        List<Named> named = everything(tag) ? List.of() : named(tag, fuel);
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
                }).tip(stack.getHoverName().copy().append("\n").append(text(everything(tag) ? "bag_all_tip" : "bag_tip"))).lock(full);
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
        if (machine && into(tag, !fuels).has(x, y)) {
            put(tag, !fuels, stack);
        } else if (view(tag).has(x, y)) {
            put(tag, machine && fuels, stack);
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
        boolean fuel = fuel(tag);
        spots.put(view(tag), stack -> put(now(), fuel, stack));
        if (tag.role() == ChestRole.MACHINE) {
            // The other list can be dropped on too, without showing it first.
            spots.put(into(tag, !fuel), stack -> put(now(), !fuel, stack));
        }
        return spots;
    }

    /** The list of all items, and what is the same for every tag of the block. */
    private void other(MenuParts parts, SideTag tag) {
        int x = BAG_X + 9 * BAG_CELL + 8;
        int w = X + W - x;
        if (names(tag)) {
            boolean fuel = fuel(tag);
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
        choose(groups, groups ? "search_groups" : fuel ? "search_fuel" : "search_title", fuel ? ChestTag.MAX_FUELS : ChestFilter.MAX_RULES, tag -> everything(tag) ? List.of() : named(tag, fuel), (tag, rule) -> add(tag, fuel, rule));
    }

    /** Items that are never taken, whatever else is. */
    private void except() {
        choose(false, "search_except", ChestFilter.MAX_RULES, tag -> named(tag, false).stream().filter(one -> !one.rule().take()).toList(),
                (tag, rule) -> desk.send((rule.tag() ? RuleEdit.notTag(desk.at(), rule.id()) : RuleEdit.notThis(desk.at(), rule.id())).on(tag.id())));
    }

    /** The list of all items, to choose from. What is chosen already is taken off with another click. */
    private void choose(boolean groups, String title, int most, Function<SideTag, List<Named>> chosen, BiConsumer<SideTag, Rule> add) {
        if (frame == null) {
            return;
        }
        frame.open(new RouteItemsPage(RoutineWorld.live(), new ItemPicks() {
            @Override
            public Component title() {
                return text(title);
            }

            @Override
            public List<Rule> picked() {
                SideTag tag = now();
                return tag == null ? List.of() : chosen.apply(tag).stream().map(Named::rule).toList();
            }

            @Override
            public boolean has(Rule rule) {
                return picked().stream().anyMatch(rule::sameThing);
            }

            @Override
            public void toggle(Rule rule) {
                SideTag tag = now();
                if (tag != null) {
                    chosen.apply(tag).stream().filter(one -> one.rule().sameThing(rule)).findFirst().ifPresentOrElse(one -> drop(tag, one), () -> add.accept(tag, rule));
                }
            }

            @Override
            public int most() {
                return most;
            }
        }, groups));
    }
}
