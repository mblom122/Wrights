package com.wrights.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

import com.wrights.WrightsConfig;
import com.wrights.job.BuildJob;
import com.wrights.job.CreditMath;
import com.wrights.job.JobCredits;
import com.wrights.network.BlueprintPayloads;
import com.wrights.network.BlueprintPayloads.JobLine;

/** What the menu says and shows about a job. */
final class JobText {
    static final int WAITS = 0xFFFFA62B;

    /** Blocks of one kind that are left to do. */
    record Left(Item item, int count) {
    }

    private static final Map<UUID, QuickEditModel> PICTURES = new HashMap<>();
    private static final Map<UUID, Integer> SIZES = new HashMap<>();

    private JobText() {
    }

    static Component state(JobLine job) {
        String port = job.sourceName();
        if (port != null && !port.isBlank() && job.hold() == BuildJob.HOLD_PORT_RANGE && !job.finished() && !job.saving() && !job.undoing()) {
            return Component.translatable("menu.wrights.hold_port_named", port);
        }
        Component reason = reason(job);
        if (reason != null) {
            return reason;
        }
        if (job.undoing() && !job.paused() && job.waitKind() == BuildJob.WAIT_ADVENTURE) {
            return why(job);
        }
        if (JobList.waits(job)) {
            return why(job);
        }
        Component wait = WrightsClientState.jobWait(job);
        return wait != null ? wait : Component.translatable(WrightsClientState.jobStatusKey(job));
    }

    /** What the server says keeps the wrights from it, or null. */
    @Nullable
    static Component reason(JobLine job) {
        com.wrights.network.CrewPayloads.JobCrewLine crew = CrewState.job(job.id());
        return crew == null || job.finished() || job.saving() ? null : crew.waiting();
    }

    /** Whether something above its ports keeps its wrights in. */
    static boolean blocked(JobLine job) {
        return reason(job) instanceof Component why && why.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().equals("message.wrights.crew_why_blocked");
    }

    /** What it needs of the wrights and how many have it, or that those who went are enough. Null when there is nothing to tell. */
    @Nullable
    static Component note(JobLine job) {
        com.wrights.network.CrewPayloads.JobCrewLine crew = CrewState.job(job.id());
        return crew == null || job.finished() || job.saving() ? null : crew.note();
    }

    /** What a waiting job waits for, in plain words. */
    private static Component why(JobLine job) {
        if (!job.paused()) {
            switch (job.waitKind()) {
                case BuildJob.WAIT_ITEMS -> {
                    Component missing = missing(job);
                    return missing != null ? missing : Component.translatable("menu.wrights.why_items");
                }
                case BuildJob.WAIT_ENERGY -> {
                    return Component.translatable("menu.wrights.why_energy");
                }
                case BuildJob.WAIT_CREDITS -> {
                    return Component.translatable("menu.wrights.why_credits");
                }
                case BuildJob.WAIT_ADVENTURE -> {
                    return Component.translatable("menu.wrights.why_adventure");
                }
                case BuildJob.WAIT_FULL -> {
                    return Component.translatable("menu.wrights.why_full");
                }
                case BuildJob.WAIT_NET_FULL -> {
                    return Component.translatable("menu.wrights.why_net_full");
                }
                case BuildJob.WAIT_NET_OFF -> {
                    return Component.translatable("menu.wrights.why_net_off");
                }
                case BuildJob.WAIT_CHUNK -> {
                    return Component.translatable("menu.wrights.why_chunk");
                }
                case BuildJob.WAIT_GROW -> {
                    return Component.translatable("menu.wrights.why_grow");
                }
                default -> {
                }
            }
            if (job.queued()) {
                return Component.translatable("menu.wrights.why_queued");
            }
        }
        return Component.translatable(switch (job.hold()) {
            case BuildJob.HOLD_NO_WRIGHTS -> "menu.wrights.why_no_wrights";
            case BuildJob.HOLD_PLAYER_RANGE -> "menu.wrights.why_player";
            case BuildJob.HOLD_PORT_RANGE -> "menu.wrights.why_port";
            case BuildJob.HOLD_DIMENSION -> "menu.wrights.why_dimension";
            default -> "menu.wrights.why_chunk";
        });
    }

    static int color(JobLine job) {
        if (job.finished()) {
            return job.stopped() ? MenuParts.BAD : job.undone() || job.undoing() ? HoloStyle.MUTED : MenuParts.GOOD;
        }
        // Nothing is wrong when no crystal is ready.
        boolean grows = !job.paused() && job.waitKind() == BuildJob.WAIT_GROW && job.hold() == BuildJob.HOLD_NONE;
        return job.paused() || JobList.waits(job) && !grows ? WAITS : HoloStyle.LIGHT_CYAN;
    }

    static int percent(JobLine job) {
        return job.finished() && job.skipped() <= 0 && !job.stopped() && !job.undone() && !job.undoing() ? 100 : WrightsClientState.percent(job);
    }

    /** Who does it, or null when nobody is known. */
    @Nullable
    static Component source(JobLine job) {
        BlockPos at = job.sourcePort();
        boolean place = job.labelPort() && at != null && !at.equals(BlockPos.ZERO);
        String name = job.sourceName();
        boolean named = name != null && !name.isBlank();
        if (job.source() != 2 && job.source() != 3) {
            return job.source() == 1 || job.finished() ? Component.translatable("menu.wrights.job_from_you") : null;
        }
        String key = (job.source() == 2 ? "menu.wrights.job_from_port" : "menu.wrights.job_from_both") + (named ? "_named" : "") + (place ? "_at" : "");
        return named && place ? Component.translatable(key, name, at.getX(), at.getY(), at.getZ())
                : named ? Component.translatable(key, name)
                : place ? Component.translatable(key, at.getX(), at.getY(), at.getZ())
                : Component.translatable(key);
    }

    /** Blocks it left out and blocks it saves for later, or null. */
    @Nullable
    static Component skipped(JobLine job) {
        MutableComponent text = null;
        if (job.skipped() > 0 || job.finished() && !job.undoing() && !job.undone()) {
            text = Component.translatable("menu.wrights.job_skipped", WrightsUi.count(job.skipped()), job.skipped() * 100 / Math.max(1, job.total()));
        }
        if (job.held() > 0 && !job.finished()) {
            Component held = Component.translatable("menu.wrights.job_held", WrightsUi.count(job.held()));
            text = text == null ? held.copy() : text.append(", ").append(held);
        }
        return text;
    }

    /** A harvest that goes on. It has no end to count towards. */
    static boolean harvests(JobLine job) {
        com.wrights.network.CrewPayloads.JobCrewLine crew = CrewState.job(job.id());
        return !job.finished() && crew != null && crew.type() == com.wrights.crew.JobType.HARVEST;
    }

    static Component crystals(JobLine job) {
        return Component.translatable("menu.wrights.harvest_count", WrightsUi.count(Math.max(0, job.total() - job.done())), WrightsUi.count(job.done()));
    }

    /** "1 operation" or "6 operations", or null when they were not counted. */
    @Nullable
    static Component operations(JobLine job) {
        return job.operations() <= 0 ? null : job.operations() == 1 ? Component.translatable("hud.wrights.done_operations_one")
                : Component.translatable("hud.wrights.done_operations", WrightsUi.count(job.operations()));
    }

    /** The same, for a job that goes on. */
    @Nullable
    static Component soFar(JobLine job) {
        Component operations = operations(job);
        return operations == null || job.finished() ? operations : Component.translatable("menu.wrights.jobs_so_far", operations);
    }

    private static Component blocks(int count) {
        return count == 1 ? Component.translatable("menu.wrights.jobs_one_block") : Component.translatable("menu.wrights.job_preview_blocks", WrightsUi.count(count));
    }

    /** How far it is and how many operations that took: "40 blocks in 6 operations, 17s". Null when there is nothing to tell. */
    @Nullable
    static Component progress(JobLine job) {
        Component so = soFar(job);
        if (job.finished()) {
            if (so == null || job.undone() || job.undoing() || job.placed() <= 0) {
                return so;
            }
            Component done = Component.translatable("menu.wrights.jobs_blocks_in", blocks(job.placed()), so);
            return job.workedTicks() < 20 ? done : Component.translatable("menu.wrights.jobs_and", done, WrightsClientState.formatSeconds(job.workedTicks() / 20));
        }
        if (harvests(job)) {
            return so;
        }
        int left = Math.max(0, job.total() - job.done());
        Component far = reason(job) != null ? left == 1 ? Component.translatable("menu.wrights.jobs_one_block_left") : Component.translatable("menu.wrights.jobs_n_blocks_left", WrightsUi.count(left))
                : Component.translatable("menu.wrights.jobs_done_of", WrightsUi.count(job.done()), WrightsUi.count(job.total()));
        return so == null ? far : Component.translatable("menu.wrights.jobs_and", far, so);
    }

    /** How many blocks one operation took, or null when that is not known. */
    @Nullable
    static Component each(JobLine job) {
        if (job.operations() <= 0 || job.placed() <= 0 || job.undoing() || job.undone()) {
            return null;
        }
        // One decimal, and none for a whole number.
        long tenths = Math.round(job.placed() * 10D / job.operations());
        return tenths == 10 ? Component.translatable("menu.wrights.jobs_each_one")
                : Component.translatable("menu.wrights.jobs_each", tenths % 10 == 0 ? WrightsUi.count(tenths / 10) : WrightsUi.count(tenths / 10) + "." + tenths % 10);
    }

    static Component tip(JobLine job) {
        MutableComponent text = Component.literal(job.name()).append("\n").append(state(job))
                .append("\n").append(harvests(job) ? crystals(job) : Component.translatable("menu.wrights.job_percent", percent(job), WrightsUi.count(job.done()), WrightsUi.count(job.total())))
                .append("\n").append(Component.translatable("menu.wrights.size", job.sizeX(), job.sizeY(), job.sizeZ()));
        if (job.finished() && job.workedTicks() >= 20) {
            text.append("\n").append(Component.translatable("history.wrights.took", WrightsClientState.formatSeconds(job.workedTicks() / 20)));
        }
        for (Component line : java.util.Arrays.asList(soFar(job), each(job))) {
            if (line != null) {
                text.append("\n").append(line);
            }
        }
        Component note = note(job);
        if (note != null) {
            text.append("\n").append(note);
        }
        Component skipped = skipped(job);
        if (skipped != null) {
            text.append("\n").append(skipped);
        }
        return text.append("\n").append(Component.translatable("menu.wrights.jobs_open_tip"));
    }

    // ------------------------------------------------------------------ blocks

    /** What is left to do of every kind, the most first. Digging needs no blocks, so it has none. */
    static List<Left> left(JobLine job) {
        WrightsClientState.ActiveBuild build = WrightsClientState.activeBuilds.get(job.id());
        if (build == null || build.mine() || job.finished()) {
            return List.of();
        }
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (WrightsClientState.Ghost ghost : build.ghosts()) {
            if (build.inBounds(ghost.x(), ghost.y(), ghost.z())) {
                Item item = Block.stateById(ghost.stateId()).getBlock().asItem();
                if (item != Items.AIR) {
                    counts.merge(item, 1, Integer::sum);
                }
            }
        }
        return counts.entrySet().stream().map(entry -> new Left(entry.getKey(), entry.getValue())).sorted((a, b) -> b.count - a.count).toList();
    }

    static int carried(Item item) {
        var player = Minecraft.getInstance() == null ? null : Minecraft.getInstance().player;
        return player == null ? 0 : player.getInventory().countItem(item);
    }

    /** "Needs 26 more Oak Planks": what the wrights that stand still were to place. */
    @Nullable
    private static Component missing(JobLine job) {
        ItemStack wanted = job.crewHands().stream().map(BlueprintPayloads.CrewHand::block).filter(block -> block != null && !block.isEmpty()
                && carried(block.getItem()) == 0).findFirst().orElse(null);
        if (wanted == null) {
            return null;
        }
        int count = left(job).stream().filter(line -> line.item == wanted.getItem()).mapToInt(Left::count).findFirst().orElse(1);
        return Component.translatable("menu.wrights.why_blocks", WrightsUi.count(count), wanted.getHoverName());
    }

    /** What the job looked like when it was seen first; it does not melt away while it is built. */
    static void picture(HoloDraw draw, JobLine job, float x, float floor, float radius, float room, float yaw) {
        WrightsClientState.ActiveBuild build = WrightsClientState.activeBuilds.get(job.id());
        int cells = build == null ? 0 : build.ghosts().size();
        if (cells > SIZES.getOrDefault(job.id(), 0)) {
            PICTURES.keySet().removeIf(id -> JobList.job(id) == null);
            SIZES.keySet().retainAll(PICTURES.keySet());
            PICTURES.put(job.id(), QuickEditModel.stored(List.copyOf(build.ghosts())));
            SIZES.put(job.id(), cells);
        }
        QuickEditModel model = PICTURES.get(job.id());
        if (model == null) {
            draw.icon("house_" + (job.finished() ? "g" : "c"), x - room * 0.6F, floor - room, room * 1.2F, room, 1F);
        } else {
            draw.graphics.flush();
            model.draw(draw.graphics, x, floor, radius, room, yaw);
        }
    }

    // ------------------------------------------------------------------ job credits

    /** The player's job credits, or null when the server does not use them. */
    @Nullable
    static Component credits() {
        long pool = JobCredits.clientPool();
        return pool <= 0L || !WrightsConfig.jobCredits() ? null : Component.translatable("menu.wrights.credits", CreditMath.percent(Math.min(pool, JobCredits.clientAmount()), pool));
    }

    static int creditColor() {
        long pool = JobCredits.clientPool();
        int percent = pool <= 0L ? 100 : CreditMath.percent(Math.min(pool, JobCredits.clientAmount()), pool);
        return percent <= 0 ? MenuParts.BAD : percent < 25 ? WAITS : HoloStyle.LIGHT_CYAN;
    }

    static Component creditTip() {
        long pool = JobCredits.clientPool();
        MutableComponent text = Component.translatable("menu.wrights.credits_exact", WrightsUi.count(Math.min(pool, JobCredits.clientAmount())), WrightsUi.count(pool))
                .append("\n").append(Component.translatable("menu.wrights.credits_cost", WrightsUi.count(WrightsConfig.creditFreeBlocks())));
        if (WrightsConfig.creditCrewPercent() > 0) {
            text.append("\n").append(Component.translatable("menu.wrights.credits_crew", WrightsConfig.creditCrewPercent()));
        }
        return text.append("\n").append(Component.translatable("menu.wrights.credits_refill", WrightsClientState.formatSeconds(WrightsConfig.creditRefillMinutes() * 60L)))
                .append("\n").append(Component.translatable("menu.wrights.credits_empty"));
    }
}
