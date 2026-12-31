package com.wrights.platform;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Keeps a chunk loaded, without anything in it living, until it is let go. Never kept when the world closes. */
public final class WakeTicket {
    private WakeTicket() {}

    //? if >=26.1 {
    /*// Registering.start registers it.
    static final TicketType TYPE = new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING);

    public static void hold(ServerLevel level, ChunkPos chunk, long number) { level.getChunkSource().addTicketWithRadius(TYPE, chunk, 0); }
    public static void release(ServerLevel level, ChunkPos chunk, long number) { level.getChunkSource().removeTicketWithRadius(TYPE, chunk, 0); }
    *///?} else {
    private static final TicketType<Long> TYPE = TicketType.create("wrights:port_wake", Long::compareTo);

    /** Newer versions do not tell numbers apart, so a chunk may only be held once at a time. */
    public static void hold(ServerLevel level, ChunkPos chunk, long number) { level.getChunkSource().addRegionTicket(TYPE, chunk, 0, number); }
    public static void release(ServerLevel level, ChunkPos chunk, long number) { level.getChunkSource().removeRegionTicket(TYPE, chunk, 0, number); }
    //?}
}
