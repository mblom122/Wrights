package com.wrights.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/** The pages behind the one shown. The front page is always the first. */
final class MenuTrail<P> {
    private final P front;
    private final Deque<P> behind = new ArrayDeque<>();
    private P now;

    MenuTrail(P front, P now) {
        this.front = front;
        this.now = now;
        if (now != front) {
            behind.push(front);
        }
    }

    P now() {
        return now;
    }

    P front() {
        return front;
    }

    boolean atFront() {
        return now == front;
    }

    void open(P page) {
        behind.push(now);
        now = page;
    }

    /** Shows another page in place of this one, for tabs. */
    void swap(P page) {
        now = page;
    }

    /** Goes to the front page, with nothing behind it. */
    void home() {
        behind.clear();
        now = front;
    }

    /** Ends the way before the first page that is gone, so that the page before it is shown. The front page always stays. */
    void cut(Predicate<P> gone) {
        List<P> way = new ArrayList<>(behind);
        way.add(0, now);
        behind.clear();
        now = front;
        for (int i = way.size() - 2; i >= 0 && !gone.test(way.get(i)); i--) {
            open(way.get(i));
        }
    }

    /** Every page from the one after the front page to the one that shows. */
    List<P> way() {
        List<P> way = new ArrayList<>(behind);
        java.util.Collections.reverse(way);
        way.add(now);
        way.remove(0);
        return way;
    }

    /** False on the front page. */
    boolean back() {
        if (behind.isEmpty()) {
            return false;
        }
        now = behind.pop();
        return true;
    }
}
