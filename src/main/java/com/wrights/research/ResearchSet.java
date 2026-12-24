package com.wrights.research;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Some of the research projects, such as those a player has finished. It never changes; {@link #with} and
 * {@link #without} give a new one. There is no limit to how many projects there can be. The numbers are only
 * places in {@link ResearchNode} while the game runs: worlds and other computers are told the names.
 */
public final class ResearchSet {
    public static final ResearchSet EMPTY = new ResearchSet(new BitSet());
    /** Projects per number where they travel as shorts. */
    private static final int PART = 15;

    private final BitSet bits;

    private ResearchSet(BitSet bits) {
        this.bits = bits;
    }

    public static ResearchSet of(ResearchNode... nodes) {
        BitSet bits = new BitSet();
        for (ResearchNode node : nodes) {
            bits.set(node.ordinal());
        }
        return new ResearchSet(bits);
    }

    /** Every project there is. */
    public static ResearchSet all() {
        return of(ResearchNode.values());
    }

    /** The projects with those names. One this version does not know is left out. */
    public static ResearchSet ofIds(Collection<String> ids) {
        BitSet bits = new BitSet();
        for (String id : ids) {
            ResearchNode node = ResearchNode.byId(id);
            if (node != null) {
                bits.set(node.ordinal());
            }
        }
        return new ResearchSet(bits);
    }

    /** Their names, in tree order. */
    public List<String> ids() {
        List<String> ids = new ArrayList<>();
        bits.stream().mapToObj(ResearchNode::at).filter(java.util.Objects::nonNull).forEach(node -> ids.add(node.id()));
        return ids;
    }

    public boolean has(ResearchNode node) {
        return node != null && has(node.ordinal());
    }

    public ResearchSet with(ResearchNode node) {
        return with(node.ordinal());
    }

    public ResearchSet without(ResearchNode node) {
        return without(node.ordinal());
    }

    boolean has(int index) {
        return bits.get(index);
    }

    ResearchSet with(int index) {
        BitSet more = (BitSet) bits.clone();
        more.set(index);
        return new ResearchSet(more);
    }

    ResearchSet without(int index) {
        BitSet less = (BitSet) bits.clone();
        less.clear(index);
        return new ResearchSet(less);
    }

    public int size() {
        return bits.cardinality();
    }

    public boolean isEmpty() {
        return bits.isEmpty();
    }

    /** Whether it has a project that {@code other} has not. */
    public boolean addsTo(ResearchSet other) {
        BitSet more = (BitSet) bits.clone();
        more.andNot(other.bits);
        return !more.isEmpty();
    }

    /** How many numbers that many projects travel in. */
    public static int parts(int projects) {
        return (projects + PART - 1) / PART;
    }

    /** One of those numbers. It fits in a short. */
    public int part(int index) {
        int part = 0;
        for (int i = 0; i < PART; i++) {
            part |= bits.get(index * PART + i) ? 1 << i : 0;
        }
        return part;
    }

    /** The set those numbers were made from. */
    public static ResearchSet ofParts(int count, IntUnaryOperator part) {
        BitSet bits = new BitSet();
        for (int index = 0; index < count; index++) {
            int value = part.applyAsInt(index);
            for (int i = 0; i < PART; i++) {
                if ((value & 1 << i) != 0) {
                    bits.set(index * PART + i);
                }
            }
        }
        return new ResearchSet(bits);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ResearchSet set && set.bits.equals(bits);
    }

    @Override
    public int hashCode() {
        return bits.hashCode();
    }

    @Override
    public String toString() {
        return bits.toString();
    }
}
