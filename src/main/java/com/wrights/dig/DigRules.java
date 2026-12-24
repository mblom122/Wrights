package com.wrights.dig;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.world.entity.player.Player;

import com.wrights.WrightsConfig;
import com.wrights.research.Research;
import com.wrights.research.ResearchNode;

/** Which ways of digging a player has. */
public final class DigRules {
    private DigRules() {
    }

    /** The way a new job digs when the player asked for that one. Works on both sides. */
    public static DigMode allowed(Player player, DigMode wanted) {
        return allowed(wanted, keeps(player), WrightsConfig.allowMineVoid());
    }

    /** Whether the player's wrights can give the blocks they dig. */
    public static boolean keeps(Player player) {
        return Research.has(player, ResearchNode.KEEP_BLOCKS);
    }

    /** The project a way of digging waits for, or null when it is open. */
    @Nullable
    public static ResearchNode missing(DigMode mode, Predicate<ResearchNode> done) {
        ResearchNode node = switch (mode) {
            case VOID -> null;
            case KEEP -> ResearchNode.KEEP_BLOCKS;
            case FORTUNE -> ResearchNode.FORTUNE_1;
            case SILK -> ResearchNode.SILK_TOUCH;
        };
        return node == null || done.test(node) ? null : node;
    }

    /** Until the blocks can be kept they vanish, unless the server does not let them: then they are kept. */
    static DigMode allowed(DigMode wanted, boolean keeps, boolean voids) {
        if (!voids) {
            return wanted == DigMode.VOID || !keeps ? DigMode.KEEP : wanted;
        }
        return keeps ? wanted : DigMode.VOID;
    }
}
