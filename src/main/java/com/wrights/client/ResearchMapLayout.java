package com.wrights.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * Where every project goes on the research map. The lab is at 0, 0 with one ring around it for each
 * age and a slice for each category that has projects. A slice is as large a part of the circle as its part of
 * all projects, but never too thin to click or for its fullest ring. In its slice each age's projects are spread
 * evenly along their ring. What builds on a project follows it in its lane, and the lanes are put in the order where
 * lines cross least. In the last age a line to a project further on goes round outside those between.
 * The rings grow until every platform and name has room, so a new project finds its own place.
 */
final class ResearchMapLayout {
    /** Height of a ring as a part of its width. */
    static final double FLAT = 0.62;
    /** A platform at zoom 1, and the longest name under it. */
    static final double R = 21;
    private static final double NAME_W = 86;
    private static final double NAME_TOP = 14;
    /** With the bar of the project the lab is on. */
    private static final double NAME_BOTTOM = 31;
    /** How far a picture goes over the middle of its platform, and the platform under it. */
    static final double OVER = 30;
    static final double UNDER = 13;
    /** The lab in the middle, with its name. */
    static final Box LAB = new Box(-46, -32, 92, 60);
    /** Between a project and the sides of its slice. */
    private static final double CLEAR = 3;
    /** The room of an age's name on the side between two slices. */
    private static final double AGE_NAME_W = 68;
    private static final double AGE_NAME_H = 15;
    private static final double AGE_COLUMN = 68;
    /** Half the width of an age's name when the whole map is shown, and the room beside it, in pixels. */
    static final double AGE_HALF = 16;
    static final double AGE_ASIDE = 5;
    /** The height of the map in a normal window, without the little space around it. */
    private static final double WHOLE_H = 184;
    /** The least from one ring's projects to the next. */
    private static final double STEP = 80;
    /** How closely a ring is searched for a free place. */
    private static final double TURN = 0.01;
    /** What a slice with a crowded ring gets at a time, and how much smaller the map must be for it. */
    private static final double MORE = Math.toRadians(2);
    private static final double WORTH = 0.97;
    /** The slices as they lie, clockwise from straight down, where the names of the ages stand. */
    static final List<Branch> AROUND = List.of(Branch.PORTS, Branch.STORAGE, Branch.POWER, Branch.CONTROLLER, Branch.WRIGHTS, Branch.DIGGING);
    static final double START = Math.PI / 2;
    static final double CIRCLE = Math.PI * 2;
    /** The thinnest a slice gets, however few projects it has. */
    static final double LEAST = Math.PI / 9;
    /** How much further in every other project of a crowded first ring stands. */
    private static final double DEEP = 104;
    /** From a line that passes an age to the middle of the projects it goes between. */
    private static final double BESIDE_LINE = 44;
    /** From the last projects to the edge of the map. */
    private static final double EDGE = 58;
    /** How far outside the last projects a line goes round them, and from one such line to the next. */
    private static final double ROUND = 51;
    private static final double ROUND_STEP = 5;

    /** What the map has to know of a project. */
    record Project(String id, Branch branch, int age, List<String> needs) {
        static Project of(ResearchNode node) {
            return new Project(node.id(), node.branch(), node.age(), node.needs().stream().map(ResearchNode::id).toList());
        }
    }

    record Box(double left, double top, double w, double h) {
        double right() {
            return left + w;
        }

        double bottom() {
            return top + h;
        }

        boolean meets(Box other) {
            return left < other.right() && other.left < right() && top < other.bottom() && other.top < bottom();
        }

        Box with(Box other) {
            double x = Math.min(left, other.left);
            double y = Math.min(top, other.top);
            return new Box(x, y, Math.max(right(), other.right()) - x, Math.max(bottom(), other.bottom()) - y);
        }
    }

    record Spot(double x, double y) {
        /** The platform and the picture on it. */
        Box picture() {
            return new Box(x - R, y - OVER, 2 * R, OVER + UNDER);
        }

        /** The room of the name under it. */
        Box name() {
            return new Box(x - NAME_W / 2, y + NAME_TOP, NAME_W, NAME_BOTTOM - NAME_TOP);
        }

        private boolean meets(Spot other) {
            return picture().meets(other.picture()) || name().meets(other.name()) || name().meets(other.picture()) || picture().meets(other.name());
        }
    }

    /** The outer edge of an age. */
    record Ring(double rx, double ry) {
        boolean has(double x, double y) {
            return Math.hypot(x / rx, y / ry) <= 1;
        }
    }

    record Bounds(double left, double top, double right, double bottom) {
        boolean has(double x, double y) {
            return x >= left && x <= right && y >= top && y <= bottom;
        }

        /** All of a project, its picture and its name. A hair of it may be outside. */
        boolean has(Spot spot) {
            Box all = spot.picture().with(spot.name());
            return has(all.left() + 0.01, all.top() + 0.01) && has(all.right() - 0.01, all.bottom() - 0.01);
        }
    }

    /** From what is needed to what needs it. Both are in the same slice. {@code by} is where it goes between the projects of the ages it passes. */
    record Line(String from, String to, List<Spot> by) {
        Line(String from, String to) {
            this(from, to, List.of());
        }
    }

    private final Map<String, Spot> spots = new HashMap<>();
    private final Map<String, Integer> lanes = new HashMap<>();
    private final List<Ring> rings = new ArrayList<>();
    /** How far out the projects of each age are. */
    private final double[] rows = new double[Ages.LAST + 1];
    private final List<Line> lines = new ArrayList<>();
    private final Map<String, Branch> branches = new HashMap<>();
    private final Map<Branch, Span> spans = new LinkedHashMap<>();
    private final List<Double> named = new ArrayList<>();

    /** The sides of a slice, in turns clockwise from the right. All of them together go once round from {@link #START}. */
    record Span(double from, double to) {
        double size() {
            return to - from;
        }

        double middle() {
            return (from + to) / 2;
        }

        /** Whether most of it is left of the lab. */
        boolean left() {
            return Math.cos(middle()) < 0;
        }

        /** Whether most of it is above the lab. */
        boolean up() {
            return Math.sin(middle()) < 0;
        }
    }

    /** From the middle to the first projects beside the names of the ages. */
    private final double column;

    private ResearchMapLayout(double column) {
        this.column = column;
    }

    double column() {
        return column;
    }

    /** The map of the projects in the game. It takes a moment to lay out and is always the same. */
    static ResearchMapLayout today() {
        return Today.MAP;
    }

    private static final class Today {
        private static final ResearchMapLayout MAP = build(List.of(ResearchNode.values()));
    }

    static ResearchMapLayout build(Collection<ResearchNode> nodes) {
        return place(nodes.stream().map(Project::of).toList());
    }

    /** The more projects, the smaller the whole map is shown. So the names of the ages get a wider column, and stay as easy to read. */
    static ResearchMapLayout place(List<Project> projects) {
        Map<Branch, Slice> slices = new LinkedHashMap<>();
        for (Branch branch : AROUND) {
            List<Project> here = projects.stream().filter(project -> project.branch() == branch).toList();
            if (!here.isEmpty()) {
                slices.put(branch, new Slice(here));
            }
        }
        double column = AGE_COLUMN;
        ResearchMapLayout map = choose(slices, column);
        for (int tries = 0; tries < 8; tries++) {
            double needed = (AGE_HALF + AGE_ASIDE) * 2 * map.bounds().bottom() / WHOLE_H;
            if (map.column >= needed) {
                break;
            }
            column += needed - map.column + 0.5;
            map = choose(slices, column);
        }
        return map;
    }

    /**
     * The angles by the number of projects, but for a slice whose fullest ring does not fit in its own: that one gets
     * more, a little at a time, for as long as the whole map gets clearly smaller by it.
     */
    private static ResearchMapLayout choose(Map<Branch, Slice> slices, double column) {
        Map<Branch, Double> least = new LinkedHashMap<>();
        slices.keySet().forEach(branch -> least.put(branch, LEAST));
        ResearchMapLayout best = place(slices, share(slices, least), column);
        while (slices.size() > 1) {
            ResearchMapLayout better = null;
            Branch wider = null;
            for (Branch branch : slices.keySet()) {
                Map<Branch, Double> more = new LinkedHashMap<>(least);
                more.put(branch, best.spans.get(branch).size() + MORE);
                ResearchMapLayout tried = place(slices, share(slices, more), column);
                if (better == null || tried.rows[Ages.LAST] < better.rows[Ages.LAST]) {
                    better = tried;
                    wider = branch;
                }
            }
            if (better.rows[Ages.LAST] > best.rows[Ages.LAST] * WORTH) {
                return best;
            }
            least.put(wider, best.spans.get(wider).size() + MORE);
            best = better;
        }
        return best;
    }

    private static ResearchMapLayout place(Map<Branch, Slice> slices, Map<Branch, Span> spans, double column) {
        ResearchMapLayout map = new ResearchMapLayout(NAME_W / 2 + CLEAR + column);
        map.spans.putAll(spans);
        map.name();
        slices.forEach((branch, slice) -> {
            slice.span = spans.get(branch);
            slice.column = map.column;
            slice.named = map.named;
            for (int lane = 0; lane < slice.lanes.size(); lane++) {
                for (Project project : slice.lanes.get(lane)) {
                    map.lanes.put(project.id(), lane);
                    map.branches.put(project.id(), branch);
                }
            }
        });
        double row = 40;
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            row += STEP;
            while (!map.fits(slices.values(), age, row)) {
                row += 2;
            }
            map.rows[age] = row;
            for (Slice slice : slices.values()) {
                map.spots.putAll(slice.at(age, row));
            }
        }
        slices.values().forEach(map::draw);
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            double edge = age == Ages.LAST ? map.rows[age] + EDGE : (map.rows[age] + map.rows[age + 1]) / 2;
            map.rings.add(new Ring(edge, edge * FLAT));
        }
        return map;
    }

    /** The lines of a slice. One that passes an age goes between two of its projects, where it lies among the lanes, so that no lines cross. */
    private void draw(Slice slice) {
        List<Line> straight = slice.lines();
        Map<Line, List<Spot>> by = new LinkedHashMap<>();
        straight.forEach(line -> by.put(line, new ArrayList<>()));
        Map<String, Integer> ages = new HashMap<>();
        slice.projects.forEach(project -> ages.put(project.id(), project.age()));
        for (int age = Ages.FIRST + 1; age < Ages.LAST; age++) {
            // The projects of this age by their lane, and between which of them each line goes.
            Map<Integer, Double> turns = new java.util.TreeMap<>();
            for (Project project : slice.projects) {
                if (project.age() == age) {
                    turns.put(lanes.get(project.id()), turn(spots.get(project.id())));
                }
            }
            if (turns.isEmpty()) {
                continue;
            }
            Map<Double, List<Line>> passing = new java.util.TreeMap<>();
            for (Line line : straight) {
                int from = ages.get(line.from());
                int to = ages.get(line.to());
                if (from < age && to > age) {
                    int start = lanes.get(line.from());
                    double lane = start + (double) (lanes.get(line.to()) - start) * (age - from) / (to - from);
                    passing.computeIfAbsent(lane, key -> new ArrayList<>()).add(line);
                }
            }
            Map<Integer, List<Line>> gaps = new HashMap<>();
            passing.forEach((lane, lines) -> gaps.computeIfAbsent((int) turns.keySet().stream().filter(other -> other < lane).count(),
                    key -> new ArrayList<>()).addAll(lines));
            List<Double> places = new ArrayList<>(turns.values());
            for (var gap : gaps.entrySet()) {
                int after = gap.getKey();
                double left = after == 0 ? slice.span.from() : places.get(after - 1);
                double right = after == places.size() ? slice.span.to() : places.get(after);
                List<Line> lines = gap.getValue();
                // As straight on as it can go without coming near the projects beside it, or the line before it.
                double apart = Math.min(Math.max(BESIDE_LINE / rows[age], (right - left) * 0.3), (right - left) / (lines.size() + 1));
                for (int i = 0; i < lines.size(); i++) {
                    Line line = lines.get(i);
                    List<Spot> way = by.get(line);
                    Spot last = way.isEmpty() ? spots.get(line.from()) : way.get(way.size() - 1);
                    Spot end = spots.get(line.to());
                    double from = Math.hypot(last.x(), last.y() / FLAT);
                    double part = (rows[age] - from) / (Math.hypot(end.x(), end.y() / FLAT) - from);
                    double turn = turn(last) + (turn(end) - turn(last)) * part;
                    left += apart;
                    left = Math.clamp(turn, left, Math.max(left, right - apart * (lines.size() - i)));
                    way.add(Slice.spot(rows[age], left));
                    // Straight out past the projects before it turns towards the next.
                    way.add(Slice.spot(rows[age] + (rows[age + 1] - rows[age]) * 0.12, left));
                }
            }
        }
        round(straight, ages, by);
        by.forEach((line, spots) -> this.lines.add(new Line(line.from(), line.to(), List.copyOf(spots))));
    }

    /** In the last age nothing lies further out, so a line there goes outside the projects it has to pass, and outside the shorter ones. */
    private void round(List<Line> lines, Map<String, Integer> ages, Map<Line, List<Spot>> by) {
        double[] turns = ages.keySet().stream().filter(id -> ages.get(id) == Ages.LAST).mapToDouble(id -> turn(spots.get(id))).sorted().toArray();
        List<Span> spans = new ArrayList<>();
        List<Integer> steps = new ArrayList<>();
        List<Line> last = lines.stream().filter(line -> ages.get(line.from()) == Ages.LAST && ages.get(line.to()) == Ages.LAST)
                .sorted(Comparator.comparingDouble(line -> Math.abs(turn(spots.get(line.from())) - turn(spots.get(line.to()))))).toList();
        for (Line line : last) {
            double from = turn(spots.get(line.from()));
            double to = turn(spots.get(line.to()));
            Span span = new Span(Math.min(from, to), Math.max(from, to));
            if (java.util.Arrays.stream(turns).noneMatch(turn -> turn > span.from() + 1e-9 && turn < span.to() - 1e-9)) {
                continue;
            }
            int step = 0;
            for (int i = 0; i < spans.size(); i++) {
                if (spans.get(i).from() < span.to() - 1e-9 && span.from() < spans.get(i).to() - 1e-9) {
                    step = Math.max(step, steps.get(i) + 1);
                }
            }
            spans.add(span);
            steps.add(step);
            double out = Math.min(rows[Ages.LAST] + ROUND + step * ROUND_STEP, rows[Ages.LAST] + EDGE - 1);
            int parts = Math.max(2, (int) (span.size() / 0.05));
            for (int i = 0; i <= parts; i++) {
                by.get(line).add(Slice.spot(out, from + (to - from) * i / parts));
            }
        }
    }

    /** How far round from the right a place is, counted on from {@link #START}. */
    private static double turn(Spot spot) {
        double turn = Math.atan2(spot.y() / FLAT, spot.x());
        return turn < START ? turn + CIRCLE : turn;
    }

    /** Close up, the names of the ages stand on the most level side to the left of the lab and to the right of it. */
    private void name() {
        for (int side = -1; side <= 1; side += 2) {
            double best = 0.5;
            double at = Double.NaN;
            for (Span span : spans.values()) {
                double level = side * Math.cos(span.from());
                if (level > best) {
                    best = level;
                    at = span.from();
                }
            }
            if (!Double.isNaN(at)) {
                named.add(at);
            }
        }
    }

    /** Shares the whole circle by the number of projects, with at least that much for each slice. The larger ones give the room for it. */
    private static Map<Branch, Span> share(Map<Branch, Slice> slices, Map<Branch, Double> least) {
        Set<Branch> held = new HashSet<>();
        double part = 0;
        for (boolean again = true; again;) {
            again = false;
            double left = CIRCLE;
            int count = 0;
            for (var slice : slices.entrySet()) {
                if (held.contains(slice.getKey())) {
                    left -= least.get(slice.getKey());
                } else {
                    count += slice.getValue().projects.size();
                }
            }
            part = left / Math.max(1, count);
            for (var slice : slices.entrySet()) {
                if (slice.getValue().projects.size() * part < least.get(slice.getKey()) && held.add(slice.getKey())) {
                    again = true;
                }
            }
        }
        Map<Branch, Span> spans = new LinkedHashMap<>();
        double from = START;
        int rest = slices.size();
        for (var slice : slices.entrySet()) {
            double size = held.contains(slice.getKey()) ? least.get(slice.getKey()) : slice.getValue().projects.size() * part;
            double to = --rest == 0 ? START + CIRCLE : from + size;
            spans.put(slice.getKey(), new Span(from, to));
            from = to;
        }
        return spans;
    }

    private boolean fits(Collection<Slice> slices, int age, double row) {
        for (Slice slice : slices) {
            slice.deep = false;
            if (!fits(slice, age, row)) {
                slice.deep = age == Ages.FIRST;
                if (!slice.deep || !fits(slice, age, row)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean fits(Slice slice, int age, double row) {
        Map<String, Spot> here = slice.at(age, row);
        if (here == null) {
            return false;
        }
        List<Spot> before = new ArrayList<>();
        for (Project project : slice.projects) {
            if (project.age() < age) {
                before.add(spots.get(project.id()));
            }
        }
        for (Spot spot : here.values()) {
            if (LAB.meets(spot.picture()) || LAB.meets(spot.name()) || before.stream().anyMatch(spot::meets)) {
                return false;
            }
            before.add(spot);
        }
        return true;
    }

    /** The projects of a category, in lanes. */
    private static final class Slice {
        private final List<Project> projects;
        private List<List<Project>> lanes = new ArrayList<>();
        private Span span;
        private double column;
        /** There is empty room between the lab and the first ring, so there every other project may stand further in. */
        private boolean deep;
        /** The sides with the names of the ages on them. */
        private List<Double> named = List.of();

        private Slice(List<Project> projects) {
            this.projects = projects;
            List<Project> order = new ArrayList<>(projects);
            order.sort(Comparator.comparingInt(Project::age));
            for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                List<Project> here = new ArrayList<>();
                for (Project project : order) {
                    if (project.age() == age) {
                        here.add(project);
                    }
                }
                // What builds on something follows it before anything new takes the lane.
                here.removeIf(this::follow);
                // A lane that ends in a project with more needs waits: it lies beside those, and a plain chain takes the free lane.
                here.sort(Comparator.comparing(this::shared));
                for (Project project : here) {
                    start(project);
                }
            }
            untangle();
        }

        /** Something of a later age needs it and more, or needs what builds on it and more. */
        private boolean shared(Project project) {
            return projects.stream().anyMatch(other -> other.age() > project.age() && other.needs().contains(project.id())
                    && (other.needs().size() > 1 || shared(other)));
        }

        private boolean follow(Project project) {
            for (String need : project.needs()) {
                for (List<Project> lane : lanes) {
                    Project last = lane.get(lane.size() - 1);
                    if (last.id().equals(need) && last.age() < project.age()) {
                        lane.add(project);
                        return true;
                    }
                }
            }
            return false;
        }

        /** What lies beside a project of its own age takes the lane of what lay beside the one before it. */
        private boolean beside(Project project) {
            for (String need : project.needs()) {
                for (List<Project> lane : lanes) {
                    for (int i = 1; i < lane.size(); i++) {
                        if (!lane.get(i).id().equals(need) || lane.get(i).age() != project.age()) {
                            continue;
                        }
                        Project before = lane.get(i - 1);
                        for (List<Project> other : lanes) {
                            Project last = other.get(other.size() - 1);
                            if (last.age() == before.age() && last.age() < project.age() && last.needs().equals(List.of(before.id()))) {
                                other.add(project);
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        /** In a lane where nothing more comes, or else a new one. What needs other projects only goes after one that builds on the same. */
        private void start(Project project) {
            if (beside(project)) {
                return;
            }
            for (List<Project> lane : lanes) {
                Project last = lane.get(lane.size() - 1);
                if (project.needs().isEmpty() || last.needs().stream().anyMatch(project.needs()::contains)) {
                    if (last.age() < project.age() && projects.stream().noneMatch(other -> other.needs().contains(last.id()))) {
                        lane.add(project);
                        return;
                    }
                }
            }
            lanes.add(new ArrayList<>(List.of(project)));
        }

        private List<Line> lines() {
            Set<String> mine = new HashSet<>();
            projects.forEach(project -> mine.add(project.id()));
            List<Line> lines = new ArrayList<>();
            for (Project project : projects) {
                for (String need : project.needs()) {
                    // What is needed from another slice is told on the project's card only.
                    if (mine.contains(need)) {
                        lines.add(new Line(need, project.id()));
                    }
                }
            }
            return lines;
        }

        /** Moves one lane, or some that lie together and also the other way round, to where the lines are clearest, until no move helps. */
        private void untangle() {
            List<Line> lines = lines();
            int best = tangle(lanes, lines);
            boolean better = best > 0;
            while (better) {
                better = false;
                List<List<Project>> found = lanes;
                for (int from = 0; from < lanes.size(); from++) {
                    for (int end = from + 1; end <= lanes.size(); end++) {
                        List<List<Project>> some = lanes.subList(from, end);
                        List<List<Project>> rest = new ArrayList<>(lanes);
                        rest.subList(from, end).clear();
                        for (int to = 0; to <= rest.size(); to++) {
                            for (List<List<Project>> put : some.size() == 1 ? List.of(some) : List.of(some, some.reversed())) {
                                List<List<Project>> moved = new ArrayList<>(rest);
                                moved.addAll(to, put);
                                int tangle = tangle(moved, lines);
                                if (tangle < best) {
                                    best = tangle;
                                    found = moved;
                                    better = true;
                                }
                            }
                        }
                    }
                }
                lanes = found;
            }
        }

        private static int tangle(List<List<Project>> lanes, List<Line> lines) {
            Map<String, int[]> at = new HashMap<>();
            Set<Long> taken = new HashSet<>();
            for (int lane = 0; lane < lanes.size(); lane++) {
                for (Project project : lanes.get(lane)) {
                    at.put(project.id(), new int[] {lane, project.age()});
                    taken.add(lane * 100L + project.age());
                }
            }
            int tangle = 0;
            List<int[]> round = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                int[] a = at.get(lines.get(i).from());
                int[] b = at.get(lines.get(i).to());
                tangle += 20 * Math.abs(a[0] - b[0]);
                if (a[1] == b[1]) {
                    int between = 0;
                    for (int lane = Math.min(a[0], b[0]) + 1; lane < Math.max(a[0], b[0]); lane++) {
                        between += taken.contains(lane * 100L + a[1]) ? 1 : 0;
                    }
                    if (a[1] < Ages.LAST) {
                        tangle += 5000 * between;
                    } else if (between > 0) {
                        // It goes round outside them, and crosses only another one that does.
                        int[] span = {Math.min(a[0], b[0]), Math.max(a[0], b[0])};
                        for (int[] other : round) {
                            tangle += span[0] < other[0] && other[0] < span[1] && span[1] < other[1]
                                    || other[0] < span[0] && span[0] < other[1] && other[1] < span[1] ? 5000 : 0;
                        }
                        round.add(span);
                    }
                }
                for (int j = 0; j < i; j++) {
                    tangle += cross(a, b, at.get(lines.get(j).from()), at.get(lines.get(j).to())) ? 5000 : 0;
                }
            }
            // Neighbours take more room the nearer the lab they are.
            for (int lane = 1; lane < lanes.size(); lane++) {
                for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                    tangle += taken.contains(lane * 100L + age) && taken.contains((lane - 1) * 100L + age) ? Ages.LAST + 1 - age : 0;
                }
            }
            return tangle;
        }

        private static boolean cross(int[] a, int[] b, int[] c, int[] d) {
            return side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0;
        }

        private static int side(int[] a, int[] b, int[] point) {
            return Integer.signum((b[0] - a[0]) * (point[1] - a[1]) - (b[1] - a[1]) * (point[0] - a[0]));
        }

        /** A project's place {@code turn} round from the right. */
        private static Spot spot(double row, double turn) {
            return new Spot(Math.cos(turn) * row, Math.sin(turn) * row * FLAT);
        }

        /** Whether a project there is clear of that side of the slice and of the name on it. */
        private boolean clear(double row, double turn, double side) {
            Spot spot = spot(row, turn);
            if (Math.abs(Math.cos(side)) < 1e-9 && Math.sin(side) > 0 && spot.y() > 0 && Math.abs(spot.x()) < column) {
                return false;
            }
            double x = Math.cos(side);
            double y = Math.sin(side) * FLAT;
            double length = Math.hypot(x, y);
            Spot on = spot(row, side);
            Box name = named.contains(side) ? new Box(on.x() - AGE_NAME_W / 2, on.y() - AGE_NAME_H / 2, AGE_NAME_W, AGE_NAME_H) : null;
            for (Box box : List.of(spot.picture(), spot.name())) {
                if (name != null && name.meets(box) || Math.abs(turn - side) < Math.PI / 2 && !beside(box, x / length, y / length)) {
                    return false;
                }
            }
            return true;
        }

        /** Whether all of a box is on one side of a line through the lab, and not close to it. */
        private static boolean beside(Box box, double x, double y) {
            double least = Double.MAX_VALUE;
            double most = -Double.MAX_VALUE;
            for (double left : new double[] {box.left(), box.right()}) {
                for (double top : new double[] {box.top(), box.bottom()}) {
                    double away = x * top - y * left;
                    least = Math.min(least, away);
                    most = Math.max(most, away);
                }
            }
            return least >= CLEAR || most <= -CLEAR;
        }

        /** The first place in the ring that is clear of the slice's side, looking in from it. */
        private double in(double row, double from, double to) {
            double step = from < to ? TURN : -TURN;
            for (double turn = from; (to - turn) * step >= 0; turn += step) {
                if (clear(row, turn, from)) {
                    return turn;
                }
            }
            return Double.NaN;
        }

        /** The projects of an age spread evenly along their ring, or null when it is too small for them. */
        @Nullable
        private Map<String, Spot> at(int age, double row) {
            List<Project> here = new ArrayList<>();
            for (List<Project> lane : lanes) {
                for (Project project : lane) {
                    if (project.age() == age) {
                        here.add(project);
                    }
                }
            }
            if (here.isEmpty()) {
                return Map.of();
            }
            double first = in(row, span.from(), span.to());
            double last = in(row, span.to(), span.from());
            if (here.size() == 1) {
                if (!(first <= last)) {
                    return null;
                }
                first = last = Math.clamp(span.middle(), first, last);
            } else {
                double beside = span.size() / 2 / here.size();
                first = Math.max(first, span.from() + beside);
                last = Math.min(last, span.to() - beside);
            }
            if (!(first <= last + 1e-9)) {
                return null;
            }
            Map<String, Spot> spots = new HashMap<>();
            for (int i = 0; i < here.size(); i++) {
                double turn = first + (last - first) * i / Math.max(1, here.size() - 1);
                double out = deep && i % 2 == 1 ? row - DEEP : row;
                if (out < row && !(clear(out, turn, span.from()) && clear(out, turn, span.to()))) {
                    return null;
                }
                spots.put(here.get(i).id(), spot(out, turn));
            }
            return spots;
        }
    }

    Spot at(ResearchNode node) {
        return at(node.id());
    }

    Spot at(String id) {
        return spots.get(id);
    }

    /** The direction it lies in, counted from the side of its slice. */
    int lane(String id) {
        return lanes.get(id);
    }

    List<Line> lines() {
        return lines;
    }

    Ring ring(int age) {
        return rings.get(Ages.clamp(age) - 1);
    }

    /** How far out along the wide way the projects of an age are. */
    double row(int age) {
        return rows[Ages.clamp(age)];
    }

    /**
     * The zoom from which no name can touch another name or a picture. Names keep their size while the
     * places move apart, so when a pair is clear of each other it stays so at every closer zoom.
     */
    double namesFrom() {
        double wide = MapMarks.ROOM + 2 * MapMarks.SIDE + 1;
        // With the bar of the project the lab is on, and the pixel a name may be moved.
        double high = MapMarks.HIGH + 5.5;
        double from = 0;
        for (Spot name : spots.values()) {
            for (Spot other : spots.values()) {
                if (name == other) {
                    continue;
                }
                double aside = Math.abs(name.x() - other.x());
                double below = other.y() - name.y();
                double clearOfName = Math.min(wide / aside, high / Math.abs(below));
                double clearOfPicture = below <= 0 ? 0 : Math.min(from(wide / 2, aside - R), from(high + MapMarks.GAP, below - OVER - UNDER));
                from = Math.max(from, Math.max(clearOfName, clearOfPicture));
            }
        }
        return from;
    }

    private static double from(double needed, double apart) {
        return apart <= 0 ? Double.MAX_VALUE : needed / apart;
    }

    /** Around everything in a slice, or all of the slice when it is empty. */
    Bounds projects(Branch branch) {
        Box all = null;
        for (var entry : spots.entrySet()) {
            if (branches.get(entry.getKey()) == branch) {
                Spot spot = entry.getValue();
                Box here = spot.picture().with(spot.name());
                all = all == null ? here : all.with(here);
            }
        }
        return all == null ? bounds() : new Bounds(all.left(), all.top(), all.right(), all.bottom());
    }

    /**
     * A window of that size in a slice with as many of the wanted projects in it as can be, names and all.
     * Its sides lie along the projects, and of two as good it is the one nearest the lab, so what comes later has the room.
     */
    Bounds part(Branch branch, List<ResearchNode> wanted, double w, double h) {
        Bounds best = null;
        int most = 0;
        double nearest = 0;
        for (ResearchNode first : wanted) {
            for (ResearchNode second : wanted) {
                Box a = at(first).picture().with(at(first).name());
                Box b = at(second).picture().with(at(second).name());
                for (double x : new double[] {a.left(), a.right() - w}) {
                    for (double y : new double[] {b.top(), b.bottom() - h}) {
                        Bounds here = new Bounds(x, y, x + w, y + h);
                        int count = (int) wanted.stream().filter(node -> here.has(at(node))).count();
                        double away = Math.hypot(x + w / 2, y + h / 2);
                        if (count > most || count == most && away < nearest) {
                            best = here;
                            most = count;
                            nearest = away;
                        }
                    }
                }
            }
        }
        return best == null ? projects(branch) : around(branch, best, wanted);
    }

    /** The window moved so that it shows as much of the slice as it can, and not of those beside it, with the same projects still in it. */
    private Bounds around(Branch branch, Bounds window, List<ResearchNode> wanted) {
        Box in = null;
        for (ResearchNode node : wanted) {
            Box here = at(node).picture().with(at(node).name());
            if (window.has(at(node))) {
                in = in == null ? here : in.with(here);
            }
        }
        Bounds all = projects(branch);
        double w = window.right() - window.left();
        double h = window.bottom() - window.top();
        double x = Math.clamp((all.left() + all.right() - w) / 2, Math.min(in.left(), in.right() - w), in.left());
        double y = Math.clamp((all.top() + all.bottom() - h) / 2, Math.min(in.top(), in.bottom() - h), in.top());
        return new Bounds(x, y, x + w, y + h);
    }

    Bounds bounds() {
        Ring last = rings.get(rings.size() - 1);
        return new Bounds(-last.rx(), -last.ry(), last.rx(), last.ry());
    }

    /** The sides of a slice. Only for one with projects. */
    Span span(Branch branch) {
        return spans.get(branch);
    }

    /** The slices with projects, in the order of their buttons. */
    List<Branch> slices() {
        return spans.keySet().stream().sorted().toList();
    }

    /** The slices in the same corner of the map as this one, itself too, the one furthest up or down first. */
    List<Branch> corner(Branch branch) {
        Span here = span(branch);
        return spans.keySet().stream().filter(other -> span(other).left() == here.left() && span(other).up() == here.up())
                .sorted(Comparator.comparingDouble(other -> -Math.abs(Math.sin(span(other).middle())))).toList();
    }

    /** The sides the names of the ages stand on close up: on the left and on the right, the one nearest to level. */
    List<Double> named() {
        return named;
    }

    /** The slice at a place, or null when there are none. */
    @Nullable
    Branch branchAt(double x, double y) {
        double turn = turn(new Spot(x, y));
        for (var entry : spans.entrySet()) {
            if (turn >= entry.getValue().from() && turn <= entry.getValue().to()) {
                return entry.getKey();
            }
        }
        return null;
    }
}
