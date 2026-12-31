package com.wrights.client;

/** A seekable workshop clock. Each operation can run by itself, or wait for the player. */
final class GuideRun {
    static final int DURATION = 120;
    static final int END = DURATION * 3;
    enum Input {
        BEAM("beam", 240), SILK("silk", 240), COAL("coal", 121), CABLE("cable", 208), FILTER("filter", 120),
        POWER("power", 120), STORAGE("storage", 240);

        final String key;
        final int requiredAt;
        Input(String key, int requiredAt) {
            this.key = key;
            this.requiredAt = requiredAt;
        }
    }

    private final Input input;
    private boolean connected = true;

    GuideRun(String id) {
        input = switch (id) {
            case "sides" -> Input.COAL;
            case "undo" -> null;
            case "voiddig", "item_creative_controller" -> null;
            case "beam" -> Input.BEAM;
            case "silk" -> Input.SILK;
            case "smelt" -> Input.COAL;
            case "energy", "solar" -> Input.CABLE;
            case "chests" -> Input.FILTER;
            case "tunnel", "order", "harvest", "mining", "modules", "request" -> Input.STORAGE;
            case "survey", "crystal", "hangar", "carry" -> Input.POWER;
            default -> switch (GuideScene.motionFor(id)) {
                case QUARRY, DIG, FLOW, ROUTE, GROW, LOCK, NETWORK -> Input.STORAGE;
                case RELAY -> Input.BEAM;
                case GRID -> Input.CABLE;
                default -> null;
            };
        };
    }

    Input input() { return input; }
    boolean connected() { return connected; }
    boolean blocked() { return !connected && time >= input.requiredAt; }

    void changeInput() {
        if (input == null) return;
        boolean resume = blocked();
        connected = !connected;
        if (resume) {
            running = true;
            waiting = false;
        }
        // Rebuild from just before this input was used, so a removed item is never also in the output.
        if (blocked()) {
            time = input.requiredAt;
            running = true;
            waiting = false;
        }
    }

    private int time;
    private boolean running = true;
    private boolean practice;
    private boolean waiting;

    int time() { return time; }
    int step() { return Math.min(2, time / DURATION); }
    int local() { return time - step() * DURATION; }
    boolean practice() { return practice; }
    boolean waiting() { return waiting; }
    boolean playing() { return running; }

    void tick() {
        if (!running || blocked()) return;
        time++;
        if (time == END) {
            running = false;
        } else if (practice && local() == 0) {
            running = false;
            waiting = true;
        }
    }

    void waitForClick() {
        running = false;
        waiting = true;
    }

    void mode() {
        connected = true;
        practice = !practice;
        time = 0;
        running = !practice;
        waiting = practice;
    }

    void toggle() {
        if (blocked()) {
            changeInput();
        } else if (time == END) {
            time = 0;
            waiting = practice;
            running = !practice;
        } else {
            waiting = false;
            running = !running;
        }
    }

    void seek(int step) {
        time = Math.clamp(step, 0, 2) * DURATION;
        if (blocked()) time = input.requiredAt;
        if (practice) {
            running = false;
            waiting = true;
        }
    }

    void scrub(int tick) {
        time = Math.clamp(tick, 0, connected ? END : input.requiredAt);
        running = false;
        waiting = false;
    }

    boolean select(int target) {
        if (!practice) {
            seek(target);
        } else if (target == step() && time < END) {
            waiting = false;
            running = true;
        } else {
            return false;
        }
        return true;
    }

    /** A batch has six items. Only count an item at a destination after the flight lands. */
    int delivered(int stage) {
        int elapsed = time - stage * DURATION;
        return Math.clamp((elapsed + 4) / 20, 0, 6);
    }

    int picked(int stage) {
        return Math.clamp((time - stage * DURATION + 19) / 20, 0, 6);
    }

    int stock(int slot) {
        return switch (slot) {
            case 0 -> delivered(1);
            case 1 -> 12 - picked(1) - picked(2);
            default -> delivered(2);
        };
    }

    // Compressed demonstration times. The ore must arrive before fuel, then heat before pickup.
    boolean oreLoaded() { return time >= 90 && time < 225; }
    boolean lit() { return time >= 155 && time < 260; }
    boolean ingotReady() { return time >= 225 && time < 265; }
    int heat() { return Math.clamp((time - 155) * 100 / 70, 0, 100); }
    int charge() { return Math.clamp((time - 215) * 100 / 135, 0, 100); }
    // A request holds 16 torches. The player takes four at the beginning of step three.
    int torches() {
        if (time < 120) return 0;
        if (time < 240) return Math.min(16, (time - 120) / 26 * 4);
        return time < 326 ? 12 : 16;
    }

    int iron() {
        if (time < 180) return 6;
        return 2 + Math.clamp((time - 240 + 6) / 30, 0, 4);
    }

    // Each point in the shell is one block. Build bottom to top, keeping the center empty.
    record Cell(int x, int y, int z) {}
    static final java.util.List<Cell> DOME = dome();

    private static java.util.List<Cell> dome() {
        var cells = new java.util.ArrayList<Cell>();
        for (int y = 0; y <= 3; y++) {
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    int distance = x * x + y * y + z * z;
                    if (distance >= 7 && distance <= 12) cells.add(new Cell(x, y, z));
                }
            }
        }
        return java.util.List.copyOf(cells);
    }

    int domeBlocks() {
        return Math.clamp((time - 240) * DOME.size() / 112, 0, DOME.size());
    }

    int stacks(int tier) {
        return Math.clamp(time - 240, 0, 112) * com.wrights.logistics.StackUpgrades.stacks(tier) / 112;
    }

    int blocks() { return Math.clamp((time - 240) / 9, 0, 12); }
}
