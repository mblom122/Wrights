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
import com.wrights.platform.Players;
import com.wrights.sound.ModSounds;

/**
 * The Storage task of the controller: look at a chest, scroll to a role and click to tag it. Also keeps the
 * player's tagged chests as the server last sent them, for the tags drawn over them.
 */
public final class StorageTool {
    /** The row of roles, left to right. The last one, null, takes the tag away. */
    static final ChestRole[] ROLES = {ChestRole.DUMP, ChestRole.STORAGE, ChestRole.SUPPLY, ChestRole.REQUEST, ChestRole.MACHINE, null};
    /** The same click is not sent again sooner than this. A held button repeats it. */
    private static final long REPEAT_MILLIS = 400L;

    private static List<StoragePayloads.TagView> tags = List.of();
    private static java.util.Map<net.minecraft.core.GlobalPos, StoragePayloads.WaitView> waits = java.util.Map.of();
    static final String WAIT_MARK = "\u26A0";
    static final int WAIT_WARN = 0xFFFFD24A;
    static final int WAIT_TOLD = 0xFFB8C4D0;
    /** The place in the row, or -1 before it is read from the settings. */
    private static int picked = -1;
    private static BlockPos askedAt;
    /** A second left-click within this long takes away a tag that carries settings. */
    private static final long WARN_MILLIS = 3000L;
    private static BlockPos warnedAt;
    private static int warnedTag;
    @Nullable
    private static net.minecraft.core.Direction askedFace;
    private static long warnedWhen;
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

    /** The server's list of this player's chests that have work waiting and nobody doing it. */
    public static void hearWaits(List<StoragePayloads.WaitView> heard) {
        java.util.Map<net.minecraft.core.GlobalPos, StoragePayloads.WaitView> next = new java.util.LinkedHashMap<>();
        for (StoragePayloads.WaitView wait : heard) {
            next.put(wait.pos(), wait);
        }
        waits = next;
    }

    /** All the player's chests in numbers, as the server last said. Null before the first answer. */
    @Nullable
    private static com.wrights.logistics.StorageBoard.Counts counts;

    public static void hearCounts(com.wrights.logistics.StorageBoard.Counts heard) {
        counts = heard;
    }

    @Nullable
    static com.wrights.logistics.StorageBoard.Counts counts() {
        return usable() ? counts : null;
    }

    /** Asks the server for {@link #counts}, when the player can have chests at all. */
    static void askCounts() {
        if (Minecraft.getInstance() != null && Minecraft.getInstance().getConnection() != null && usable()) {
            PacketDistributor.sendToServer(new StoragePayloads.CountAsk());
        }
    }

    /** Every chest of the player's that waits, as the server last said. */
    static java.util.Collection<StoragePayloads.WaitView> waits() {
        return waits.values();
    }

    /** Another world: nothing the last one said is true here. */
    static void forget() {
        counts = null;
        waits = java.util.Map.of();
    }

    /** Why the chest waits, or null when it does not. */
    @Nullable
    static StoragePayloads.WaitView waiting(net.minecraft.core.GlobalPos chest) {
        return waits.get(chest);
    }

    /** As {@link #waiting(net.minecraft.core.GlobalPos)}, for a chest in the world the player is in. */
    @Nullable
    static StoragePayloads.WaitView waiting(BlockPos chest) {
        Minecraft minecraft = Minecraft.getInstance();
        return waits.isEmpty() || minecraft == null || minecraft.level == null ? null : waits.get(net.minecraft.core.GlobalPos.of(minecraft.level.dimension(), chest));
    }

    /** The sentence for a waiting chest: "No wrights in the Wrightport.", "No Storage chest takes Stone." */
    static Component waitText(StoragePayloads.WaitView wait, java.util.function.Function<ResourceLocation, String> itemName) {
        return Component.translatable(wait.reason().key(), wait.reason().namesTime() ? String.valueOf(wait.minutes()) : wait.item().map(itemName).orElse(""));
    }

    /** The sentence with its mark before it: a warning sign for a fault, none for a crew that is only busy. */
    static Component waitLine(StoragePayloads.WaitView wait, java.util.function.Function<ResourceLocation, String> itemName) {
        Component text = waitText(wait, itemName);
        return wait.reason().warns() ? Component.literal(WAIT_MARK + " ").append(text) : text;
    }

    /** Yellow for a fault the player can put right, plain for a crew that is only busy. */
    static int waitColor(StoragePayloads.WaitView wait) {
        return wait.reason().warns() ? WAIT_WARN : WAIT_TOLD;
    }

    /** The server's list of this player's tagged chests near them. */
    public static void hear(List<StoragePayloads.TagView> heard) {
        tags = List.copyOf(heard);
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

    /** One page of what the digital storage holds. */
    public static void hearDigital(StoragePayloads.DigitalView view) {
        StoragePage.hear(view);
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
        if (picked < 0) {
            picked = Math.floorMod(com.wrights.WrightsClientConfig.lastRole(), ROLES.length);
        }
        return picked;
    }

    static boolean holdsItems(Level level, BlockPos pos) {
        if (SelectionRenderer.isSupplyContainer(level, pos) || level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null) != null) {
            return true;
        }
        // Some machines show their items only to one side or another.
        return level.getBlockEntity(pos) != null && java.util.Arrays.stream(net.minecraft.core.Direction.values()).anyMatch(side -> com.wrights.logistics.MachineAccess.open(level, pos, side));
    }

    /** A Wrightport or a Research Lab: a click opens its own screen whatever tool is out, so it cannot be tagged with one. */
    private static boolean ownScreen(Level level, BlockPos pos) {
        return com.wrights.block.WrightportBlock.isPort(level, pos) || level.getBlockState(pos).getBlock() instanceof com.wrights.block.ResearchLabBlock;
    }

    /** The chest the player looks at while the task is on, or null. */
    @Nullable
    static BlockPos aimed(Minecraft minecraft) {
        if (!active() || minecraft.level == null || minecraft.screen != null || minecraft.hitResult instanceof BlockHitResult own && ownScreen(minecraft.level, own.getBlockPos())
                || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !holdsItems(minecraft.level, hit.getBlockPos())) {
            return null;
        }
        return hit.getBlockPos();
    }

    /**
     * Shift + scroll with the task on moves along the row of roles, see {@link StorageClicks#wheelPicksRole}. False
     * when the task is not on, and the scroll is not for this.
     */
    static boolean scroll(Minecraft minecraft, int direction) {
        BlockPos pos = aimed(minecraft);
        if (pos == null && !active()) {
            return false;
        }
        if (pos != null && fixedRole(minecraft.level, pos) != null) {
            // Its role is built in. The scroll is taken, so that it does not move the hotbar instead, and changes nothing.
            return true;
        }
        pick(picked() + direction);
        if (pos == null) {
            // The row of roles is not on the screen there, so a line says which it is now.
            WrightsClientState.styleHudTicks = WrightsClientState.STYLE_HUD_TICKS;
            WrightsClientState.styleAnnounce = true;
        }
        UiSounds.play(ModSounds.UI_SELECT);
        return true;
    }

    /** What the row has picked. */
    static StorageClicks.Pick pick() {
        return StorageClicks.Pick.of(ROLES[picked()]);
    }

    /** Picks a place in the row: the roles in order, and "No tag" last. */
    static void pick(int index) {
        picked = Math.floorMod(index, ROLES.length);
        com.wrights.WrightsClientConfig.setLastRole(picked);
    }

    /** The container at a block as the click rules see it. */
    static StorageClicks.Aim aim(Level level, BlockPos pos) {
        StoragePayloads.TagView tag = tagAt(pos);
        return new StorageClicks.Aim(tag == null ? null : tag.role(), fixedRole(level, pos), com.wrights.item.ControllerItem.opens(level, pos), tag != null && carriesSettings(tag));
    }

    /** The container at a block, and the side of it that is looked at, as the click rules see them. */
    static StorageClicks.Spot spot(Minecraft minecraft, BlockPos pos) {
        Level level = minecraft.level;
        return new StorageClicks.Spot(aim(level, pos), fixedRole(level, pos) != null ? null : StorageSides.aim(minecraft, pos), machine(level, pos),
                com.wrights.logistics.MachineAccess.brews(level, pos), BuildModes.known(com.wrights.logistics.StorageEdits.MACHINES));
    }

    /**
     * Whether a tag holds something the player set and would lose with it: rules, request lines, a name or a priority,
     * rules or lines kept unused from another role, or a label with its own colour, icon or glow.
     */
    static boolean carriesSettings(StoragePayloads.TagView tag) {
        return tag.more() || tag.out().isPresent() || !tag.filter().rules().isEmpty() || !tag.filter().wanted().isEmpty() || tag.priority() != 0 || !tag.name().isEmpty()
                || tag.role() == ChestRole.STORAGE && tag.filter().mode() != com.wrights.logistics.ChestFilter.Mode.ANY;
    }

    /** A left-click on the container looked at with the Storage task on. False when the click is not for this. */
    static boolean click(Minecraft minecraft) {
        BlockPos pos = aimed(minecraft);
        return pos != null && back(pos);
    }

    /**
     * A left-click with the Storage task on: takes the container's tag away, after a warning when the tag carries
     * settings. Says so itself when it does not: a chest of the mod's own keeps its tag.
     *
     * @return true when the click was taken, which is always for a block that holds items
     */
    public static boolean back(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || !holdsItems(minecraft.level, pos)) {
            return false;
        }
        long now = net.minecraft.Util.getMillis();
        StorageSides.Aim side = fixedRole(minecraft.level, pos) != null ? null : StorageSides.aim(minecraft, pos);
        if (side != null && !side.tags().isEmpty()) {
            return back(minecraft, side, now);
        }
        boolean warned = pos.equals(warnedAt) && now - warnedWhen < WARN_MILLIS;
        if (warned && now - warnedWhen < REPEAT_MILLIS) {
            // The same press, or a double click that was one click in the player's mind.
            return true;
        }
        switch (StorageClicks.attack(aim(minecraft.level, pos), warned)) {
            case REMOVE -> {
                warnedAt = null;
                ask(pos, null);
            }
            case WARN -> {
                warnedAt = pos.immutable();
                warnedWhen = now;
                say(minecraft, Component.translatable("hud.wrights.storage_remove_warn"));
            }
            case FIXED -> say(minecraft, Component.translatable("commands.wrights.storage.role_fixed_named", minecraft.level.getBlockState(pos).getBlock().getName()));
            default -> {
            }
        }
        return true;
    }

    /** A left-click on a block with sides: takes the side off a tag, or the tag away, after a warning when it was told something. */
    private static boolean back(Minecraft minecraft, StorageSides.Aim aim, long now) {
        com.wrights.logistics.SideClicks.Step step = aim.attack(pick().role());
        com.wrights.logistics.SideTag tag = aim.tag(step.tag());
        if (tag == null) {
            say(minecraft, Component.translatable("hud.wrights.side_none", StorageSides.names(minecraft.level, aim.pos(), com.wrights.logistics.SideTag.bit(aim.face()))));
            return true;
        }
        if (aim.pos().equals(askedAt) && aim.face() == askedFace && now - askedWhen < REPEAT_MILLIS) {
            askedWhen = now;
            return true;
        }
        boolean warned = aim.pos().equals(warnedAt) && step.tag() == warnedTag && now - warnedWhen < WARN_MILLIS;
        if (warned && now - warnedWhen < REPEAT_MILLIS) {
            return true;
        }
        StoragePayloads.TagView whole = tagAt(aim.pos());
        boolean last = aim.tags().size() == 1 && whole != null && (whole.priority() != 0 || !whole.name().isEmpty() || whole.more());
        if (step.what() == com.wrights.logistics.SideClicks.Do.REMOVE && !warned && (tag.told() || last)) {
            warnedAt = aim.pos();
            warnedTag = step.tag();
            warnedWhen = now;
            say(minecraft, Component.translatable("hud.wrights.storage_remove_warn"));
            return true;
        }
        warnedAt = null;
        asked(aim.pos(), aim.face());
        PacketDistributor.sendToServer(step.what() == com.wrights.logistics.SideClicks.Do.REMOVE ? StoragePayloads.SideEdit.remove(aim.pos(), step.tag())
                : StoragePayloads.SideEdit.less(aim.pos(), step.tag(), step.sides()));
        return true;
    }

    /**
     * A right-click on a block with the Storage task on: does the next thing for the container there, see
     * {@link StorageClicks}: tags it, changes its role, or leaves the click alone so that the chest opens. Says so
     * itself when it does nothing.
     *
     * @return false when the click is left to the game, which opens the container
     */
    public static boolean use(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return true;
        }
        if (ownScreen(minecraft.level, pos)) {
            return false;
        }
        if (!holdsItems(minecraft.level, pos)) {
            say(minecraft, Component.translatable("commands.wrights.storage.not_storage"));
            return true;
        }
        StorageClicks.Spot spot = spot(minecraft, pos);
        StorageClicks.Pick pick = pick();
        StorageClicks.Plan plan = StorageClicks.plan(pick, spot);
        switch (plan.use()) {
            case OPEN -> {
                return false;
            }
            case TAG, CHANGE -> ask(pos, StorageClicks.sets(pick, spot.aim()));
            case SIDE_NEW, SIDE_MORE -> {
                asked(pos, spot.side().face());
                PacketDistributor.sendToServer(StoragePayloads.SideEdit.click(pos, pick.role(), spot.side().face()));
            }
            case SETTINGS -> {
                UiSounds.play(ModSounds.UI_CLICK);
                settings(pos);
            }
            // The line on the screen says why nothing happens; a click says it again where the player looks.
            default -> say(minecraft, StorageHud.hints(minecraft.level, pos, pick, spot).get(0));
        }
        return true;
    }

    /** Opens the settings of the container at a block. Without a tag they offer the roles, and picking one tags it. */
    static void settings(BlockPos pos) {
        StoragePayloads.TagView tag = tagAt(pos);
        Minecraft.getInstance().setScreen(TagPage.screen(tag != null ? tag.pos() : pos));
    }

    /**
     * Opens the storage settings of the container at a block, whatever tool is picked: its role, its filter or
     * what it wants, its priority. Without a tag the settings offer the roles. Says why when the player cannot tag yet.
     *
     * @return false when the click is not taken: the block is nothing that can be tagged, or chest sorting is off
     */
    public static boolean openSettings(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return false;
        }
        switch (StorageClicks.shiftUse(holdsItems(minecraft.level, pos), allowed(), lockedKey() == null)) {
            case SETTINGS -> {
                UiSounds.play(ModSounds.UI_CLICK);
                settings(pos);
            }
            case LOCKED -> say(minecraft, lockedWhy());
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Whether the player looks at a block that can be tagged, while chest sorting is on. */
    static boolean overContainer(Minecraft minecraft) {
        return allowed() && minecraft.level != null && minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && holdsItems(minecraft.level, hit.getBlockPos());
    }

    /**
     * Whether this press is Shift + right-click with the controller in hand on a block: then {@link #openSettings}
     * decides. Ctrl + Shift is the menu's own.
     */
    @Nullable
    static BlockPos shiftAim(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null || minecraft.screen != null || !WrightsInput.shiftHeld(minecraft)
                || net.minecraft.client.gui.screens.Screen.hasControlDown() || !com.wrights.item.ControllerItem.isHeld(minecraft.player)
                || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || otherToolPicks()) {
            return null;
        }
        return hit.getBlockPos();
    }

    /** Whether another tool is in the middle of a pick that Shift + right-click belongs to: see {@link StorageClicks#otherToolPicks}. */
    static boolean otherToolPicks() {
        return StorageClicks.otherToolPicks(WrightsClientState.portChestAim(), WrightsClientState.bindSupply, MineTool.bindAim,
                com.wrights.blueprint.BlueprintClientFlags.capture,
                StorageClicks.copyMidPick(WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.BOX,
                        WrightsClientState.captureStyle == WrightsClientState.CaptureStyle.MOVE, WrightsClientState.boxDragging, WrightsClientState.moveGrabbed,
                        WrightsClientState.cornerA != null));
    }

    private static void say(Minecraft minecraft, Component text) {
        if (minecraft.player != null) {
            Players.tell(minecraft.player, text, true);
        }
    }

    /** The role built into the chest at a block when it is one of the mod's own, else null. */
    @Nullable
    static ChestRole fixedRole(@Nullable Level level, BlockPos pos) {
        return level == null ? null : com.wrights.block.RoleChestBlock.fixedRole(level.getBlockState(pos));
    }

    /** Asks the server for a role, or with null to take the tag away. The server answers in the action bar. */
    private static void ask(BlockPos pos, @Nullable ChestRole role) {
        asked(pos, null);
        PacketDistributor.sendToServer(new StoragePayloads.SetRole(pos, role));
    }

    /** @param face the side it was asked for, or null for the whole block. A click on another side is another click */
    private static void asked(BlockPos pos, @Nullable net.minecraft.core.Direction face) {
        askedAt = pos.immutable();
        askedFace = face;
        askedWhen = net.minecraft.Util.getMillis();
        UiSounds.play(ModSounds.UI_CLICK);
    }

    /** Whether the block is a machine, which alone can have the Machine role: it has sides of its own for what goes in and comes out. */
    static boolean machine(@Nullable Level level, BlockPos pos) {
        return level != null && com.wrights.logistics.MachineAccess.is(level, pos);
    }

    /** What a machine burns, in a line: "Coal, Charcoal". Null for a tag that is no machine's, or a machine that is given no fuel. */
    @Nullable
    static Component fuels(StoragePayloads.TagView tag) {
        if (tag.role() != ChestRole.MACHINE || tag.fuel().isEmpty()) {
            return null;
        }
        return Component.literal(String.join(", ", tag.fuel().stream().map(StorageTool::itemName).toList()));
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
            case MACHINE -> 0xFFFF9A4A;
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
            case MACHINE -> "swap";
        };
    }

    /** A small mark for a role where there is no room for its hologram. */
    static String mark(ChestRole role) {
        return switch (role) {
            case DUMP -> "\u25BC";
            case STORAGE -> "\u25A0";
            case SUPPLY -> "\u25B2";
            case REQUEST -> "\u25C6";
            case MACHINE -> "\u25CF";
        };
    }

    /** The number a player knows one of a block's rules by: its place among them, from 1. 0 when it is not there. */
    static int number(List<com.wrights.logistics.SideTag> rules, int id) {
        return com.wrights.logistics.SideTag.number(rules, id);
    }

    /** "1 rule", "3 rules". */
    static Component rules(int count) {
        return Component.translatable(count == 1 ? "menu.wrights.side_count_one" : "menu.wrights.side_count", count);
    }

    static String nameKey(@Nullable ChestRole role) {
        return "hud.wrights.storage_role_" + (role == null ? "none" : role.id());
    }

    /** What the chest is for in a few words, or null for a role that needs none. */
    @Nullable
    static Component summary(StoragePayloads.TagView tag) {
        // What a whole chest that is emptied gives stands by itself: its filter is for what routes put in.
        FilterSummary.Summary summary = FilterSummary.of(tag.role(), tag.sided() ? tag.filter() : tag.tags().getFirst().filter(), StorageTool::itemName, StorageTool::allOf);
        if (summary.kind() == FilterSummary.Kind.NONE) {
            return null;
        }
        return Component.literal(summary.text(Component.translatable("hud.wrights.storage_anything").getString(),
                Component.translatable("hud.wrights.storage_nothing").getString()));
    }

    /** What one of a block's rules is about in a few words, or null when it has nothing to say yet, or is about everything. */
    @Nullable
    static Component summary(StoragePayloads.TagView tag, com.wrights.logistics.SideTag part) {
        boolean out = part.role() == ChestRole.DUMP || part.role() == ChestRole.SUPPLY;
        return !out && part.filter().rules().isEmpty() && part.filter().wanted().isEmpty() && part.filter().amounts().isEmpty() ? null : summary(tag.view(part));
    }

    /**
     * What stands first in the list of a rule, sorted as on its page. Only a Storage chest has a list in an order of its own.
     * Null when it names nothing, or takes everything: see {@link #everything}.
     */
    @Nullable
    static com.wrights.logistics.ChestFilter.Rule first(com.wrights.logistics.SideTag part) {
        if (everything(part)) {
            return null;
        }
        var filter = part.filter();
        java.util.stream.Stream<com.wrights.logistics.ChestFilter.Rule> named = switch (part.role()) {
            case REQUEST -> java.util.stream.Stream.concat(filter.wanted().keySet().stream().map(com.wrights.logistics.ChestFilter.Rule::take), filter.amounts().keySet().stream());
            case STORAGE -> filter.ruled() ? filter.rules().stream() : filter.items().stream().map(com.wrights.logistics.ChestFilter.Rule::take);
            default -> filter.rules().stream();
        };
        named = named.filter(com.wrights.logistics.ChestFilter.Rule::take);
        return part.role() == ChestRole.STORAGE ? named.findFirst().orElse(null)
                : named.min(java.util.Comparator.comparing(rule -> rule.tag() ? allOf(rule.id()) : itemName(rule.id()), FilterSummary.BY_NAME)).orElse(null);
    }

    /** Whether a rule takes all there is, but for what is never taken. */
    static boolean everything(com.wrights.logistics.SideTag part) {
        return switch (part.role()) {
            case DUMP, SUPPLY -> part.filter().everything();
            case STORAGE -> part.filter().mode() == com.wrights.logistics.ChestFilter.Mode.ANY;
            default -> false;
        };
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
