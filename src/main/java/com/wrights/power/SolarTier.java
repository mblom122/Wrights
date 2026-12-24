package com.wrights.power;

import java.util.Locale;

import com.wrights.WrightsConfig;

/** The five Solar Panels, one for each age. */
public enum SolarTier {
    SCOUT(10), RANGER(25), VECTOR(60), TEMPEST(150), APEX(400);

    /** Forge Energy per tick in full sun when the server config says nothing else. */
    public final int standard;

    SolarTier(int standard) {
        this.standard = standard;
    }

    /** The age it belongs to, 1 to 5. */
    public int age() {
        return ordinal() + 1;
    }

    /** "scout_solar_panel" and so on: its block, its item and its files. */
    public String id() {
        return name().toLowerCase(Locale.ROOT) + "_solar_panel";
    }

    /** Forge Energy per tick in full sun on this server. 0 when energy is switched off. */
    public int perTick() {
        return WrightsConfig.solarPanelPerTick(this);
    }

    /** What it holds until something takes it. */
    public int capacity() {
        return SolarMath.capacity(perTick(), WrightsConfig.solarPanelBufferSeconds());
    }
}
