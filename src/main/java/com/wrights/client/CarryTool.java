package com.wrights.client;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.drone.carry.CarryActions;
import com.wrights.drone.carry.CarryLook;
import com.wrights.drone.carry.CarryRules;
import com.wrights.network.CarryPayloads;

/** Carry on the controller: right-click lifts the aimed block, or sets the carried one down. Which of the two follows from what the wright has. */
public final class CarryTool {
    /** What the player's wright has, see {@link CarryLook}; empty for nothing. */
    private static CompoundTag held = new CompoundTag();
    private static int turns;
    @Nullable
    private static Aim aim;
    private static long aimedAt = Long.MIN_VALUE;

    /**
     * What a right-click would do now.
     *
     * @param click the block looked at
     * @param pos the block that is lifted, or the place it is set down in
     * @param state that block as it is, or as it will stand
     * @param refusal why it cannot be done, or null
     */
    record Aim(BlockPos click, Direction face, BlockPos pos, BlockState state, @Nullable Component refusal) {
    }

    private CarryTool() {
    }

    static boolean active() {
        return WrightsClientState.mode == WrightsClientState.Mode.CARRY;
    }

    static boolean carrying() {
        return !held.isEmpty();
    }

    /** A carried block can always be set down, also when Carry has been switched off since. */
    static boolean allowed() {
        Player player = Minecraft.getInstance().player;
        return carrying() || player != null && CarryActions.allowed(player);
    }

    /** The server says what the wright has now. */
    public static void hold(CompoundTag look) {
        held = look;
        turns = 0;
        aimedAt = Long.MIN_VALUE;
    }

    static void forget() {
        hold(new CompoundTag());
        aim = null;
    }

    static Component name() {
        return CarryLook.name(held);
    }

    /** Quarter turns clockwise for the block when it is set down. */
    static void turn(int by) {
        turns = Math.floorMod(turns + by, 4);
        aimedAt = Long.MIN_VALUE;
    }

    static int turns() {
        return turns;
    }

    /** Looked up once a tick. Null when no block is in sight. */
    @Nullable
    static Aim aim() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return null;
        }
        if (aimedAt != level.getGameTime()) {
            aimedAt = level.getGameTime();
            aim = look(level);
        }
        return aim;
    }

    @Nullable
    private static Aim look(ClientLevel level) {
        BlockHitResult hit = WrightsClientState.lookHit();
        if (hit == null) {
            return null;
        }
        BlockPos click = hit.getBlockPos();
        if (!carrying()) {
            BlockState state = level.getBlockState(click);
            CarryRules.Refusal refusal = CarryRules.block(level, click, state);
            return new Aim(click, hit.getDirection(), click, state, refusal == CarryRules.Refusal.NONE ? null : refusal.text());
        }
        BlockPos pos = CarryActions.target(level, click, hit.getDirection());
        BlockState carried = CarryLook.state(held).orElse(null);
        if (carried == null) {
            return new Aim(click, hit.getDirection(), pos, level.getBlockState(pos), Component.translatable("message.wrights.carry_unknown", name()));
        }
        BlockState state = CarryActions.fitted(level, pos, carried, turns);
        String why = CarryActions.blocked(level, pos, state);
        return new Aim(click, hit.getDirection(), pos, state.isAir() ? carried : state, why == null ? null : Component.translatable("message.wrights." + why));
    }

    /** The server checks it all again, and answers with the reason when it cannot be done. */
    static void click(Player player) {
        aimedAt = Long.MIN_VALUE;
        Aim now = aim();
        if (now == null) {
            player.displayClientMessage(Component.translatable("message.wrights.carry_look"), true);
        } else if (now.refusal() != null) {
            player.displayClientMessage(now.refusal(), true);
        } else if (carrying()) {
            PacketDistributor.sendToServer(new CarryPayloads.Drop(now.click(), now.face(), turns));
        } else {
            PacketDistributor.sendToServer(new CarryPayloads.PickUp(now.click()));
        }
    }
}
