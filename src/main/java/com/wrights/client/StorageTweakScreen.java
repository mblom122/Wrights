package com.wrights.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.SideClicks;
import com.wrights.logistics.SideTag;
import com.wrights.network.StoragePayloads;

/**
 * Shift+right-click quick settings of a tagged chest: its role, what a storage chest takes, what a request
 * chest asks for, its priority, and Remove tag. Every change is asked of the server; the rows show what it answers.
 */
public class StorageTweakScreen extends QuickEditScreen {
    private static final int MOST_WANTED = 27 * 64;
    private final BlockPos pos;
    /** The number of the tag that is shown, of a block with tags for its sides. 0 for the one tag of a whole block. */
    private int shown;
    /** The side that was looked at when the screen opened: a new tag is for that one. */
    private final net.minecraft.core.Direction face;
    /** The roles are shown to pick what a new tag is. */
    private boolean adding;
    /** The numbers of the tags when a new one was asked for: the one that comes is shown at once. */
    @javax.annotation.Nullable
    private Set<Integer> before;
    /** A click on a carried item makes a "Not" rule at the top, not a "Take" rule at the bottom. */
    private boolean notting;
    /** A click on a carried item marks it as a fuel of the machine, not as something it is fed. */
    private boolean fueling;
    /** The item a rule was last added for; its tags are offered under its rule. */
    @javax.annotation.Nullable
    private ResourceLocation added;

    StorageTweakScreen(BlockPos pos) {
        super("screen.wrights.storage_tweak_title", "screen.wrights.storage_tweak_hint");
        this.pos = pos.immutable();
        Minecraft game = Minecraft.getInstance();
        this.face = game != null && game.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(pos) ? hit.getDirection() : net.minecraft.core.Direction.UP;
        StorageSides.Aim aim = game == null || game.level == null || StorageTool.fixedRole(game.level, pos) != null ? null : StorageSides.aim(game, pos);
        if (aim != null) {
            // The tag of the picked role on the side looked at, else the one that is there.
            this.shown = aim.attack(StorageTool.pick().role()).tag();
        }
    }

    /** The tag of the whole block, or of its sides the one that is shown. */
    private StoragePayloads.TagView tag() {
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        SideTag part = tag == null || !tag.sided() ? null : part(tag);
        return part == null ? tag : tag.view(part);
    }

    private SideTag part(StoragePayloads.TagView tag) {
        return tag.tags().stream().filter(part -> part.id() == shown).findFirst().orElse(tag.tags().getFirst());
    }

    /** The list of the block's tags, and the sides of the one that is shown. Only on a block with sides, as a furnace has. */
    private void sides(@javax.annotation.Nullable StoragePayloads.TagView whole, boolean machine) {
        List<SideTag> tags = whole == null || whole.role() == ChestRole.STORAGE ? List.of() : whole.tags();
        if (before != null && tags.size() > before.size()) {
            tags.stream().filter(part -> !before.contains(part.id())).findFirst().ifPresent(part -> shown = part.id());
            before = null;
        }
        if (whole != null && !tags.isEmpty()) {
            SideTag now = part(whole);
            shown = now.id();
            info(Component.translatable("menu.wrights.side_tags"), null, null);
            for (SideTag part : tags) {
                boolean on = part.id() == shown;
                Component title = StorageSides.title(this.minecraft.level, pos, part);
                Component told = StorageTool.summary(whole.view(part));
                info(Component.literal(on ? "\u25B6 " : "   ").append(title).append(told == null || !part.told() ? Component.empty() : Component.literal(" (").append(told).append(")")),
                        on ? null : "menu.wrights.side_switch_tip", on ? null : () -> {
                            shown = part.id();
                            adding = false;
                            changed();
                        });
            }
            buttons(new Action("menu.wrights.side_add", tags.size() < SideTag.MOST, "menu.wrights.side_add_tip", () -> {
                adding = !adding;
                changed();
            }), new Action("menu.wrights.side_remove", true, null, () -> send(StoragePayloads.SideEdit.remove(pos, now.id()))));
            if (adding) {
                info(Component.translatable("menu.wrights.side_pick_new"), null, null);
                tiles(ofSides(machine, role -> false, role -> {
                    before = tags.stream().map(SideTag::id).collect(java.util.stream.Collectors.toSet());
                    adding = false;
                    boolean open = MachineAccess.open(this.minecraft.level, pos, face);
                    send(StoragePayloads.SideEdit.add(pos, role, SideClicks.sides(role, face, MachineAccess.known(this.minecraft.level, pos), open)));
                }));
                return;
            }
            info(Component.translatable("menu.wrights.side_uses", Component.translatable(StorageTool.nameKey(now.role()))), null, null);
            List<Option> options = new ArrayList<>();
            options.add(new Option("menu.wrights.side_face_all", now.everySide(), () -> send(StoragePayloads.SideEdit.sides(pos, now.id(), now.everySide() ? SideTag.bit(face) : SideTag.ALL))));
            var block = this.minecraft.level.getBlockState(pos);
            for (net.minecraft.core.Direction side : com.wrights.logistics.StorageEdits.SIDE_ORDER) {
                options.add(new Option(com.wrights.logistics.StorageEdits.sideKey(block, side).replace("hud.wrights.side_", "menu.wrights.side_face_"), now.on(side), () -> {
                    int next = now.sides() ^ SideTag.bit(side);
                    if (next == 0) {
                        // A tag is taken away with its own button, not by its last side here.
                        this.minecraft.player.displayClientMessage(Component.translatable("menu.wrights.side_last"), true);
                    } else {
                        send(StoragePayloads.SideEdit.sides(pos, now.id(), next));
                    }
                }));
            }
            switches(4, options);
        }
    }

    /** The roles a tag for some of a block's sides can have. */
    private List<Tile> ofSides(boolean machine, java.util.function.Predicate<ChestRole> on, java.util.function.Consumer<ChestRole> pick) {
        List<Tile> tiles = new ArrayList<>();
        for (ChestRole role : StorageClicks.roles(null, machine)) {
            if (role != ChestRole.STORAGE) {
                tiles.add(new Tile(StorageTool.nameKey(role), StorageTool.icon(role), on.test(role), null, () -> pick.accept(role)));
            }
        }
        return tiles;
    }

    /** The server sent the tags again. A chest that lost its tag has nothing left to set. */
    void heard() {
        changed();
    }

    @Override
    void addRows() {
        StoragePayloads.TagView whole = StorageTool.tagAt(pos);
        // One of the mod's own chests has its role built in, and shows that one role: the others are not locked, they are not there.
        ChestRole own = this.minecraft == null ? null : StorageTool.fixedRole(this.minecraft.level, pos);
        boolean fixed = own != null;
        boolean machine = this.minecraft != null && StorageTool.machine(this.minecraft.level, pos);
        boolean sides = !fixed && this.minecraft != null && MachineAccess.sided(this.minecraft.level, pos);
        if (sides) {
            sides(whole, machine);
            if (adding && whole != null) {
                return;
            }
        }
        StoragePayloads.TagView tag = tag();
        List<Tile> roles = new ArrayList<>();
        if (sides && whole != null && whole.sided()) {
            roles.addAll(ofSides(machine, role -> tag.role() == role, role -> send(StoragePayloads.SideEdit.role(pos, shown, role))));
        } else {
            for (ChestRole role : StorageClicks.roles(own, machine)) {
                // Storage is always the whole block, and a machine knows its sides. The others are for the side that was looked at.
                boolean bySide = sides && tag == null && role != ChestRole.STORAGE && role != ChestRole.MACHINE;
                roles.add(new Tile(StorageTool.nameKey(role), StorageTool.icon(role), tag != null && tag.role() == role, null,
                        () -> send(bySide ? StoragePayloads.SideEdit.click(pos, role, face) : new StoragePayloads.SetRole(pos, role))));
            }
        }
        tiles(roles);
        if (tag == null) {
            // No tag yet: picking a role is tagging the chest.
            info(Component.translatable("menu.wrights.storage_pick_role"), null, null);
            for (ChestRole role : StorageClicks.roles(own, machine)) {
                info(Component.translatable("hud.wrights.storage_role_tip_" + role.id()), null, null);
            }
            return;
        }
        int part = whole.sided() ? shown : 0;
        info(Component.translatable((part == 0 ? "hud.wrights.storage_role_tip_" : "hud.wrights.side_tip_") + tag.role().id()), null, null);
        if (fixed) {
            info(Component.translatable("commands.wrights.storage.role_fixed_named", this.minecraft.level.getBlockState(pos).getBlock().getName()), null, null);
        }
        ChestFilter filter = tag.filter();
        if (tag.role() == ChestRole.STORAGE) {
            choice("menu.wrights.storage_takes", "menu.wrights.storage_takes_tip",
                    mode(filter, ChestFilter.Mode.REMEMBER), mode(filter, ChestFilter.Mode.PICK), mode(filter, ChestFilter.Mode.ANY));
            if (filter.mode() == ChestFilter.Mode.PICK) {
                rules(filter, true);
                info(Component.translatable("menu.wrights.storage_pick_explain"), null, null);
                choice("menu.wrights.rule_click_adds", "menu.wrights.rule_not_this_tip",
                        new Option("menu.wrights.rule_take", !notting, () -> {
                            notting = false;
                            changed();
                        }),
                        new Option("menu.wrights.rule_not", notting, () -> {
                            notting = true;
                            changed();
                        }));
                items(picks(filter));
            } else if (filter.mode() == ChestFilter.Mode.REMEMBER) {
                Component seen = StorageTool.summary(tag);
                info(Component.translatable("menu.wrights.storage_remembers", seen == null ? Component.empty() : seen), null, null);
            }
        } else if (tag.role() == ChestRole.MACHINE) {
            // What it is fed and what it burns in plain words first, then the rules, the fuels and the items to click.
            Component fed = StorageTool.summary(tag);
            info(Component.translatable(filter.rules().isEmpty() ? "menu.wrights.feed_nothing" : "menu.wrights.feed_list", fed == null ? Component.empty() : fed), null, null);
            Component burns = StorageTool.fuels(tag);
            info(burns == null ? Component.translatable("menu.wrights.fuel_none") : Component.translatable("menu.wrights.fuel_list", burns), null, null);
            rules(filter, false);
            GlobalPos at = GlobalPos.of(this.minecraft.level.dimension(), pos);
            for (ResourceLocation fuel : tag.fuel()) {
                info(Component.translatable("menu.wrights.fuel_line", StorageTool.itemName(fuel)), "menu.wrights.fuel_remove_tip",
                        () -> send(new StoragePayloads.FuelEdit(at, StoragePayloads.FuelEdit.REMOVE, java.util.Optional.of(fuel), part)));
            }
            if (!tag.fuel().equals(com.wrights.logistics.ChestTag.DEFAULT_FUEL)) {
                info(Component.translatable("menu.wrights.fuel_usual"), null, () -> send(new StoragePayloads.FuelEdit(at, StoragePayloads.FuelEdit.USUAL, java.util.Optional.empty(), part)));
            }
            info(Component.translatable("menu.wrights.machine_explain"), null, null);
            choice("menu.wrights.rule_click_adds", "menu.wrights.machine_click_tip",
                    new Option("menu.wrights.rule_feed", !notting && !fueling, () -> {
                        notting = false;
                        fueling = false;
                        changed();
                    }),
                    new Option("menu.wrights.rule_not", notting && !fueling, () -> {
                        notting = true;
                        fueling = false;
                        changed();
                    }),
                    new Option("menu.wrights.rule_fuel", fueling, () -> {
                        fueling = true;
                        changed();
                    }));
            items(fueling ? fuels(tag, at) : picks(filter));
        } else if (tag.role() == ChestRole.REQUEST) {
            for (Map.Entry<ResourceLocation, Integer> line : filter.wanted().entrySet()) {
                ResourceLocation id = line.getKey();
                stepper(BuiltInRegistries.ITEM.get(id).getDescriptionId(), 0, MOST_WANTED,
                        () -> wanted(id), count -> send(new StoragePayloads.SetWant(pos, id, Math.clamp(count, 0, MOST_WANTED), part)));
            }
            info(Component.translatable("menu.wrights.storage_request_explain"), null, null);
            items(requests(filter));
        } else if (part != 0) {
            // What a Dump or Supply tag gives. Without a rule it is everything.
            if (filter.rules().isEmpty()) {
                info(Component.translatable("menu.wrights.side_gives_all"), null, null);
            } else {
                rules(filter, true);
            }
            items(picks(filter));
        }
        stepper("menu.wrights.storage_priority", -9, 9, () -> priority(), value -> send(new StoragePayloads.SetPriority(pos, Math.clamp(value, -9, 9))));
        // A block with sides has a button for the tag that is shown, up at the list.
        if (!fixed && (part != 0 ? whole.tags().size() > 1 : !sides || whole.role() == ChestRole.STORAGE)) {
            buttons(new Action(part == 0 ? "menu.wrights.storage_remove" : "menu.wrights.side_remove_all", true, null, () -> {
                send(new StoragePayloads.SetRole(pos, null));
                this.minecraft.setScreen(null);
            }));
        }
    }

    /** The rules from the top, what they come to in plain words, and the tags the rule last added could cover instead. */
    private void rules(ChestFilter filter, boolean plain) {
        GlobalPos at = GlobalPos.of(this.minecraft.level.dimension(), pos);
        List<ChestFilter.Rule> rules = filter.rules();
        boolean[] dead = com.wrights.logistics.FilterRules.neverReached(rules, StorageTool::tagItems);
        if (plain) {
            info(StoragePage.plain(filter, StoragePage.live()), null, null);
        }
        for (int i = 0; i < rules.size(); i++) {
            ChestFilter.Rule rule = rules.get(i);
            int index = i;
            Component name = Component.literal(StoragePage.ruleName(rule, StoragePage.live()));
            rule(new RuleLine(StorageTool.ruleIcon(rule), name, rule.take(), dead[i], i == 0, i == rules.size() - 1, dead[i] ? "menu.wrights.rule_never" : null,
                    () -> send(StoragePayloads.RuleEdit.flip(at, index).on(number())), () -> send(StoragePayloads.RuleEdit.move(at, index, index - 1).on(number())),
                    () -> send(StoragePayloads.RuleEdit.move(at, index, index + 1).on(number())), () -> send(StoragePayloads.RuleEdit.remove(at, index).on(number()))));
            if (!rule.tag() && rule.id().equals(added)) {
                for (com.wrights.logistics.TagChoices.Choice choice : StorageTool.tagsOf(rule.id())) {
                    info(Component.translatable("menu.wrights.rule_to_tag", Component.translatable("menu.wrights.rule_all_count", StorageTool.tagName(choice.tag()), choice.count())),
                            null, () -> send(StoragePayloads.RuleEdit.toTag(at, index, choice.tag()).on(number())));
                }
            }
        }
    }

    private Option mode(ChestFilter filter, ChestFilter.Mode mode) {
        return new Option("menu.wrights.storage_mode_" + mode.id(), filter.mode() == mode,
                () -> send(new StoragePayloads.SetFilter(pos, mode, List.copyOf(filter.items()), List.copyOf(filter.tags()))));
    }

    /** The number the server knows the shown tag by. */
    private int number() {
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        return tag != null && tag.sided() ? shown : 0;
    }

    private int wanted(ResourceLocation id) {
        StoragePayloads.TagView tag = tag();
        return tag == null ? 0 : tag.filter().wanted(id);
    }

    private int priority() {
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        return tag == null ? 0 : tag.priority();
    }

    /** The picked items first, then the kinds of item the player carries. A click switches one on or off. */
    private List<ItemChoice> picks(ChestFilter filter) {
        List<ItemChoice> choices = new ArrayList<>();
        GlobalPos at = GlobalPos.of(this.minecraft.level.dimension(), pos);
        for (ResourceLocation id : offered(Set.of())) {
            // Lit when the rules take it. A click adds a rule for the item, or removes the one it has.
            boolean own = filter.rules().stream().anyMatch(rule -> !rule.tag() && rule.id().equals(id));
            boolean on = filter.match(id, tag -> StorageTool.tagItems(tag).contains(id)).taken();
            choices.add(new ItemChoice(BuiltInRegistries.ITEM.get(id).getDefaultInstance(), on, () -> {
                added = own ? null : id;
                send(own || !notting ? new StoragePayloads.PageToggle(at, id, number()) : StoragePayloads.RuleEdit.notThis(at, id).on(number()));
            }));
        }
        return choices;
    }

    /** The kinds of item the player carries. Lit when the machine burns it; a click marks it as a fuel, or takes the mark away. */
    private List<ItemChoice> fuels(StoragePayloads.TagView tag, GlobalPos at) {
        List<ItemChoice> choices = new ArrayList<>();
        for (ResourceLocation id : offered(Set.copyOf(tag.fuel()))) {
            boolean on = tag.fuel().contains(id);
            choices.add(new ItemChoice(BuiltInRegistries.ITEM.get(id).getDefaultInstance(), on,
                    () -> send(new StoragePayloads.FuelEdit(at, on ? StoragePayloads.FuelEdit.REMOVE : StoragePayloads.FuelEdit.ADD, java.util.Optional.of(id), number()))));
        }
        return choices;
    }

    /** The kinds of item the player carries that the chest does not ask for yet. A click asks for a stack of it. */
    private List<ItemChoice> requests(ChestFilter filter) {
        List<ItemChoice> choices = new ArrayList<>();
        for (ResourceLocation id : offered(Set.of())) {
            if (filter.wanted(id) == 0) {
                Item item = BuiltInRegistries.ITEM.get(id);
                choices.add(new ItemChoice(item.getDefaultInstance(), false,
                        () -> send(new StoragePayloads.SetWant(pos, id, item.getDefaultMaxStackSize(), number()))));
            }
        }
        return choices;
    }

    private static List<ResourceLocation> offered(Set<ResourceLocation> first) {
        Set<ResourceLocation> ids = new LinkedHashSet<>(first);
        var player = Minecraft.getInstance().player;
        if (player != null) {
            for (ItemStack stack : player.getInventory().items) {
                if (!stack.isEmpty() && !(stack.getItem() instanceof com.wrights.item.ControllerItem)) {
                    ids.add(BuiltInRegistries.ITEM.getKey(stack.getItem()));
                }
            }
        }
        ids.removeIf(id -> BuiltInRegistries.ITEM.get(id) == Items.AIR);
        return List.copyOf(ids);
    }

    private static void send(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    @Override
    Subject subject() {
        StoragePayloads.TagView tag = tag();
        ChestRole role = tag == null ? null : tag.role();
        return new Subject(path("hud.wrights.hold_storage"), Component.translatable(StorageTool.nameKey(role)),
                StorageTool.icon(role), Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()), null);
    }
}
