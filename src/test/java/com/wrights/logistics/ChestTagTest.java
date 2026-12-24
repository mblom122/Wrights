package com.wrights.logistics;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.ChestType;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChestTagTest {
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld"));
    private static final ResourceKey<Level> NETHER = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:the_nether"));

    @Test
    void bothHalvesOfADoubleChestGiveTheSamePosition() {
        BlockPos west = new BlockPos(10, 64, -5);
        BlockPos east = new BlockPos(11, 64, -5);
        assertEquals(west, ChestSpots.normal(west, east));
        assertEquals(west, ChestSpots.normal(east, west));
        BlockPos north = new BlockPos(10, 64, -6);
        assertEquals(north, ChestSpots.normal(west, north));
        assertEquals(north, ChestSpots.normal(north, west));
        assertEquals(west, ChestSpots.normal(west, null), "A single chest is its own position");
    }

    @Test
    void theOtherHalfIsFoundFromFacingAndSide() {
        BlockPos pos = new BlockPos(0, 70, 0);
        assertNull(ChestSpots.partner(pos, Direction.NORTH, ChestType.SINGLE));
        // As the game joins them: the left half's partner is clockwise of where the chest faces.
        assertEquals(pos.east(), ChestSpots.partner(pos, Direction.NORTH, ChestType.LEFT));
        assertEquals(pos.west(), ChestSpots.partner(pos, Direction.NORTH, ChestType.RIGHT));
        assertEquals(pos.south(), ChestSpots.partner(pos, Direction.EAST, ChestType.LEFT));
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos right = ChestSpots.partner(pos, facing, ChestType.LEFT);
            assertEquals(pos, ChestSpots.partner(right, facing, ChestType.RIGHT), "The halves must point at each other");
            assertEquals(ChestSpots.normal(pos, right), ChestSpots.normal(right, pos));
        }
    }

    @Test
    void aTagSurvivesSavingAndLoading() {
        UUID owner = UUID.randomUUID();
        ChestTag tag = new ChestTag(GlobalPos.of(NETHER, new BlockPos(1, 2, 3)), new BlockPos(2, 2, 3), owner,
                GlobalPos.of(NETHER, new BlockPos(9, 9, 9)), ChestRole.STORAGE,
                ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:stone")), List.of()), 7, "Stone", true);
        assertEquals(tag, ChestTag.load(tag.save()));
        ChestTag personal = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(-1, -2, -3)), null, owner, null,
                ChestRole.DUMP, ChestFilter.any(), 0, "", false);
        assertEquals(personal, ChestTag.load(personal.save()));
    }

    @Test
    void aDamagedOrUnknownEntryIsSkipped() {
        assertNull(ChestTag.load(new CompoundTag()));
        ChestTag tag = new ChestTag(GlobalPos.of(OVERWORLD, BlockPos.ZERO), null, UUID.randomUUID(), null,
                ChestRole.SUPPLY, null, 0, null, false);
        CompoundTag saved = tag.save();
        saved.putString("role", "a_role_from_a_newer_version");
        assertNull(ChestTag.load(saved));
    }

    @Test
    void aPlacedPortAndAPlayerHaveSeparateNets() {
        UUID owner = UUID.randomUUID();
        GlobalPos port = GlobalPos.of(OVERWORLD, new BlockPos(0, 64, 0));
        ChestTag placed = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(1, 64, 0)), null, owner, port,
                ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
        ChestTag personal = new ChestTag(GlobalPos.of(OVERWORLD, new BlockPos(2, 64, 0)), null, owner, null,
                ChestRole.STORAGE, ChestFilter.any(), 0, "", false);
        assertEquals(NetKey.placed(port), placed.net());
        assertEquals(NetKey.personal(owner), personal.net());
        assertNotEquals(placed.net(), personal.net());
        // The same coordinates in another dimension are another port.
        assertNotEquals(NetKey.placed(port), NetKey.placed(GlobalPos.of(NETHER, port.pos())));
        assertTrue(placed.ownedBy(owner) && !placed.ownedBy(UUID.randomUUID()));
    }
}
