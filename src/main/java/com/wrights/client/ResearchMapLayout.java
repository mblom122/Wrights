package com.wrights.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.wrights.research.Ages;
import com.wrights.research.ResearchNode;
import com.wrights.research.ResearchNode.Branch;

/**
 * Where every project goes on the research map. The lab is at 0, 0 with one ring around it for each
 * age and a quarter for each branch. A project sits as near as it can in the direction of what it
 * needs, and the rings grow with what is in them, so a new project finds its own place.
 */
final class ResearchMapLayout {
    /** Height of a ring as a part of its width. */
    static final double FLAT = 0.62;
    /** Along a row, between two projects. A little more than the 84 they have to be apart, as a row bends. */
    private static final double GAP = 92;
    /** From the end of a quarter's row to its first project, so it keeps clear of the next quarter. */
    private static final double END = 52;
    /** Between two rows, measured along the wide way. */
    private static final double ROW = 138;
    /** From a row to the edge of its ring. */
    private static final double EDGE = ROW / 2;
    /** Around the outermost ring. */
    private static final double MARGIN = 40;
    private static final int STEPS = 256;

    /** What the map has to know of a project. */
    record Project(String id, Branch branch, int age, List<String> needs) {
        static Project of(ResearchNode node) {
            return new Project(node.id(), node.branch(), node.age(), node.needs().stream().map(ResearchNode::id).toList());
        }
    }

    record Spot(double x, double y) {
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
    }

    private final Map<String, Spot> spots = new HashMap<>();
    private final List<Ring> rings = new ArrayList<>();

    private ResearchMapLayout() {
    }

    static ResearchMapLayout build(Collection<ResearchNode> nodes) {
        return place(nodes.stream().map(Project::of).toList());
    }

    static ResearchMapLayout place(List<Project> projects) {
        ResearchMapLayout map = new ResearchMapLayout();
        // How far round its quarter each project is, 0 at the side to 1 at the top or bottom.
        Map<String, Double> turned = new HashMap<>();
        double inner = 0;
        for (int age = Ages.FIRST; age <= Ages.LAST; age++) {
            Map<Branch, List<Project>> here = new java.util.EnumMap<>(Branch.class);
            int most = 0;
            for (Branch branch : Branch.values()) {
                List<Project> list = new ArrayList<>();
                for (Project project : projects) {
                    if (project.branch() == branch && project.age() == age) {
                        list.add(project);
                    }
                }
                here.put(branch, list);
                most = Math.max(most, list.size());
            }
            double[] rows = rows(inner, most);
            for (Branch branch : Branch.values()) {
                map.fill(branch, here.get(branch), rows, turned);
            }
            inner = rows[rows.length - 1] + EDGE;
            map.rings.add(new Ring(inner, inner * FLAT));
        }
        return map;
    }

    /** How far out the rows of a ring are, so the fullest quarter has room: either further out or more of them, whichever keeps the ring small. */
    private static double[] rows(double inner, int most) {
        // The lab itself is in the middle of the first ring.
        double first = inner == 0 ? ROW : inner + EDGE;
        double[] best = null;
        for (int count = 1; count <= Math.max(1, most); count++) {
            double from = first;
            while (room(from, count) < most) {
                from += 2;
            }
            if (best == null || from + (count - 1) * ROW < best[best.length - 1]) {
                best = new double[count];
                for (int row = 0; row < count; row++) {
                    best[row] = from + row * ROW;
                }
            }
        }
        return best;
    }

    private static int room(double from, int rows) {
        int room = 0;
        for (int row = 0; row < rows; row++) {
            room += room(from + row * ROW);
        }
        return room;
    }

    /** Projects one quarter of a row takes. */
    private static int room(double radius) {
        return (int) Math.floor((arc(radius) - 2 * END) / GAP + 1e-6) + 1;
    }

    /** Length of a quarter of the ellipse with that half width. */
    private static double arc(double radius) {
        return ARC[STEPS] * radius;
    }

    private void fill(Branch branch, List<Project> projects, double[] rows, Map<String, Double> turned) {
        List<Project> order = new ArrayList<>(projects);
        for (int i = 0; i < projects.size(); i++) {
            turned.put(projects.get(i).id(), (i + 0.5) / projects.size());
        }
        // Twice, as what a project needs may be in this ring too, and stand after it in the list.
        for (int pass = 0; pass < 2; pass++) {
            for (Project project : projects) {
                double sum = 0;
                int count = 0;
                for (String need : project.needs()) {
                    if (turned.containsKey(need)) {
                        sum += turned.get(need);
                        count++;
                    }
                }
                if (count > 0) {
                    turned.put(project.id(), sum / count);
                }
            }
        }
        // Sorting keeps the order of equals, so the same projects always give the same map.
        order.sort(Comparator.comparingDouble(project -> turned.get(project.id())));

        // Deal them out over the rows, so neighbours stay near each other whatever row they get.
        List<List<Project>> dealt = new ArrayList<>();
        for (int row = 0; row < rows.length; row++) {
            dealt.add(new ArrayList<>());
        }
        int row = 0;
        for (Project project : order) {
            while (dealt.get(row).size() >= room(rows[row])) {
                row = (row + 1) % rows.length;
            }
            dealt.get(row).add(project);
            row = (row + 1) % rows.length;
        }
        for (int i = 0; i < rows.length; i++) {
            line(branch, dealt.get(i), rows[i], turned);
        }
    }

    /** Puts projects along one row: each where it wants to be, then pushed apart. */
    private void line(Branch branch, List<Project> projects, double radius, Map<String, Double> turned) {
        double length = arc(radius);
        double[] at = new double[projects.size()];
        for (int i = 0; i < at.length; i++) {
            at[i] = turned.get(projects.get(i).id()) * length;
        }
        for (int round = 0; round < 200; round++) {
            for (int i = 1; i < at.length; i++) {
                double push = (GAP - (at[i] - at[i - 1])) / 2;
                if (push > 0) {
                    at[i] += push;
                    at[i - 1] -= push;
                }
            }
        }
        for (int i = 0; i < at.length; i++) {
            at[i] = Math.max(at[i], i == 0 ? END : at[i - 1] + GAP);
        }
        for (int i = at.length - 1; i >= 0; i--) {
            at[i] = Math.min(at[i], i == at.length - 1 ? length - END : at[i + 1] - GAP);
        }
        boolean left = branch == Branch.CONTROLLER || branch == Branch.PORTS;
        boolean up = branch == Branch.CONTROLLER || branch == Branch.WRIGHTS;
        for (int i = 0; i < at.length; i++) {
            double angle = angle(at[i] / radius);
            double x = Math.cos(angle) * radius;
            double y = Math.sin(angle) * radius * FLAT;
            spots.put(projects.get(i).id(), new Spot(left ? -x : x, up ? -y : y));
            turned.put(projects.get(i).id(), at[i] / length);
        }
    }

    /** Length along a quarter ellipse of half width 1, from the side up to each of {@link #STEPS} equal angles. */
    private static final double[] ARC = new double[STEPS + 1];

    static {
        for (int i = 1; i <= STEPS; i++) {
            double a = Math.PI / 2 * (i - 1) / STEPS;
            double b = Math.PI / 2 * i / STEPS;
            ARC[i] = ARC[i - 1] + Math.hypot(Math.cos(b) - Math.cos(a), (Math.sin(b) - Math.sin(a)) * FLAT);
        }
    }

    private static double angle(double length) {
        for (int i = 1; i <= STEPS; i++) {
            if (ARC[i] >= length) {
                return Math.PI / 2 * (i - 1 + (length - ARC[i - 1]) / (ARC[i] - ARC[i - 1])) / STEPS;
            }
        }
        return Math.PI / 2;
    }

    Spot at(ResearchNode node) {
        return at(node.id());
    }

    Spot at(String id) {
        return spots.get(id);
    }

    Ring ring(int age) {
        return rings.get(Ages.clamp(age) - 1);
    }

    Bounds bounds() {
        Ring last = rings.get(rings.size() - 1);
        return new Bounds(-last.rx() - MARGIN, -last.ry() - MARGIN, last.rx() + MARGIN, last.ry() + MARGIN);
    }
}
