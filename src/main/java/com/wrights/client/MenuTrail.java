package com.wrights.client;

import java.util.ArrayDeque;
import java.util.Deque;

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

    /** False on the front page. */
    boolean back() {
        if (behind.isEmpty()) {
            return false;
        }
        now = behind.pop();
        return true;
    }
}
