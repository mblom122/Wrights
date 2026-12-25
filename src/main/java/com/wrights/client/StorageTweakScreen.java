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
import com.wrights.network.StoragePayloads;

/**
 * Shift+right-click quick settings of a tagged chest: its role, what a storage chest takes, what a request
 * chest asks for, its priority, and Remove tag. Every change is asked of the server; the rows show what it answers.
 */
public class StorageTweakScreen extends QuickEditScreen {
    private static final int MOST_WANTED = 27 * 64;
    private final BlockPos pos;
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
    }

    /** The server sent the tags again. A chest that lost its tag has nothing left to set. */
    void heard() {
        changed();
    }

    @Override
    void addRows() {
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        // One of the mod's own chests has its role built in, and shows that one role: the others are not locked, they are not there.
        ChestRole own = this.minecraft == null ? null : StorageTool.fixedRole(this.minecraft.level, pos);
        boolean fixed = own != null;
        List<Tile> roles = new ArrayList<>();
        boolean machine = this.minecraft != null && StorageTool.machine(this.minecraft.level, pos);
        for (ChestRole role : StorageClicks.roles(own, machine)) {
            roles.add(new Tile(StorageTool.nameKey(role), StorageTool.icon(role), tag != null && tag.role() == role, null, () -> send(new StoragePayloads.SetRole(pos, role))));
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
        info(Component.translatable("hud.wrights.storage_role_tip_" + tag.role().id()), null, null);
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
                        () -> send(new StoragePayloads.FuelEdit(at, StoragePayloads.FuelEdit.REMOVE, java.util.Optional.of(fuel))));
            }
            if (!tag.fuel().equals(com.wrights.logistics.ChestTag.DEFAULT_FUEL)) {
                info(Component.translatable("menu.wrights.fuel_usual"), null, () -> send(new StoragePayloads.FuelEdit(at, StoragePayloads.FuelEdit.USUAL, java.util.Optional.empty())));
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
                        () -> wanted(id), count -> send(new StoragePayloads.SetWant(pos, id, Math.clamp(count, 0, MOST_WANTED))));
            }
            info(Component.translatable("menu.wrights.storage_request_explain"), null, null);
            items(requests(filter));
        }
        stepper("menu.wrights.storage_priority", -9, 9, () -> priority(), value -> send(new StoragePayloads.SetPriority(pos, Math.clamp(value, -9, 9))));
        if (!fixed) {
            buttons(new Action("menu.wrights.storage_remove", true, null, () -> {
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
                    () -> send(StoragePayloads.RuleEdit.flip(at, index)), () -> send(StoragePayloads.RuleEdit.move(at, index, index - 1)),
                    () -> send(StoragePayloads.RuleEdit.move(at, index, index + 1)), () -> send(StoragePayloads.RuleEdit.remove(at, index))));
            if (!rule.tag() && rule.id().equals(added)) {
                for (com.wrights.logistics.TagChoices.Choice choice : StorageTool.tagsOf(rule.id())) {
                    info(Component.translatable("menu.wrights.rule_to_tag", Component.translatable("menu.wrights.rule_all_count", StorageTool.tagName(choice.tag()), choice.count())),
                            null, () -> send(StoragePayloads.RuleEdit.toTag(at, index, choice.tag())));
                }
            }
        }
    }

    private Option mode(ChestFilter filter, ChestFilter.Mode mode) {
        return new Option("menu.wrights.storage_mode_" + mode.id(), filter.mode() == mode,
                () -> send(new StoragePayloads.SetFilter(pos, mode, List.copyOf(filter.items()), List.copyOf(filter.tags()))));
    }

    private int wanted(ResourceLocation id) {
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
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
                send(own || !notting ? new StoragePayloads.PageToggle(at, id) : StoragePayloads.RuleEdit.notThis(at, id));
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
                    () -> send(new StoragePayloads.FuelEdit(at, on ? StoragePayloads.FuelEdit.REMOVE : StoragePayloads.FuelEdit.ADD, java.util.Optional.of(id)))));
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
                        () -> send(new StoragePayloads.SetWant(pos, id, item.getDefaultMaxStackSize()))));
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
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        ChestRole role = tag == null ? null : tag.role();
        return new Subject(path("hud.wrights.main_routines", "hud.wrights.hold_storage"), Component.translatable(StorageTool.nameKey(role)),
                StorageTool.icon(role), Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()), null);
    }
}
