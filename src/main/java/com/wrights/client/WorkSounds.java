package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.BasicAssemblerBlockEntity;
import com.wrights.block.CrystalDisplay;
import com.wrights.block.CrystalGrowerBlockEntity;
import com.wrights.block.CrystalGrowth;
import com.wrights.block.LabDisplay;
import com.wrights.block.ModBlocks;
import com.wrights.block.ResearchLabBlockEntity;
import com.wrights.drone.Loadout;
import com.wrights.research.ResearchNode;
import com.wrights.sound.ModSounds;

/**
 * What the benches and labs near the player sound like while they work. All of it follows from what the client already
 * knows about the block, so the server sends nothing for it. A new kind of block only needs a line in {@link #ear}.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID, value = Dist.CLIENT)
public final class WorkSounds {
    /** Ticks between two looks for blocks that came into earshot. */
    private static final int SCAN_TICKS = 5;
    /** Ticks before a hum that is not playing (the sounds were reloaded, or too many played at once) is tried again. */
    private static final int RETRY_TICKS = 40;
    private static final int CHALK_TICKS = 20;

    private static final Map<BlockPos, Ear> EARS = new HashMap<>();
    private static ClientLevel level;
    private static int ticks;

    private WorkSounds() {
    }

    /** Listens to one block. */
    private abstract static class Ear {
        final BlockEntity block;

        Ear(BlockEntity block) {
            this.block = block;
        }

        void tick() {
            listen();
        }

        /** Plays what happened since the last tick. */
        abstract void listen();

        final void play(SoundEvent event, float volume) {
            play(event, volume, 1.0F);
        }

        final void play(SoundEvent event, float volume, float pitch) {
            BlockPos pos = block.getBlockPos();
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, event, SoundSource.BLOCKS, volume, pitch, false);
        }
    }

    /** Listens to a block that also hums while it works. */
    private abstract static class HumEar extends Ear {
        private final SoundEvent hum;
        private final float volume;
        private final BooleanSupplier working;
        @Nullable
        private BlockWorkSound sound;
        private int retryAt;

        HumEar(BlockEntity block, SoundEvent hum, float volume, BooleanSupplier working) {
            super(block);
            this.hum = hum;
            this.volume = volume;
            this.working = working;
        }

        @Override
        final void tick() {
            var sounds = Minecraft.getInstance().getSoundManager();
            if (sound != null && (sound.isStopped() || ticks >= retryAt && !sounds.isActive(sound))) {
                sound = null;
            }
            if (sound == null && working.getAsBoolean()) {
                sound = new BlockWorkSound(hum, block, working, volume);
                retryAt = ticks + RETRY_TICKS;
                sounds.play(sound);
            }
            listen();
        }
    }

    /** The Advanced Assembler: only its arms and the ring, and no hum. */
    private static final class CellEar extends Ear {
        private final AdvancedAssemblerBlockEntity assembler;
        private final CellCues cues;
        private final List<BlockCueSound> playing = new ArrayList<>();

        CellEar(AdvancedAssemblerBlockEntity assembler) {
            super(assembler);
            this.assembler = assembler;
            cues = new CellCues(assembler.mode(), job(), step(), assembler.progress(0.0F));
        }

        @Nullable
        private UUID job() {
            return assembler.job() == null ? null : assembler.job().id();
        }

        private int step() {
            return assembler.job() == null ? 0 : assembler.job().target();
        }

        @Override
        void listen() {
            var job = assembler.job();
            CellCues.Heard heard = cues.tick(ticks, assembler.mode(), job(), step(), assembler.progress(0.0F), assembler.ring(),
                    AdvancedAssemblerRenderer.plan(job, assembler.hyper()));
            if (heard.stopped()) {
                playing.forEach(BlockCueSound::end);
            }
            var sounds = Minecraft.getInstance().getSoundManager();
            playing.removeIf(sound -> sound.isStopped() || !sounds.isActive(sound));
            for (CellCues.Cue cue : heard.cues()) {
                BlockCueSound sound = new BlockCueSound(switch (cue) {
                    case ARM -> ModSounds.ADVANCED_ASSEMBLER_ARM.get();
                    case WELD -> ModSounds.ADVANCED_ASSEMBLER_WELD.get();
                    case TELEPORT -> ModSounds.ADVANCED_ASSEMBLER_TELEPORT.get();
                    case DONE -> ModSounds.ADVANCED_ASSEMBLER_DONE.get();
                }, assembler, cue.volume);
                playing.add(sound);
                sounds.play(sound);
            }
        }
    }

    private static final class BenchEar extends HumEar {
        private final BasicAssemblerBlockEntity bench;
        private boolean worked;
        private int made;
        /** How far the work was when last heard. The server may set it back a little; nothing is played twice for that. */
        private float heard;

        BenchEar(BasicAssemblerBlockEntity bench) {
            super(bench, ModSounds.BASIC_ASSEMBLER_LOOP.get(), 0.35F, bench::working);
            this.bench = bench;
            worked = bench.working();
            made = bench.made();
            heard = bench.progress(0.0F);
        }

        @Override
        void listen() {
            boolean works = bench.working();
            if (works != worked) {
                play(ModSounds.BASIC_ASSEMBLER_LAMP.get(), 0.5F);
            }
            if (works) {
                if (!worked || bench.made() != made) {
                    heard = BenchCues.START;
                }
                float now = bench.progress(0.0F);
                Loadout old = bench.upgrading();
                var recipe = bench.make().making();
                for (BenchCues.Cue cue : recipe != null ? new BenchMake(recipe.takes().size(), now).cues(heard)
                        : BenchCues.between(new BenchJob(old == null ? 0 : old.chassis(), bench.target(), now), heard, now)) {
                    switch (cue) {
                        case ARM -> play(ModSounds.BASIC_ASSEMBLER_ARM.get(), 0.5F);
                        case ATTACH -> play(ModSounds.BASIC_ASSEMBLER_ATTACH.get(), 0.6F);
                        case SOLDER -> play(ModSounds.BASIC_ASSEMBLER_SOLDER.get(), 0.5F);
                        case TURN -> play(ModSounds.BASIC_ASSEMBLER_TURN.get(), 0.6F);
                    }
                }
                heard = Math.max(heard, now);
            }
            worked = works;
            made = bench.made();
        }
    }

    private static final class LabEar extends HumEar {
        private final ResearchLabBlockEntity lab;
        private final boolean chalk;
        @Nullable
        private ResearchNode project;
        private int drawn;
        private int chalkAt;

        LabEar(ResearchLabBlockEntity lab, boolean chalk) {
            super(lab, (chalk ? ModSounds.BASIC_RESEARCH_LAB_LOOP : ModSounds.RESEARCH_LAB_LOOP).get(), 0.25F, lab::shownWorking);
            this.lab = lab;
            this.chalk = chalk;
            project = lab.shown().project();
            drawn = lab.shown().tenths();
        }

        @Override
        void listen() {
            LabDisplay shown = lab.shown();
            if (chalk && shown.project() != null && shown.project() == project && shown.tenths() > drawn && ticks >= chalkAt) {
                chalkAt = ticks + CHALK_TICKS;
                play(ModSounds.BASIC_RESEARCH_LAB_CHALK.get(), 0.5F);
            }
            project = shown.project();
            drawn = shown.tenths();
        }
    }

    private static final class GrowerEar extends HumEar {
        /** How the crystal rings at 25, 50 and 75 percent. */
        private static final float[] PITCH = {0.9F, 1.0F, 1.12F};
        private final CrystalGrowth crystal;
        /** The highest stage heard of this crystal. */
        private int stage;
        private int missing;

        GrowerEar(CrystalGrowerBlockEntity grower) {
            super(grower, ModSounds.CRYSTAL_GROWER_LOOP.get(), 0.2F, () -> grower.crystal().shown().growing() && !grower.crystal().shown().finished());
            crystal = grower.crystal();
            stage = crystal.shownStage(level.getGameTime());
            missing = missing();
        }

        /** How many things one crystal still needs. */
        private int missing() {
            int count = 0;
            for (int slot = 0; slot < CrystalGrowth.INGREDIENTS.size(); slot++) {
                count += crystal.shown().missing(slot);
            }
            return count;
        }

        @Override
        void listen() {
            int now = crystal.shownStage(level.getGameTime());
            if (CrystalDisplay.newStage(stage, now)) {
                if (now == CrystalDisplay.FINISHED) {
                    play(ModSounds.CRYSTAL_GROWER_DONE.get(), 0.6F);
                } else {
                    play(ModSounds.CRYSTAL_GROWER_GROW.get(), 0.5F, PITCH[now - 1]);
                }
            }
            stage = CrystalDisplay.highest(stage, now, crystal.shown().grown());
            int needs = missing();
            if (needs < missing) {
                play(ModSounds.CRYSTAL_GROWER_INSERT.get(), 0.5F);
            }
            missing = needs;
        }
    }

    @Nullable
    private static Ear ear(BlockEntity block) {
        if (block instanceof CrystalGrowerBlockEntity grower) {
            return new GrowerEar(grower);
        }
        if (block instanceof AdvancedAssemblerBlockEntity assembler) {
            return new CellEar(assembler);
        }
        if (block instanceof BasicAssemblerBlockEntity bench) {
            return new BenchEar(bench);
        }
        if (block instanceof ResearchLabBlockEntity lab) {
            return new LabEar(lab, lab.getBlockState().is(ModBlocks.BASIC_RESEARCH_LAB.get()));
        }
        return null;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (minecraft.level != level) {
            level = minecraft.level;
            EARS.clear();
        }
        if (level == null || player == null || minecraft.isPaused()) {
            return;
        }
        ticks++;
        EARS.values().removeIf(ear -> ear.block.isRemoved() || !near(player, ear.block));
        if (ticks % SCAN_TICKS == 0) {
            scan(player);
        }
        EARS.values().forEach(Ear::tick);
    }

    private static void scan(LocalPlayer player) {
        int reach = (int) BlockWorkSound.RANGE;
        BlockPos at = player.blockPosition();
        for (int x = SectionPos.blockToSectionCoord(at.getX() - reach); x <= SectionPos.blockToSectionCoord(at.getX() + reach); x++) {
            for (int z = SectionPos.blockToSectionCoord(at.getZ() - reach); z <= SectionPos.blockToSectionCoord(at.getZ() + reach); z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity block : chunk.getBlockEntities().values()) {
                    if (!EARS.containsKey(block.getBlockPos()) && near(player, block)) {
                        Ear ear = ear(block);
                        if (ear != null) {
                            EARS.put(block.getBlockPos(), ear);
                        }
                    }
                }
            }
        }
    }

    private static boolean near(LocalPlayer player, BlockEntity block) {
        return player.distanceToSqr(block.getBlockPos().getCenter()) <= BlockWorkSound.RANGE * BlockWorkSound.RANGE;
    }
}
