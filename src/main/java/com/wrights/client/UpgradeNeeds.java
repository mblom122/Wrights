package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.UpgradeCheck;
import com.wrights.drone.WrightTier;
import com.wrights.network.UpgradePayloads;

/** What the wright shown in a port lacks for its next tier. The server is asked once for each wright that is shown. */
public final class UpgradeNeeds {
    @Nullable
    private static UUID unit;
    @Nullable
    private static Loadout parts;
    @Nullable
    private static UpgradeCheck check;

    private UpgradeNeeds() {
    }

    /** Forgets the answer, for when a port is opened. */
    static void reset() {
        unit = null;
        parts = null;
        check = null;
    }

    /** The answer for that wright, or null until it has come. Asks when it is another wright than last time, or its parts have changed. */
    @Nullable
    static UpgradeCheck of(Swarm.Unit shown) {
        if (!shown.id().equals(unit) || !shown.parts().equals(parts)) {
            unit = shown.id();
            parts = shown.parts();
            check = null;
            PacketDistributor.sendToServer(new UpgradePayloads.Ask(unit, parts));
        }
        return check;
    }

    public static void accept(UUID about, UpgradeCheck answer) {
        if (about.equals(unit)) {
            check = answer;
        }
    }

    /** Whether something stands in the way that the player has to see to. */
    static boolean lacks(@Nullable UpgradeCheck check) {
        return check != null && (check.refusal() != null || !check.missingParts().isEmpty());
    }

    static List<Component> tooltip(int target, @Nullable UpgradeCheck check) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("screen.wrights.upgrade_to", Component.translatable(WrightTier.nameKey(target))));
        if (check == null) {
            out.add(Component.translatable("screen.wrights.upgrade_checking").withStyle(ChatFormatting.GRAY));
            return out;
        }
        if (check.refusal() != null) {
            out.add(Component.translatable(check.refusal().key()).withStyle(ChatFormatting.RED));
        }
        list(out, "screen.wrights.upgrade_missing", check.missingParts(), ChatFormatting.RED);
        list(out, "screen.wrights.upgrade_made", check.madeParts(), ChatFormatting.AQUA);
        list(out, "screen.wrights.upgrade_ordered", check.orderedParts(), ChatFormatting.GOLD);
        if (!check.missingParts().isEmpty()) {
            if (check.refusal() == null) {
                out.add(Component.translatable("screen.wrights.upgrade_waits").withStyle(ChatFormatting.GRAY));
            }
        } else if (check.orderedParts().isEmpty() && check.madeParts().isEmpty()) {
            out.add(Component.translatable("screen.wrights.upgrade_has_all").withStyle(ChatFormatting.GREEN));
        }
        return out;
    }

    private static void list(List<Component> out, String title, List<ItemStack> parts, ChatFormatting color) {
        if (!parts.isEmpty()) {
            out.add(Component.translatable(title).withStyle(color));
            parts.forEach(part -> out.add(Component.translatable("screen.wrights.upgrade_part", part.getCount(), part.getHoverName())));
        }
    }
}
