package com.wrights.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;

import com.wrights.client.QuickEditLayout.Area;
import com.wrights.platform.client.Draw;
import com.wrights.platform.client.Keys;
import com.wrights.platform.client.OurScreen;
import com.wrights.sound.ModSounds;

/**
 * The window of the main menu. It draws the title, Back, the bright button and the page between them, and sends
 * the mouse and the keys to the page. What the page lists in {@link MenuParts} is both what is seen and what is clicked.
 */
public final class MenuFrame extends OurScreen implements JeiPreview {
    /** What a key does when the page itself has no use for it. */
    enum Press {
        CLOSE, BACK, ERASE, KEEP, DROP, NOTHING
    }

    private static final int NOTICE_TIME = 3000;
    /** The narrowest JEI's list still shows five items beside each other. */
    static final int JEI_ROOM = 112;
    /** Tips and text over item pictures. */
    private static final float OVER = 200F;

    private final MenuTrail<MenuPage> trail;
    private final MenuParts parts = new MenuParts();
    private MenuLayout layout = MenuLayout.of(HoldMenuLayout.WIDTH, HoldMenuLayout.HEIGHT);
    @Nullable
    private MenuParts.Drag dragging;
    @Nullable
    private Component notice;
    /** What a click sounds like. Going to another page changes it. */
    @Nullable
    private Supplier<SoundEvent> heard;
    private long noticeUntil;

    MenuFrame(MenuPage front, MenuPage now) {
        this(new MenuTrail<>(front, now));
    }

    /** Opened where another menu was closed, with the same pages behind it. */
    MenuFrame(MenuTrail<MenuPage> trail) {
        super(trail.now().title());
        this.trail = trail;
        trail.now().opened(this);
    }

    /**
     * @param typing a number is being typed
     * @param field  a text field has the keys
     */
    static Press press(int key, boolean typing, boolean field) {
        return switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> typing ? Press.DROP : Press.CLOSE;
            case GLFW.GLFW_KEY_BACKSPACE -> typing ? Press.ERASE : field ? Press.NOTHING : Press.BACK;
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> typing ? Press.KEEP : Press.NOTHING;
            default -> Press.NOTHING;
        };
    }

    // ------------------------------------------------------------------ pages

    MenuPage page() {
        return trail.now();
    }

    void open(MenuPage page) {
        leave();
        trail.open(page);
        heard = ModSounds.UI_LEVEL_IN;
        enter();
    }

    /** Another page in place of this one, for tabs. Back then skips this one. */
    void swap(MenuPage page) {
        leave();
        trail.swap(page);
        heard = ModSounds.UI_SELECT;
        enter();
    }

    void back() {
        if (!trail.atFront()) {
            leave();
            trail.back();
            heard = ModSounds.UI_LEVEL_OUT;
            enter();
        }
    }

    /** To the front page from anywhere. */
    void home() {
        if (!trail.atFront()) {
            leave();
            trail.home();
            heard = ModSounds.UI_LEVEL_OUT;
            enter();
        }
    }

    private void leave() {
        parts.finishTyping();
        dragging = null;
        trail.now().closed();
    }

    private void enter() {
        parts.clear();
        notice = null;
        clearWidgets();
        fields.clear();
        setFocused(null);
        if (this.width > 0) {
            place();
        }
        trail.now().opened(this);
    }

    /** A short message at the top for a few seconds. */
    void say(Component message) {
        notice = message;
        noticeUntil = Util.getMillis() + NOTICE_TIME;
    }

    /** What to say now: the menu's own message, or else one from the game, such as an answer from the server. */
    @Nullable
    Component notice(long millis, long clock) {
        if (notice != null && millis < noticeUntil) {
            return notice;
        }
        Component game = WrightsClientState.notice;
        return game != null && clock < WrightsClientState.noticeUntil && !game.getString().isEmpty() ? game : null;
    }

    private record Field(EditBox box, Area area) {
    }

    private final List<Field> fields = new ArrayList<>();

    /** A text field of the page, placed on the canvas. Add it in {@link MenuPage#opened}; it stays when the window changes size. */
    EditBox field(Area area, Component hint, int most) {
        EditBox box = new EditBox(net.minecraft.client.Minecraft.getInstance().font, area.x() + 5, area.y() + (area.h() - 8) / 2, area.w() - 10, 10, hint);
        box.setBordered(false);
        box.setHint(hint.copy().withColor(HoloStyle.MUTED & 0xFFFFFF));
        box.setMaxLength(most);
        fields.add(new Field(box, area));
        return addWidget(box);
    }

    /** Puts the keys in a text field, with what it says marked so that it can be written over. */
    void write(EditBox box) {
        setFocused(box);
        box.moveCursorToEnd(false);
        box.setHighlightPos(0);
    }

    /** The window changed size: the page, its fields and what is written in them stay. */
    @Override
    public void resize(net.minecraft.client.Minecraft minecraft, int width, int height) {
        this.width = width;
        this.height = height;
        place();
    }

    @Override
    protected void init() {
        place();
    }

    /** In the middle, or at the left when things are dragged onto the page from JEI. */
    private void place() {
        if (trail.now() instanceof GuidePage) {
            layout = MenuLayout.guide(width, height);
            return;
        }
        layout = trail.now().besideJei() && net.neoforged.fml.ModList.get().isLoaded("jei") ? MenuLayout.beside(this.width, this.height, JEI_ROOM) : MenuLayout.of(this.width, this.height);
    }

    MenuLayout layout() {
        return layout;
    }

    /** Where JEI can drop an item in the window. */
    public List<GhostSpot> ghostSpots() {
        return GhostSpot.of(this, layout, trail.now().ghosts());
    }

    /** Coming back from another screen, such as the block picker. */
    @Override
    protected void repositionElements() {
        place();
    }

    @Override
    public void removed() {
        parts.finishTyping();
        trail.now().closed();
        MainMenu.left(trail);
        super.removed();
    }

    @Override
    public void tick() {
        trail.now().tick();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ drawing

    private void list() {
        MenuPage page = trail.now();
        parts.clear();
        page.parts(parts);
        parts.clip(null);
        for (Field field : fields) {
            if (field.box.visible) {
                parts.add("field", field.area, (draw, at, hover) -> draw.framed(at.x(), at.y(), at.w(), at.h(), 2, HoloStyle.PANEL_BOTTOM, HoloStyle.PANEL_BOTTOM,
                        field.box.isFocused() ? HoloStyle.CYAN : hover ? HoloStyle.LIGHT_CYAN : HoloStyle.EDGE)).click(() -> {
                            if (field.box.active) {
                                setFocused(field.box);
                            }
                        });
            }
        }
        if (!trail.atFront()) {
            parts.add("home", MenuLayout.HOME, (draw, at, hover) -> {
                draw.button(at.x(), at.y(), at.w(), at.h(), false, hover);
                draw.house(at.x() + at.w() / 2F, at.y() + at.h() / 2F, hover ? HoloStyle.TEXT : HoloStyle.LIGHT_CYAN);
            }).click(this::home).tip(Component.translatable("menu.wrights.home"));
            parts.button("back", MenuLayout.BACK, page.backLabel(), false, this::back);
        }
        if (page.foot() != null) {
            parts.text(at(MenuLayout.FOOT, 7), page.foot(), 0.9F, HoloStyle.LIGHT_CYAN);
        }
        MenuPage.Action action = page.action();
        if (action != null) {
            parts.bright("action", MenuLayout.ACTION, action.label(), action.run()).tip(action.tip()).lock(action.lock());
        }
        Component notice = notice(Util.getMillis(), System.currentTimeMillis());
        if (notice != null) {
            MessageBox.add(parts, MenuLayout.NOTICE, notice, HoloStyle.LIGHT_CYAN);
        }
    }

    private static Area at(Area area, int down) {
        return new Area(area.x(), area.y() + down, area.w(), area.h() - down);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (page() instanceof GuidePage || page() instanceof GuideIndex || page() instanceof GuideItem) {
            graphics.fill(0, 0, width, height, 0xFF080F18);
        } else {
            renderBackground(graphics, mouseX, mouseY, partialTick);
        }
        double x = layout.toCanvasX(mouseX);
        double y = layout.toCanvasY(mouseY);
        parts.mouse(x, y);
        list();
        Draw.push(graphics);
        Draw.move(graphics, layout.left(), layout.top(), 0F);
        Draw.scale(graphics, layout.scale(), layout.scale(), 1F);
        HoloDraw draw = new HoloDraw(graphics);
        window(draw);
        MenuParts.Part over = dragging == null ? parts.at(x, y) : null;
        Area clip = null;
        for (MenuParts.Part part : parts.all()) {
            if (part.clip() != clip) {
                Draw.flush(graphics);
                if (clip != null) {
                    graphics.disableScissor();
                }
                clip = part.clip();
                if (clip != null) {
                    clip(graphics, clip);
                }
            }
            part.painter().paint(draw, part.area(), part == over);
        }
        Draw.flush(graphics);
        if (clip != null) {
            graphics.disableScissor();
        }
        for (var child : children()) {
            if (child instanceof EditBox box) {
                Draw.widget(graphics, box, (int) x, (int) y, partialTick);
            }
        }
        Draw.flush(graphics);
        Draw.pop(graphics);
        Component tip = dragging == null ? parts.tipAt(x, y) : null;
        if (tip != null && !tip.getString().isEmpty()) {
            Draw.push(graphics);
            Draw.move(graphics, 0F, 0F, OVER);
            Draw.tipLines(graphics, this.font, this.font.split(tip, 200), mouseX, mouseY);
            Draw.pop(graphics);
        }
    }

    /** The scissor counts screen units, not those of the canvas. */
    void clip(GuiGraphics graphics, Area clip) {
        Draw.clip(graphics, (int) Math.floor(layout.toScreenX(clip.x())), (int) Math.floor(layout.toScreenY(clip.y())),
                (int) Math.ceil(layout.toScreenX(clip.x() + clip.w())), (int) Math.ceil(layout.toScreenY(clip.y() + clip.h())));
    }

    /** How much of the canvas one pixel of the window is. */
    double pixel() {
        return 1.0 / (net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale() * layout.scale());
    }

    /** The window of the menu with its title. */
    static void window(HoloDraw draw, Component name) {
        Area window = MenuLayout.WINDOW;
        draw.glow(window.x(), window.y(), window.w(), window.h(), 6, HoloStyle.CYAN);
        draw.framed(window.x(), window.y(), window.w(), window.h(), 6, HoloStyle.PANEL_TOP, HoloStyle.PANEL_SOLID, HoloStyle.CYAN);
        Area title = MenuLayout.TITLE;
        float wide = draw.text(name, title.x(), title.y(), title.w(), 1.25F, HoloStyle.TEXT);
        draw.rect(title.x(), title.y() + 13, Math.max(24, wide), 1, HoloStyle.CYAN);
        draw.rect(title.x() + Math.max(24, wide), title.y() + 12, 3, 3, HoloStyle.CYAN);
    }

    private void window(HoloDraw draw) {
        MenuPage page = trail.now();
        window(draw, page.title());
        Component corner = page.corner();
        if (corner != null) {
            Area at = MenuLayout.CORNER;
            float room = Math.min(at.w(), draw.font.width(corner));
            draw.text(corner, at.x() + at.w() - room, at.y() + 1, room, 1F, HoloStyle.LIGHT_CYAN);
        }
    }

    // ------------------------------------------------------------------ mouse

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = layout.toCanvasX(mouseX);
        double y = layout.toCanvasY(mouseY);
        MenuParts.Part hit = parts.at(x, y);
        parts.finishTyping();
        if (super.mouseClicked(x, y, button)) {
            return true;
        }
        setFocused(null);
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || hit == null) {
            return false;
        }
        if (hit.locked()) {
            UiSounds.play(ModSounds.UI_DENY);
            if (hit.tip() != null) {
                say(hit.tip());
            }
            return true;
        }
        if (hit.click() != null) {
            heard = ModSounds.UI_CLICK;
            hit.click().run();
            UiSounds.play(heard);
        }
        if (hit.drag() != null) {
            dragging = hit.drag();
            dragging.to(x, y, true);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double x = layout.toCanvasX(mouseX);
        double y = layout.toCanvasY(mouseY);
        if (dragging != null) {
            dragging.to(x, y, false);
            return true;
        }
        return super.mouseDragged(x, y, button, dragX / layout.scale(), dragY / layout.scale());
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double x = layout.toCanvasX(mouseX);
        double y = layout.toCanvasY(mouseY);
        dragging = null;
        trail.now().released(x, y);
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double x = layout.toCanvasX(mouseX);
        double y = layout.toCanvasY(mouseY);
        if (trail.now().wheel(x, y, scrollY)) {
            return true;
        }
        List<MenuParts.Scroll> lists = parts.scrolls();
        for (int i = lists.size() - 1; i >= 0; i--) {
            MenuParts.Scroll list = lists.get(i);
            if (list.view().has(x, y)) {
                list.set().accept(MenuParts.scrolled(list.now(), scrollY, list.step(), list.content(), list.view().h()));
                return true;
            }
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    // ------------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        boolean field = getFocused() instanceof EditBox box && box.canConsumeInput();
        if (!parts.typing() && !field && trail.now().key(key, modifiers)) {
            return true;
        }
        switch (press(key, parts.typing(), field)) {
            case CLOSE -> onClose();
            case BACK -> {
                if (!trail.atFront()) {
                    back();
                    UiSounds.play(heard);
                }
            }
            case ERASE -> parts.erase();
            case KEEP -> parts.finishTyping();
            case DROP -> parts.dropTyping();
            case NOTHING -> {
                if (field && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
                    trail.now().entered();
                    return true;
                }
                if (field && Keys.press(getFocused(), key, scanCode, modifiers)) {
                    return true;
                }
                // The key that opens the menu closes it too, and so does the one that closes every other window, but not while something is being written.
                if (!field && !parts.typing() && (Keys.matches(WrightsInput.MENU, key, scanCode)
                        || Keys.matches(net.minecraft.client.Minecraft.getInstance().options.keyInventory, key, scanCode))) {
                    onClose();
                    return true;
                }
                return field || parts.typing();
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(char letter, int modifiers) {
        if (parts.typing()) {
            parts.write(letter);
            return true;
        }
        return super.charTyped(letter, modifiers);
    }

    @Override
    public Component getNarrationMessage() {
        return CommonComponents.joinForNarration(trail.now().title());
    }

    // ------------------------------------------------------------------ JEI beside the window

    @Override
    public int jeiLeft() {
        return (int) layout.toScreenX(MenuLayout.WINDOW.x());
    }

    @Override
    public int jeiTop() {
        return (int) layout.toScreenY(MenuLayout.WINDOW.y());
    }

    @Override
    public int jeiWidth() {
        return Math.round(MenuLayout.WINDOW.w() * layout.scale());
    }

    @Override
    public int jeiHeight() {
        return Math.round(MenuLayout.WINDOW.h() * layout.scale());
    }

    @Override
    public int jeiScreenWidth() {
        return this.width;
    }

    @Override
    public int jeiScreenHeight() {
        return this.height;
    }
}
