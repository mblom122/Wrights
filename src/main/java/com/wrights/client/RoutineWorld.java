package com.wrights.client;

import com.wrights.platform.Ids;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

/** What the pages about routines need from the game. A test gives them its own. */
interface RoutineWorld {
    /** Something to outline: what it is known by, where, and the name over it. */
    record Shown(Object id, String dimension, List<AABB> boxes, Component name) {
    }

    void send(CustomPacketPayload payload);

    /** Why nothing can be changed now, or null. */
    @Nullable
    Component lock();

    /** Why nothing can be aimed at in the world now, or null: that needs the Controller in a hand or on the hotbar. */
    @Nullable
    default Component hand() {
        return null;
    }

    boolean here(String dimension);

    /** What the block there looks like and whether its sides matter, or null when it is too far away to see. */
    @Nullable
    default SidePicture.Block block(net.minecraft.core.GlobalPos at) {
        return SidePicture.at(at);
    }

    /** How far that place is and which way, or null when it is not in this world. */
    @Nullable
    Component away(BlockPos to, String dimension);

    /** Outlines all of it for a few seconds, and closes the menu so that it can be seen. */
    void show(List<Shown> list);

    static RoutineWorld live() {
        return new RoutineWorld() {
            @Override
            public void send(CustomPacketPayload payload) {
                PacketDistributor.sendToServer(payload);
            }

            @Override
            @Nullable
            public Component lock() {
                return PlanActions.carries();
            }

            @Override
            @Nullable
            public Component hand() {
                return PlanActions.holds();
            }

            @Override
            public boolean here(String dimension) {
                Minecraft game = Minecraft.getInstance();
                return game.level != null && Ids.of(game.level.dimension()).toString().equals(dimension);
            }

            @Override
            @Nullable
            public Component away(BlockPos to, String dimension) {
                return RoutineList.away(to, dimension);
            }

            @Override
            public void show(List<Shown> list) {
                list.forEach(each -> ZoneGlow.show(each.id(), each.dimension(), each.boxes(), each.name()));
                Minecraft.getInstance().setScreen(null);
            }
        };
    }

    /** Why that place cannot be shown now, or null. */
    @Nullable
    default Component far(String dimension) {
        return here(dimension) ? null : Component.translatable("menu.wrights.list_other_world");
    }

    /** "12, 64, -8", with how far it is when it is in this world. */
    default Component place(BlockPos at, String dimension) {
        Component away = away(at, dimension);
        Component spot = Component.literal(JobCrew.at(at));
        return away == null ? spot : Component.translatable("menu.wrights.list_two", spot, away);
    }
}
