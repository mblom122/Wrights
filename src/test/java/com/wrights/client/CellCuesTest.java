package com.wrights.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.sounds.JOrbisAudioStream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.AdvancedAssemblerBlockEntity.Mode;
import com.wrights.client.CellCues.Cue;
import com.wrights.drone.WrightTier;

/** What is heard of the Advanced Assembler, for everything it makes and at every speed. Nobody listens here: it is about when and how loud. */
class CellCuesTest {
    /** From the fastest the settings allow to a slow one; the first is for materials alone, which take half the time. */
    private static final int[] SPEEDS = {10, 20, 40, 100, 400};
    private static final int MOVE = AdvancedAssemblerBlockEntity.MOVE_TICKS;
    /** No material takes more ingredients. */
    private static final int MATERIAL = 4;

    private interface Check {
        void accept(String name, CellPlan plan, boolean component, int ticks, int move);
    }

    @BeforeAll
    static void loadMeshes() throws Exception {
        ArmReachTest.loadMeshes();
    }

    private static void every(Check check) {
        for (int ticks : SPEEDS) {
            for (int i = 1; i <= MATERIAL; i++) {
                check.accept("material of " + i + " in " + ticks, CellPlan.component(i, 0), true, ticks, MOVE / 2);
            }
            if (ticks == SPEEDS[0]) {
                continue;
            }
            for (boolean hyper : new boolean[] {false, true}) {
                for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                    check.accept((hyper ? "hyper " : "") + "new " + tier + " in " + ticks, CellPlan.of(0, tier, hyper, 0), false, ticks, MOVE);
                    if (tier > WrightTier.SCOUT) {
                        check.accept((hyper ? "hyper " : "") + "upgrade to " + tier + " in " + ticks, CellPlan.of(tier - 1, tier, hyper, 0), false, ticks, MOVE);
                    }
                }
            }
            for (int i = 1; i <= 8; i++) {
                check.accept("component of " + i + " in " + ticks, CellPlan.component(i, 0), true, ticks, MOVE);
            }
        }
    }

    /** The ticks at which each kind is heard in a whole job, counted from when the work itself begins. */
    private static Map<Cue, List<Integer>> job(CellPlan plan, boolean component, int ticks, int move) {
        CellCues cues = new CellCues(Mode.IDLE, null, 0, 0.0F);
        Map<Cue, List<Integer>> heard = new EnumMap<>(Cue.class);
        for (Cue cue : Cue.values()) {
            heard.put(cue, new ArrayList<>());
        }
        UUID id = UUID.randomUUID();
        int at = -move;
        for (Mode mode : new Mode[] {Mode.ARRIVING, Mode.WORKING, Mode.LEAVING}) {
            int length = mode == Mode.WORKING ? ticks : move;
            for (int tick = 0; tick < length; tick++, at++) {
                CellCues.Heard now = cues.tick(at, mode, id, 2, (float) tick / length, !component, plan);
                assertFalse(now.stopped());
                for (Cue cue : now.cues()) {
                    heard.get(cue).add(at);
                }
            }
        }
        CellCues.Heard after = cues.tick(at, Mode.IDLE, null, 0, 0.0F, false, null);
        assertEquals(Set.of(), after.cues());
        assertFalse(after.stopped(), "The last sounds of a finished job may ring out");
        return heard;
    }

    /** A weld or a movement is heard in the tick it begins, or that sound is still there from just before. */
    @Test
    void theSoundsFollowTheArms() {
        every((name, plan, component, ticks, move) -> {
            Map<Cue, List<Integer>> heard = job(plan, component, ticks, move);
            for (CellPlan.Weld weld : plan.welds) {
                follows(name, Cue.WELD, heard, weld.begins(), ticks);
            }
            for (float sets : plan.moves()) {
                follows(name, Cue.ARM, heard, sets, ticks);
            }
            List<Integer> begins = plan.welds.stream().map(weld -> (int) Math.ceil(weld.begins() * ticks - 0.001F)).toList();
            assertTrue(begins.containsAll(heard.get(Cue.WELD)), name + " welds unseen");
        });
    }

    private static void follows(String name, Cue cue, Map<Cue, List<Integer>> heard, float at, int ticks) {
        int tick = (int) Math.ceil(at * ticks - 0.001F);
        if (tick < ticks) {
            assertTrue(heard.get(cue).stream().anyMatch(t -> t <= tick && tick - t < cue.gap), name + ": no " + cue + " at " + tick + " in " + heard.get(cue));
        }
    }

    @Test
    void anArmIsHeardOnlyWhenItSetsOff() {
        every((name, plan, component, ticks, move) -> {
            assertFalse(plan.moves().isEmpty());
            for (float sets : plan.moves()) {
                float a = Math.max(0.0F, sets - 0.002F);
                boolean moves = false;
                for (int arm = 0; arm < 4; arm++) {
                    float[] before = plan.tip(arm, a);
                    float[] after = plan.tip(arm, Math.min(1.0F, sets + 0.02F));
                    moves |= CellArm.point(before).distance(CellArm.point(after)) > 0.01F || Math.abs(plan.roll(arm, a) - plan.roll(arm, Math.min(1.0F, sets + 0.02F))) > 0.01F;
                }
                assertTrue(moves, name + " is still at " + sets);
            }
        });
    }

    /** Four arms at once are never more than two arm sounds and two welds on top of each other. */
    @Test
    void theyDoNotPileUp() {
        every((name, plan, component, ticks, move) -> {
            Map<Cue, List<Integer>> heard = job(plan, component, ticks, move);
            for (Cue cue : new Cue[] {Cue.ARM, Cue.WELD}) {
                int lasts = (int) Math.ceil(seconds(sound(cue)) * 20.0);
                for (int from : heard.get(cue)) {
                    assertTrue(heard.get(cue).stream().filter(t -> t >= from && t < from + lasts).count() <= 2, name + " " + cue + " " + heard.get(cue));
                }
            }
        });
    }

    @Test
    void theRingIsHeardWhenSomethingGoesThroughIt() {
        every((name, plan, component, ticks, move) -> {
            Map<Cue, List<Integer>> heard = job(plan, component, ticks, move);
            // A component does not go through it.
            assertEquals(component ? List.of() : List.of(Math.round(AdvancedAssemblerRenderer.READY * move + 0.5F) - move, ticks), heard.get(Cue.TELEPORT), name);
            assertEquals(1, heard.get(Cue.DONE).size(), name);
            assertTrue(heard.get(Cue.DONE).getFirst() > ticks, name);
        });
    }

    /** Only what comes from a storage network is teleported in. An arm is heard when it lifts the chassis out of the bench. */
    @Test
    void theBenchIsSilentButForTheArms() {
        for (boolean ring : new boolean[] {false, true}) {
            CellPlan plan = ring ? CellPlan.of(0, 1, false, 0) : CellPlan.carrying(CellPlan.Carry.WRIGHT_UP);
            CellCues cues = new CellCues(Mode.IDLE, null, 0, 0.0F);
            UUID id = UUID.randomUUID();
            int arms = 0;
            int rings = 0;
            for (int tick = 0; tick < MOVE; tick++) {
                Set<Cue> now = cues.tick(tick, Mode.ARRIVING, id, 1, (float) tick / MOVE, ring, plan).cues();
                arms += now.contains(Cue.ARM) ? 1 : 0;
                rings += now.contains(Cue.TELEPORT) ? 1 : 0;
            }
            assertEquals(ring ? 1 : 0, rings);
            assertTrue(ring ? arms == 1 : arms > 1, arms + " times an arm");
        }
    }

    /** What the arms carry before and after the work: they are heard, and the ring only for what comes through it, when the deck is clear. */
    @Test
    void carryingIsHeardAsArms() {
        record Case(Mode mode, boolean ring, CellPlan.Carry... steps) {
        }
        for (Case each : List.of(new Case(Mode.ARRIVING, false, CellPlan.Carry.WRIGHT_TO_WORK), new Case(Mode.ARRIVING, false, CellPlan.Carry.OLD_WRIGHT_DOWN, CellPlan.Carry.WRIGHT_UP),
                new Case(Mode.ARRIVING, true, CellPlan.Carry.OLD_WRIGHT_DOWN), new Case(Mode.ARRIVING, false, CellPlan.Carry.OLD_ITEM_DOWN), new Case(Mode.LEAVING, false, CellPlan.Carry.WRIGHT_ASIDE),
                new Case(Mode.LEAVING, false, CellPlan.Carry.ITEM_ASIDE), new Case(Mode.LEAVING, false, CellPlan.Carry.ITEM_DOWN))) {
            CellPlan plan = CellPlan.carrying(each.steps);
            int ticks = plan.makesRoom() ? 2 * MOVE : MOVE;
            CellCues cues = new CellCues(Mode.IDLE, null, 0, 0.0F);
            UUID id = UUID.randomUUID();
            int arms = 0;
            List<Integer> rings = new java.util.ArrayList<>();
            for (int tick = 0; tick < ticks; tick++) {
                Set<Cue> now = cues.tick(tick, each.mode, id, 1, (float) tick / ticks, each.ring, plan).cues();
                arms += now.contains(Cue.ARM) ? 1 : 0;
                if (now.contains(Cue.TELEPORT)) {
                    rings.add(tick);
                }
            }
            String name = java.util.Arrays.toString(each.steps);
            assertTrue(arms > 1 && arms < 9, name + ": " + arms + " times an arm");
            assertEquals(each.ring ? 1 : 0, rings.size(), name);
            assertTrue(rings.stream().allMatch(tick -> tick >= CellPlan.ROOM * ticks), name + " " + rings);
        }
    }

    /** One that goes up several tiers stays at work: the arms are heard again for each, nothing is broken off and the ring is silent. */
    @Test
    void everyTierOnTheWayIsHeard() {
        UUID id = UUID.randomUUID();
        CellCues cues = new CellCues(Mode.WORKING, id, 2, 0.0F);
        for (int tier = 2; tier <= WrightTier.APEX; tier++) {
            int welds = 0;
            for (int tick = 0; tick < 100; tick++) {
                CellCues.Heard now = cues.tick(tier * 100 + tick, Mode.WORKING, id, tier, tick / 100.0F, false, CellPlan.of(tier - 1, tier, false, 0));
                assertFalse(now.stopped(), "Tier " + tier);
                assertFalse(now.cues().contains(Cue.TELEPORT), "Tier " + tier);
                welds += now.cues().contains(Cue.WELD) ? 1 : 0;
            }
            assertTrue(welds > 3, "Tier " + tier + " is welded " + welds + " times");
        }
        CellCues aside = new CellCues(Mode.WORKING, id, 2, 0.9F);
        for (int tick = 0; tick < MOVE; tick++) {
            assertFalse(aside.tick(tick, Mode.LEAVING, id, 2, (float) tick / MOVE, false, null).cues().contains(Cue.TELEPORT));
        }
    }

    @Test
    void brokenOffWorkGoesQuiet() {
        CellPlan plan = CellPlan.component(4, 0);
        UUID first = UUID.randomUUID();
        for (Mode mode : new Mode[] {Mode.ARRIVING, Mode.WORKING}) {
            CellCues cues = new CellCues(mode, first, 2, 0.4F);
            CellCues.Heard heard = cues.tick(1, Mode.IDLE, null, 0, 0.0F, false, null);
            assertTrue(heard.stopped());
            assertEquals(Set.of(), heard.cues());
            // The next one may begin before the client hears of the rest in between.
            assertTrue(new CellCues(mode, first, 2, 0.4F).tick(1, Mode.ARRIVING, UUID.randomUUID(), 2, 0.0F, false, plan).stopped());
        }
        assertFalse(new CellCues(Mode.LEAVING, first, 2, 0.9F).tick(1, Mode.ARRIVING, UUID.randomUUID(), 2, 0.0F, false, plan).stopped());
    }

    /** Walking up to one at work does not play all it did before, and neither does a server that is a little behind. */
    @Test
    void nothingIsHeardTwiceOrAfterwards() {
        CellPlan plan = CellPlan.of(0, 5, false, 0);
        UUID id = UUID.randomUUID();
        CellCues cues = new CellCues(Mode.WORKING, id, 2, 0.5F);
        assertEquals(Set.of(), cues.tick(1, Mode.WORKING, id, 2, 0.5F, false, plan).cues());
        assertEquals(Set.of(), cues.tick(100, Mode.WORKING, id, 2, 0.4F, false, plan).cues());
        assertEquals(Set.of(), cues.tick(200, Mode.WORKING, id, 2, 0.5F, false, plan).cues());
        assertEquals(Set.of(), new CellCues(Mode.IDLE, null, 0, 0.0F).tick(1, Mode.IDLE, null, 0, 0.0F, false, null).cues());
        // The models are still loading.
        assertEquals(Set.of(), cues.tick(300, Mode.WORKING, id, 2, 0.9F, false, null).cues());
    }

    /** Measured on the files, with the volume they are played at. */
    @Test
    void itIsQuieterThanTheBasicAssembler() {
        assertTrue(level(sound(Cue.ARM), Cue.ARM.volume) < level("basic_assembler/arm1", 0.5F));
        assertTrue(level(sound(Cue.ARM), Cue.ARM.volume) < level("basic_assembler/arm2", 0.5F));
        assertTrue(level(sound(Cue.WELD), Cue.WELD.volume) < level("basic_assembler/solder1", 0.5F));
        assertTrue(level(sound(Cue.WELD), Cue.WELD.volume) < level("basic_assembler/solder2", 0.5F));
        assertTrue(level(sound(Cue.DONE), Cue.DONE.volume) < level("basic_assembler/done", 0.7F));
    }

    /** The mean over a whole job, also with four arms at the fastest it is without changed settings. */
    @Test
    void aWholeJobIsQuieterThanOneInTheBasicAssembler() {
        int slow = 400;
        double hum = level("basic_assembler/loop", 0.35F);
        double basic = hum * hum * slow / 20.0 + 12 * energy("basic_assembler/arm2", 0.5F) + 6 * energy("basic_assembler/attach", 0.6F)
                + 6 * energy("basic_assembler/solder1", 0.5F) + energy("basic_assembler/done", 0.7F);
        for (boolean hyper : new boolean[] {false, true}) {
            for (int made = 0; made < 3 + MATERIAL; made++) {
                // Then the materials, in half the time.
                int ticks = (hyper ? 40 : 100) / (made < 3 ? 1 : 2);
                int move = made < 3 ? MOVE : MOVE / 2;
                double all = 0.0;
                Map<Cue, List<Integer>> heard = job(made == 0 ? CellPlan.component(8, 0) : made < 3 ? CellPlan.of(made == 1 ? 0 : 4, 5, hyper, 0) : CellPlan.component(made - 2, 0), made == 0 || made >= 3, ticks, move);
                for (Cue cue : Cue.values()) {
                    all += heard.get(cue).size() * energy(sound(cue), cue.volume);
                }
                assertTrue(all / (ticks + 2 * move) < basic / slow, "Job " + made + " in " + ticks);
            }
        }
    }

    private static double energy(String file, float volume) {
        return Math.pow(level(file, volume), 2.0) * seconds(file);
    }

    private static String sound(Cue cue) {
        return "advanced_assembler/" + cue.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static final Map<String, float[]> FILES = new java.util.HashMap<>();

    private static double seconds(String file) {
        return read(file)[0];
    }

    private static double level(String file, float volume) {
        return read(file)[1] * volume;
    }

    /** Length in seconds and root mean square of a sound file. */
    private static float[] read(String file) {
        return FILES.computeIfAbsent(file, name -> {
            try (var in = CellCuesTest.class.getResourceAsStream("/assets/wrights/sounds/block/" + name + ".ogg"); var stream = new JOrbisAudioStream(in)) {
                ByteBuffer samples = stream.readAll().order(ByteOrder.LITTLE_ENDIAN);
                assertEquals(1, stream.getFormat().getChannels());
                int count = samples.remaining() / 2;
                double sum = 0.0;
                while (samples.remaining() >= 2) {
                    double sample = samples.getShort() / 32768.0;
                    sum += sample * sample;
                }
                return new float[] {count / stream.getFormat().getSampleRate(), (float) Math.sqrt(sum / count)};
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }
}
