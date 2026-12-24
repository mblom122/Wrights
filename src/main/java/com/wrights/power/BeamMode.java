package com.wrights.power;

import java.util.Locale;

import net.minecraft.util.StringRepresentable;

/** What a Beam Link does: send the power of the block it sits on, or receive power into it. */
public enum BeamMode implements StringRepresentable {
    SEND, RECEIVE;

    public BeamMode other() {
        return this == SEND ? RECEIVE : SEND;
    }

    public String nameKey() {
        return "block.wrights.beam_link." + getSerializedName();
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
