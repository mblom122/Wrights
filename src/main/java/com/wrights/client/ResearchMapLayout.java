package com.wrights.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * Where every project goes on the research map. The lab is at 0, 0 with one ring around it for each
 * age and a slice for each category that has projects: a quarter, or a part of one it shares. In its slice a project belongs to a lane, a direction
 * out from the lab, and each age is one step further out. What builds on a project follows it in its
 * lane, and the lanes are put in the order where lines cross least. The rings grow until every
 * platform and name has room, so a new project finds its own place.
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
    /** Between a project and the sides of its slice. The names of the ages stand along them. */
    private static final double CLEAR = 3;
    private static final double AGE_NAME = 15;
    private static final double AGE_COLUMN = 68;
    /** Half the width of an age's name when the whole map is shown, and the room beside it, in pixels. */
    static final double AGE_HALF = 16;
    static final double AGE_ASIDE = 5;
    /** The height of the map in a normal window, without the little space around it. */
    private static final double WHOLE_H = 184;
    /** The least from one ring's projects to the next. */
    private static final double STEP = 80;
    /** From the last projects to the edge of the map. */
    private static final double EDGE = 58;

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

    /** From what is needed to what needs it. Both are in the same slice. */
    record Line(String from, String to) {
    }

    private final Map<String, Spot> spots = new HashMap<>();
    private final Map<String, Integer> lanes = new HashMap<>();
    private final List<Ring> rings = new ArrayList<>();
    /** How far out the projects of each age are. */
    private final double[] rows = new double[Ages.LAST + 1];
    private final List<Line> lines = new ArrayList<>();
    private final Map<String, Branch> branches = new HashMap<>();
    private final Map<Branch, Span> spans = new EnumMap<>(Branch.class);

    /** What a slice has of its quarter, in turns from the level side to the upright one, 0 to a quarter of a circle. */
    record Span(double from, double to) {
        static final Span QUARTER = new Span(0, Math.PI / 2);
    }

    /** From the middle to the first projects beside the names of the ages. */
    private final double column;

    private ResearchMapLayout(double column) {
        this.column = column;
    }

    double column() {
        return column;
    }

    static ResearchMapLayout build(Collection<ResearchNode> nodes) {
        return place(nodes.stream().map(Project::of).toList());
    }

    /** The more projects, the smaller the whole map is shown. So the names of the ages get a wider column, and stay as easy to read. */
    static ResearchMapLayout place(List<Project> projects) {
        double column = AGE_COLUMN;
        ResearchMapLayout map = place(projects, column);
        for (int tries = 0; tries < 8; tries++) {
            double needed = (AGE_HALF + AGE_ASIDE) * 2 * map.bounds().bottom() / WHOLE_H;
            if (map.column >= needed) {
                break;
            }
            column += needed - map.column + 0.5;
            map = place(projects, column);
        }
        return map;
    }

    private static ResearchMapLayout place(List<Project> projects, double column) {
        ResearchMapLayout map = new ResearchMapLayout(NAME_W / 2 + CLEAR + column);
        Map<Branch, Slice> slices = new EnumMap<>(Branch.class);
        map.share(projects);
        for (Branch branch : map.spans.keySet()) {
            Slice slice = new Slice(branch, map.spans.get(branch), map.column, projects.stream().filter(project -> project.branch() == branch).toList());
            slices.put(branch, slice);
            for (Line line : slice.lines()) {
                map.lines.add(line);
            }
            for (int lane = 0; lane < slice.lanes.size(); lane++) {
                for (Project project : slice.lanes.get(lane)) {
                    map.lanes.put(project.id(), lane);
                    map.branches.put(project.id(), branch);
                }
            }
        }
        double row = 40;
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            row += STEP;
            while (!map.fits(slices.values(), age, row)) {
                row += 2;
            }
            map.rows[age] = row;
            for (Slice slice : slices.values()) {
                slice.at(age, row).forEach(map.spots::put);
            }
        }
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            double edge = age == Ages.LAST ? map.rows[age] + EDGE : (map.rows[age] + map.rows[age + 1]) / 2;
            map.rings.add(new Ring(edge, edge * FLAT));
        }
        return map;
    }

    /** Gives every slice with projects its quarter. Those that share one get more of it the more room their fullest ring needs. */
    private void share(List<Project> projects) {
        for (int corner = 0; corner < 4; corner++) {
            boolean left = corner % 2 == 0;
            boolean up = corner < 2;
            Map<Branch, Double> needs = new EnumMap<>(Branch.class);
            double all = 0;
            for (Branch branch : Branch.values()) {
                double need = branch.left() == left && branch.up() == up ? need(projects, branch) : 0;
                if (need > 0) {
                    needs.put(branch, need);
                    all += need;
                }
            }
            double to = Math.PI / 2;
            int rest = needs.size();
            for (var need : needs.entrySet()) {
                double from = --rest == 0 ? 0 : to - Math.PI / 2 * need.getValue() / all;
                spans.put(need.getKey(), new Span(from, to));
                to = from;
            }
        }
    }

    /** The room a slice needs: its most projects in one ring, where one near the lab takes more than one far out. */
    private static double need(List<Project> projects, Branch branch) {
        double most = 0;
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            int of = age;
            long here = projects.stream().filter(project -> project.branch() == branch && project.age() == of).count();
            most = Math.max(most, here == 0 ? 0 : (here + 0.5) / (age + 1));
        }
        return most;
    }

    private boolean fits(Collection<Slice> slices, int age, double row) {
        for (Slice slice : slices) {
            if (!slice.wideEnough(row)) {
                return false;
            }
            Map<String, Spot> here = slice.at(age, row);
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
        }
        return true;
    }

    /** The projects of a category, in lanes. */
    private static final class Slice {
        private final Branch branch;
        private final Span span;
        private final double column;
        private final List<Project> projects;
        private List<List<Project>> lanes = new ArrayList<>();
        /** Where each lane is in the slice, 0 at its level side to 1 at the upright one. */
        private double[] turns;

        private Slice(Branch branch, Span span, double column, List<Project> projects) {
            this.branch = branch;
            this.span = span;
            this.column = column;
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
            turns = turns();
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

        /** In a lane where nothing more comes, or else a new one. What needs other projects only goes after one that builds on the same. */
        private void start(Project project) {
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

        /** Moves one lane at a time to where the lines are clearest, until no move helps. */
        private void untangle() {
            List<Line> lines = lines();
            int best = tangle(lanes, lines);
            boolean better = best > 0;
            while (better) {
                better = false;
                List<List<Project>> found = lanes;
                for (int from = 0; from < lanes.size(); from++) {
                    for (int to = 0; to < lanes.size(); to++) {
                        List<List<Project>> moved = new ArrayList<>(lanes);
                        moved.add(to, moved.remove(from));
                        int tangle = tangle(moved, lines);
                        if (tangle < best) {
                            best = tangle;
                            found = moved;
                            better = true;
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
            for (int i = 0; i < lines.size(); i++) {
                int[] a = at.get(lines.get(i).from());
                int[] b = at.get(lines.get(i).to());
                tangle += 20 * Math.abs(a[0] - b[0]);
                if (a[1] == b[1]) {
                    for (int lane = Math.min(a[0], b[0]) + 1; lane < Math.max(a[0], b[0]); lane++) {
                        tangle += taken.contains(lane * 100L + a[1]) ? 5000 : 0;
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

        /** Packs the fullest ring as near the lab as it goes, and puts the lanes there. */
        private double[] turns() {
            int count = lanes.size();
            double[] turns = new double[count];
            for (int lane = 0; lane < count; lane++) {
                turns[lane] = count == 1 ? 0.5 : count == 2 ? 0.2 + 0.6 * lane : (double) lane / (count - 1);
            }
            List<Integer> fullest = List.of();
            for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
                List<Integer> here = new ArrayList<>();
                for (int lane = 0; lane < count; lane++) {
                    int of = age;
                    if (lanes.get(lane).stream().anyMatch(project -> project.age() == of)) {
                        here.add(lane);
                    }
                }
                fullest = here.size() > fullest.size() ? here : fullest;
            }
            if (fullest.size() < 4 || fullest.size() < count) {
                return turns;
            }
            for (double row = 80;; row += 4) {
                if (!wideEnough(row)) {
                    continue;
                }
                double[] angles = pack(row, count);
                if (angles != null) {
                    for (int lane = 0; lane < count; lane++) {
                        turns[lane] = (angles[lane] - angles[0]) / (angles[count - 1] - angles[0]);
                    }
                    return turns;
                }
            }
        }

        private double[] pack(double row, int count) {
            double[] angles = new double[count];
            List<Spot> spots = new ArrayList<>();
            double angle = low(row);
            for (int lane = 0; lane < count; lane++) {
                Spot spot = spot(row, angle);
                while (spots.stream().anyMatch(spot::meets)) {
                    angle += 0.004;
                    spot = spot(row, angle);
                }
                if (angle > high(row)) {
                    return null;
                }
                angles[lane] = angle;
                spots.add(spot);
            }
            return angles;
        }

        private Spot spot(double row, double angle) {
            double x = Math.cos(angle) * row;
            double y = Math.sin(angle) * row * FLAT;
            return new Spot(branch.left() ? -x : x, branch.up() ? -y : y);
        }

        /** How far from the lab's column and row a project keeps, so all of it is in the slice. */
        private double besideColumn() {
            return branch.up() ? NAME_W / 2 + CLEAR : column;
        }

        private double besideRow() {
            return AGE_NAME + CLEAR + (branch.up() ? NAME_BOTTOM : OVER);
        }

        private boolean wideEnough(double row) {
            return row > besideColumn() && row * FLAT > besideRow() && low(row) <= high(row);
        }

        private double low(double row) {
            double low = Math.asin(besideRow() / (row * FLAT));
            if (span.from() > 0) {
                low = Math.max(low, span.from());
                while (low < span.to() && !beside(spot(row, low), span.from(), 1)) {
                    low += 0.004;
                }
            }
            return low;
        }

        private double high(double row) {
            double high = Math.acos(besideColumn() / row);
            if (span.to() < Math.PI / 2) {
                high = Math.min(high, span.to());
                while (high > span.from() && !beside(spot(row, high), span.to(), -1)) {
                    high -= 0.004;
                }
            }
            return high;
        }

        /** Whether all of a project is on that side of the line between two slices, 1 for the upright side. */
        private static boolean beside(Spot spot, double line, int side) {
            double alongX = Math.cos(line);
            double alongY = Math.sin(line) * FLAT;
            double length = Math.hypot(alongX, alongY);
            for (Box box : List.of(spot.picture(), spot.name())) {
                // The box as it lies in the lower right quarter.
                double nearX = Math.min(Math.abs(box.left()), Math.abs(box.right()));
                double farX = Math.max(Math.abs(box.left()), Math.abs(box.right()));
                double nearY = Math.min(Math.abs(box.top()), Math.abs(box.bottom()));
                double farY = Math.max(Math.abs(box.top()), Math.abs(box.bottom()));
                double x = side > 0 ? farX : nearX;
                double y = side > 0 ? nearY : farY;
                if (side * (alongX * y - alongY * x) / length < CLEAR) {
                    return false;
                }
            }
            return true;
        }

        private Map<String, Spot> at(int age, double row) {
            Map<String, Spot> spots = new HashMap<>();
            for (int lane = 0; lane < lanes.size(); lane++) {
                for (Project project : lanes.get(lane)) {
                    if (project.age() == age) {
                        spots.put(project.id(), spot(row, low(row) + (high(row) - low(row)) * turns[lane]));
                    }
                }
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
        return all == null ? slice(branch) : new Bounds(all.left(), all.top(), all.right(), all.bottom());
    }

    /**
     * A window of that size in a slice with as many of the wanted projects in it as can be, names and all.
     * Its sides towards the lab lie along the first of them, so what comes later has the room.
     */
    Bounds part(Branch branch, List<ResearchNode> wanted, double w, double h) {
        Bounds best = null;
        int most = 0;
        double nearest = 0;
        for (ResearchNode first : wanted) {
            for (ResearchNode second : wanted) {
                Box a = at(first).picture().with(at(first).name());
                Box b = at(second).picture().with(at(second).name());
                double x = branch.left() ? a.right() - w : a.left();
                double y = branch.up() ? b.bottom() - h : b.top();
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
        return best == null ? projects(branch) : best;
    }

    Bounds bounds() {
        Ring last = rings.get(rings.size() - 1);
        return new Bounds(-last.rx(), -last.ry(), last.rx(), last.ry());
    }

    /** What a slice has of its quarter. Only for one with projects. */
    Span span(Branch branch) {
        return spans.get(branch);
    }

    /** The slice at a place, or null when nothing is there. */
    @Nullable
    Branch branchAt(double x, double y) {
        double turn = Math.atan2(Math.abs(y) / FLAT, Math.abs(x));
        for (var entry : spans.entrySet()) {
            Branch branch = entry.getKey();
            Span span = entry.getValue();
            if (branch.left() == x < 0 && branch.up() == y < 0 && turn >= span.from() && turn <= span.to()) {
                return branch;
            }
        }
        return null;
    }

    /** The quarter of the map a slice is in. */
    Bounds slice(Branch branch) {
        Bounds all = bounds();
        return new Bounds(branch.left() ? all.left() : 0, branch.up() ? all.top() : 0, branch.left() ? 0 : all.right(), branch.up() ? 0 : all.bottom());
    }
}
