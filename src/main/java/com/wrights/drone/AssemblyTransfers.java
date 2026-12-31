package com.wrights.drone;

import java.util.Comparator;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.item.WrightItem;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;
import com.wrights.storage.DigitalLink;
import com.wrights.storage.DigitalNetworks;
import com.wrights.util.Messages;

/** Wrights on their way from a port to an Advanced Assembler and back. Any screen can use it; it knows of none. */
public final class AssemblyTransfers {
    public enum Send {
        SENT, AWAY, NOT_RESEARCHED, NO_ASSEMBLER, NOT_LOADED, QUEUE_FULL, NOTHING_TO_DO;

        public String key() {
            return "message.wrights.upgrade_" + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** How far a wright has come that was sent to an assembler. */
    public enum Stage {
        QUEUED, WORKING, LEAVING, WAITING_FOR_PORT;

        /** Whether it can still be called back. */
        public boolean recallable() {
            return this == QUEUED || this == WORKING;
        }
    }

    /**
     * A wright that is in an assembler.
     *
     * @param wright as it was sent while it can be called back, and after that as it comes home
     * @param target the tier it is to become, or 0 when that is done
     * @param ticksLeft until it is built, or 0 unless it is being worked on
     */
    public record Away(UUID id, ItemStack wright, int target, Stage stage, int ticksLeft) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Away> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Away::id, ItemStack.STREAM_CODEC, Away::wright, ByteBufCodecs.VAR_INT, Away::target,
                NeoForgeStreamCodecs.enumCodec(Stage.class), Away::stage, ByteBufCodecs.VAR_INT, Away::ticksLeft, Away::new);
    }

    /** The wrights of one port that are in assemblers. {@code incomplete} when an assembler of the player's is not running, so there may be more. */
    public record AwayList(List<Away> wrights, boolean incomplete) {
        public static final StreamCodec<RegistryFriendlyByteBuf, AwayList> STREAM_CODEC = StreamCodec.composite(
                Away.STREAM_CODEC.apply(ByteBufCodecs.list()), AwayList::wrights, ByteBufCodecs.BOOL, AwayList::incomplete, AwayList::new);
    }

    public enum Recall {
        RECALLED, TOO_LATE, NOT_LOADED, NOT_FOUND;

        public String key() {
            return "message.wrights.recall_" + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private AssemblyTransfers() {
    }

    /** The tier the assembler would make of it, or 0. */
    public static int target(Loadout parts) {
        return AssemblyPlan.target(parts, 0);
    }

    /** The project that is missing before a wright with these parts can be sent, or null. */
    @Nullable
    public static ResearchNode missingResearch(Loadout parts, Predicate<ResearchNode> done) {
        if (!done.test(ResearchNode.ADVANCED_ASSEMBLER)) {
            return ResearchNode.ADVANCED_ASSEMBLER;
        }
        int target = target(parts);
        return AssemblyPlan.missingResearch(target, AssemblyPlan.needs(parts, target), done);
    }

    /** What stops a docked wright from being sent that both sides can tell, or null. Whether an assembler takes it only {@link #send} knows. */
    @Nullable
    public static Send refusal(Loadout parts, boolean away, Predicate<ResearchNode> done) {
        if (away) {
            return Send.AWAY;
        }
        if (target(parts) == 0) {
            return Send.NOTHING_TO_DO;
        }
        return missingResearch(parts, done) == null ? null : Send.NOT_RESEARCHED;
    }

    /** Moves a docked wright from its port into the queue of the player's least busy assembler, to come back a tier higher. */
    public static Send send(ServerPlayer player, CraftDeliveries.Hangar home, UUID id) {
        Swarm swarm = CraftDeliveries.swarmAt(player, home);
        Swarm.Unit unit = swarm == null || !player.getUUID().equals(home.owner()) ? null : swarm.units().stream().filter(each -> each.id().equals(id)).findFirst().orElse(null);
        if (unit == null) {
            return Send.NOTHING_TO_DO;
        }
        Send refusal = refusal(unit.parts(), ManageLock.away(player, id), node -> Research.has(player, node));
        if (refusal != null) {
            return refusal;
        }
        AdvancedAssemblerBlockEntity assembler = assembler(player);
        if (assembler == null) {
            return unreachable(player);
        }
        if (!assembler.add(new AssemblyQueue.Order(id, WrightItem.stack(unit), home, target(unit.parts())))) {
            return Send.QUEUE_FULL;
        }
        CraftDeliveries.write(player, home, swarm.without(Set.of(id)));
        return Send.SENT;
    }

    /** The player's least busy assembler that is running, or null. */
    @Nullable
    private static AdvancedAssemblerBlockEntity assembler(ServerPlayer player) {
        return AssemblerPlaces.get(player.level().getServer()).of(player.getUUID()).stream().map(place -> at(player, place)).filter(java.util.Objects::nonNull)
                .min(Comparator.comparingInt(AdvancedAssemblerBlockEntity::load)).orElse(null);
    }

    /** Why {@link #assembler} found none. */
    private static Send unreachable(ServerPlayer player) {
        return AssemblerPlaces.get(player.level().getServer()).of(player.getUUID()).isEmpty() ? Send.NO_ASSEMBLER : Send.NOT_LOADED;
    }

    /**
     * What a wright with these parts lacks for its next tier: the parts that are neither in the assembler it would go to nor
     * in the player's storage network, after those that the orders before it in line will use, and which of them the assembler
     * or the network makes. Changes nothing.
     */
    public static UpgradeCheck check(ServerPlayer player, Loadout parts) {
        int target = target(parts);
        int[] missing = new int[PartSlot.values().length];
        int[] ordered = new int[missing.length];
        int[] made = new int[missing.length];
        AdvancedAssemblerBlockEntity assembler = assembler(player);
        Send refusal = refusal(parts, false, node -> Research.has(player, node));
        if (refusal == null) {
            refusal = assembler == null ? unreachable(player) : assembler.full() ? Send.QUEUE_FULL : null;
        }
        if (target > 0) {
            int[] needs = AssemblyPlan.needs(parts, target);
            ComponentPlan plan = assembler == null ? withoutAssembler(player, target) : assembler.plan();
            // In the order the queue will want them, so that the answer is what then happens.
            for (PartSlot part : PartSlot.UPGRADE_ORDER) {
                int i = part.ordinal();
                if (needs[i] > 0) {
                    ComponentPlan.Source source = plan.want(part.item(target), needs[i]);
                    missing[i] = source.lacking();
                    ordered[i] = source.asked();
                    made[i] = source.made();
                }
            }
        }
        return new UpgradeCheck(refusal, target, counts(missing), counts(ordered), counts(made));
    }

    private static List<Integer> counts(int[] counts) {
        return java.util.Arrays.stream(counts).boxed().toList();
    }

    /** What the player's storage network alone has of the parts of a tier. */
    private static ComponentPlan withoutAssembler(ServerPlayer player, int target) {
        DigitalLink link = AdvancedAssemblerBlockEntity.network(player);
        ServerLevel at = link == null ? null : DigitalNetworks.levelOf(player, link.pos());
        var held = DigitalNetworks.counts(at, link, java.util.Arrays.stream(PartSlot.values()).map(part -> part.item(target)).toList());
        return new ComponentPlan(List.of(), item -> (int) Math.min(9999L, held.get(item)), item -> DigitalNetworks.craftable(at, link, item), item -> false);
    }

    /** {@link #send} for the wright in that bay, and tells the player how it went. */
    public static Send sendBay(ServerPlayer player, CraftDeliveries.Hangar home, int bay) {
        if (!player.getUUID().equals(home.owner())) {
            Messages.actionBar(player, 0xFFFF5555, "message.wrights.port_chest_owner");
            return Send.NOTHING_TO_DO;
        }
        Swarm swarm = CraftDeliveries.swarmAt(player, home);
        if (swarm == null || bay < 0 || bay >= swarm.units().size()) {
            return Send.NOTHING_TO_DO;
        }
        Swarm.Unit unit = swarm.units().get(bay);
        Send answer = send(player, home, unit.id());
        Component text = switch (answer) {
            case SENT -> Component.translatable(answer.key(), Component.translatable(WrightTier.nameKey(target(unit.parts()))));
            case NOT_RESEARCHED -> Research.needs(missingResearch(unit.parts(), node -> Research.has(player, node)));
            default -> Component.translatable(answer.key());
        };
        Messages.actionBar(player, answer == Send.SENT ? 0xFF6FCF97 : 0xFFFF5555, text);
        return answer;
    }

    /**
     * Has the player's least busy assembler build new Scouts, which fly to that port when they are done, and tells the player how
     * it went. Those already on their way there keep their bays. Returns how many it took.
     *
     * @param bays how many bays the port has free now
     * @param allowed how many more wrights the player may have in ports now
     */
    static int orderScouts(ServerPlayer player, @Nullable CraftDeliveries.Hangar home, int count, int bays, int allowed) {
        if (home == null || !player.getUUID().equals(home.owner())) {
            Messages.actionBar(player, 0xFFFF5555, "message.wrights.port_chest_owner");
            return 0;
        }
        if (Research.refuse(player, ResearchNode.ADVANCED_ASSEMBLER)) {
            return 0;
        }
        AdvancedAssemblerBlockEntity assembler = assembler(player);
        if (assembler == null) {
            Messages.actionBar(player, 0xFFFF5555, unreachable(player).key());
            return 0;
        }
        var homes = homesAwaited(player);
        int here = (int) homes.stream().filter(home::equals).count();
        int room = Math.min(bays - here, allowed - homes.size());
        if (room <= 0) {
            Messages.actionBar(player, 0xFFFF5555, "message.wrights.scouts_on_the_way", bays <= here ? here : homes.size());
            return 0;
        }
        int taken = 0;
        while (taken < Math.min(count, room) && assembler.add(new AssemblyQueue.Order(UUID.randomUUID(), null, home, WrightTier.SCOUT))) {
            taken++;
        }
        if (taken == 0) {
            Messages.actionBar(player, 0xFFFF5555, Send.QUEUE_FULL.key());
        } else {
            Messages.actionBar(player, 0xFF6FCF97, "message.wrights.scouts_ordered", taken);
        }
        return taken;
    }

    /** The port each wright in the player's running assemblers will fly to, once for each of them. */
    private static List<CraftDeliveries.Hangar> homesAwaited(ServerPlayer player) {
        List<CraftDeliveries.Hangar> homes = new ArrayList<>();
        for (GlobalPos place : AssemblerPlaces.get(player.level().getServer()).of(player.getUUID())) {
            AdvancedAssemblerBlockEntity assembler = at(player, place);
            if (assembler != null) {
                assembler.orders().forEach(order -> homes.add(order.home()));
                assembler.homeward().forEach(each -> homes.add(each.home()));
                if (assembler.job() != null) {
                    homes.add(assembler.job().home());
                }
            }
        }
        homes.removeIf(home -> home == null);
        return homes;
    }

    /** The wrights that were sent from that port and are still in the player's assemblers. Ordered Scouts are none before they are built. */
    public static AwayList away(ServerPlayer player, CraftDeliveries.Hangar home) {
        List<Away> out = new ArrayList<>();
        boolean incomplete = false;
        for (GlobalPos place : AssemblerPlaces.get(player.level().getServer()).of(player.getUUID())) {
            AdvancedAssemblerBlockEntity assembler = at(player, place);
            if (assembler == null) {
                // One that turned out to be gone has just been forgotten.
                incomplete |= AssemblerPlaces.get(player.level().getServer()).of(player.getUUID()).contains(place);
                continue;
            }
            assembler.homeward().stream().filter(each -> from(player, home, each.home()))
                    .forEach(each -> out.add(new Away(each.id(), each.wright().copy(), 0, Stage.WAITING_FOR_PORT, 0)));
            AssemblyQueue.Order job = assembler.job();
            if (job != null && job.wright() != null && from(player, home, job.home())) {
                boolean built = !assembler.product().isEmpty();
                out.add(new Away(job.id(), (built ? assembler.product() : job.wright()).copy(), built ? 0 : job.target(),
                        built ? Stage.LEAVING : Stage.WORKING, assembler.ticksLeft()));
            }
            assembler.orders().stream().filter(order -> order.wright() != null && from(player, home, order.home()))
                    .forEach(order -> out.add(new Away(order.id(), order.wright().copy(), order.target(), Stage.QUEUED, 0)));
        }
        return new AwayList(List.copyOf(out), incomplete);
    }

    /** Whether a wright with that home belongs to the port. Those whose personal port has been moved belong to any the player carries. */
    private static boolean from(ServerPlayer player, CraftDeliveries.Hangar port, @Nullable CraftDeliveries.Hangar home) {
        return home != null && player.getUUID().equals(port.owner())
                && (home.equals(port) || !home.placed() && !port.placed() && CraftDeliveries.swarmAt(player, home) == null);
    }

    /** Calls a wright back from the assembler before it is built. It flies home as it was sent, and no parts or energy are used. */
    public static Recall recall(ServerPlayer player, CraftDeliveries.Hangar home, UUID id) {
        AwayList away = away(player, home);
        Away wright = away.wrights().stream().filter(each -> each.id().equals(id)).findFirst().orElse(null);
        if (wright == null) {
            return away.incomplete() ? Recall.NOT_LOADED : Recall.NOT_FOUND;
        }
        if (!wright.stage().recallable()) {
            return Recall.TOO_LATE;
        }
        for (GlobalPos place : AssemblerPlaces.get(player.level().getServer()).of(player.getUUID())) {
            AdvancedAssemblerBlockEntity assembler = at(player, place);
            if (assembler != null && assembler.cancel(id)) {
                return Recall.RECALLED;
            }
        }
        return Recall.NOT_FOUND;
    }

    /** {@link #recall}, and tells the player how it went. */
    public static Recall recallAndTell(ServerPlayer player, CraftDeliveries.Hangar home, UUID id) {
        Recall answer = recall(player, home, id);
        Messages.actionBar(player, answer == Recall.RECALLED ? 0xFF6FCF97 : 0xFFFF5555, answer.key());
        return answer;
    }

    /** The player's assembler there, or null when its chunk is not running. One that is gone is forgotten. */
    @Nullable
    private static AdvancedAssemblerBlockEntity at(ServerPlayer player, GlobalPos place) {
        ServerLevel level = player.level().getServer().getLevel(place.dimension());
        if (level == null || !level.isLoaded(place.pos()) || !level.shouldTickBlocksAt(place.pos())) {
            return null;
        }
        if (level.getBlockEntity(place.pos()) instanceof AdvancedAssemblerBlockEntity assembler && player.getUUID().equals(assembler.owner())) {
            return assembler;
        }
        AssemblerPlaces.get(player.level().getServer()).forget(place);
        return null;
    }

    /** Lets a wright fly home, where it is the same one as before. False while its port is full, gone or not loaded. */
    public static boolean home(ServerPlayer player, CraftDeliveries.Hangar home, ItemStack wright, UUID id) {
        CraftDeliveries.Hangar port = home;
        if (!home.placed() && CraftDeliveries.swarmAt(player, home) == null) {
            // The player has moved the personal port since. Any they carry with room will do.
            port = WrightportPlaces.list(player).stream().map(spot -> CraftDeliveries.Hangar.personal(home.owner(), spot.kind(), spot.index()))
                    .filter(each -> CraftDeliveries.swarmAt(player, each).room() > 0).findFirst().orElse(home);
        }
        if (!CraftDeliveries.dockAt(player, port, wright, id)) {
            return false;
        }
        HangarDock.flyIn(player, port, WrightItem.parts(wright));
        return true;
    }
}
