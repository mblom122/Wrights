package com.wrights.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import com.wrights.WrightsMod;
import com.wrights.drone.PartSlot;
import com.wrights.hangar.HangarLayout;

/**
 * Where things sit on one hangar screen: the seven part sockets laid out like the drone, the bays, the
 * action buttons and the help line. {@link WrightManagePanel} draws and hit-tests from this, so the
 * Wright Hangar and the Personal Wrightport share one panel with their own art.
 */
final class HangarSpec {
    static final ResourceLocation SPRITES = tex("hangar_sprites.png");
    static final ResourceLocation INVENTORY = tex("inventory.png");
    private static final int SPRITES_W = 198;
    private static final int SPRITES_H = 46;

    /** Socket order: the four rotors, then core, chassis, fabricator. */
    static final PartSlot[] SOCKET_PART = {
            PartSlot.ROTOR, PartSlot.ROTOR, PartSlot.ROTOR, PartSlot.ROTOR,
            PartSlot.CORE, PartSlot.CHASSIS, PartSlot.FABRICATOR};
    static final int SOCKETS = SOCKET_PART.length;
    static final int ACTION_BUILD = 0;
    static final int ACTION_TAKE = 1;
    private static final int OLD_BUTTON = 2;
    static final int ACTION_MARK = 3;
    /** To the Advanced Assembler. Drawn by the panel, as it is not in the art. */
    static final int ACTION_SEND = 4;
    static final int[] ACTIONS = {ACTION_BUILD, ACTION_TAKE, ACTION_MARK, ACTION_SEND};

    static final HangarSpec BLOCK = block();
    static final HangarSpec PERSONAL = personal();

    final ResourceLocation texture;
    final int width;
    final int height;
    final int socketSize;
    final int[][] sockets = new int[SOCKETS][];
    final int baySize = 22;
    final int[][] bays = new int[com.wrights.drone.Swarm.HANGAR_SLOTS][];
    /** Number 2 was BEST, which fitted parts. Its button is still in the art and is covered. */
    final int[][] actions = new int[5][];
    /** A clean piece of the art, and how many times it goes under itself to hide that button: u, v, height, times. */
    private int[] cover;
    /** Where the help text starts, and how wide it may run. */
    int helpX;
    int helpY;
    int helpW;
    /** Bay count: at this point, centred when {@link #countCentered}, with "BAYS" in front when {@link #countLabel}. */
    int countX;
    int countY;
    boolean countCentered;
    boolean countLabel;

    private HangarSpec(String texture, int width, int height, int socketSize) {
        this.texture = tex(texture);
        this.width = width;
        this.height = height;
        this.socketSize = socketSize;
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WrightsMod.MOD_ID, "textures/gui/" + name);
    }

    private static HangarSpec block() {
        HangarSpec spec = new HangarSpec("wright_hangar.png", HangarLayout.BLOCK_W, HangarLayout.BLOCK_H, 22);
        int[][] centres = {{130, 56}, {242, 56}, {130, 120}, {242, 120}, {186, 56}, {186, 88}, {186, 120}};
        for (int i = 0; i < SOCKETS; i++) {
            spec.sockets[i] = new int[] {centres[i][0] - 11, centres[i][1] - 11};
        }
        for (int i = 0; i < spec.bays.length; i++) {
            spec.bays[i] = new int[] {133 + (i % 5) * 28, 170 + (i / 5) * 28};
        }
        for (int k = 0; k < 4; k++) {
            spec.actions[k] = new int[] {305 + (k % 2) * 42, 172 + (k / 2) * 28, 41, 22};
        }
        spec.actions[ACTION_SEND] = new int[] {305, 227, 83, 13};
        spec.cover = new int[] {305, 161, 11, 2};
        spec.helpX = 109;
        spec.helpY = 243;
        spec.helpW = 192;
        spec.countX = 130;
        spec.countY = 230;
        return spec;
    }

    private static HangarSpec personal() {
        HangarSpec spec = new HangarSpec("personal_port.png", HangarLayout.PERSONAL_W, HangarLayout.PERSONAL_H, 18);
        int cx = 86;
        int cy = 136;
        int[][] offsets = {{-34, -24}, {34, -24}, {-34, 24}, {34, 24}, {0, -24}, {0, 0}, {0, 24}};
        for (int i = 0; i < SOCKETS; i++) {
            spec.sockets[i] = new int[] {cx + offsets[i][0] - 9, cy + offsets[i][1] - 9};
        }
        for (int i = 0; i < spec.bays.length; i++) {
            spec.bays[i] = new int[] {173 + (i % 5) * 26, 114 + (i / 5) * 25};
        }
        for (int k = 0; k < 4; k++) {
            spec.actions[k] = new int[] {170 + (k % 2) * 46, 168 + (k / 2) * 20, 44, 18};
        }
        spec.actions[ACTION_SEND] = new int[] {262, 168, 38, 38};
        spec.cover = new int[] {170, 207, 9, 2};
        spec.helpX = 41;
        spec.helpY = 219;
        spec.helpW = 240;
        spec.countX = 204;
        spec.countY = 104;
        spec.countCentered = true;
        spec.countLabel = true;
        return spec;
    }

    int screenHeight() {
        return HangarLayout.screenHeight(height);
    }

    int socketAt(int left, int top, double mouseX, double mouseY) {
        for (int i = 0; i < SOCKETS; i++) {
            if (PixelUi.in(mouseX, mouseY, left + sockets[i][0], top + sockets[i][1], socketSize, socketSize)) {
                return i;
            }
        }
        return -1;
    }

    int bayAt(int left, int top, double mouseX, double mouseY) {
        for (int i = 0; i < bays.length; i++) {
            if (PixelUi.in(mouseX, mouseY, left + bays[i][0], top + bays[i][1], baySize, baySize)) {
                return i;
            }
        }
        return -1;
    }

    int actionAt(int left, int top, double mouseX, double mouseY) {
        for (int k = 0; k < actions.length; k++) {
            int[] a = actions[k];
            if (k != OLD_BUTTON && PixelUi.in(mouseX, mouseY, left + a[0], top + a[1], a[2], a[3])) {
                return k;
            }
        }
        return -1;
    }

    /** The panel art and the inventory plate under it. */
    void blit(GuiGraphics graphics, int left, int top) {
        graphics.blit(texture, left, top, 0, 0, width, height, width, height);
        graphics.blit(INVENTORY, left + HangarLayout.invPlateLeft(width), top + HangarLayout.invPlateTop(height),
                0, 0, HangarLayout.INV_W, HangarLayout.INV_H, HangarLayout.INV_W, HangarLayout.INV_H);
    }

    void coverOldButton(GuiGraphics graphics, int left, int top) {
        int[] a = actions[OLD_BUTTON];
        for (int i = 0; i < cover[3]; i++) {
            graphics.blit(texture, left + a[0], top + a[1] + i * cover[2], cover[0], cover[1], a[2], cover[2], width, height);
        }
    }

    // ------------------------------------------------------------------ sprites (hangar_sprites.png)

    static void sprite(GuiGraphics graphics, int x, int y, int u, int v, int w, int h) {
        graphics.blit(SPRITES, x, y, u, v, w, h, SPRITES_W, SPRITES_H);
    }

    /** A port tool button (0 area, 1 bind, 2 find), 22px. */
    static void tool(GuiGraphics graphics, int x, int y, int tool, boolean enabled, boolean active, boolean hover) {
        int u = (!enabled ? 132 : active ? 66 : 0) + tool * 22;
        sprite(graphics, x, y, u, 0, 22, 22);
        if (enabled && hover) {
            graphics.fill(x + 2, y + 2, x + 20, y + 20, 0x30FFFFFF);
        }
    }

    /** The hazard cover over a bay this port does not open: it needs more Wright Bay Upgrades. */
    static void bayCover(GuiGraphics graphics, int x, int y) {
        sprite(graphics, x, y, 0, 22, 22, 22);
    }

    /** A lit socket face (cyan edge) behind a fitted part. */
    static void filledSocket(GuiGraphics graphics, int x, int y, int size) {
        if (size >= 22) {
            sprite(graphics, x - 1, y - 1, 56, 22, 24, 24);
        } else {
            sprite(graphics, x - 1, y - 1, 80, 22, 20, 20);
        }
    }

    /** The lit part of a 7×9 furnace flame, {@code percent} of it from the bottom. */
    static void flame(GuiGraphics graphics, int x, int y, int percent) {
        litFrom(graphics, x, y, 40, 22, 7, 9, percent);
    }

    /** The lit part of the 5×14 flame on the personal port. */
    static void smallFlame(GuiGraphics graphics, int x, int y, int percent) {
        litFrom(graphics, x, y, 48, 22, 5, 14, percent);
    }

    private static void litFrom(GuiGraphics graphics, int x, int y, int u, int v, int w, int h, int percent) {
        if (percent <= 0) {
            return;
        }
        int lit = Math.max(1, Math.min(h, (h * percent + 99) / 100));
        sprite(graphics, x, y + h - lit, u, v + h - lit, w, lit);
    }
}
