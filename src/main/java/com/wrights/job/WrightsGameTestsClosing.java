package com.wrights.job;

import java.util.Map;
import java.util.Queue;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.thread.BlockableEventLoop;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.CleanClose;
import com.wrights.WrightsMod;
import com.wrights.platform.Chunks;

/** The tick that closes a level, with a chunk that is still being made. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsClosing {
    private static final long LIMIT = 3_000_000_000L;

    private WrightsGameTestsClosing() {
    }

    /** An old unloading puts itself back until the chunk is made, and the chunk waits for work on this same thread. */
    @GameTest(template = "test_empty")
    public static void aHalfMadeChunkDoesNotHoldTheClosing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerChunkCache chunks = level.getChunkSource();
        Queue<Runnable> unloads = ObfuscationReflectionHelper.getPrivateValue(ChunkMap.class, chunks.chunkMap, "unloadQueue");
        Map<Long, ChunkHolder> holders = ObfuscationReflectionHelper.getPrivateValue(ChunkMap.class, chunks.chunkMap, "updatingChunkMap");
        BlockableEventLoop<Runnable> main = ObfuscationReflectionHelper.getPrivateValue(ServerChunkCache.class, chunks, "mainThreadProcessor");
        ChunkHolder chunk = holders.get(Chunks.key(Chunks.at(helper.absolutePos(BlockPos.ZERO))));
        chunk.increaseGenerationRefCount();
        //? if >=26.1 {
        /*main.schedule(chunk::decreaseGenerationRefCount);
        *///?} else {
        main.tell(chunk::decreaseGenerationRefCount);
        //?}
        boolean[] over = {false};
        unloads.add(new Runnable() {
            @Override
            public void run() {
                if (over[0] || chunk.isReadyForSaving()) {
                    return;
                }
                unloads.add(this);
            }
        });
        CleanClose.start(level.getServer());
        long end = System.nanoTime() + LIMIT;
        chunks.tick(() -> System.nanoTime() < end, false);
        boolean late = System.nanoTime() >= end;
        over[0] = true;
        boolean helped = CleanClose.stop();
        helper.assertFalse(late, "The closing tick never ends");
        helper.assertTrue(helped, "It ended by itself, so the test shows nothing");
        helper.succeed();
    }
}
