package com.wrights.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
//? if >=26.1 {
/*import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
*///?}
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class Players {
    private Players() {}

    //? if >=26.1 {
    /*public static ServerLevel level(ServerPlayer player) { return player.level(); }

    public static void tell(Player player, Component message, boolean aboveHotbar) {
        if (aboveHotbar) {
            player.sendOverlayMessage(message);
        } else {
            player.sendSystemMessage(message);
        }
    }

    public static int slot(Inventory inventory) { return inventory.getSelectedSlot(); }
    public static void select(Inventory inventory, int slot) { inventory.setSelectedSlot(slot); }
    public static NonNullList<ItemStack> items(Inventory inventory) { return inventory.getNonEquipmentItems(); }
    public static String name(GameProfile profile) { return profile.name(); }
    public static UUID id(GameProfile profile) { return profile.id(); }

    public static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, true);
    }

    public static void hear(Player player, SoundEvent sound, SoundSource source, float volume, float pitch) {
        if (player instanceof ServerPlayer server) {
            server.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source,
                    player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
        } else {
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), sound, source, volume, pitch, false);
        }
    }

    public static boolean reaches(Player player, BlockPos pos, double more) { return player.isWithinBlockInteractionRange(pos, more); }
    public static boolean mayCommand(CommandSourceStack source) { return Commands.<CommandSourceStack>hasPermission(Commands.LEVEL_GAMEMASTERS).test(source); }
    *///?} else {
    public static ServerLevel level(ServerPlayer player) { return player.serverLevel(); }

    /** Shows a message above the hotbar, or in the chat. */
    public static void tell(Player player, Component message, boolean aboveHotbar) {
        player.displayClientMessage(message, aboveHotbar);
    }

    /** The slot of the hotbar that is in the hand. */
    public static int slot(Inventory inventory) { return inventory.selected; }
    public static void select(Inventory inventory, int slot) { inventory.selected = slot; }
    /** The hotbar and the bag, without what is worn or in the other hand. */
    public static NonNullList<ItemStack> items(Inventory inventory) { return inventory.items; }
    public static String name(GameProfile profile) { return profile.getName(); }
    public static UUID id(GameProfile profile) { return profile.getId(); }

    public static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, yaw, pitch);
    }

    /** Only this player hears it. */
    public static void hear(Player player, SoundEvent sound, SoundSource source, float volume, float pitch) {
        player.playNotifySound(sound, source, volume, pitch);
    }

    /** Whether the block is within the player's reach and that many blocks more. */
    public static boolean reaches(Player player, BlockPos pos, double more) { return player.canInteractWithBlock(pos, more); }
    /** Whether they may use commands that change the world. */
    public static boolean mayCommand(CommandSourceStack source) { return source.hasPermission(2); }
    //?}
}
