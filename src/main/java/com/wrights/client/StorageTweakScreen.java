package com.wrights.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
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

    StorageTweakScreen(BlockPos pos) {
        super("screen.wrights.storage_tweak_title", "screen.wrights.storage_tweak_hint");
        this.pos = pos.immutable();
    }

    /** The server sent the tags again. A chest that lost its tag has nothing left to set. */
    void heard() {
        if (StorageTool.tagAt(pos) == null) {
            Minecraft.getInstance().setScreen(null);
        } else {
            changed();
        }
    }

    @Override
    void addRows() {
        StoragePayloads.TagView tag = StorageTool.tagAt(pos);
        if (tag == null) {
            return;
        }
        // One of the mod's own chests has its role built in.
        boolean fixed = this.minecraft != null && StorageTool.fixedRole(this.minecraft.level, pos) != null;
        List<Tile> roles = new ArrayList<>();
        for (ChestRole role : ChestRole.values()) {
            roles.add(new Tile(StorageTool.nameKey(role), StorageTool.icon(role), tag.role() == role,
                    fixed && tag.role() != role ? "commands.wrights.storage.role_fixed" : null,
                    () -> send(new StoragePayloads.SetRole(pos, role))));
        }
        tiles(roles);
        ChestFilter filter = tag.filter();
        if (tag.role() == ChestRole.STORAGE) {
            choice("menu.wrights.storage_takes", "menu.wrights.storage_takes_tip",
                    mode(filter, ChestFilter.Mode.REMEMBER), mode(filter, ChestFilter.Mode.PICK), mode(filter, ChestFilter.Mode.ANY));
            if (filter.mode() == ChestFilter.Mode.PICK) {
                info(Component.translatable("menu.wrights.storage_pick_explain"), null, null);
                items(picks(filter));
            } else if (filter.mode() == ChestFilter.Mode.REMEMBER) {
                Component seen = StorageTool.summary(tag);
                info(Component.translatable("menu.wrights.storage_remembers", seen == null ? Component.empty() : seen), null, null);
            }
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
        buttons(new Action("menu.wrights.storage_remove", !fixed, fixed ? "commands.wrights.storage.role_fixed" : null, () -> {
            send(new StoragePayloads.SetRole(pos, null));
            this.minecraft.setScreen(null);
        }));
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
        for (ResourceLocation id : offered(filter.items())) {
            boolean on = filter.items().contains(id);
            choices.add(new ItemChoice(BuiltInRegistries.ITEM.get(id).getDefaultInstance(), on, () -> {
                Set<ResourceLocation> next = new LinkedHashSet<>(filter.items());
                if (on) {
                    next.remove(id);
                } else {
                    next.add(id);
                }
                send(new StoragePayloads.SetFilter(pos, ChestFilter.Mode.PICK, List.copyOf(next), List.copyOf(filter.tags())));
            }));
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
        return new Subject(path("hud.wrights.hold_wrights", "hud.wrights.hold_storage"), Component.translatable(StorageTool.nameKey(role)),
                StorageTool.icon(role), Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()), null);
    }
}
