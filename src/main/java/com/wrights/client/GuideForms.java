package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Miniature builds in placement order. All animation state derives from the seek position. */
final class GuideForms {
    static boolean stairs(String id) {
        return switch (id) {
            case "stairs", "stairsdown", "keys", "modes" -> true;
            default -> false;
        };
    }

    private static final Map<String, List<GuideRun.Cell>> FORMS = GuideScene.ALL.stream()
            .filter(s -> stairs(s.id()) || s.id().equals("shape") || s.id().equals("dome") || switch (s.motion()) {
                case FORM, BUILD, SWAP, DIG -> true;
                default -> false;
            }).collect(Collectors.toUnmodifiableMap(GuideScene::id, GuideForms::make));

    static List<GuideRun.Cell> cells(GuideScene scene) {
        return FORMS.get(scene.id());
    }

    static int changed(GuideScene scene, int time) {
        int size = cells(scene).size();
        return Math.clamp(time - 240, 0, 112) * size / 112;
    }

    private static List<GuideRun.Cell> make(GuideScene scene) {
        var cells = new ArrayList<GuideRun.Cell>();
        if (stairs(scene.id())) {
            boolean up = !scene.id().equals("stairsdown");
            // Landing tops are at 0 and 4. Down starts one below the top landing block.
            var feet = new net.minecraft.core.BlockPos(0, up ? 0 : 4, 0);
            for (var p : WrightsClientState.placePathCells(feet, net.minecraft.core.Direction.EAST, 4, 3, true, up)) {
                cells.add(new GuideRun.Cell(p.getX(), p.getY(), p.getZ()));
            }
            return List.copyOf(cells);
        }
        if (scene.motion() == GuideScene.Motion.FORM || scene.id().equals("shape") || scene.id().equals("dome")) {
            var name = scene.id().equals("shape") ? "box" : scene.id().replace("form_", "");
            var kind = com.wrights.blueprint.Shapes.Kind.valueOf(name.toUpperCase(java.util.Locale.ROOT));
            var blocks = com.wrights.blueprint.Shapes.blocks(kind, net.minecraft.core.BlockPos.ZERO, 5, 3, 1,
                    kind == com.wrights.blueprint.Shapes.Kind.DOME, com.wrights.blueprint.Shapes.AXIS_Y, 0);
            int bottom = blocks.stream().mapToInt(net.minecraft.core.BlockPos::getY).min().orElse(0);
            for (var block : blocks) cells.add(new GuideRun.Cell(block.getX(), block.getY()-bottom, block.getZ()));
            cells.sort(java.util.Comparator.comparingInt(GuideRun.Cell::y));
            return List.copyOf(cells);
        }
        for (int y = 0; y <= 6; y++) {
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    int r = x*x + z*z;
                    boolean include = switch (scene.id()) {
                        case "undo", "redo" -> Math.abs(z) <= 1 && (y == 1
                                || y == 0 && Math.abs(x) == 3
                                || y == 2 && Math.abs(z) == 1 && Math.abs(x) < 3);
                        case "swap_circle" -> r <= 10 && y == 0;
                        case "swap_floor" -> Math.abs(z) <= 1 && y == 0;
                        case "swap_pillar" -> x == 0 && z == 0;
                        case "swap_beam" -> y == 4 && z == 0;
                        case "bridge", "tome" -> y == 0 && z == 0;
                        case "digdown" -> y >= 4-x && z == 0;
                        case "digup" -> y >= x+4 && z == 0;
                        case "mirrorplan" -> Math.abs(x) >= 1 && y < 4 && z == 0;
                        default -> y < 4 && z == 0;
                    };
                    if (include) cells.add(new GuideRun.Cell(x, y, z));
                }
            }
        }
        if (scene.motion() == GuideScene.Motion.DIG || scene.id().equals("undo")) java.util.Collections.reverse(cells);
        return List.copyOf(cells);
    }
}
