package com.wrights.platform.client;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class ToServer {
    private ToServer() {}

    //? if >=26.1 {
    /*public static void send(CustomPacketPayload message) { net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(message); }
    *///?} else {
    public static void send(CustomPacketPayload message) { net.neoforged.neoforge.network.PacketDistributor.sendToServer(message); }
    //?}
}
