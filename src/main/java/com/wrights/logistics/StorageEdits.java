package com.wrights.logistics;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import com.wrights.item.ControllerItem;
import com.wrights.logistics.StorageNets.Outcome;
import com.wrights.logistics.StorageNets.Result;
import com.wrights.network.StoragePayloads;
import com.wrights.platform.Players;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * What a player does to chest tags with the controller in hand. The client only asks; everything is
 * checked here again, and {@link StorageNets} checks whose chest and whose port it is.
 */
public final class StorageEdits {
    /** A chest further away than this was not clicked on by this player. */
    private static final double REACH = 64.0D;
    /** The research project that opens tagging chests and the Storage page. Asked for here and nowhere else. */
    public static final ResearchNode TAGS = ResearchNode.CHEST_TAGS;
    /** The research project that opens the mod's own chests. */
    public static final ResearchNode CHESTS = ResearchNode.WRIGHTS_CHESTS;
    /** The research project that opens the Machine role. Machines tagged before it keep being fed. */
    public static final ResearchNode MACHINES = ResearchNode.MACHINE_FEEDING;

    private StorageEdits() {
    }

    /**
     * Whether this player may tag chests and open the Storage page: Chest Tags is researched. As with every
     * project, it is open while research is switched off, in creative mode and with a Creative Controller.
     * Chests that are tagged already keep their tags and their hauling without it.
     */
    public static boolean unlocked(ServerPlayer player) {
        return Research.has(player, TAGS);
    }

    /** Whether the player may make the mod's own chests and have them tagged when placed. */
    public static boolean chestsUnlocked(ServerPlayer player) {
        return Research.has(player, CHESTS);
    }

    /** Null when the player may edit the chest at {@code pos}, else why not. */
    private static Outcome refused(ServerPlayer player, BlockPos pos) {
        if (player.isSpectator()) {
            return Outcome.LOOK_ONLY;
        }
        if (!unlocked(player)) {
            return Outcome.NEEDS_RESEARCH;
        }
        // With the controller in hand, or from the button in the screen of the chest itself.
        if (!ControllerItem.isHeld(player) && !ChestPlates.atHand(player, pos)) {
            return Outcome.NO_ACCESS;
        }
        if (StorageNets.fixedRole(Players.level(player), pos) && !chestsUnlocked(player)) {
            return Outcome.NEEDS_CHESTS;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH) {
            return Outcome.TOO_FAR;
        }
        return null;
    }

    public static Result setRole(ServerPlayer player, StoragePayloads.SetRole ask) {
        ServerLevel level = Players.level(player);
        Outcome refused = refused(player, ask.pos());
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        ChestTag old = StorageNets.tagAt(level, ask.pos());
        if (ask.role() == ChestRole.MACHINE && !Research.has(player, MACHINES)) {
            return done(player, Result.of(Outcome.NEEDS_MACHINES));
        }
        if (ask.role() != null && old != null && old.sided()) {
            // One role for the whole block would throw away the tags of its sides.
            return done(player, Result.of(Outcome.HAS_SIDES));
        }
        Result result;
        if (ask.role() == null) {
            result = StorageNets.untag(player, level, ask.pos(), false);
        } else {
            // No filter is named: the chest keeps what it was told, in use or not, whatever its role becomes.
            result = StorageNets.tag(player, level, ask.pos(), ask.role(), null);
        }
        if (result.outcome() == Outcome.ROLE_FIXED) {
            // Named, so that it does not read as something still to unlock.
            Players.tell(player, Component.translatable("commands.wrights.storage.role_fixed_named", level.getBlockState(ask.pos()).getBlock().getName()), true);
            return result;
        }
        done(player, result);
        // Every click gets an answer the player can see, also one that worked.
        Component answer = result.ok() ? answer(old == null ? null : old.role(), ask.role()) : null;
        if (answer != null) {
            Players.tell(player, answer, true);
        }
        return result;
    }

    /** What the player is told when a chest's role was set, changed or taken away; null when nothing changed. */
    @javax.annotation.Nullable
    public static Component answer(@javax.annotation.Nullable ChestRole before, @javax.annotation.Nullable ChestRole after) {
        if (before == after) {
            return null;
        }
        if (after == null) {
            return Component.translatable("commands.wrights.storage.tag_removed");
        }
        if (after == ChestRole.MACHINE) {
            // A furnace is no chest, so it is not called one.
            return Component.translatable("commands.wrights.storage.now_machine");
        }
        Component role = Component.translatable("hud.wrights.storage_role_" + after.id());
        return Component.translatable(before == null ? "commands.wrights.storage.now_tagged" : "commands.wrights.storage.now_role", role);
    }

    /** One change to the tags of a block with sides. What was done is told in the action bar, as every click is answered. */
    public static Result side(ServerPlayer player, StoragePayloads.SideEdit ask) {
        ServerLevel level = Players.level(player);
        Outcome refused = refused(player, ask.pos());
        ChestTag old = refused != null ? null : StorageNets.tagAt(level, ask.pos());
        if (refused == null && ask.role() == ChestRole.MACHINE && !Research.has(player, MACHINES)) {
            refused = Outcome.NEEDS_MACHINES;
        }
        if (refused == null && (!level.isLoaded(ask.pos()) || !MachineAccess.sided(level, ask.pos()))) {
            refused = Outcome.NOT_STORAGE;
        }
        if (refused == null && old != null && !old.ownedBy(player.getUUID())) {
            refused = Outcome.NOT_YOURS;
        }
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        // The one tag of a whole block becomes the first of several. A Storage tag is always the whole block, and gives way to another.
        List<SideTag> parts = new ArrayList<>(old == null || old.role() == ChestRole.STORAGE ? List.of() : old.sided() ? old.parts() : List.of(SideTag.of(old, 1)));
        int id = ask.part() == 0 && old != null && !old.sided() ? 1 : ask.part();
        SideTag part = parts.stream().filter(each -> each.id() == id).findFirst().orElse(null);
        boolean needsRole = ask.action() == StoragePayloads.SideEdit.CLICK || ask.action() == StoragePayloads.SideEdit.ADD || ask.action() == StoragePayloads.SideEdit.ROLE;
        if (needsRole ? ask.role() == null || ask.role() == ChestRole.STORAGE : part == null) {
            return done(player, Result.of(ask.role() == ChestRole.STORAGE ? Outcome.HAS_SIDES : Outcome.NO_TAG));
        }
        SideTag next;
        switch (ask.action()) {
            case StoragePayloads.SideEdit.CLICK, StoragePayloads.SideEdit.ADD -> {
                SideClicks.Step step = new SideClicks.Step(SideClicks.Do.NEW, 0, ask.sides());
                if (ask.action() == StoragePayloads.SideEdit.CLICK) {
                    if (Integer.bitCount(ask.sides()) != 1) {
                        return done(player, Result.of(Outcome.NO_ACCESS));
                    }
                    Direction side = Direction.from3DDataValue(Integer.numberOfTrailingZeros(ask.sides()));
                    step = SideClicks.use(parts, ask.role(), side, MachineAccess.known(level, ask.pos()), MachineAccess.open(level, ask.pos(), side));
                }
                int about = step.tag();
                SideTag had = parts.stream().filter(each -> each.id() == about).findFirst().orElse(null);
                if (step.what() == SideClicks.Do.HAS) {
                    return new Result(Outcome.OK, old);
                }
                if (step.what() == SideClicks.Do.FULL || step.what() == SideClicks.Do.NEW && parts.size() >= SideTag.MOST) {
                    return done(player, Result.of(Outcome.TOO_MANY_TAGS));
                }
                next = had != null ? had.withSides(had.sides() | step.sides())
                        : new SideTag(parts.stream().mapToInt(SideTag::id).max().orElse(0) + 1, step.sides() == 0 ? SideTag.ALL : step.sides(), ask.role());
                part = had;
            }
            case StoragePayloads.SideEdit.LESS -> next = part.withSides(part.sides() & ~ask.sides());
            case StoragePayloads.SideEdit.SIDES -> next = part.withSides(ask.sides());
            case StoragePayloads.SideEdit.REMOVE -> next = part.withSides(0);
            case StoragePayloads.SideEdit.ROLE -> {
                if (part == null) {
                    return done(player, Result.of(Outcome.NO_TAG));
                }
                next = part.withRole(ask.role());
            }
            default -> {
                return done(player, Result.of(Outcome.NO_ACCESS));
            }
        }
        // The number the player knows it by: its place in the list, also when it is about to go.
        int number = part == null ? parts.size() + 1 : parts.indexOf(part) + 1;
        if (part == null) {
            parts.add(next);
        } else if (next.sides() == 0) {
            parts.remove(part);
        } else {
            parts.set(parts.indexOf(part), next);
        }
        Result result = parts.isEmpty() ? StorageNets.untag(player, level, ask.pos(), false) : StorageNets.tagSides(player, level, ask.pos(), parts);
        done(player, result);
        if (result.ok()) {
            Component role = Component.translatable("hud.wrights.storage_role_" + (part == null ? next : part).role().id());
            Players.tell(player, next.sides() == 0 ? Component.translatable("commands.wrights.storage.side_gone", role, number)
                    : Component.translatable(part == null ? "commands.wrights.storage.side_new" : "commands.wrights.storage.side_now",
                            Component.translatable("hud.wrights.storage_role_" + next.role().id()), sideNames(level.getBlockState(ask.pos()), next.sides()), number), true);
        }
        return result;
    }

    /** "top, left": the sides as a player who stands before the block's front calls them, or by the compass for a block without a front. */
    public static Component sideNames(net.minecraft.world.level.block.state.BlockState block, int sides) {
        if (sides == SideTag.ALL) {
            return Component.translatable("hud.wrights.side_all");
        }
        net.minecraft.network.chat.MutableComponent names = Component.empty();
        for (Direction side : SIDE_ORDER) {
            if ((sides & SideTag.bit(side)) != 0) {
                names.append(names.getSiblings().isEmpty() ? "" : ", ").append(Component.translatable(sideKey(block, side)));
            }
        }
        return names;
    }

    /** The top and the bottom first, then around. */
    public static final List<Direction> SIDE_ORDER = List.of(Direction.UP, Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    /** What one side of a block is called: see {@link #sideNames}. */
    public static String sideKey(net.minecraft.world.level.block.state.BlockState block, Direction side) {
        var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        return sideKey(block.hasProperty(facing) ? block.getValue(facing) : null, side);
    }

    /** As {@link #sideKey(net.minecraft.world.level.block.state.BlockState, Direction)}, for a block that faces that way, or with null has no front. */
    public static String sideKey(@javax.annotation.Nullable Direction front, Direction side) {
        if (side.getAxis().isVertical() || front == null) {
            return "hud.wrights.side_" + side.getName();
        }
        // Seen by a player who looks at the front, so their left is the block's own right.
        return "hud.wrights.side_" + (side == front ? "front" : side == front.getOpposite() ? "back" : side == front.getClockWise() ? "left" : "right");
    }

    public static Result setFilter(ServerPlayer player, StoragePayloads.SetFilter ask) {
        ServerLevel level = Players.level(player);
        Outcome refused = refused(player, ask.pos());
        ChestTag old = StorageNets.tagAt(level, ask.pos());
        if (refused == null && (old == null || old.role() != ChestRole.STORAGE)) {
            refused = Outcome.NO_TAG;
        }
        if (refused == null && !old.ownedBy(player.getUUID())) {
            refused = Outcome.NOT_YOURS;
        }
        // A picked list is taken whole or not at all: every tag must be one the game has, and the list no longer than
        // a player can make it rule by rule. Names of items the game does not know are left out below, as before.
        if (refused == null && ask.mode() == ChestFilter.Mode.PICK && (ask.items().size() + ask.tags().size() > ChestFilter.MAX_RULES || !knownTags(ask.tags()))) {
            refused = Outcome.NO_TAG;
        }
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        ChestFilter filter = switch (ask.mode()) {
            case ANY -> ChestFilter.any();
            // Going back to remembering keeps what it had learned; the chest's contents are looked at again below.
            case REMEMBER -> old.filter().mode() == ChestFilter.Mode.REMEMBER ? old.filter() : ChestFilter.remember(List.of());
            // A chest that already has rules keeps them: this only names the mode, and the rules are changed one at a time.
            // The screen sends the names it shows. Of a chest that remembered more kinds than a message carries it
            // was sent a part only, so there the chest's own list is used and none of them is dropped.
            case PICK -> old.filter().ruled() ? old.filter()
                    : old.filter().mode() == ChestFilter.Mode.REMEMBER && old.filter().items().size() > StoragePayloads.MAX_NAMES
                            ? ChestFilter.pick(old.filter().items(), List.of())
                    : ChestFilter.pick(known(ask.items()), ask.tags());
        };
        return done(player, StorageNets.tag(player, level, ask.pos(), ChestRole.STORAGE, filter));
    }

    public static Result setWant(ServerPlayer player, StoragePayloads.SetWant ask) {
        Outcome refused = refused(player, ask.pos());
        if (refused == null && ask.count() > 0 && known(List.of(ask.item())).isEmpty()) {
            refused = Outcome.NO_TAG;
        }
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        return done(player, StorageNets.want(player, Players.level(player), ask.pos(), ask.part(), ask.item(), ask.count(), false));
    }

    public static Result setPriority(ServerPlayer player, StoragePayloads.SetPriority ask) {
        Outcome refused = refused(player, ask.pos());
        if (refused != null) {
            return done(player, Result.of(refused));
        }
        return done(player, StorageNets.setPriority(player, Players.level(player), ask.pos(), Math.clamp(ask.priority(), -99, 99), false));
    }

    /** Whether every one of these is an item tag the game has, with something in it. */
    public static boolean knownTags(List<ResourceLocation> tags) {
        for (ResourceLocation tag : tags) {
            if (BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tag)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Only items that exist: a name the game does not know could never be matched. */
    private static List<ResourceLocation> known(List<ResourceLocation> items) {
        List<ResourceLocation> known = new ArrayList<>();
        for (ResourceLocation item : items) {
            if (BuiltInRegistries.ITEM.get(item) != Items.AIR) {
                known.add(item);
            }
        }
        return known;
    }

    /** Tells the player why not, or sends them their tags again so the change shows at once. */
    private static Result done(ServerPlayer player, Result result) {
        if (result.ok()) {
            StorageSync.push(player);
        } else {
            Players.tell(player, message(result.outcome()), true);
        }
        return result;
    }

    /** What the player is told when a change was refused. */
    public static Component message(Outcome outcome) {
        return switch (outcome) {
            case NEEDS_RESEARCH -> Research.needs(TAGS);
            case NEEDS_CHESTS -> Research.needs(CHESTS);
            case NEEDS_MACHINES -> Research.needs(MACHINES);
            default -> Component.translatable(messageKey(outcome));
        };
    }

    public static String messageKey(Outcome outcome) {
        if (outcome == Outcome.LOOK_ONLY) {
            // The same words as for every other change a spectator tries.
            return "message.wrights.spectator_look";
        }
        return "commands.wrights.storage." + outcome.name().toLowerCase(java.util.Locale.ROOT);
    }
}
