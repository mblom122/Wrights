package com.wrights.job;

import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import com.wrights.dig.DigSpeed;
import com.wrights.drone.WrightTier;
import com.wrights.schematic.Schematic;

/** The blocks of a digging job that not every wright gets something out of, and what the player hears about them. */
final class HardBlocks {
    private final Map<Block, Integer> counts = new HashMap<>();
    private final Map<Block, Integer> needs = new HashMap<>();
    private int all;

    HardBlocks(Iterable<Schematic.Entry> entries) {
        for (Schematic.Entry entry : entries) {
            all++;
            Block block = entry.state().getBlock();
            if (needs.computeIfAbsent(block, any -> DigSpeed.needs(entry.state())) > WrightTier.SCOUT) {
                counts.merge(block, 1, Integer::sum);
            }
        }
    }

    /** How many are left when that is the best build head. */
    int left(int best) {
        return counts.entrySet().stream().filter(each -> needs.get(each.getKey()) > best).mapToInt(Map.Entry::getValue).sum();
    }

    /** Whether there is nothing at all for that build head. */
    boolean nothingFor(int best) {
        return all > 0 && left(best) == all;
    }

    /** What stays when that is the best build head, and which wright it takes. Null when nothing stays. */
    @Nullable
    Component word(int best) {
        Block most = counts.keySet().stream().filter(block -> needs.get(block) > best)
                .max(java.util.Comparator.<Block>comparingInt(counts::get).thenComparing(Block::getDescriptionId)).orElse(null);
        if (most == null) {
            return null;
        }
        Component why = needs.get(most) > WrightTier.APEX ? Component.translatable("message.wrights.crew_why_weak_none", most.getName())
                : Component.translatable("message.wrights.crew_why_weak", most.getName(), Component.translatable(WrightTier.nameKey(needs.get(most))));
        return nothingFor(best) ? why : Component.translatable("message.wrights.hard_stay", left(best), why);
    }
}
