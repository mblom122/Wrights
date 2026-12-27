package com.wrights.energy;

import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import org.jetbrains.annotations.Nullable;

import com.wrights.WrightsConfig;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightportPlaces;
import com.wrights.item.ModDataComponents;
import com.wrights.item.PersonalWrightportItem;
import com.wrights.item.PortItems;
import com.wrights.item.PortModuleItem;
import com.wrights.job.BuildJob;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/**
 * The rules of the Fusion Core, a module for the personal wrightport. It starts the first time the port
 * holds {@link #startsAt}, which costs none of the charge, and then the wrights of that port work without Forge Energy.
 * It goes on however little is left after that, so it never flickers on and off.
 * It only takes the price away: it never fills the port, and gives nothing to cables, items or other modules.
 * <p>
 * That it has started is saved on the port ({@link ModDataComponents#FUSION_LIT}) and ends when the core is taken out.
 */
public final class FusionCore {
    public enum State {
        /** No core in the port. */
        NONE,
        /** Switched off for the whole server. */
        OFF,
        /** Waiting for the port to hold enough once. */
        WAITING,
        RUNNING
    }

    private FusionCore() {
    }

    public static State state(ItemStack port) {
        if (!fitted(port)) {
            return State.NONE;
        }
        if (!WrightsConfig.fusionCore()) {
            return State.OFF;
        }
        return lit(port) ? State.RUNNING : State.WAITING;
    }

    /** Looks at the saved mark first, so a port without a core costs next to nothing to ask. */
    public static boolean running(ItemStack port) {
        return lit(port) && state(port) == State.RUNNING;
    }

    /** The charge that starts a core in a port that can hold {@code capacity}. */
    public static int startsAt(int capacity) {
        return Math.min(capacity, WrightsConfig.fusionCoreStart());
    }

    /** What a tooltip or a screen says about the core of a port that can hold {@code capacity}. Not for {@link State#NONE}. */
    public static Component line(State state, int capacity) {
        return switch (state) {
            case RUNNING -> Component.translatable("item.wrights.fusion_core.running").withStyle(ChatFormatting.WHITE);
            case OFF -> Component.translatable("item.wrights.fusion_core.off").withStyle(ChatFormatting.RED);
            default -> Component.translatable("item.wrights.fusion_core.waiting", PortEnergy.format(startsAt(capacity))).withStyle(ChatFormatting.GOLD);
        };
    }

    /** Starts a waiting core if the port holds enough. True when it did. */
    public static boolean ignite(ItemStack port) {
        if (state(port) != State.WAITING || PortEnergy.itemStored(port) < startsAt(PortEnergy.itemCapacity(port))) {
            return false;
        }
        port.set(ModDataComponents.FUSION_LIT.get(), true);
        return true;
    }

    /** After the slots of a port were written: without a core nothing runs, and a new core in a port with enough charge starts. */
    public static void changed(ItemStack port) {
        if (!fitted(port)) {
            port.remove(ModDataComponents.FUSION_LIT.get());
        } else {
            ignite(port);
        }
    }

    /** After {@code module} came out of the port, also when another core goes in at the same click. */
    public static void removed(ItemStack port, ItemStack module) {
        if (module.getItem() instanceof PortModuleItem item && item.kind() == PortModuleItem.Kind.FUSION) {
            port.remove(ModDataComponents.FUSION_LIT.get());
        }
    }

    /**
     * Whether a core pays for this wright's work: one that runs in the port the wright lives in, while the
     * player has that port with them. A wright from a placed port always costs its normal price. Work
     * without a wright of its own is paid from what the player carries, so there any running core counts.
     */
    public static boolean pays(@Nullable Player player, @Nullable BuildJob job, @Nullable BuildJob.Hand hand) {
        if (hand != null && hand.homePort != null) {
            return false;
        }
        return pays(player, job == null || hand == null ? null : job.unitOf(hand));
    }

    /** Whether the player carries or wears a port with a running core, for what is paid at once like a scan pulse. */
    public static boolean pays(@Nullable Player player) {
        return pays(player, null);
    }

    static boolean pays(@Nullable Player player, @Nullable UUID unit) {
        if (player == null || !WrightsConfig.fusionCore()) {
            return false;
        }
        for (WrightportPlaces.Spot spot : WrightportPlaces.list(player)) {
            ItemStack port = WrightportPlaces.stack(player, spot.kind(), spot.index());
            if (running(port) && (unit == null || Swarm.from(port).units().stream().anyMatch(each -> each.id().equals(unit)))) {
                // Like the generators, it does nothing for a player who has not researched it.
                return Research.has(player, ResearchNode.FUSION_CORE);
            }
        }
        return false;
    }

    private static boolean lit(ItemStack port) {
        return port != null && port.getOrDefault(ModDataComponents.FUSION_LIT.get(), false);
    }

    private static boolean fitted(ItemStack port) {
        return port != null && port.getItem() instanceof PersonalWrightportItem && PortItems.kinds(port).contains(PortModuleItem.Kind.FUSION);
    }
}
