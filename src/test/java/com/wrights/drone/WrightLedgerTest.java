package com.wrights.drone;

import com.wrights.platform.Nbt;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WrightLedgerTest {
    private static final UUID ME = new UUID(1, 1);
    private static final UUID OTHER = new UUID(2, 2);
    private static final BlockPos A = new BlockPos(0, 64, 0);
    private static final BlockPos B = new BlockPos(96, 64, 0);
    private static final BlockPos C = new BlockPos(192, 64, 0);

    private final WrightLedger ledger = new WrightLedger();

    private void put(UUID owner, BlockPos pos, boolean joins) {
        ledger.remember(owner, Level.OVERWORLD, pos, 3, "Port", 6, joins);
    }

    @Test
    void onlyPortsOfTheSamePlayerInTheSameDimensionWorkTogether() {
        put(ME, A, true);
        put(OTHER, B, true);
        put(null, new BlockPos(16, 64, 0), true);
        ledger.remember(ME, Level.NETHER, B, 1, "", 4, true);
        assertEquals(List.of(List.of(A)), ledger.networks(ME, Level.OVERWORLD).networks());
        assertEquals(List.of(List.of(B)), ledger.networks(ME, Level.NETHER).networks());
        assertEquals(List.of(List.of(B)), ledger.networks(OTHER, Level.OVERWORLD).networks());
        assertEquals(List.of(), ledger.networks(null, Level.OVERWORLD).networks());
    }

    @Test
    void theSwitchAndTheBaysAreSavedAndOldWorldsHaveItOn() {
        put(ME, A, true);
        put(ME, B, false);
        CompoundTag saved = ledger.save(new CompoundTag(), null);
        WrightLedger back = WrightLedger.load(saved, null);
        assertEquals(2, back.networks(ME, Level.OVERWORLD).networks().size());
        assertTrue(back.listed(ME).stream().allMatch(port -> port.bays() == 6));
        assertEquals(List.of(false), back.listed(ME).stream().filter(port -> port.pos().equals(B)).map(WrightLedger.Placed::joins).toList());
        Nbt.getList(saved, "ports", Tag.TAG_COMPOUND).forEach(entry -> {
            ((CompoundTag) entry).remove("alone");
            ((CompoundTag) entry).remove("bays");
        });
        WrightLedger old = WrightLedger.load(saved, null);
        assertEquals(List.of(List.of(A, B)), old.networks(ME, Level.OVERWORLD).networks());
        assertTrue(old.listed(ME).stream().allMatch(port -> port.bays() == 0 && port.joins()));
    }

    @Test
    void networksAreWorkedOutAgainOnlyWhenSomethingThatDecidesThemChanges() {
        put(ME, A, true);
        put(ME, B, true);
        PortNetworks before = ledger.networks(ME, Level.OVERWORLD);
        ledger.remember(ME, Level.OVERWORLD, A, 9, "New name", 10, true);
        put(OTHER, C, true);
        ledger.remember(ME, Level.NETHER, A, 1, "", 4, true);
        assertSame(before, ledger.networks(ME, Level.OVERWORLD));

        put(ME, C, true);
        assertEquals(List.of(A, B, C), ledger.networks(ME, Level.OVERWORLD).network(A));
        assertEquals(List.of(), ledger.networks(OTHER, Level.OVERWORLD).networks(), "It changed hands");
        put(ME, B, false);
        assertEquals(List.of(A), ledger.networks(ME, Level.OVERWORLD).network(A));
        put(ME, B, true);
        assertEquals(3, ledger.networks(ME, Level.OVERWORLD).network(A).size());
        ledger.forget(Level.OVERWORLD, B);
        assertEquals(List.of(List.of(A), List.of(C)), ledger.networks(ME, Level.OVERWORLD).networks());
    }
}
