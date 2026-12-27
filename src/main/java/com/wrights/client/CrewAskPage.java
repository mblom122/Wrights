package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.wrights.client.CrewWrights.Member;
import com.wrights.client.QuickEditLayout.Area;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.CrewChoice.Mode;
import com.wrights.crew.JobType;

/** "Who digs this one?" with a platform for each answer. One click and the job starts. */
final class CrewAskPage implements MenuPage {
    private static final Area VIEW = new Area(24, 58, 432, 162);
    private static final int W = 105;
    private static final int H = 78;
    private static final int COLUMNS = 4;

    private record Answer(String id, Component label, @Nullable Member wright, CrewChoice choice) {
    }

    private final JobType type;
    private final Consumer<CrewChoice> then;
    private int scroll;

    CrewAskPage(JobType type, Consumer<CrewChoice> then) {
        this.type = type;
        this.then = then;
    }

    @Override
    public boolean gone() {
        return true;
    }

    @Override
    public Component title() {
        return CrewWrights.question(type);
    }

    private List<Answer> answers() {
        CrewChoice usual = CrewState.choice(type);
        List<Answer> answers = new ArrayList<>();
        answers.add(new Answer("usual", Component.translatable("menu.wrights.crew_ask_usual"), null, usual));
        answers.add(new Answer("everyone", Component.translatable("menu.wrights.crew_mode_everyone"), null, usual.withMode(Mode.EVERYONE)));
        for (Member member : CrewWrights.all(List.of())) {
            if (!usual.never().contains(member.id())) {
                answers.add(new Answer("start/" + member.id(), Component.translatable("menu.wrights.crew_ask_start", member.name()), member, new CrewChoice(Mode.FIRST, Set.of(member.id()), usual.never(), false)));
            }
        }
        return answers;
    }

    @Override
    public void parts(MenuParts parts) {
        parts.text(new Area(24, 40, 432, 9), Component.translatable("menu.wrights.crew_ask_about"), 0.9F, HoloStyle.LIGHT_CYAN);
        Component needs = DigCards.needs(type);
        if (needs != null) {
            parts.text(new Area(24, 49, 432, 8), needs, 0.85F, JobText.WAITS).tip(needs);
        }
        List<Answer> answers = answers();
        int content = Math.ceilDiv(answers.size(), COLUMNS) * (H + 4) - 4;
        scroll = Mth.clamp(scroll, 0, Math.max(0, content - VIEW.h()));
        parts.scroll(VIEW, content, scroll, (H + 4) / 2, value -> scroll = value);
        for (int i = 0; i < answers.size(); i++) {
            Answer answer = answers.get(i);
            boolean usual = i == 0;
            int y = VIEW.y() + i / COLUMNS * (H + 4) - scroll;
            if (y + H <= VIEW.y() || y >= VIEW.y() + VIEW.h()) {
                continue;
            }
            parts.add("answer/" + answer.id, new Area(VIEW.x() + i % COLUMNS * (W + 4), y, W, H), (draw, at, hover) -> {
                float middle = at.x() + at.w() / 2F;
                draw.button(at.x(), at.y(), at.w(), at.h(), usual, hover);
                draw.platform(middle, at.y() + 48, 24, usual || hover, false);
                if (answer.wright != null) {
                    CrewPicker.face(draw, answer.wright, middle, at.y() + 30, 38);
                } else {
                    draw.hologram(usual ? CrewWrights.icon(type) : "drone", middle, at.y() + 46, 0.55F, false, false, answer.id.hashCode() & 7);
                }
                MenuParts.overItems(draw, () -> draw.name(answer.label.getString(), new Area(at.x() + 3, at.y() + at.h() - 18, at.w() - 6, 16), 0.85F, true, HoloStyle.TEXT));
            }).click(() -> then.accept(answer.choice)).tip(usual ? CrewPicker.brief(answer.choice) : answer.label);
        }
        parts.clip(null);
    }
}
