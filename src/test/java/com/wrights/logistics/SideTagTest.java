package com.wrights.logistics;

import com.wrights.platform.Nbt;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SideTagTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:raw_iron");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final GlobalPos POS = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("minecraft:overworld")), new BlockPos(3, 64, -7));

    private static ChestTag whole(ChestRole role, ChestFilter filter) {
        return new ChestTag(POS, null, new UUID(1L, 2L), null, role, filter, 4, "Smelter", false);
    }

    private static List<SideTag> smelter() {
        return List.of(new SideTag(1, SideTag.bit(Direction.UP), ChestRole.REQUEST, ChestFilter.request(Map.of(IRON, 64)), null, null, null),
                new SideTag(2, SideTag.bit(Direction.EAST), ChestRole.REQUEST, ChestFilter.request(Map.of(COAL, 16)), null, null, null),
                new SideTag(5, SideTag.bit(Direction.DOWN), ChestRole.DUMP));
    }

    @Test
    void aTagFromBeforeIsOneTagForTheWholeBlockAndIsSavedAsItWas() {
        for (ChestRole role : ChestRole.values()) {
            ChestTag old = whole(role, null);
            CompoundTag saved = old.save();
            assertFalse(saved.contains("parts"), role + " is saved in a new way");
            ChestTag back = ChestTag.load(saved);
            assertEquals(old, back);
            assertFalse(back.sided());
            assertEquals(1, back.tags().size());
            assertEquals(role, back.tags().getFirst().role());
            assertTrue(back.tags().getFirst().everySide() && back.tags().getFirst().id() == 0);
            ChestTag view = back.view(back.tags().getFirst());
            if (back.gives()) {
                // Shown by what it gives, which for one from before is everything, right away and with nothing left behind.
                assertTrue(view.role() == role && view.filter().everything() && view.filter().taking().equals(ChestFilter.Taking.NONE));
            } else {
                assertEquals(back, view);
            }
        }
    }

    @Test
    void theTagsOfABlockSurviveSavingWithSidesItemsAndNumbers() {
        ChestTag tag = whole(ChestRole.MACHINE, ChestFilter.rules(List.of())).withParts(smelter());
        assertTrue(tag.sided());
        ChestTag back = ChestTag.load(tag.save());
        assertEquals(smelter(), back.parts());
        assertEquals("Smelter", back.name());
        assertEquals(4, back.priority());
        // Nothing that only knows whole blocks feeds it.
        assertEquals(ChestRole.MACHINE, back.role());
        assertFalse(back.feeds());
        // A change of name, priority or port leaves the tags alone.
        assertEquals(smelter(), back.withName("x").withPriority(1).withPort(null).parts());
    }

    @Test
    void aDamagedTagIsLeftOutAndTheOthersStay() {
        ChestTag tag = whole(ChestRole.MACHINE, ChestFilter.rules(List.of())).withParts(smelter());
        CompoundTag saved = tag.save();
        Nbt.getCompound(Nbt.getList(saved, "parts", 10), 0).putString("role", "storage");
        Nbt.getCompound(Nbt.getList(saved, "parts", 10), 1).putInt("sides", 0);
        assertEquals(List.of(smelter().get(2)), ChestTag.load(saved).parts());
    }

    @Test
    void whatATagWasToldComesBackWithItsRole() {
        SideTag lines = smelter().getFirst();
        SideTag dump = lines.withRole(ChestRole.DUMP);
        assertTrue(dump.filter().rules().isEmpty() && dump.told());
        assertEquals(lines.filter().wanted(), dump.withRole(ChestRole.REQUEST).filter().wanted());
        assertEquals(lines.sides(), dump.sides());
    }

    @Test
    void oneTagIsEditedAndTheOthersAreLeftAlone() {
        ChestTag tag = whole(ChestRole.MACHINE, ChestFilter.rules(List.of())).withParts(smelter());
        ChestTag next = tag.edit(2, view -> view.withFilter(ChestFilter.request(Map.of(COAL, 32))));
        assertEquals(Map.of(COAL, 32), next.part(2).filter().wanted());
        assertEquals(smelter().getFirst(), next.part(1));
        assertEquals(smelter().get(2), next.part(5));
        assertNull(tag.part(3));
    }
}
