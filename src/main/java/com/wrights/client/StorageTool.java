package com.wrights.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsConfig;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.FilterSummary;
import com.wrights.network.StoragePayloads;
import com.wrights.sound.ModSounds;

/**
 * The Storage task of the controller: look at a chest, scroll to a role and click to tag it. Also keeps the
 * player's tagged chests as the server last sent them, for the tags drawn over them.
 */
public final class StorageTool {
    /** The row of roles, left to right. The last one, null, takes the tag away. */
    static final ChestRole[] ROLES = {ChestRole.DUMP, ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.REQUEST, null};
    /** The same click is not sent again sooner than this. A held button repeats it. */
    private static final long REPEAT_MILLIS = 400L;

    private static List<StoragePayloads.TagView> tags = List.of();
    private static int picked = 1;
    private static BlockPos askedAt;
    private static int askedRole = -1;
    private static long askedWhen;

    private StorageTool() {
    }

    /** The server has chest sorting switched on. */
    static boolean allowed() {
        return WrightsConfig.chestSorting();
    }

    /** What the Shift list shows beside Storage while Chest Tags is not researched, or null when it is. */
    @Nullable
    static String lockedKey() {
        if (Minecraft.getInstance() == null) {
            // No game is running: a page drawn on its own, with nothing to lock.
            return null;
        }
        return BuildModes.lockedKey(com.wrights.logistics.StorageEdits.TAGS);
    }

    /** True when the Storage task can be taken up now: sorting is on and Chest Tags is researched. */
    static boolean usable() {
        return allowed() && lockedKey() == null;
    }

    /** "Needs research: Chest Tags" while tagging is locked, else null. */
    @Nullable
    static Component lockedWhy() {
        return lockedKey() == null ? null : com.wrights.research.Research.needs(com.wrights.logistics.StorageEdits.TAGS);
    }

    static boolean active() {
        return WrightsClientState.mode == WrightsClientState.Mode.STORAGE;
    }

    /** The server's list of this player's tagged chests near them. */
    public static void hear(List<StoragePayloads.TagView> heard) {
        tags = List.copyOf(heard);
        if (Minecraft.getInstance().screen instanceof StorageTweakScreen screen) {
            screen.heard();
        }
    }

    /**
     * Opens the Storage page for the net of the placed port at this block in the player's world: the one call behind
     * a port screen's Storage button. A port with no tagged chest yet opens the same page with an empty list and its
     * "+ Tag a chest" button.
     *
     * @return false when nothing opened: chest sorting is off or locked, or there is no world
     */
    public static boolean openPage(BlockPos port) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !usable()) {
            return false;
        }
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
        minecraft.setScreen(MainMenu.storage(net.minecraft.core.GlobalPos.of(minecraft.level.dimension(), port)));
        return true;
    }

    /**
     * Opens the Storage page without a port, as the main menu's Storage tab does: the page picks the player's first
     * net, a placed port's or their personal one.
     *
     * @return false when nothing opened: chest sorting is off or locked, or there is no world
     */
    public static boolean openPage() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !usable()) {
            return false;
        }
        MainMenu.open("storage");
        return true;
    }

    /**
     * How many tagged chests of the player's the server last told this client of: those in the world the player is
     * in, near them. Read from what the client already has; nothing is asked. 0 before the first answer.
     */
    public static int taggedCount() {
        return usable() ? tags.size() : 0;
    }

    /** The server's answer to the Storage page. */
    public static void hearPage(StoragePayloads.PageView view) {
        StoragePage.hear(view);
    }

    static List<StoragePayloads.TagView> tags() {
        return tags;
    }

    /** The tag of the chest at a block, asked through either half of a double chest. */
    @Nullable
    static StoragePayloads.TagView tagAt(BlockPos pos) {
        for (StoragePayloads.TagView tag : tags) {
            if (tag.pos().equals(pos) || tag.other().isPresent() && tag.other().get().equals(pos)) {
                return tag;
            }
        }
        return null;
    }

    static int picked() {
        return picked;
    }

    static boolean holdsItems(Level level, BlockPos pos) {
        return SelectionRenderer.isSupplyContainer(level, pos) || level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null) != null;
    }

    /** The chest the player looks at while the task is on, or null. */
    @Nullable
    static BlockPos aimed(Minecraft minecraft) {
        if (!active() || minecraft.level == null || minecraft.screen != null
                || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !holdsItems(minecraft.level, hit.getBlockPos())) {
            return null;
        }
        return hit.getBlockPos();
    }

    /** Plain scroll over a chest moves along the row of roles. False when the scroll is not for this. */
    static boolean scroll(Minecraft minecraft, int direction) {
        if (aimed(minecraft) == null) {
            return false;
        }
        picked = Math.floorMod(picked + direction, ROLES.length);
        UiSounds.play(ModSounds.UI_SELECT);
        return true;
    }

    /** A left-click on a chest sets the picked role, as a right-click does. False when the click is not for this. */
    static boolean click(Minecraft minecraft) {
        BlockPos pos = aimed(minecraft);
        if (pos == null) {
            return false;
        }
        set(pos);
        return true;
    }

    /** A right-click on a block: sets the picked role, or with Shift opens the chest's quick settings. */
    static void use(BlockPos pos, boolean shift) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (!holdsItems(minecraft.level, pos)) {
            minecraft.player.displayClientMessage(Component.translatable("commands.wrights.storage.not_storage"), true);
            return;
        }
        if (!shift) {
            set(pos);
            return;
        }
        StoragePayloads.TagView tag = tagAt(pos);
        if (tag == null) {
            minecraft.player.displayClientMessage(Component.translatable("hud.wrights.storage_tag_first"), true);
        } else {
            minecraft.setScreen(new StorageTweakScreen(tag.pos()));
        }
    }

    /** The role built into the chest at a block when it is one of the mod's own, else null. */
    @Nullable
    static ChestRole fixedRole(@Nullable Level level, BlockPos pos) {
        return level == null ? null : com.wrights.block.RoleChestBlock.fixedRole(level.getBlockState(pos));
    }

    private static void set(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        ChestRole fixed = fixedRole(minecraft.level, pos);
        if (fixed != null && ROLES[picked] != fixed) {
            // The server would refuse it too; saying so here saves the trip.
            if (minecraft.player != null) {
                minecraft.player.displayClientMessage(Component.translatable("commands.wrights.storage.role_fixed"), true);
            }
            return;
        }
        long now = net.minecraft.Util.getMillis();
        if (pos.equals(askedAt) && askedRole == picked && now - askedWhen < REPEAT_MILLIS) {
            askedWhen = now;
            return;
        }
        askedAt = pos.immutable();
        askedRole = picked;
        askedWhen = now;
        UiSounds.play(ModSounds.UI_CLICK);
        PacketDistributor.sendToServer(new StoragePayloads.SetRole(pos, ROLES[picked]));
    }

    /** The colour of a role, also of "No tag" (null). */
    static int color(@Nullable ChestRole role) {
        if (role == null) {
            return HoloStyle.MUTED;
        }
        return switch (role) {
            case DUMP -> 0xFFD98BFF;
            case STORAGE -> 0xFFF5D04A;
            case SUPPLY -> 0xFF5FE08A;
            case REQUEST -> 0xFF39D5F0;
        };
    }

    /** The hologram that stands for a role. */
    static String icon(@Nullable ChestRole role) {
        if (role == null) {
            return "circle";
        }
        return switch (role) {
            case DUMP -> "pit";
            case STORAGE -> "box";
            case SUPPLY -> "cube";
            case REQUEST -> "copy";
        };
    }

    /** A small mark for a role where there is no room for its hologram. */
    static String mark(ChestRole role) {
        return switch (role) {
            case DUMP -> "\u25BC";
            case STORAGE -> "\u25A0";
            case SUPPLY -> "\u25B2";
            case REQUEST -> "\u25C6";
        };
    }

    static String nameKey(@Nullable ChestRole role) {
        return "hud.wrights.storage_role_" + (role == null ? "none" : role.id());
    }

    /** What the chest is for in a few words, or null for a role that needs none. */
    @Nullable
    static Component summary(StoragePayloads.TagView tag) {
        FilterSummary.Summary summary = FilterSummary.of(tag.role(), tag.filter(), StorageTool::itemName, StorageTool::allOf);
        if (summary.kind() == FilterSummary.Kind.NONE) {
            return null;
        }
        return Component.literal(summary.text(Component.translatable("hud.wrights.storage_anything").getString(),
                Component.translatable("hud.wrights.storage_nothing").getString()));
    }

    static String itemName(ResourceLocation id) {
        return BuiltInRegistries.ITEM.get(id).getDescription().getString();
    }

    /** A readable name for an item tag, in small letters: "ingots", "iron ingots". The game's own name for it when it has one. */
    static String tagName(ResourceLocation tag) {
        String key = "tag.item." + tag.getNamespace() + "." + tag.getPath().replace('/', '.');
        if (net.minecraft.client.resources.language.I18n.exists(key)) {
            return net.minecraft.client.resources.language.I18n.get(key).toLowerCase(java.util.Locale.ROOT);
        }
        return com.wrights.logistics.TagChoices.nameFromId(tag);
    }

    /** "all ingots": a tag as it is said in a line of plain words. */
    static String allOf(ResourceLocation tag) {
        return Component.translatable("menu.wrights.rule_all", tagName(tag)).getString();
    }

    /** The items in an item tag, by id. Empty for a tag the game does not know. */
    static java.util.Set<ResourceLocation> tagItems(ResourceLocation tag) {
        java.util.Set<ResourceLocation> items = new java.util.LinkedHashSet<>();
        BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag))
                .ifPresent(named -> named.forEach(holder -> items.add(BuiltInRegistries.ITEM.getKey(holder.value()))));
        return items;
    }

    /** The item tags to offer for an item, the most useful first. */
    static List<com.wrights.logistics.TagChoices.Choice> tagsOf(ResourceLocation item) {
        List<com.wrights.logistics.TagChoices.Choice> tags = new java.util.ArrayList<>();
        BuiltInRegistries.ITEM.get(item).builtInRegistryHolder().tags()
                .forEach(tag -> tags.add(new com.wrights.logistics.TagChoices.Choice(tag.location(), tagItems(tag.location()).size())));
        return com.wrights.logistics.TagChoices.offer(tags);
    }

    /** The picture of a rule: its item, or the first item of its tag. Empty for a tag with nothing in it. */
    static net.minecraft.world.item.ItemStack ruleIcon(com.wrights.logistics.ChestFilter.Rule rule) {
        if (!rule.tag()) {
            return new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.get(rule.id()));
        }
        for (ResourceLocation item : tagItems(rule.id())) {
            return new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.get(item));
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }
}
