package com.wrights.job;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.wrights.WrightsMod;
import com.wrights.gametest.GameTest;
import com.wrights.gametest.GameTestHolder;
import com.wrights.gametest.PrefixGameTestTemplate;
import com.wrights.platform.DiskQueue;
import com.wrights.platform.SavedAtOnce;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.concurrent.atomic.AtomicBoolean;

/** The command that saves all at once is done when our files are on the disk too. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsSavedAtOnce {
    private WrightsGameTestsSavedAtOnce() {
    }

    @GameTest(template = "test_empty")
    public static void theCommandSaysSavedWhenOurFilesAre(GameTestHelper helper) throws Exception {
        AtomicBoolean written = new AtomicBoolean();
        AtomicBoolean inTime = new AtomicBoolean();
        // Stands for the command of the game. The world of the tests is not saved.
        Command<CommandSourceStack> ours = SavedAtOnce.oursFirst(server -> DiskQueue.add(() -> {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            written.set(true);
        }), context -> {
            inTime.set(written.get());
            return 7;
        });
        var source = helper.getLevel().getServer().createCommandSourceStack();
        int done = ours.run(new CommandContextBuilder<>(new CommandDispatcher<CommandSourceStack>(), source, null, 0).build("save-all flush"));
        helper.assertTrue(done == 7 && inTime.get(), "It said that all was saved before our files were: " + done);
        helper.succeed();
    }
}
