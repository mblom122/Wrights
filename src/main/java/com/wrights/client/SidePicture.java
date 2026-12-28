package com.wrights.client;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.logistics.MachineAccess;
import com.wrights.logistics.SideTag;
import com.wrights.logistics.StorageEdits;

/** A block folded out flat, with its top above and its bottom below, so that each of its six sides can be seen and clicked. */
final class SidePicture {
    static final int GAP = 2;

    /**
     * A block as the picture shows it.
     *
     * @param state what it looks like, or null to draw it plain
     * @param front the side its face is on, or null for a block that has none
     * @param sided whether it matters which side is used. A chest is the same all round
     */
    record Block(@Nullable BlockState state, @Nullable Direction front, boolean sided) {
        private String key(Direction side) {
            return StorageEdits.sideKey(front, side);
        }

        /** "Top", for on the picture. */
        Component title(Direction side) {
            return Component.translatable(key(side).replace("hud.wrights.side_", "menu.wrights.side_face_"));
        }

        /** "top", for in a sentence. */
        Component name(Direction side) {
            return Component.translatable(key(side));
        }

        /** "top, left", or "all sides". */
        Component names(int sides) {
            if ((sides & SideTag.ALL) == SideTag.ALL) {
                return Component.translatable("hud.wrights.side_all");
            }
            MutableComponent names = Component.empty();
            for (Direction side : StorageEdits.SIDE_ORDER) {
                if ((sides & SideTag.bit(side)) != 0) {
                    names.append(names.getSiblings().isEmpty() ? "" : ", ").append(name(side));
                }
            }
            return names;
        }
    }

    /**
     * What is shown on one side.
     *
     * @param word   in or out, or null
     * @param others the numbers of other rules that use the side, written small and faint, or null
     */
    record Face(boolean on, List<Integer> colors, @Nullable Component word, Component tip, @Nullable Component others) {
        Face(boolean on, List<Integer> colors, @Nullable Component word, Component tip) {
            this(on, colors, word, tip, null);
        }
    }

    private SidePicture() {
    }

    static Block of(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return new Block(state, state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : null, MachineAccess.sided(level, pos));
    }

    /** The block there, or null when the player is not near enough to see it. */
    @Nullable
    static Block at(GlobalPos at) {
        Minecraft game = Minecraft.getInstance();
        return game == null || game.level == null || !game.level.dimension().equals(at.dimension()) || !game.level.isLoaded(at.pos()) ? null : of(game.level, at.pos());
    }

    /** The four sides around, as they follow each other when the block is folded out: left, front, right, back. */
    static List<Direction> around(@Nullable Direction front) {
        Direction first = front == null ? Direction.NORTH : front;
        return List.of(first.getClockWise(), first, first.getCounterClockWise(), first.getOpposite());
    }

    static int width(int cell) {
        return 4 * cell + 3 * GAP;
    }

    static int height(int cell) {
        return 3 * cell + 2 * GAP;
    }

    /** Where a side is, counted from the corner of the picture. */
    static Area place(Block block, Direction side, int x, int y, int cell) {
        int step = cell + GAP;
        return side.getAxis().isVertical() ? new Area(x + step, y + (side == Direction.UP ? 0 : 2 * step), cell, cell)
                : new Area(x + around(block.front()).indexOf(side) * step, y + step, cell, cell);
    }

    /** @param click what a click on a side does, or null when they are only shown */
    static void add(MenuParts parts, int x, int y, int cell, Block block, Function<Direction, Face> look, @Nullable Consumer<Direction> click) {
        for (Direction side : StorageEdits.SIDE_ORDER) {
            Face face = look.apply(side);
            MenuParts.Part part = parts.add("side/" + side.getName(), place(block, side, x, y, cell), (draw, at, hover) -> paint(draw, at, block, side, face, hover && click != null));
            part.tip(face.tip());
            if (click != null) {
                part.click(() -> click.accept(side));
            }
        }
    }

    private static void paint(HoloDraw draw, Area at, Block block, Direction side, Face face, boolean hover) {
        draw.rect(at.x(), at.y(), at.w(), at.h(), HoloStyle.PANEL_BOTTOM);
        if (block.state() != null) {
            draw.sprite(sprite(block.state(), side), at.x() + 1, at.y() + 1, at.w() - 2);
        }
        if (!face.on()) {
            draw.rect(at.x() + 1, at.y() + 1, at.w() - 2, at.h() - 2, hover ? 0x60001018 : 0xA0001018);
        }
        int stripes = face.colors().size();
        for (int i = 0; i < stripes; i++) {
            // One stripe for each tag that uses the side, at its upper edge.
            float wide = (at.w() - 2F) / stripes;
            draw.rect(at.x() + 1 + i * wide, at.y() + 1, wide, 4, face.colors().get(i));
        }
        int edge = face.on() ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.INNER_EDGE;
        int thick = face.on() ? 2 : 1;
        draw.rect(at.x(), at.y(), at.w(), thick, edge);
        draw.rect(at.x(), at.y() + at.h() - thick, at.w(), thick, edge);
        draw.rect(at.x(), at.y(), thick, at.h(), edge);
        draw.rect(at.x() + at.w() - thick, at.y(), thick, at.h(), edge);
        draw.rect(at.x() + 2, at.y() + at.h() - 11, at.w() - 4, 9, 0xC0001018);
        draw.centered(block.title(side), at.x() + at.w() / 2F, at.y() + at.h() - 10, at.w() - 5, 0.75F, face.on() ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
        if (face.others() != null) {
            others(draw, at, face.others());
        }
        if (face.word() != null) {
            draw.rect(at.x() + 2, at.y() + 6, at.w() - 4, 9, 0xB0001018);
            draw.centered(face.word(), at.x() + at.w() / 2F, at.y() + 7, at.w() - 5, 0.75F, HoloStyle.TEXT);
        }
    }

    private static void others(HoloDraw draw, Area at, Component numbers) {
        float wide = Math.min(at.w() - 6, draw.font.width(numbers) * 0.7F);
        draw.rect(at.x() + at.w() - 4 - wide, at.y() + 15, wide + 2, 7, 0x90001018);
        draw.text(numbers, at.x() + at.w() - 3 - wide, at.y() + 16, wide, 0.7F, HoloStyle.MUTED);
    }

    private static TextureAtlasSprite sprite(BlockState state, Direction side) {
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var quads = model.getQuads(state, side, net.minecraft.util.RandomSource.create(42L));
        // A block that the game draws in another way has no such side, and shows what flies off it when it breaks.
        return quads.isEmpty() ? model.getParticleIcon(net.neoforged.neoforge.client.model.data.ModelData.EMPTY) : quads.getFirst().getSprite();
    }
}
