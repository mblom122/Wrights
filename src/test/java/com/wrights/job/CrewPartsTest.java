package com.wrights.job;

import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.platform.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CrewPartsTest {
    @Test
    void higherChassisSurvivesAssignmentAndReload() {
        Loadout mixed = new Loadout(2, 1, 3, WrightTier.APEX);
        BuildJob.Hand hand = new BuildJob.Hand();
        hand.fit(mixed);
        assertEquals(mixed, hand.parts());

        CompoundTag saved = new CompoundTag();
        hand.saveParts(saved);
        BuildJob.Hand resumed = new BuildJob.Hand();
        resumed.loadParts(saved);
        assertEquals(mixed, resumed.parts());
    }

    @Test
    void oldCrewAndHangarUpgradeBasicPartsConsistently() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "id", UUID.randomUUID());
        tag.putInt("speed", 0);
        tag.putInt("power", 3);
        tag.putInt("ops", 3);
        Loadout parts = Swarm.UNIT_CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().parts();
        assertEquals(new Loadout(1, 3, 1, 3), parts);
        assertTrue(parts.complete());
        BuildJob.Hand resumed = new BuildJob.Hand();
        resumed.loadParts(tag);
        assertEquals(parts, resumed.parts());
    }

    @Test
    void currentEmptySlotsAndPartialRotorSetsStayIncomplete() {
        for (int count = 0; count < Loadout.ROTORS; count++) {
            Loadout partial = Loadout.SCOUT.withRotors(1, count);
            var saved = Loadout.CODEC.encodeStart(NbtOps.INSTANCE, partial).getOrThrow();
            Loadout reloaded = Loadout.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
            assertEquals(partial, reloaded);
            assertFalse(reloaded.complete());
        }
        var savedFrame = Loadout.CODEC.encodeStart(NbtOps.INSTANCE, Loadout.FRAME).getOrThrow();
        assertEquals(Loadout.FRAME, Loadout.CODEC.parse(NbtOps.INSTANCE, savedFrame).getOrThrow());
    }
}
