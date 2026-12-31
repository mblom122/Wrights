package com.wrights.platform;

//? if >=26.1 {
/*import com.wrights.WrightsMod;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
*///?} else {
import net.neoforged.neoforge.common.IOUtilities;
//?}

/** Writes files one after the other on a thread of its own, in the order they were handed over. */
public final class DiskQueue {
    private DiskQueue() {}

    //? if >=26.1 {
    /*private static final ExecutorService THREAD = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Wrights saving");
        thread.setDaemon(true);
        return thread;
    });

    public static void add(Runnable write) {
        THREAD.execute(() -> {
            try {
                write.run();
            } catch (RuntimeException e) {
                WrightsMod.LOGGER.error("Could not save", e);
            }
        });
    }

    public static void await() { CompletableFuture.runAsync(() -> { }, THREAD).join(); }
    *///?} else {
    public static void add(Runnable write) { IOUtilities.withIOWorker(write); }

    /** Waits until all that is handed over so far is written. */
    public static void await() { IOUtilities.waitUntilIOWorkerComplete(); }
    //?}
}
