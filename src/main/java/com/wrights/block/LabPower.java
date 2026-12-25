package com.wrights.block;

import com.wrights.WrightsConfig;

/** The Forge Energy a lab holds. Only work on a project of an age that needs power takes it out. */
public final class LabPower extends MachinePower {
    private final ResearchLabBlockEntity lab;

    LabPower(ResearchLabBlockEntity lab) {
        super(lab);
        this.lab = lab;
    }

    /** What a lab that can do projects up to its own last age can come to use. */
    @Override
    int most() {
        return WrightsConfig.researchMostPerTick(lab.highestAge());
    }

    @Override
    int input() {
        return WrightsConfig.labMaxInput();
    }

    @Override
    public int getMaxEnergyStored() {
        return WrightsConfig.labCapacity();
    }
}
