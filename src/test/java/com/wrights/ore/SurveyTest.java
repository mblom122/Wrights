package com.wrights.ore;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import com.wrights.crew.CrewChoice;
import com.wrights.platform.Nbt;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchSet;

import static org.junit.jupiter.api.Assertions.*;

/** What is worked out about a survey without a world: its area, the way a wright flies, and what is saved. */
class SurveyTest {
    private static final ChunkPos HOME = new ChunkPos(-3, 7);
    private static final BlockPos PORT = HOME.getBlockAt(8, 70, 8);

    @Test
    void theAreaGrowsWithTheResearch() {
        assertEquals(-1, SurveyArea.radius(ResearchSet.EMPTY::has));
        assertEquals(1, SurveyArea.radius(ResearchSet.of(ResearchNode.SURVEY)::has));
        assertEquals(2, SurveyArea.radius(ResearchSet.of(ResearchNode.SURVEY, ResearchNode.STANDING_ORDER)::has));
        assertEquals(3, SurveyArea.radius(ResearchSet.all()::has));
        assertEquals(ResearchNode.SURVEY, SurveyArea.opens(1));
        assertEquals(ResearchNode.STANDING_ORDER, SurveyArea.opens(2));
        assertEquals(ResearchNode.DEEP_SCAN, SurveyArea.opens(3));
    }

    @Test
    void theNearestChunksComeFirst() {
        assertTrue(SurveyArea.around(HOME, -1).isEmpty());
        for (int radius = 0; radius <= 3; radius++) {
            List<ChunkPos> chunks = SurveyArea.around(HOME, radius);
            int side = radius * 2 + 1;
            assertEquals(side * side, chunks.size());
            assertEquals(side * side, new HashSet<>(chunks).size());
            assertEquals(HOME, chunks.getFirst());
            for (int i = 1; i < chunks.size(); i++) {
                assertTrue(HOME.distanceSquared(chunks.get(i - 1)) <= HOME.distanceSquared(chunks.get(i)), "Chunk " + i);
                assertTrue(HOME.getChessboardDistance(chunks.get(i)) <= radius);
            }
        }
        assertEquals(49, SurveyArea.around(HOME, 99).size(), "Never past the reach of the port");
    }

    @Test
    void aSweepStaysInItsChunkAndSeesAllOfIt() {
        Set<Integer> seen = new HashSet<>();
        Vec3 last = SurveyArea.sweep(HOME, 80, 0);
        for (int i = 0; i <= 400; i++) {
            Vec3 at = SurveyArea.sweep(HOME, 80, i / 400F);
            assertEquals(80, at.y, 1.0E-6);
            assertEquals(HOME, new ChunkPos(BlockPos.containing(at)));
            assertTrue(at.distanceTo(last) < 0.5, "It jumps at " + i);
            seen.add(((int) Math.floor(at.x) & 15) / 4 * 4 + ((int) Math.floor(at.z) & 15) / 4);
            last = at;
        }
        assertEquals(16, seen.size(), "Every corner of the chunk is flown over");
    }

    private static SurveyJob job(int radius) {
        return new SurveyJob(GlobalPos.of(Level.OVERWORLD, HOME.getBlockAt(8, 70, 8)), new UUID(1, 2), null, SurveyArea.around(HOME, radius));
    }

    @Test
    void aChunkIsTakenOnceAndGoesBackToItsPlace() {
        SurveyJob job = job(1);
        List<ChunkPos> all = List.copyOf(job.left());
        var first = job.fly(new UUID(9, 1), all.get(0), PORT);
        var second = job.fly(new UUID(9, 2), all.get(1), PORT);
        assertEquals(all.subList(2, 9), job.left());
        assertTrue(job.flies(new UUID(9, 1)) && !job.flies(new UUID(9, 3)));
        job.back(second);
        assertEquals(all.subList(1, 9), job.left());
        job.back(first);
        assertEquals(all, job.left());
        assertTrue(job.flights().isEmpty());
        var done = job.fly(new UUID(9, 1), all.get(4), PORT);
        job.done(done);
        assertEquals(8, job.left().size());
        assertFalse(job.left().contains(all.get(4)));
        assertEquals(1, job.count());
        assertFalse(job.over());
    }

    /** Each port pays for its own wrights, so those that are out are counted for each. */
    @Test
    void wrightsOfTwoPortsAreCountedApart() {
        SurveyJob job = job(1);
        List<ChunkPos> all = List.copyOf(job.left());
        BlockPos other = PORT.offset(96, 0, 0);
        job.fly(new UUID(9, 1), all.get(0), PORT);
        var lent = job.fly(new UUID(9, 2), all.get(1), other);
        job.fly(new UUID(9, 3), all.get(2), other);
        assertEquals(1, job.from(PORT));
        assertEquals(2, job.from(other));
        job.done(lent);
        assertEquals(1, job.from(other));
        assertTrue(job.drop(all.get(5)::equals));
        assertFalse(job.drop(all.get(5)::equals));
        assertEquals(5, job.left().size());
    }

    /** A flight is not saved: its chunk is one of those left, so it is flown and paid for from the start. */
    @Test
    void whatWasInTheAirIsLeftAfterLoading() {
        SurveyJob job = job(1);
        List<ChunkPos> all = List.copyOf(job.left());
        job.done(job.fly(new UUID(9, 1), all.get(0), PORT));
        job.fly(new UUID(9, 1), all.get(1), PORT);
        job.fly(new UUID(9, 2), all.get(3), PORT);
        SurveyBook book = new SurveyBook();
        book.add(job);
        SurveyJob again = SurveyBook.load(book.save(new CompoundTag(), null), null).at(job.port());
        assertNotNull(again);
        assertEquals(all.subList(1, 9), again.left());
        assertTrue(again.flights().isEmpty());
        assertEquals(job.owner(), again.owner());
        assertEquals(1, again.count());
        assertNull(again.choice());
        assertEquals(2, job.flights().size(), "Saving ended a flight");
    }

    @Test
    void whoGoesIsSavedAndABadFileDoesNoHarm() {
        CrewChoice only = new CrewChoice(CrewChoice.Mode.ONLY, Set.of(new UUID(9, 1)), Set.of(), false);
        SurveyJob job = new SurveyJob(job(1).port(), new UUID(1, 2), only, SurveyArea.around(HOME, 1));
        SurveyBook book = new SurveyBook();
        book.add(job);
        CompoundTag tag = book.save(new CompoundTag(), null);
        assertEquals(only, SurveyBook.load(tag, null).at(job.port()).choice());
        Nbt.getCompound(Nbt.getList(tag, "jobs", 10), 0).remove("port");
        assertTrue(SurveyBook.load(tag, null).jobs().isEmpty());
        assertTrue(SurveyBook.load(new CompoundTag(), null).jobs().isEmpty());
    }
}
