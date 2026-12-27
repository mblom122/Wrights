package com.wrights.client;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.client.PortView.Kind;
import com.wrights.drone.AssemblyTransfers.Send;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.UpgradeCheck;
import com.wrights.drone.WrightTier;
import com.wrights.research.ResearchLevels;
import com.wrights.research.ResearchNode;

import static org.junit.jupiter.api.Assertions.*;

class PortViewTest {
    private static final Loadout RANGER = whole(WrightTier.RANGER);
    private static final Predicate<ResearchNode> ALL = node -> true;

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private static Loadout whole(int tier) {
        return new Loadout(tier, tier, tier, tier);
    }

    private static Predicate<ResearchNode> without(ResearchNode... nodes) {
        Set<ResearchNode> not = EnumSet.copyOf(List.of(nodes));
        return node -> !not.contains(node);
    }

    /** All research, with those projects at a level of their own. */
    private static ResearchLevels at(int level, ResearchNode... nodes) {
        return node -> List.of(nodes).contains(node) ? level : node.levels();
    }

    /** The server's answer with so many rotors, heads, cores and chassis missing. */
    private static UpgradeCheck answer(Send refusal, int target, List<Integer> missing, List<Integer> ordered) {
        return new UpgradeCheck(refusal, target, missing, ordered, List.of(0, 0, 0, 0));
    }

    private static UpgradeCheck answer(Send refusal, int target) {
        return answer(refusal, target, List.of(0, 0, 0, 0), List.of(0, 0, 0, 0));
    }

    @Test
    void theNumbersAreThoseOfTheParts() {
        PortView view = PortView.of(RANGER, ALL, answer(null, 3));
        assertEquals("17.5", view.now().speed());
        assertEquals(4, view.now().work());
        assertEquals("30", view.next().speed());
        assertEquals(8, view.next().work());
        assertTrue(view.next().energy() > view.now().energy());
    }

    /** Two parts of the same tier do more for a player who has done the research for it, and the screen says what this player gets. */
    @Test
    void blocksAtATimeFollowTheResearch() {
        PortView none = PortView.of(RANGER, at(0, ResearchNode.WORK_RANGER, ResearchNode.WORK_VECTOR), answer(null, 3));
        assertEquals(2, none.now().work());
        assertEquals(4, none.next().work());
        PortView some = PortView.of(RANGER, at(1, ResearchNode.WORK_RANGER, ResearchNode.WORK_VECTOR), answer(null, 3));
        assertEquals(3, some.now().work());
        assertEquals(6, some.next().work());
    }

    @Test
    void apexIsTheTop() {
        PortView view = PortView.of(whole(WrightTier.APEX), ALL, null);
        assertEquals(Kind.TOP, view.kind());
        assertNull(view.next());
        assertFalse(view.canSend());
    }

    @Test
    void missingResearchIsNamedAndTheUpgradeIsStillShown() {
        PortView view = PortView.of(RANGER, without(ResearchNode.CORE_VECTOR), answer(Send.NOT_RESEARCHED, 3));
        assertEquals(Kind.NOT_RESEARCHED, view.kind());
        assertEquals(ResearchNode.CORE_VECTOR, view.research());
        assertEquals(WrightTier.VECTOR, view.target());
        assertFalse(view.canSend());
        assertEquals(List.of(true, false, true, true), view.rows().stream().map(PortView.Row::researched).toList());
    }

    @Test
    void theBasicAssemblerTakesItByHandUntilTheAdvancedOneIsThere() {
        PortView early = PortView.of(RANGER, without(ResearchNode.ADVANCED_ASSEMBLER), answer(Send.NOT_RESEARCHED, 3));
        assertEquals(Kind.BY_HAND, early.kind());
        assertEquals(ResearchNode.ADVANCED_ASSEMBLER, early.research());
        assertFalse(early.canSend());

        PortView later = PortView.of(RANGER, ALL, answer(Send.NO_ASSEMBLER, 3));
        assertEquals(Kind.BY_HAND, later.kind());
        assertNull(later.research());
        assertTrue(later.canSend(), "The answer may be old, so the server is asked again");
    }

    @Test
    void tempestNeedsTheAdvancedAssembler() {
        assertEquals(Kind.NEEDS_ASSEMBLER, PortView.of(whole(3), without(ResearchNode.ADVANCED_ASSEMBLER), answer(Send.NOT_RESEARCHED, 4)).kind());
        PortView none = PortView.of(whole(3), ALL, answer(Send.NO_ASSEMBLER, 4));
        assertEquals(Kind.NEEDS_ASSEMBLER, none.kind());
        assertTrue(none.canSend());
    }

    @Test
    void missingPartsAreCounted() {
        // Counts are in the order rotor, head, core, chassis; the rows are shown as rotors, core, chassis, head.
        PortView view = PortView.of(RANGER, ALL, answer(null, 3, List.of(2, 0, 1, 0), List.of(0, 0, 0, 0)));
        assertEquals(Kind.MISSING, view.kind());
        assertEquals(List.of(PartSlot.ROTOR, PartSlot.CORE, PartSlot.CHASSIS, PartSlot.FABRICATOR), view.rows().stream().map(PortView.Row::part).toList());
        assertEquals("2/4", view.rows().get(0).count());
        assertEquals("0/1", view.rows().get(1).count());
        assertTrue(view.rows().get(2).ready());
        assertFalse(view.canOrder());
    }

    @Test
    void theNetworkIsOnlyAskedForWhatItCanMake() {
        assertTrue(PortView.of(RANGER, ALL, answer(null, 3, List.of(0, 0, 0, 0), List.of(2, 0, 0, 0))).canOrder());
        PortView some = PortView.of(RANGER, ALL, answer(null, 3, List.of(0, 0, 1, 0), List.of(2, 0, 0, 0)));
        assertEquals(Kind.MISSING, some.kind());
        assertTrue(some.canOrder());
    }

    @Test
    void whatTheAssemblerMakesItselfIsNotThereYet() {
        List<Integer> none = List.of(0, 0, 0, 0);
        PortView view = PortView.of(RANGER, ALL, new UpgradeCheck(null, 3, none, none, List.of(3, 0, 1, 0)));
        assertEquals(Kind.MAKES, view.kind());
        assertTrue(view.canSend());
        assertEquals("1/4", view.rows().get(0).count());
        assertFalse(view.rows().get(0).ready());
        assertTrue(view.rows().get(0).covered());
        assertFalse(view.canOrder());
        assertEquals(Kind.MISSING, PortView.of(RANGER, ALL, new UpgradeCheck(null, 3, List.of(0, 1, 0, 0), none, List.of(3, 0, 1, 0))).kind());
        assertTrue(PortView.of(RANGER, ALL, new UpgradeCheck(null, 3, none, List.of(0, 1, 0, 0), List.of(3, 0, 1, 0))).canOrder());
    }

    @Test
    void allPartsReady() {
        PortView view = PortView.of(RANGER, ALL, answer(null, 3));
        assertEquals(Kind.READY, view.kind());
        assertTrue(view.canSend() && view.whole());
        assertTrue(view.rows().stream().allMatch(PortView.Row::ready));
    }

    @Test
    void anAssemblerThatCannotTakeItNowCanStillBeAsked() {
        for (Send refusal : List.of(Send.NOT_LOADED, Send.QUEUE_FULL)) {
            PortView view = PortView.of(RANGER, ALL, answer(refusal, 3));
            assertEquals(Kind.REFUSED, view.kind());
            assertEquals(refusal, view.refusal());
            assertTrue(view.canSend());
        }
    }

    @Test
    void aMixedWrightIsMadeWholeFirst() {
        Loadout mixed = new Loadout(3, 2, 3, 3);
        PortView view = PortView.of(mixed, ALL, answer(null, 3, List.of(0, 1, 0, 0), List.of(0, 0, 0, 0)));
        assertFalse(view.whole());
        assertEquals(WrightTier.VECTOR, view.target());
        assertEquals(List.of(PartSlot.FABRICATOR), view.rows().stream().map(PortView.Row::part).toList());
        assertEquals("4", String.valueOf(view.now().work()), "The numbers are those of the parts it has");
    }

    @Test
    void untilTheServerHasAnsweredNothingIsCalledMissing() {
        PortView view = PortView.of(RANGER, ALL, null);
        assertEquals(Kind.CHECKING, view.kind());
        assertFalse(view.canSend());
    }

    @Test
    void anAnswerAboutAnotherTierIsNotUsed() {
        assertEquals(Kind.CHECKING, PortView.of(RANGER, ALL, answer(null, 4)).kind());
    }

    /** Another player, or an upgrade, may take a wright away while its panel is open. */
    @Test
    void thePanelFollowsTheWrightAndNotTheBay() {
        java.util.UUID a = new java.util.UUID(0, 1);
        java.util.UUID b = new java.util.UUID(0, 2);
        java.util.UUID c = new java.util.UUID(0, 3);
        assertEquals(1, PortView.follow(List.of(a, b, c), b, 1));
        assertEquals(0, PortView.follow(List.of(b, c), b, 1), "It moved up a bay");
        assertEquals(1, PortView.follow(List.of(a, c), b, 1), "It is gone: the next one takes its place");
        assertEquals(1, PortView.follow(List.of(a, b), c, 2), "The last one is gone");
        assertEquals(-1, PortView.follow(List.of(), a, 0));
        assertEquals(0, PortView.follow(List.of(a), null, 0));
    }
}
