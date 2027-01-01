package com.wrights.platform;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.CommandNode;
import com.wrights.WrightsMod;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.function.Consumer;

/**
 * {@code /save-all flush} says that all is saved when it is, and what makes a backup of a server starts then. The game
 * no longer waits for what others write, so our files are written before it says so.
 */
@EventBusSubscriber(modid = WrightsMod.MOD_ID)
public final class SavedAtOnce {
    private SavedAtOnce() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onCommands(RegisterCommandsEvent event) {
        CommandNode<CommandSourceStack> all = event.getDispatcher().getRoot().getChild("save-all");
        CommandNode<CommandSourceStack> flush = all == null ? null : all.getChild("flush");
        // Only a server of its own has the command.
        if (flush != null && flush.getCommand() != null) {
            all.addChild(Commands.literal("flush").executes(oursFirst(server -> server.saveEverything(true, true, true), flush.getCommand())).build());
        }
    }

    /** The game's command, run when {@code save} and what it has our files do is done. */
    public static Command<CommandSourceStack> oursFirst(Consumer<MinecraftServer> save, Command<CommandSourceStack> games) {
        return context -> {
            save.accept(context.getSource().getServer());
            DiskQueue.await();
            int done = games.run(context);
            DiskQueue.await();
            return done;
        };
    }
}
