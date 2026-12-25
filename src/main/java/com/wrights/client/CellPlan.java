package com.wrights.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.wrights.drone.AssemblyPlan;
import com.wrights.drone.PartSlot;
import com.wrights.drone.UpgradePlan;

/**
 * Who does what, and when, while the Advanced Assembler builds a wright or takes one up a tier: the way of each of the four
 * arms, the parts they carry and the welds. All times are shares of the job, so the two speeds differ only in the order.
 * A component is put together from its ingredients in the same way, with nothing to turn over. What came from a storage network
 * comes down out of the teleport over the wright. All else the arms fetch out of the bench, each through a hatch beside it, and
 * old parts go back down there. In the model's pixels.
 */
final class CellPlan {
    /** Size of a wright against its chassis model, and the point it is worked on and turned about: on the line from its tail to its nose. */
    private static final float SCALE = 0.4F;
    static final Vector3f MIDDLE = new Vector3f(8.0F, 9.66F, 8.9F);
    private static final Vector3f AXIS = new Vector3f(8.0F, 6.8F, 8.0F);
    /** Its ends, in chassis pixels. The second arm takes the tail and the fourth the nose. */
    static final Vector3f TAIL = new Vector3f(8.0F, 6.8F, 12.0F);
    static final Vector3f NOSE = new Vector3f(8.0F, 6.8F, 4.0F);
    /** It lies along the line between those two arms. */
    private static final float YAW = (float) Math.toDegrees(Math.atan2(
            CellArm.ARMS.get(1).shoulder().x - CellArm.ARMS.get(3).shoulder().x, CellArm.ARMS.get(1).shoulder().z - CellArm.ARMS.get(3).shoulder().z));
    private static final float LIFT = 5.0F;
    static final AssemblyPlan.Turn ON_ITS_FEET = new AssemblyPlan.Turn(0.0F, 0.0F);
    static final AssemblyPlan.Turn ON_ITS_BACK = new AssemblyPlan.Turn(1.0F, 0.0F);

    /** Where parts change between the teleport and a hand, how high the teleport is, and where the first arm holds a part that must wait. */
    private static final float HAND_OVER = 13.0F;
    static final float TELEPORT = 21.6F;
    private static final Vector3f ASIDE = new Vector3f(3.6F, 12.5F, 15.2F);
    private static final float CLEAR = 1.4F;

    /** The deck, and the middle of each arm's hatch in it: beside its foot, clear of the wright and of what is laid aside. */
    static final float DECK = 5.3F;
    static final Vector3f[] HATCHES = {new Vector3f(5.51F, DECK, 13.4F), new Vector3f(13.0F, DECK, 6.3F), new Vector3f(10.4F, DECK, 4.2F), new Vector3f(2.6F, DECK, 7.4F)};
    static final float HATCH = 2.2F;
    /** A part in a hatch is lifted this far off the deck for the hand, and the hand this high before it goes over to the wright. */
    private static final float UP = 0.3F;
    private static final float CARRIED = 12.5F;
    /** The arm that lifts a wright, or the bare chassis of a new one, out of the bench. */
    private static final int LIFTS = 2;
    /** What a hatch takes to open or shut. */
    private static final float LID = 0.02F;
    /** It begins to shut a little after the part has gone through, when the hand is on its way up. */
    private static final float STAYS = 2.5F;

    /** In {@code ring}: which parts come from a storage network. For a component the bits are its ingredients. */
    static final int FROM_BENCH = 0;
    private static final int KIT = 1 << 4;
    private static final int CORE = 1 << 5;
    private static final int HEAD = 1 << 6;
    private static final int ROTORS = 4;
    /** The core sinks into the chassis; the hand holds it this far over its top. */
    private static final float CORE_HELD = 0.25F;
    /** Gap between a part and the tip that solders it, and how that hand is held. */
    private static final float BESIDE = 0.35F;
    /** How high the pieces of a kit and an old body are, about. */
    private static final float KIT_HEIGHT = 1.8F;
    private static final float FOOT = 0.6F;
    private static final float SLANTED = 140.0F;
    private static final float SWAY = 0.12F;

    enum Kind {
        ROTOR, CORE, HEAD, LEFT, RIGHT, HOOD, OLD_BODY, OLD_CORE, OLD_HEAD, ITEM;

        boolean old() {
            return this == OLD_BODY || this == OLD_CORE || this == OLD_HEAD;
        }
    }

    /**
     * A part on its way on or off.
     *
     * @param grip where the hand holds it while it is in its place on the wright
     * @param first when a new part comes into the teleport, or an old one is taken by the hand
     * @param second when the hand has a new part, or lets go of an old one
     * @param third when a new part is in its place, or an old one is gone
     * @param meets where the hand and the teleport or the hatch meet: the grip point there
     * @param ring whether it comes through the teleport, and not out of the bench
     * @param small its size in the hatch, when it is too big for that
     */
    record Piece(Kind kind, int rotor, int arm, Vector3f grip, float first, float second, float third, Vector3f meets, boolean ring, float small) {
        AssemblyPlan.Turn held() {
            return kind == Kind.HEAD || kind == Kind.OLD_HEAD ? ON_ITS_BACK : ON_ITS_FEET;
        }

        boolean on(float progress) {
            return kind.old() ? progress < first : progress >= third;
        }

        boolean loose(float progress) {
            return progress >= first && progress < third;
        }
    }

    /** An arm soldering at a point. */
    record Weld(int arm, float begins, float ends, Vector3f at) {
    }

    private record Key(int old, int tier, boolean hyper, int ring) {
    }

    private record Mix(int ingredients, int ring) {
    }

    private static final Map<Key, CellPlan> PLANS = new HashMap<>();
    private static final Map<Mix, CellPlan> COMPONENTS = new HashMap<>();
    private static final Map<Move, CellPlan> MOVES = new HashMap<>();
    /** Where the ingredients of a component lie: this high, and this far from the middle towards the arm that brings them. */
    private static final float LIES = 8.6F;
    private static final float SPREAD = 2.3F;
    private static final int[] BRINGS = {0, 2, 1, 3};
    /** When the ingredients slide together, and when they become the component. */
    private static final float JOINS = 0.5F;
    private static final float BECOMES = 0.66F;
    private static final float CHANGE = 0.09F;

    final int old;
    final int tier;
    private final int ring;
    final List<Piece> pieces = new ArrayList<>();
    final List<Weld> welds = new ArrayList<>();
    /** For each arm: time, turn about the shoulder, distance from it, height, pitch, twist. */
    private final List<List<float[]>> ways = new ArrayList<>();
    @Nullable
    private List<Float> moves;
    /** When the wright is turned over and back: begins, lasts. */
    private float[] over;
    private float[] back;
    /** Built from this mesh; another one means that resources were reloaded. */
    private final DroneMesh body;

    /** Where a finished wright rests, on the free corner of the deck in front, with its feet on it. Smaller than at work, so the arms get by. */
    private static final Vector3f REST = new Vector3f(12.7F, 6.2F, 13.2F);
    private static final float REST_SCALE = 0.25F;
    private static final float REST_YAW = 25.0F;
    /** On its way there it goes round the second arm and over what lies in front. */
    private static final Vector3f ROUND = new Vector3f(8.6F, 9.6F, 14.4F);
    /** Where a finished component is laid, beside it. */
    private static final Vector3f LAID = new Vector3f(8.0F, 5.65F, 13.4F);
    private static final float LAID_SCALE = 0.55F;
    /** The size of a component in a hatch. */
    private static final float ITEM_SMALL = 0.36F;
    /** How high the hand is while it carries something across, and what it takes to grip and to turn back. */
    private static final float CARRY_Y = 11.0F;
    private static final float HOLD = 0.03F;
    private static final float BACK = 0.12F;

    /** What an arm takes to get out of the way. */
    private final float away;

    private CellPlan(int old, int tier, boolean hyper, int ring, DroneMesh body) {
        this.ring = ring;
        this.away = hyper ? 0.05F : 0.035F;
        this.old = old;
        this.tier = tier;
        this.body = body;
        for (CellArm arm : CellArm.ARMS) {
            ways.add(new ArrayList<>());
            add(ways.size() - 1, 0.0F, arm.waiting());
        }
        if (old > 0) {
            upgrade(hyper);
        } else {
            build(hyper);
        }
        rest();
    }

    private void rest() {
        for (int arm = 0; arm < ways.size(); arm++) {
            if (last(arm) < 1.0F) {
                add(arm, Math.min(1.0F, last(arm) + away), CellArm.ARMS.get(arm).waiting());
                waits(arm, 1.0F);
            }
        }
    }

    private CellPlan(int ingredients, int ring) {
        this.ring = ring;
        this.away = 0.05F;
        this.old = 0;
        this.tier = 0;
        this.body = null;
        this.over = new float[] {2.0F, 1.0F};
        this.back = over;
        for (CellArm arm : CellArm.ARMS) {
            ways.add(new ArrayList<>());
            add(ways.size() - 1, 0.0F, arm.waiting());
        }
        boolean twice = ingredients > BRINGS.length;
        for (int i = 0; i < ingredients; i++) {
            // With more ingredients than arms each arm comes back with a second one, which it lays on top.
            int arm = BRINGS[i % BRINGS.length];
            int round = i / BRINGS.length;
            float begins = twice ? 0.03F + 0.235F * round + (i % 4 < 2 ? 0.0F : 0.02F) : i < 2 ? 0.03F : 0.13F;
            fit(new Part(Kind.ITEM, i, spot(arm, SPREAD).add(0.0F, 0.9F * round, 0.0F), null), arm, arm, begins, twice ? 0.21F : 0.32F);
        }
        for (int arm = 0; arm < ways.size(); arm++) {
            solder(arm, spot(arm, 1.5F), SLANTED, 0.6F, 0.7F, 0.2F);
            solder(arm, spot(arm, 1.3F), SLANTED, 0.78F, 0.88F, 0.2F);
        }
        rest();
    }

    // ------------------------------------------------------------------ wrights and components on their way

    /** What an arm carries before or after the work. {@code OLD} is what lies finished and makes room for another. */
    enum Carry {
        OLD_WRIGHT_DOWN, WRIGHT_UP, WRIGHT_TO_WORK, WRIGHT_ASIDE, OLD_ITEM_DOWN, ITEM_ASIDE, ITEM_DOWN;

        boolean old() {
            return this == OLD_WRIGHT_DOWN || this == OLD_ITEM_DOWN;
        }

        boolean item() {
            return this == OLD_ITEM_DOWN || this == ITEM_ASIDE || this == ITEM_DOWN;
        }
    }

    /** A place for a wright or a component: its middle there, how it is turned, and its size. */
    private record Place(Vector3f at, float yaw, float size) {
        /** Where the hand holds it. */
        Vector3f grip(boolean item) {
            return matrix(item).transformPosition(new Vector3f(held(item)));
        }

        Matrix4f matrix(boolean item) {
            Matrix4f on = new Matrix4f().translate(at).rotateY((float) Math.toRadians(yaw)).scale(size);
            return item ? on : on.translate(-AXIS.x, -AXIS.y, -AXIS.z);
        }

        static Vector3f held(boolean item) {
            return item ? ITEM_TOP : BenchUpgrade.BODY_GRIP;
        }
    }

    /**
     * Something in the hand of an arm.
     *
     * @param taken when the hand takes it
     * @param put when it lets go
     */
    record Carried(Carry what, int arm, Place from, Place to, float taken, float put) {
        private float share(float progress) {
            float share = (progress - taken) / (put - taken);
            return ease(switch (what) {
                // Out of the hatch it goes straight up, and turns when it is over the deck and what lies there.
                case WRIGHT_UP -> (share - 0.48F) / 0.5F;
                // Near the place on the deck there is no room to turn beside the arm.
                case WRIGHT_TO_WORK -> (share - 0.2F) / 0.8F;
                case WRIGHT_ASIDE -> share / 0.8F;
                default -> share;
            });
        }

        private float yaw(float progress) {
            return CellArm.near(to.yaw - from.yaw) * share(progress);
        }
    }

    /** The steps of a coming or a leaving. */
    record Move(List<Carry> steps) {
    }

    /** For a coming where something old has to make room first: when the other comes. The coming is then twice as long. */
    static final float ROOM = 0.5F;
    private static final int GRIPS = 0;
    private static final Vector3f ITEM_TOP = new Vector3f(0.0F, 0.16F, 0.0F);
    /** The middle of the large hatch, where wrights come up and go down, and its size with its rim. */
    static final Vector3f WIDE = new Vector3f(8.0F, DECK, 8.7F);
    static final float WIDE_X = 4.85F;
    static final float WIDE_Z = 6.5F;
    /** Something in a hatch is below the deck, but for its very top. */
    private static final float SUNK = DECK + 0.15F;
    private static final float WIDE_LID = 0.06F;

    /** What is carried in this plan. Empty while there is work. */
    final List<Carried> carried = new ArrayList<>();

    private static Place work(boolean item) {
        return item ? new Place(new Vector3f(MIDDLE.x, LIES, MIDDLE.z), 0.0F, 1.0F) : new Place(MIDDLE, YAW, SCALE);
    }

    private static Place aside(boolean item) {
        return item ? new Place(LAID, 0.0F, LAID_SCALE) : new Place(REST, REST_YAW, REST_SCALE);
    }

    /** In its hatch, with the hand just over the deck. */
    private static Place sunk(boolean item, float size) {
        Vector3f at = item ? HATCHES[GRIPS] : WIDE;
        Place place = new Place(new Vector3f(at.x, 0.0F, at.z), item ? 0.0F : 90.0F, size);
        return new Place(new Vector3f(at.x, SUNK - place.grip(item).y, at.z), place.yaw, size);
    }

    private CellPlan(Move move) {
        this.ring = FROM_BENCH;
        this.away = 0.1F;
        this.old = 0;
        this.tier = 0;
        this.body = null;
        this.over = new float[] {2.0F, 1.0F};
        this.back = over;
        for (CellArm arm : CellArm.ARMS) {
            ways.add(new ArrayList<>());
            add(ways.size() - 1, 0.0F, arm.waiting());
        }
        boolean room = move.steps.contains(Carry.OLD_WRIGHT_DOWN);
        for (Carry step : move.steps) {
            switch (step) {
                case OLD_WRIGHT_DOWN -> carry(step, GRIPS, aside(false), sunk(false, REST_SCALE), true, 0.05F, 0.18F, 0.21F, 0.28F, 0.34F, 0.39F, 0.44F, 0.6F);
                case WRIGHT_UP -> {
                    // By the other gripper, which can be on its way while the first one lets go.
                    if (room) {
                        carry(step, LIFTS, sunk(false, SCALE), work(false), false, 0.47F, 0.61F, 0.66F, 0.0F, 0.0F, 0.0F, 0.85F, 1.0F);
                    } else {
                        carry(step, LIFTS, sunk(false, SCALE), work(false), false, 0.05F, 0.37F, 0.43F, 0.0F, 0.0F, 0.0F, 0.76F, 1.0F);
                    }
                }
                case WRIGHT_TO_WORK -> carry(step, GRIPS, aside(false), work(false), true, 0.05F, 0.36F, 0.42F, 0.51F, 0.6F, 0.69F, 0.77F, 1.0F);
                case WRIGHT_ASIDE -> carry(step, GRIPS, work(false), aside(false), true, 0.0F, 0.12F, 0.17F, 0.26F, 0.36F, 0.47F, 0.56F, 1.0F);
                case OLD_ITEM_DOWN -> carry(step, GRIPS, aside(true), sunk(true, ITEM_SMALL), false, 0.05F, 0.32F, 0.38F, 0.49F, 0.0F, 0.61F, 0.69F, 1.0F);
                case ITEM_ASIDE -> carry(step, GRIPS, work(true), aside(true), false, 0.0F, 0.13F, 0.19F, 0.28F, 0.0F, 0.46F, 0.55F, 1.0F);
                case ITEM_DOWN -> carry(step, GRIPS, work(true), sunk(true, ITEM_SMALL), false, 0.0F, 0.13F, 0.19F, 0.28F, 0.0F, 0.46F, 0.55F, 1.0F);
            }
        }
        for (int arm = 0; arm < ways.size(); arm++) {
            waits(arm, 1.0F);
        }
    }

    /**
     * An arm takes something, carries it and lets go.
     *
     * @param round whether it goes round the second arm
     * @param lifted when it is up, or 0 to go straight there; {@code turns} is when it is half way round, {@code over} when it is over the place
     */
    private void carry(Carry what, int arm, Place from, Place to, boolean round, float begins, float above, float grips, float lifted, float turns, float over, float put,
            float ends) {
        Vector3f a = from.grip(what.item());
        Vector3f b = to.grip(what.item());
        waits(arm, begins);
        go(arm, above, a.x, a.y + CLEAR, a.z);
        go(arm, grips, a);
        go(arm, grips + HOLD, a);
        if (lifted > 0.0F) {
            go(arm, lifted, a.x, Math.max(a.y + CLEAR, CARRY_Y), a.z);
            if (round) {
                go(arm, turns, ROUND.x, CARRY_Y, ROUND.z);
            }
            go(arm, over, b.x, Math.max(b.y + CLEAR, CARRY_Y), b.z);
        }
        go(arm, put, b);
        go(arm, put + HOLD, b);
        go(arm, put + 0.35F * (ends - put), b.x, b.y + CLEAR, b.z);
        add(arm, ends, CellArm.ARMS.get(arm).waiting());
        carried.add(new Carried(what, arm, from, to, grips + HOLD / 2.0F, put + HOLD / 2.0F));
    }

    /** The plan for a coming or a leaving in which arms carry these. */
    static CellPlan carrying(Carry... steps) {
        return MOVES.computeIfAbsent(new Move(List.of(steps)), CellPlan::new);
    }

    /** Whether this is what the arms do before or after the work. */
    boolean carries() {
        return !carried.isEmpty();
    }

    /** Whether something old makes room for what comes, so that the coming is twice as long. */
    boolean makesRoom() {
        return carried.stream().anyMatch(each -> each.what == Carry.OLD_WRIGHT_DOWN);
    }

    /** Where that is: from chassis pixels, or those of an item one pixel thick about its middle, to the block's. */
    Matrix4f carried(Carried each, float progress) {
        boolean item = each.what.item();
        if (progress < each.taken || progress >= each.put) {
            return (progress < each.taken ? each.from : each.to).matrix(item);
        }
        Vector3f held = Place.held(item);
        return new Matrix4f().translate(CellArm.point(tip(each.arm, progress))).rotateY((float) Math.toRadians(each.from.yaw + each.yaw(progress)))
                .scale(each.from.size + (each.to.size - each.from.size) * each.share(progress)).translate(-held.x, -held.y, -held.z);
    }

    /** Whether it is to be seen: not while it is down in the bench. The next one comes to the open hatch when the hand is out of it. */
    boolean seen(Carried each, float progress) {
        if (each.what == Carry.WRIGHT_UP) {
            return progress >= each.taken - 0.1F;
        }
        return progress < each.put || each.what == Carry.WRIGHT_TO_WORK || each.what == Carry.WRIGHT_ASIDE || each.what == Carry.ITEM_ASIDE;
    }

    /** 0 to 1: how far the large hatch is open. It is open before the hand is there, and shuts when all is through it. */
    float wide(float progress) {
        float most = 0.0F;
        for (Carried each : carried) {
            if (each.what == Carry.WRIGHT_UP) {
                most = Math.max(most, lid(progress, each.taken - 3.0F * WIDE_LID, each.put, WIDE_LID));
            } else if (each.what == Carry.OLD_WRIGHT_DOWN) {
                most = Math.max(most, lid(progress, each.put - 3.0F * WIDE_LID, each.put + 2.0F * WIDE_LID, WIDE_LID));
            }
        }
        return ease(most);
    }

    private static float lid(float progress, float from, float to, float lasts) {
        return Math.min((progress - from) / lasts, (to - progress) / lasts);
    }

        /** The plan for a component with so many ingredients, those with their bit in {@code ring} from a storage network. */
    static CellPlan component(int ingredients, int ring) {
        return COMPONENTS.computeIfAbsent(new Mix(ingredients, ring), mix -> new CellPlan(mix.ingredients, mix.ring));
    }

    /** What to give {@link #of} for a wright of which so many rotors, the first ones, and those parts come from a storage network. */
    static int ring(int rotors, boolean kit, boolean core, boolean head) {
        int ring = (kit ? KIT : 0) | (core ? CORE : 0) | (head ? HEAD : 0);
        return ring | (1 << Math.min(rotors, ROTORS)) - 1;
    }

    private boolean ring(Kind kind, int rotor) {
        return switch (kind) {
            case ROTOR, ITEM -> (ring & 1 << rotor) != 0;
            case LEFT, RIGHT, HOOD -> (ring & KIT) != 0;
            case CORE -> (ring & CORE) != 0;
            case HEAD -> (ring & HEAD) != 0;
            case OLD_BODY, OLD_CORE, OLD_HEAD -> false;
        };
    }

    private static Vector3f spot(int arm, float out) {
        Vector3f shoulder = CellArm.ARMS.get(arm).shoulder();
        return new Vector3f(shoulder.x - MIDDLE.x, 0.0F, shoulder.z - MIDDLE.z).normalize(out).add(MIDDLE.x, LIES, MIDDLE.z);
    }

    /** Where the middle of an ingredient is in the block's pixels, and how big it is, 0 to 1. */
    Matrix4f ingredient(Piece piece, float progress) {
        if (piece.loose(progress)) {
            return loose(piece, progress);
        }
        float size = progress < piece.first ? 0.0F : 1.0F - ease((progress - BECOMES) / CHANGE);
        Vector3f at = new Vector3f(piece.grip).lerp(new Vector3f(MIDDLE.x, LIES, MIDDLE.z), 0.75F * ease((progress - JOINS) / CHANGE));
        return new Matrix4f().translate(at).scale(size);
    }

    /** The same for the finished component. */
    static Matrix4f finished(float progress) {
        return new Matrix4f().translate(MIDDLE.x, LIES, MIDDLE.z).scale(ease((progress - BECOMES) / CHANGE));
    }

    /** The plan for a job; {@code old} is 0 for a new wright. Null until resources load. */
    @Nullable
    static CellPlan of(int old, int tier, boolean hyper, int ring) {
        DroneMesh body = DroneMeshes.get(tier, DroneMeshes.BODY);
        if (body == null) {
            return null;
        }
        Key key = new Key(old, tier, hyper, ring);
        CellPlan plan = PLANS.get(key);
        if (plan == null || plan.body != body) {
            plan = new CellPlan(old, tier, hyper, ring, body);
            PLANS.put(key, plan);
        }
        return plan;
    }

    // ------------------------------------------------------------------ the two jobs

    private void build(boolean hyper) {
        if (hyper) {
            rotorsTogether(0.204F, 0.219F);
            fit(core(), 2, 3, 0.43F, 0.18F);
            Piece head = fetchAside(Kind.HEAD, 0.555F, 0.07F, 0.672F, 0.204F);
            turnOver(0.606F, 0.146F);
            fitHead(head, 0.672F, 0.204F);
            turnBack(0.854F, 0.146F);
            return;
        }
        fit(rotor(0), 0, 3, 0.151F, 0.134F);
        fit(rotor(3), 2, 1, 0.252F, 0.134F);
        fit(rotor(2), 0, 1, 0.353F, 0.134F);
        fit(rotor(1), 2, 3, 0.454F, 0.134F);
        fit(core(), 2, 3, 0.584F, 0.112F);
        Piece head = fetchAside(Kind.HEAD, 0.655F, 0.055F, 0.752F, 0.135F);
        turnOver(0.689F, 0.126F);
        fitHead(head, 0.752F, 0.135F);
        turnBack(0.874F, 0.126F);
    }

    private void upgrade(boolean hyper) {
        // The first arm holds the new core ready while the third lifts the old skin off.
        Piece core = fetchAside(Kind.CORE, 0.005F, 0.085F, 0.2F, 0.095F);
        takeOff(Kind.OLD_BODY, 2, 0.065F, 0.105F);
        takeOff(Kind.OLD_CORE, 1, 0.155F, 0.09F);
        place(core, 0.2F, 0.095F, 2);
        // Both side panels at once, each soldered by an arm of its own, and the hood over them.
        fit(panel(Kind.LEFT), 0, 1, 0.295F, 0.11F);
        fit(panel(Kind.RIGHT), 2, 3, 0.295F, 0.11F);
        fit(panel(Kind.HOOD), 2, 3, 0.4F, 0.09F);
        if (hyper) {
            rotorsTogether(0.485F, 0.13F);
        } else {
            fit(rotor(0), 0, 3, 0.46F, 0.085F);
            fit(rotor(3), 2, 1, 0.49F, 0.085F);
            fit(rotor(2), 0, 1, 0.545F, 0.082F);
            fit(rotor(1), 2, 3, 0.575F, 0.085F);
        }
        Piece head = fetchAside(Kind.HEAD, 0.63F, 0.062F, 0.82F, 0.085F);
        turnOver(0.67F, 0.115F);
        takeOff(Kind.OLD_HEAD, 2, 0.77F, 0.09F);
        fitHead(head, 0.82F, 0.085F);
        turnBack(0.895F, 0.105F);
    }

    // ------------------------------------------------------------------ where things are

    /** From a wright's chassis pixels to the block's. */
    static Matrix4f matrix(AssemblyPlan.Turn turn) {
        return new Matrix4f().translate(MIDDLE.x, MIDDLE.y + turn.lift() * LIFT, MIDDLE.z).rotateY((float) Math.toRadians(YAW))
                .rotateZ((float) Math.PI * turn.over()).scale(SCALE).translate(-AXIS.x, -AXIS.y, -AXIS.z);
    }

    /** The same for a wright that rests on the deck. */
    static Matrix4f resting() {
        return aside(false).matrix(false);
    }

    /** Where the middle of a component is that was laid aside, and how big it is. */
    static Matrix4f laid() {
        return aside(true).matrix(true);
    }

    AssemblyPlan.Turn turn(float progress) {
        if (progress < back[0]) {
            return AssemblyPlan.turning(Math.clamp((progress - over[0]) / over[1], 0.0F, 1.0F));
        }
        AssemblyPlan.Turn turn = AssemblyPlan.turning(Math.clamp((progress - back[0]) / back[1], 0.0F, 1.0F));
        return new AssemblyPlan.Turn(1.0F - turn.over(), turn.lift());
    }

    /** Whether the second and the fourth arm hold the wright. */
    boolean gripped(float progress) {
        return gripped(progress, over) || gripped(progress, back);
    }

    private static boolean gripped(float progress, float[] turn) {
        float step = (progress - turn[0]) / turn[1];
        return step >= AssemblyPlan.GRIPPED && step <= AssemblyPlan.RELEASED;
    }

    float[] tip(int arm, float progress) {
        float[] tip = way(arm, progress);
        if (arm % 2 == 1 && gripped(progress)) {
            tip[1] += turn(progress).lift() * LIFT;
        }
        for (Weld weld : welds) {
            if (weld.arm == arm && progress > weld.begins && progress < weld.ends) {
                float t = (progress - weld.begins) / (weld.ends - weld.begins);
                float sway = SWAY * (float) Math.sin(Math.PI * t);
                tip[0] += sway * (float) Math.sin(t * 18.0F);
                tip[2] += sway * (float) Math.cos(t * 13.0F);
            }
        }
        return tip;
    }

    /** Degrees a hand is rolled round its own length: with the wright it turns, or so that what it holds keeps facing one way. */
    float roll(int arm, float progress) {
        if (arm % 2 == 1) {
            return (arm == 1 ? -180.0F : 180.0F) * turn(progress).over();
        }
        CellArm it = CellArm.ARMS.get(arm);
        float[] tip = tip(arm, progress);
        float[] waiting = it.waiting();
        float roll = it.bearing(tip[0], tip[2]) - it.bearing(waiting[0], waiting[2]);
        for (Carried each : carried) {
            if (each.arm == arm) {
                // It turns with what it holds, and back again on its way home.
                roll -= progress < each.put ? each.yaw(progress) : each.yaw(each.put) * (1.0F - ease((progress - each.put) / BACK));
            }
        }
        return CellArm.near(roll);
    }

    /** From chassis pixels to the block's for a part on its way. */
    Matrix4f loose(Piece piece, float progress) {
        float through = 0.0F;
        // It is as small as the hatch while it is in it, and has its own size before it comes to the wright, or until it has left it.
        float size = 1.0F;
        if (!piece.ring) {
            float away = piece.kind.old() ? (progress - piece.first) / (piece.second - piece.first) : (piece.third - progress) / (piece.third - piece.second);
            size = piece.small + (1.0F - piece.small) * ease((1.0F - away) / 0.5F);
        }
        Vector3f at;
        if (piece.kind.old() ? progress < piece.second : progress >= piece.second) {
            at = CellArm.point(tip(piece.arm, progress));
        } else {
            float t = piece.kind.old() ? (progress - piece.second) / (piece.third - piece.second)
                    : 1.0F - arrived(piece, progress);
            through = ease(t);
            at = new Vector3f(piece.meets).lerp(piece.ring ? new Vector3f(MIDDLE.x, TELEPORT, MIDDLE.z) : new Vector3f(piece.meets.x, DECK - 0.1F, piece.meets.z), through);
        }
        if (piece.ring) {
            size = Math.clamp((1.0F - through) * 4.0F, 0.02F, 1.0F);
        }
        return new Matrix4f().translate(at).scale(size).translate(-piece.grip.x, -piece.grip.y, -piece.grip.z)
                .mul(piece.kind == Kind.ITEM ? new Matrix4f().translate(piece.grip) : matrix(piece.held()));
    }

    /** A new part is down before the hand comes over it. */
    private static float arrived(Piece piece, float progress) {
        return Math.clamp((progress - piece.first) / (piece.second - piece.first) / 0.75F, 0.0F, 1.0F);
    }

    /** 0 to 1: how much passes through the teleport now. */
    float teleporting(float progress) {
        float most = 0.0F;
        for (Piece piece : pieces) {
            if (piece.ring && progress > piece.first && progress < piece.second) {
                most = Math.max(most, (float) Math.sin(Math.PI * (progress - piece.first) / (piece.second - piece.first)));
            }
        }
        return most;
    }

    /** 0 to 1: how far the hatch of an arm is open. */
    float open(int arm, float progress) {
        float most = 0.0F;
        for (Piece piece : pieces) {
            if (piece.arm == arm && !piece.ring) {
                float from = piece.kind.old() ? piece.second : piece.first;
                float to = piece.kind.old() ? piece.third : piece.second;
                most = Math.max(most, Math.min((progress - from) / LID + 1.0F, (to - progress) / LID + STAYS));
            }
        }
        for (Carried each : carried) {
            if (arm == GRIPS && (each.what == Carry.OLD_ITEM_DOWN || each.what == Carry.ITEM_DOWN)) {
                most = Math.max(most, lid(progress, each.put - 3.0F * WIDE_LID, each.put + 2.0F * WIDE_LID, WIDE_LID));
            }
        }
        return ease(most);
    }

    // ------------------------------------------------------------------ parts and where they are held

    /** A part before it is known who carries it when: where it is held, and where and from which side it is soldered. */
    private record Part(Kind kind, int rotor, Vector3f grip, float[] box) {
    }

    private Part rotor(int rotor) {
        return part(Kind.ROTOR, PartSlot.ROTOR, tier, rotor, ON_ITS_FEET);
    }

    private Part core() {
        return part(Kind.CORE, PartSlot.CORE, tier, 0, ON_ITS_FEET);
    }

    private static Part part(Kind kind, PartSlot slot, int tier, int rotor, AssemblyPlan.Turn turn) {
        float[] box = WrightModel.partBounds(slot, tier, rotor);
        Vector3f grip = BenchLayout.top(BenchLayout.box(box, matrix(turn)), slot == PartSlot.CORE);
        return new Part(kind, rotor, grip, box);
    }

    private Part panel(Kind kind) {
        int piece = kind.ordinal() - Kind.LEFT.ordinal();
        return new Part(kind, piece, matrix(ON_ITS_FEET).transformPosition(new Vector3f(BenchUpgrade.GRIPS[piece])), null);
    }

    private Part known(Kind kind) {
        return switch (kind) {
            case CORE -> core();
            case HEAD -> part(kind, PartSlot.FABRICATOR, tier, 0, ON_ITS_BACK);
            case OLD_CORE -> part(kind, PartSlot.CORE, old, 0, ON_ITS_FEET);
            case OLD_HEAD -> part(kind, PartSlot.FABRICATOR, old, 0, ON_ITS_BACK);
            default -> new Part(kind, 0, matrix(ON_ITS_FEET).transformPosition(new Vector3f(BenchUpgrade.BODY_GRIP)), null);
        };
    }

    /** Where arm {@code by} solders a part: on the side of it that faces that arm. */
    private Vector3f seam(Part part, int by) {
        // The panels are soldered at the end of the body that this arm is at.
        if (part.box == null) {
            float x = part.kind == Kind.LEFT ? 6.0F : part.kind == Kind.RIGHT ? 10.0F : 8.0F;
            return matrix(ON_ITS_FEET).transformPosition(new Vector3f(x, 7.75F, by == 1 ? 12.6F : 3.6F));
        }
        if (part.kind == Kind.CORE) {
            // At its foot: from the nose, or from the side for the third arm.
            float beside = BESIDE / SCALE;
            float y = part.box[1] + FOOT / SCALE;
            return matrix(ON_ITS_FEET).transformPosition(by == 2 ? new Vector3f(part.box[3] + beside, y, 8.0F) : new Vector3f(8.0F, y, part.box[2] - beside));
        }
        boolean head = part.kind == Kind.HEAD;
        Matrix4f on = matrix(head ? ON_ITS_BACK : ON_ITS_FEET);
        Vector3f middle = on.transformPosition(new Vector3f((part.box[0] + part.box[3]) / 2.0F, (part.box[1] + part.box[4]) / 2.0F, (part.box[2] + part.box[5]) / 2.0F));
        Vector3f shoulder = CellArm.ARMS.get(by).shoulder();
        Vector3f out = new Vector3f(shoulder.x - middle.x, 0.0F, shoulder.z - middle.z)
                .normalize((part.box[5] - part.box[2]) / 2.0F * SCALE + BESIDE);
        return middle.add(out);
    }

    // ------------------------------------------------------------------ what the arms do

    /** Arm {@code arm} fetches a part from the teleport and sets it in its place, where {@code by} solders it on. */
    private void fit(Part part, int arm, int by, float begins, float lasts) {
        boolean ring = ring(part.kind, part.rotor);
        Vector3f meets = !ring ? hatch(part, arm)
                : part.box == null || arm == by ? new Vector3f(part.grip.x, HAND_OVER, part.grip.z) : new Vector3f(MIDDLE.x, HAND_OVER, MIDDLE.z);
        fetch(arm, meets, begins, lasts);
        if (!ring) {
            go(arm, begins + 0.4F * lasts, meets.x, CARRIED, meets.z);
        }
        place(new Piece(part.kind, part.rotor, arm, part.grip, begins - 0.1F * lasts, begins + 0.24F * lasts, 0.0F, meets, ring, small(part)), begins, lasts, by, part);
    }

    private void rotorsTogether(float begins, float lasts) {
        int[] arms = {0, 3, 1, 2};
        for (int rotor = 0; rotor < arms.length; rotor++) {
            fit(rotor(rotor), arms[rotor], arms[rotor], begins, lasts);
            if (arms[rotor] % 2 == 1) {
                // The first or the third fetches the next part, and needs the room.
                add(arms[rotor], begins + lasts + 0.035F, CellArm.ARMS.get(arms[rotor]).waiting());
            }
        }
    }

    /** The hand comes over the part when that is down, and takes hold of it. */
    private void fetch(int arm, Vector3f meets, float begins, float lasts) {
        waits(arm, begins);
        go(arm, begins + 0.17F * lasts, meets.x, meets.y + 0.9F, meets.z);
        go(arm, begins + 0.24F * lasts, meets);
        go(arm, begins + 0.28F * lasts, meets);
    }

    /** The first arm fetches a part before there is room for it, and holds it out of the way. */
    private Piece fetchAside(Kind kind, float begins, float lasts, float fitted, float fitting) {
        Part part = known(kind);
        boolean ring = ring(kind, 0);
        Vector3f meets = ring ? new Vector3f(MIDDLE.x, HAND_OVER, MIDDLE.z) : hatch(part, 0);
        waits(0, begins);
        go(0, begins + 0.38F * lasts, meets.x, meets.y + 0.9F, meets.z);
        go(0, begins + 0.5F * lasts, meets);
        go(0, begins + 0.55F * lasts, meets);
        go(0, begins + lasts, ASIDE);
        go(0, Math.max(begins + lasts, fitted + 0.2F * fitting), ASIDE);
        return new Piece(kind, 0, 0, part.grip, Math.max(0.001F, begins - 0.1F * lasts), begins + 0.5F * lasts, 0.0F, meets, ring, small(part));
    }

    private void place(Piece piece, float begins, float lasts, int by) {
        place(piece, begins, lasts, by, known(piece.kind));
    }

    /** From wherever the hand holds the part to its place; it lets go when the part is soldered on. */
    private void place(Piece piece, float begins, float lasts, int by, Part part) {
        Vector3f grip = piece.grip;
        float sits = begins + 0.62F * lasts;
        float soldered = begins + 0.9F * lasts;
        go(piece.arm, begins + 0.5F * lasts, grip.x, grip.y + CLEAR, grip.z);
        go(piece.arm, sits, grip);
        pieces.add(new Piece(piece.kind, piece.rotor, piece.arm, grip, piece.first, piece.second, sits, piece.meets, piece.ring, piece.small));
        if (piece.kind == Kind.CORE) {
            // It sinks into the body and stays there, so the hand makes room for the one that solders.
            go(piece.arm, begins + 0.65F * lasts, grip);
            go(piece.arm, begins + 0.74F * lasts, grip.x, grip.y + CLEAR, grip.z);
            add(piece.arm, begins + 0.82F * lasts, CellArm.ARMS.get(piece.arm).waiting());
            solder(by, seam(part, by), CellArm.DOWN, begins + 0.83F * lasts, begins + 0.95F * lasts, lasts);
            return;
        }
        if (by == piece.arm) {
            welds.add(new Weld(by, sits, soldered, grip));
        } else {
            solder(by, seam(part, by), SLANTED, begins + 0.64F * lasts, soldered, lasts);
        }
        go(piece.arm, soldered, grip);
        if (piece.kind == Kind.HEAD) {
            // The wright is lifted right after this.
            add(piece.arm, soldered + away, CellArm.ARMS.get(piece.arm).waiting());
        } else {
            go(piece.arm, begins + lasts, grip.x, grip.y + CLEAR, grip.z);
        }
    }

    private void fitHead(Piece head, float begins, float lasts) {
        place(head, begins, lasts, 2);
    }

    private void solder(int arm, Vector3f at, float pitch, float begins, float ends, float lasts) {
        CellArm it = CellArm.ARMS.get(arm);
        Vector3f off = ArmReach.along(new Vector3f(at), it.bearing(at.x, at.z), pitch, -1.6F);
        waits(arm, begins - 0.3F * lasts);
        add(arm, begins - 0.08F * lasts, off, pitch, 0.0F);
        add(arm, begins, at, pitch, 0.0F);
        add(arm, ends, at, pitch, 0.0F);
        add(arm, ends + 0.08F * lasts, off, pitch, 0.0F);
        welds.add(new Weld(arm, begins, ends, at));
    }

    /** How high a part is with its hand on top. */
    private float height(Part part) {
        if (part.kind == Kind.ITEM) {
            return 0.3F;
        }
        if (part.box != null) {
            float[] box = BenchLayout.box(part.box, matrix(part.kind == Kind.HEAD || part.kind == Kind.OLD_HEAD ? ON_ITS_BACK : ON_ITS_FEET));
            return part.grip.y - box[1];
        }
        return KIT_HEIGHT;
    }

    /** How big a part is in a hatch. */
    private static float small(Part part) {
        return part.kind == Kind.OLD_BODY ? 0.36F : part.kind == Kind.LEFT || part.kind == Kind.RIGHT || part.kind == Kind.HOOD ? 0.7F : part.kind == Kind.ITEM ? 0.4F : 1.0F;
    }

    /** Where the hand of an arm takes a part out of its hatch, or lets go of one over it. */
    private Vector3f hatch(Part part, int arm) {
        return new Vector3f(HATCHES[arm]).add(0.0F, UP + height(part) * small(part), 0.0F);
    }

    /** An old part is lifted off, and lowered into the bench. */
    private void takeOff(Kind kind, int arm, float begins, float lasts) {
        Part part = known(kind);
        Vector3f grip = part.grip;
        Vector3f meets = hatch(part, arm);
        waits(arm, begins);
        go(arm, begins + 0.25F * lasts, grip.x, grip.y + CLEAR, grip.z);
        go(arm, begins + 0.35F * lasts, grip);
        go(arm, begins + 0.4F * lasts, grip);
        go(arm, begins + 0.52F * lasts, grip.x, CARRIED, grip.z);
        go(arm, begins + 0.66F * lasts, meets.x, CARRIED - 2.0F, meets.z);
        go(arm, begins + 0.76F * lasts, meets);
        go(arm, begins + 0.79F * lasts, meets);
        add(arm, begins + lasts, CellArm.ARMS.get(arm).waiting());
        pieces.add(new Piece(kind, 0, arm, grip, begins + 0.4F * lasts, begins + 0.76F * lasts, begins + lasts, meets, false, small(part)));
    }

    private void turnOver(float begins, float lasts) {
        over = new float[] {begins, lasts};
        turns(begins, lasts);
    }

    private void turnBack(float begins, float lasts) {
        back = new float[] {begins, lasts};
        turns(begins, lasts);
    }

    /** The second and the fourth arm take one end each, level and along the wright, and let go again. */
    private void turns(float begins, float lasts) {
        for (int arm = 1; arm < 4; arm += 2) {
            Vector3f grip = matrix(ON_ITS_FEET).transformPosition(new Vector3f(arm == 1 ? TAIL : NOSE));
            float along = arm == 1 ? YAW + 180.0F : YAW;
            Vector3f behind = ArmReach.along(new Vector3f(grip), along, CellArm.LEVEL, -1.3F);
            Vector3f above = new Vector3f(behind).add(0.0F, 1.6F, 0.0F);
            waits(arm, begins);
            level(arm, begins + 0.15F * lasts, above, along);
            level(arm, begins + 0.2F * lasts, behind, along);
            level(arm, begins + AssemblyPlan.GRIPPED * lasts, grip, along);
            level(arm, begins + AssemblyPlan.RELEASED * lasts, grip, along);
            level(arm, begins + 0.86F * lasts, behind, along);
            level(arm, begins + 0.91F * lasts, above, along);
            add(arm, begins + lasts, CellArm.ARMS.get(arm).waiting());
        }
    }

    // ------------------------------------------------------------------ the ways of the arms

    private void level(int arm, float time, Vector3f at, float yaw) {
        add(arm, time, at, CellArm.LEVEL, CellArm.near(yaw - CellArm.ARMS.get(arm).bearing(at.x, at.z)));
    }

    private void go(int arm, float time, Vector3f at) {
        add(arm, time, at, CellArm.DOWN, 0.0F);
    }

    private void go(int arm, float time, float x, float y, float z) {
        go(arm, time, new Vector3f(x, y, z));
    }

    private void add(int arm, float time, Vector3f at, float pitch, float twist) {
        add(arm, time, new float[] {at.x, at.y, at.z, pitch, twist});
    }

    private float last(int arm) {
        return ways.get(arm).getLast()[0];
    }

    /** Until {@code time} an arm has nothing to do: it goes to where it waits if there is time for that, and else stays where it is. */
    private void waits(int arm, float time) {
        if (time - last(arm) > 1.5F * away) {
            add(arm, last(arm) + away, CellArm.ARMS.get(arm).waiting());
        }
        if (time > last(arm)) {
            float[] at = ways.get(arm).getLast().clone();
            at[0] = time;
            ways.get(arm).add(at);
        }
    }

    private void add(int arm, float time, float[] tip) {
        CellArm it = CellArm.ARMS.get(arm);
        List<float[]> way = ways.get(arm);
        float turn = it.bearing(tip[0], tip[2]);
        if (!way.isEmpty()) {
            if (time < last(arm) - 1.0E-5F) {
                throw new IllegalStateException("Arm " + (arm + 1) + " is busy at " + time + " until " + last(arm));
            }
            turn = way.getLast()[1] + CellArm.near(turn - way.getLast()[1]);
        }
        way.add(new float[] {time, turn, (float) Math.hypot(tip[0] - it.shoulder().x, tip[2] - it.shoulder().z), tip[1], tip[3], tip[4]});
    }

    /** When an arm sets off after it stood still, or lifts the wright to turn it. In no order. */
    List<Float> moves() {
        if (moves == null) {
            List<Float> found = new ArrayList<>();
            for (List<float[]> way : ways) {
                boolean moving = false;
                for (int i = 1; i < way.size(); i++) {
                    float[] a = way.get(i - 1);
                    float[] b = way.get(i);
                    if (b[0] - a[0] < 1.0E-6F) {
                        continue;
                    }
                    boolean moved = false;
                    for (int c = 1; c < 6; c++) {
                        moved |= Math.abs(b[c] - a[c]) > 0.01F;
                    }
                    if (moved && !moving) {
                        found.add(a[0]);
                    }
                    moving = moved;
                }
            }
            for (float[] turn : List.of(over, back)) {
                if (turn[0] < 1.0F) {
                    found.add(turn[0] + AssemblyPlan.GRIPPED * turn[1]);
                }
            }
            moves = found;
        }
        return moves;
    }

    private float[] way(int arm, float time) {
        List<float[]> way = ways.get(arm);
        int i = 0;
        while (i < way.size() - 2 && time >= way.get(i + 1)[0]) {
            i++;
        }
        float[] a = way.get(i);
        float[] b = way.get(i + 1);
        float t = b[0] - a[0] < 1.0E-6F ? 1.0F : Math.clamp((time - a[0]) / (b[0] - a[0]), 0.0F, 1.0F);
        // Across the wright it goes up first and down last.
        boolean straight = Math.abs(b[1] - a[1]) / 20.0F + Math.abs(b[2] - a[2]) < 1.7F;
        float height = straight ? t : b[3] > a[3] ? t * 2.0F : t * 2.0F - 1.0F;
        float[] at = new float[6];
        for (int c = 1; c < 6; c++) {
            at[c] = a[c] + (b[c] - a[c]) * ease(c == 3 ? height : t);
        }
        Vector3f shoulder = CellArm.ARMS.get(arm).shoulder();
        double turn = Math.toRadians(at[1]);
        return new float[] {shoulder.x + at[2] * (float) Math.sin(turn), at[3], shoulder.z + at[2] * (float) Math.cos(turn), at[4], at[5]};
    }

    private static float ease(float t) {
        float at = Math.clamp(t, 0.0F, 1.0F);
        return at * at * (3.0F - 2.0F * at);
    }
}
