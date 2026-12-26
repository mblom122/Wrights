package com.wrights.crew;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.CrewChoice.Part;

class CrewChoiceTest {
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final UUID C = new UUID(0, 3);

    private static List<UUID> order(CrewChoice choice) {
        return choice.order(List.of(A, B, C), Function.identity());
    }

    private static CrewChoice choice(Mode mode, Set<UUID> chosen, Set<UUID> never) {
        return new CrewChoice(mode, chosen, never, false);
    }

    @Test
    void everyoneGoesInTheOrderTheyCame() {
        assertEquals(List.of(A, B, C), order(CrewChoice.EVERYONE));
        assertEquals(List.of(A, B, C), order(choice(Mode.EVERYONE, Set.of(C), Set.of())));
    }

    @Test
    void theChosenGoFirstAndTheOthersHelp() {
        assertEquals(List.of(C, A, B), order(choice(Mode.FIRST, Set.of(C), Set.of())));
    }

    @Test
    void onlyTheChosenGo() {
        assertEquals(List.of(B), order(choice(Mode.ONLY, Set.of(B), Set.of())));
    }

    @Test
    void neverIsStrongerThanChosen() {
        assertEquals(List.of(B, C), order(choice(Mode.EVERYONE, Set.of(), Set.of(A))));
        assertEquals(List.of(B), order(choice(Mode.ONLY, Set.of(A, B), Set.of(A))));
        assertEquals(List.of(B, C), order(choice(Mode.ONLY, Set.of(A), Set.of(A))), "Nobody is left to wait for");
    }

    /** One that is set to other work does not go, and "only these" does not become everyone when all of these are. */
    @Test
    void thoseSetToOtherWorkAreLeftOut() {
        assertEquals(List.of(B, C), order(CrewChoice.EVERYONE.without(Set.of(A))));
        assertEquals(List.of(B, A), order(choice(Mode.FIRST, Set.of(B, C), Set.of()).without(Set.of(C))));
        assertEquals(List.of(A, B), order(choice(Mode.FIRST, Set.of(C), Set.of()).without(Set.of(C))));
        assertEquals(List.of(B), order(choice(Mode.ONLY, Set.of(A, B), Set.of()).without(Set.of(A))));
        assertEquals(List.of(), order(choice(Mode.ONLY, Set.of(A), Set.of()).without(Set.of(A))));
        assertEquals(Mode.ONLY, choice(Mode.ONLY, Set.of(A), Set.of()).without(Set.of(A)).works());
        CrewChoice same = choice(Mode.ONLY, Set.of(A), Set.of());
        assertSame(same, same.without(Set.of()));
    }

    @Test
    void onlyTheseWithNobodyChosenIsEveryone() {
        assertEquals(List.of(A, B, C), order(choice(Mode.ONLY, Set.of(), Set.of())));
        assertTrue(choice(Mode.ONLY, Set.of(), Set.of()).plain());
    }

    @Test
    void clickingABoxGoesThroughAllFour() {
        CrewChoice choice = CrewChoice.EVERYONE;
        for (Part part : new Part[] {Part.FIRST, Part.ONLY, Part.NEVER, Part.HELP}) {
            choice = choice.withPart(A, choice.part(A).next());
            assertEquals(part, choice.part(A));
        }
        assertEquals(CrewChoice.EVERYONE, choice);
    }

    /** One going first and one going alone can't both hold for the same kind of job. */
    @Test
    void theChosenShareOneRule() {
        CrewChoice choice = CrewChoice.EVERYONE.withPart(A, Part.FIRST).withPart(B, Part.ONLY);
        assertEquals(Part.ONLY, choice.part(A));
        assertEquals(List.of(A, B), order(choice));
        assertEquals(Part.ONLY, choice.withPart(A, Part.NEVER).part(B));
    }

    @Test
    void itIsSavedWhole() {
        CrewChoice choice = new CrewChoice(Mode.FIRST, Set.of(A, C), Set.of(B), true);
        assertEquals(choice, CrewChoice.load(choice.save()));
        assertEquals(CrewChoice.EVERYONE, CrewChoice.load(new net.minecraft.nbt.CompoundTag()));
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        choice.write(buf);
        assertEquals(choice, CrewChoice.read(buf));
    }

    @Test
    void noTwoGetTheSameName() {
        assertTrue(WrightNames.NAMES.size() >= 40);
        assertEquals(WrightNames.NAMES.size(), new HashSet<>(WrightNames.NAMES).size());
        Set<String> taken = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            assertTrue(taken.add(WrightNames.pick(UUID.randomUUID(), taken)));
        }
        assertNotEquals(WrightNames.pick(A, Set.of()), WrightNames.pick(A, Set.of(WrightNames.pick(A, Set.of()).toUpperCase())), "Also when the player wrote it in capitals");
    }

    @Test
    void everyKindIsShownOnce() {
        assertEquals(Set.of(JobType.values()), new HashSet<>(JobType.SHOWN));
        assertEquals(JobType.values().length, JobType.SHOWN.size());
        for (JobType type : JobType.values()) {
            assertSame(type, JobType.byId(type.id()));
        }
        assertNull(JobType.byId("later"));
    }
}
