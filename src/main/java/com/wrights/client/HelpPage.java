package com.wrights.client;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import com.wrights.client.HelpTopics.Topic;
import com.wrights.client.QuickEditLayout.Area;

/** Everything about the mod to look up: topics at the left, the text of the chosen one at the right. */
final class HelpPage implements MenuPage {
    /** The visual guide is not finished. Released versions do not show it; {@code gradlew runClient -PwrightsGuide} does. */
    static final boolean GUIDE = Boolean.getBoolean("wrights.visualGuide");

    private static final Area SEARCH = new Area(24, 38, 132, 18);
    private static final Area TOPICS = new Area(24, 62, 126, 158);
    private static final Area BODY = new Area(172, 38, 276, 182);
    private static final int ROW = 19;

    /** The text behind a key. */
    private final UnaryOperator<String> words;
    private Topic chosen = HelpTopics.TOPICS[0];
    private int topicScroll;
    private int bodyScroll;
    /** Known when the text has been drawn once. */
    private int bodyHeight;
    @Nullable
    private EditBox search;
    private MenuFrame frame;
    private String wanted = "";

    HelpPage(UnaryOperator<String> words) {
        this.words = words;
    }

    @Override
    public String place() {
        return "help " + chosen.id();
    }

    @Override
    public Component title() {
        return Component.translatable("menu.wrights.learn_look_up");
    }

    @Override
    public Component corner() {
        return null;
    }

    @Override
    public void opened(MenuFrame frame) {
        this.frame = frame;
        search = frame.field(SEARCH, Component.translatable("menu.wrights.help_search"), 40);
        search.setValue(wanted);
        search.setResponder(this::find);
    }

    /** Shows the topics that hold every word. The chosen one changes only when it is not among them. */
    void find(String text) {
        wanted = text;
        topicScroll = 0;
        List<Topic> found = found();
        if (!found.isEmpty() && !found.contains(chosen)) {
            choose(found.getFirst());
        }
    }

    /** Opened on that topic, if there is one called so. */
    HelpPage at(String id) {
        Arrays.stream(HelpTopics.TOPICS).filter(topic -> topic.id().equals(id)).findFirst().ifPresent(this::choose);
        return this;
    }

    private void choose(Topic topic) {
        chosen = topic;
        bodyScroll = 0;
    }

    /** Topics with the words in their name come first. */
    List<Topic> found() {
        String[] asked = wanted.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Topic> named = Arrays.stream(HelpTopics.TOPICS).filter(topic -> holds(words.apply(topic.navKey()), asked)).toList();
        List<Topic> told = Arrays.stream(HelpTopics.TOPICS).filter(topic -> !named.contains(topic) && holds(all(topic), asked)).toList();
        return java.util.stream.Stream.concat(named.stream(), told.stream()).toList();
    }

    private String all(Topic topic) {
        StringBuilder all = new StringBuilder(words.apply("help.wrights." + topic.id() + ".lead"));
        for (HelpTopics.Line line : HelpTopics.lines(topic.id())) {
            all.append(' ').append("K".equals(line.kind()) ? line.text() : words.apply(line.text()));
        }
        return all.toString();
    }

    private static boolean holds(String text, String[] asked) {
        String low = text.toLowerCase(Locale.ROOT);
        return Arrays.stream(asked).allMatch(low::contains);
    }

    @Override
    public void parts(MenuParts parts) {
        List<Topic> found = found();
        int content = found.size() * ROW;
        topicScroll = Math.clamp(topicScroll, 0, Math.max(0, content - TOPICS.h()));
        parts.scroll(TOPICS, content, topicScroll, ROW * 2, next -> topicScroll = next);
        for (int i = 0; i < found.size(); i++) {
            Topic topic = found.get(i);
            parts.button("topic/" + topic.id(), new Area(TOPICS.x(), TOPICS.y() + i * ROW - topicScroll, TOPICS.w(), ROW - 3), Component.translatable(topic.navKey()),
                    topic == chosen, () -> choose(topic));
        }
        parts.clip(null);
        parts.add("line", new Area(163, 38, 1, 182), (draw, at, hover) -> draw.rect(at.x(), at.y(), 1, at.h(), HoloStyle.INNER_EDGE));
        if (found.isEmpty()) {
            parts.wrapped(new Area(TOPICS.x(), TOPICS.y() + 4, TOPICS.w(), 40), Component.translatable("menu.wrights.help_none"), 0.9F, HoloStyle.MUTED);
            return;
        }
        if (GUIDE) {
            parts.bright("watch", MenuLayout.ACTION, Component.translatable("guide.wrights.watch"),
                    () -> frame.open(new GuidePage(GuideScene.get(chosen.id()))));
            parts.button("examples", MenuLayout.FOOT, Component.translatable("guide.wrights.catalog"), false,
                    () -> frame.open(new GuideIndex()));
        }
        bodyScroll = Math.clamp(bodyScroll, 0, Math.max(0, bodyHeight - BODY.h()));
        parts.scroll(BODY, bodyHeight, bodyScroll, 24, next -> bodyScroll = next);
        parts.add("body", BODY, (draw, at, hover) -> bodyHeight = text(draw, chosen, at, at.y() - bodyScroll));
        parts.clip(null);
    }

    /** Draws the topic from {@code top} and returns how high it is. */
    private static int text(HoloDraw draw, Topic topic, Area at, float top) {
        float y = top;
        draw.text(Component.translatable(topic.navKey()), at.x(), y, at.w(), 1.5F, HoloStyle.TEXT);
        y = lines(draw, Component.translatable("help.wrights." + topic.id() + ".lead"), at.x(), y + 17, at.w(), HoloStyle.LIGHT_CYAN) + 5;
        for (HelpTopics.Line line : HelpTopics.lines(topic.id())) {
            switch (line.kind()) {
                case "H" -> {
                    draw.text(Component.translatable(line.text()), at.x(), y + 4, at.w(), 1F, HoloStyle.CYAN);
                    draw.rect(at.x(), y + 14, at.w(), 1, HoloStyle.INNER_EDGE);
                    y += 19;
                }
                case "K" -> y = keys(draw, line.text(), at, y) + 6;
                case "T" -> {
                    float end = lines(draw, Component.translatable(line.text()), at.x() + 7, y + 1, at.w() - 7, 0xFFF2C14E);
                    draw.rect(at.x(), y, 2, end - y, 0xFFF2C14E);
                    y = end + 6;
                }
                default -> y = lines(draw, HelpTopics.words(line.text()), at.x(), y, at.w(), HoloStyle.TEXT) + 5;
            }
        }
        return Math.round(y - top) + 4;
    }

    private static float lines(HoloDraw draw, Component text, float x, float y, int w, int color) {
        for (var line : draw.font.split(text, w)) {
            draw.line(line, x, y, 1F, color);
            y += 10;
        }
        return y;
    }

    private static float keys(HoloDraw draw, String raw, Area at, float y) {
        float x = at.x();
        for (String part : raw.split("\\|")) {
            Component key = Component.literal(part.trim());
            float w = draw.font.width(key) + 10;
            if (x > at.x() && x + w > at.x() + at.w()) {
                x = at.x();
                y += 18;
            }
            draw.framed(x, y, w, 14, 2, HoloStyle.PANEL_TOP, HoloStyle.PANEL_BOTTOM, HoloStyle.EDGE);
            draw.text(key, x + 5, y + 3, w, 1F, HoloStyle.KEY);
            x += w + 4;
        }
        return y + 14;
    }
}
