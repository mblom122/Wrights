package com.wrights.client;

import java.util.HashMap;
import java.util.Map;
import org.lwjgl.glfw.GLFW;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.Scene;

/** A local demonstration. Never opens a real container, sends a job or changes a lesson. */
final class GuidePage implements MenuPage {
    private static final int DURATION = GuideRun.DURATION;
    private final GuideRun run;
    private final GuideOrbit orbit = new GuideOrbit();
    private final GuideScene scene;
    private final Map<String, ItemStack> models = new HashMap<>();
    private int hint;
    private int focusTicks;
    private GuideFocus focus() { return GuideSteps.at(scene.id(), run.time()); }

    private void advance() {
        var here = focus();
        // Give short instructions the same reading time as longer ones.
        int ticks = here == null ? DURATION : here.end() - here.start();
        boolean preview = run.step() == 1 && here == null &&
                (scene.id().equals("build") || scene.motion() == GuideScene.Motion.FORM
                        || scene.id().equals("shape") || scene.id().equals("dome"));
        int hold = preview ? 6 : Math.ceilDiv(70, ticks);
        if (++focusTicks % hold != 0) return;
        run.tick();
        if (here != null && run.practice() && run.time() == here.end() && run.local() != 0)
            run.waitForClick();
    }
    private int speed = 1;
    private boolean halfTick;

    GuidePage(GuideScene scene) {
        this.scene = scene;
        run = new GuideRun(scene.id());
    }

    private ItemStack model(String id) {
        return models.computeIfAbsent(id, GuideScene::model);
    }

    private Component caption(String part) {
        return Component.translatable("guide.wrights." + scene.id() + "." + part);
    }

    @Override public Component title() { return caption("title"); }
    @Override public Component corner() { return Component.translatable("guide.wrights.step", step() + 1, 3); }

    int step() { return run.step(); }

    @Override public void tick() {
        halfTick = !halfTick;
        if (speed != 0 || halfTick) advance();
        if (speed == 2) advance();
        if (hint > 0) hint--;
    }

    void seek(int target) { run.seek(target); }

    @Override
    public boolean wheel(double x, double y, double turned) {
        return focus() == null && orbit.scroll(x, y, turned);
    }

    private void select(int slot) {
        hint = run.select(stepAt(slot)) ? 0 : 32;
    }

    @Override
    public void released(double x, double y) {
        GuideFocus cue = focus();
        if (cue != null) {
            if (!GuideOrbit.VIEW.has(x, y)) return;
            if (!cue.hit(x, y)) {
                hint = 32;
                return;
            }
            hint = 0;
            if (run.waiting() || !run.playing()) run.toggle();
            else if (!run.practice()) {
                run.scrub(cue.end());
                if (run.time() < GuideRun.END && !run.blocked()) run.toggle();
            }
            return;
        }
        int slot = orbit.release(x, y);
        if (slot >= 0 && run.practice() && run.waiting() && GuideSteps.guided(scene.id())) {
            run.toggle();
            return;
        }
        if (slot >= 0) select(slot);
    }

    @Override
    public boolean key(int key, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> run.toggle();
            case GLFW.GLFW_KEY_S -> speed = (speed + 1) % 3;
            case GLFW.GLFW_KEY_R -> orbit.reset();
            case GLFW.GLFW_KEY_LEFT -> seek(step() - 1);
            case GLFW.GLFW_KEY_RIGHT -> seek(step() + 1);
            default -> { return false; }
        }
        return true;
    }

    @Override
    public Action action() {
        if (run.blocked()) return new Action(ui("restore." + run.input().key), null, run::changeInput);
        Component text = run.waiting() ? caption("label" + step())
                : ui(run.time() == GuideRun.END ? "replay" : run.playing() ? "pause" : "play");
        return new Action(text, null, run::toggle);
    }

    private static Component ui(String name) {
        return Component.translatable("guide.wrights." + name);
    }

    private Component stationName(int slot) {
        if (GuideSteps.guided(scene.id())) {
            var label = caption("label" + stepAt(slot));
            if (slot == 2 && scene.motion() == GuideScene.Motion.STACK)
                return label.copy().append(" × " + 64 * run.stacks(scene.tier()));
            if (slot == 2 && scene.motion() == GuideScene.Motion.GRID)
                return label.copy().append(" " + run.charge() + "%");
            if (slot == 2 && (scene.motion() == GuideScene.Motion.FORM || GuideForms.stairs(scene.id())))
                return label.copy().append(" " + GuideForms.changed(scene,run.time()) + "/" + GuideForms.cells(scene).size());
            if (slot == 2 && scene.id().equals("build"))
                return label.copy().append(" " + Math.clamp((run.time()-240)/7, 0, 15) + "/15");
            if (scene.id().equals("chests")) return label.copy().append(" × " + run.stock(slot));
            return label;
        }
        String key = switch (slot) {
            case 0 -> scene.first();
            case 1 -> scene.middle();
            default -> scene.last();
        };
        if (scene.id().equals("priority") && slot > 0)
            return model(key).getHoverName().copy().append(slot == 1 ? "  +1" : "  +5");
        if (slot == 2 && (scene.motion() == GuideScene.Motion.FLOW || scene.motion() == GuideScene.Motion.ROUTE)
                && !scene.id().equals("sides") && !scene.id().equals("movechest"))
            return model(key).getHoverName().copy().append("  +" + run.delivered(2));
        if (slot == 2 && scene.motion() == GuideScene.Motion.STACK)
            return model(key).getHoverName().copy().append(" × " + 64 * run.stacks(scene.tier()));
        if (slot == 2 && scene.motion() == GuideScene.Motion.GRID)
            return model(key).getHoverName().copy().append(" " + run.charge() + "%");
        if (slot == 2 && (scene.motion() == GuideScene.Motion.BUILD || scene.motion() == GuideScene.Motion.FORM
                || scene.motion() == GuideScene.Motion.SWAP || scene.motion() == GuideScene.Motion.DIG)) {
            int size = GuideForms.cells(scene).size();
            int count = GuideForms.changed(scene, run.time());
            if (scene.id().equals("undo")) count = size - count;
            return model(key).getHoverName().copy().append(" " + count + "/" + size);
        }
        if (slot == 2 && scene.id().equals("survey")) return Component.translatable("menu.wrights.ore_map_title");
        if (slot == 1 && scene.id().equals("tunnel"))
            return model(key).getHoverName().copy().append("  " + run.blocks() + "/12");
        if (scene.id().equals("chests")) {
            return model(switch (slot) {
                case 0 -> "minecraft:wheat";
                case 2 -> "minecraft:carrot";
                default -> key;
            }).getHoverName().copy().append("  × " + run.stock(slot));
        }
        if (scene.id().equals("smelt") && slot == 2 && run.time() >= 341)
            return model(scene.cargo()).getHoverName().copy().append("  × 1");
        if (slot == 2 && scene.id().equals("request"))
            return model(scene.cargo()).getHoverName().copy().append("  × " + run.torches());
        if (slot == 2 && scene.id().equals("order"))
            return model(scene.cargo()).getHoverName().copy().append("  " + run.iron() + "/6");
        if (slot == 2 && scene.id().equals("dome"))
            return model(key).getHoverName().copy().append("  " + run.domeBlocks() + "/" + GuideRun.DOME.size());
        if (scene.id().equals("smelt") && slot == 1) {
            if (run.ingotReady()) return model(scene.cargo()).getHoverName();
            if (run.lit() && run.oreLoaded()) return Component.literal(run.heat() + "% ").append(model(key).getHoverName());
            if (run.oreLoaded()) return model("minecraft:raw_iron").getHoverName();
        }
        if (slot == 2 && (scene.id().equals("energy") || scene.id().equals("solar")))
            return Component.literal(run.charge() + "% ").append(model(key).getHoverName());
        return model(key).getHoverName();
    }

    @Override
    public void parts(MenuParts parts) {
        int current = step();
        GuideFocus cue = focus();
        parts.text(new Area(158, 18, 185, 10), ui(run.blocked() ? "blocked." + run.input().key : hint > 0 ? "hint" : cue != null ? "target" : run.waiting() ? "pick" : "rotate"), 0.87F,
                hint > 0 || run.waiting() || run.blocked() ? 0xFFFFD071 : HoloStyle.LIGHT_CYAN);
        parts.panel(new Area(24, 38, 301, 117), HoloStyle.INNER_EDGE);
        parts.clip(GuideOrbit.VIEW);
        parts.add("scene", GuideOrbit.VIEW, (d, a, hover) -> {
            Draw.flush(d.graphics);
            if (cue != null) cue.draw(d, run.time(), this::model);
            else Scene.draw(d.graphics, a.x(), a.y(), a.w(), a.h(), Scene.Light.FLAT, (pose, buffers) -> new GuideWorkshop(scene, orbit, run, pose, buffers, models).render(stepAt(current)));
        }).drag((x,y,start) -> { if (cue == null) orbit.drag(x,y,start); });
        parts.clip(null);
        for (int i = 0; i < 3; i++) {
            int slot = i;
            int target = stepAt(i);
            int top = 38 + i * 30;
            parts.add("model/" + i, new Area(332, top, 124, 27), (d, a, hover) -> {
                d.button(a.x(), top, a.w(), a.h(), target == current, hover);
                d.text(stationName(slot), 338, top + 5, 112, 0.9F, HoloStyle.TEXT);
                d.text(Component.literal((target + 1) + "  ").append(GuideSteps.guided(scene.id()) ? ui(GuideSteps.at(scene.id(), target*DURATION) == null ? "world" : "screen") : caption("label" + target)), 338, top + 16, 112, 0.75F, HoloStyle.LIGHT_CYAN);
            }).click(() -> select(slot)).tip(caption("label" + target));
        }
        parts.button("practice", new Area(332, 131, 73, 23), ui(run.practice() ? "auto" : "try"), run.practice(), run::mode);
        parts.button("reset", new Area(408, 131, 48, 23), ui("reset"), false, orbit::reset);
        for (int i = 0; i < 3; i++) {
            int stop = i;
            int left = 24 + 145 * i;
            parts.button("step/" + i, new Area(left, 162, 142, 20),
                    Component.literal((i + 1) + "  ").append(caption("label" + i)), current == i, () -> seek(stop));
            parts.add("progress/" + i, new Area(left, 182, 142, 8), (draw, a, hover) -> {
                float fraction = Math.clamp((run.time() - stop * DURATION) / (float) DURATION, 0F, 1F);
                draw.rect(left, 184, 142, 2, HoloStyle.INNER_EDGE);
                draw.rect(left, 184, 142 * fraction, 2, HoloStyle.CYAN);
                if (hover) draw.rect(left + 142 * fraction - 2, 182, 4, 6, HoloStyle.TEXT);
            }).drag((x, y, start) -> {
                run.scrub((int) ((x - 24) * DURATION / 145));
            });
        }
        parts.wrapped(new Area(29, 191, 423, 31), cue == null ? caption("step" + current) : ui(cue.text()), 1.05F, HoloStyle.TEXT);
        parts.button("previous", new Area(116, 228, 28, 22), Component.literal("<"), false,
                () -> seek(step() - 1)).tip(ui("previous"));
        parts.button("next", new Area(148, 228, 28, 22), Component.literal(">"), false,
                () -> seek((step() + 1) % 3)).tip(ui("next"));
        parts.button("speed", new Area(181, 228, 34, 22),
                Component.literal(speed == 0 ? "0.5×" : speed == 1 ? "1×" : "2×"), speed != 1,
                () -> speed = (speed + 1) % 3).tip(ui(speed == 0 ? "slow" : speed == 1 ? "normal" : "fast"));
        if (run.blocked()) {
            parts.text(new Area(220, 235, 84, 10), ui("stopped"), 0.9F, 0xFFFFD071);
        } else if (run.practice() && run.input() != null) {
            String key = (run.connected() ? "remove." : "restore.") + run.input().key;
            parts.button("input", new Area(219, 228, 85, 22), ui(key), !run.connected(), run::changeInput)
                    .tip(ui("blocked." + run.input().key));
        } else if (run.time() < GuideRun.END) {
            parts.button("again", new Area(219, 228, 85, 22), ui("replay"), false, () -> {
                run.seek(0);
                if (!run.playing() && !run.practice()) run.toggle();
            });
        }
    }

    private int stepAt(int slot) {
        // The middle Dump Chest is the starting point. The two filters are steps two and three.
        return scene.id().equals("chests") && slot != 2 ? 1 - slot : slot;
    }

}
