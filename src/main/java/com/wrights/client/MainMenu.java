package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;

/** Makes the main menu and knows which page each name opens. */
final class MainMenu {
    /** The page the player went to last, or null at the front page. */
    @Nullable
    private static String last;

    private MainMenu() {
    }

    /** What the menu key opens. */
    static Screen key() {
        if (!WrightsClientConfig.menuIntroSeen()) {
            FrontPage front = new FrontPage(FrontPage::look, HoldMenuTree::build, MainMenu::open);
            return new MenuFrame(front, new OfferPage(() -> {
                if (Minecraft.getInstance().screen instanceof MenuFrame frame) {
                    frame.swap(page("learn"));
                }
            }, () -> WrightsClientConfig.setMenuIntroSeen(true)));
        }
        return WrightsClientConfig.MENU_RETURN.get() && last != null ? at(last) : front();
    }

    /** Another world, so nothing was left there. */
    static void forget() {
        last = null;
    }

    static void atFront() {
        last = null;
    }

    private static SettingsPage settings() {
        SettingsViews views = new SettingsViews(PacketDistributor::sendToServer, () -> Minecraft.getInstance().player != null && Minecraft.getInstance().player.getAbilities().instabuild
                && !Minecraft.getInstance().player.isSpectator(),
                screen -> Minecraft.getInstance().setScreen(screen.apply(Minecraft.getInstance().screen)));
        return new SettingsPage(views, net.minecraft.Util::getMillis, SettingsViews.Category.LOOK);
    }

    static MenuFrame front() {
        FrontPage front = new FrontPage(FrontPage::look, HoldMenuTree::build, MainMenu::open);
        return new MenuFrame(front, front);
    }

    /** Opened on that page; Back goes to the front page. */
    static Screen at(String page) {
        FrontPage front = new FrontPage(FrontPage::look, HoldMenuTree::build, MainMenu::open);
        MenuPage next = page(page);
        return new MenuFrame(front, next == null ? front : next);
    }

    /** From a page of the menu, so Back comes back here. */
    static void open(String page) {
        Minecraft minecraft = Minecraft.getInstance();
        MenuPage next = minecraft.screen instanceof MenuFrame ? page(page) : null;
        if (next != null) {
            ((MenuFrame) minecraft.screen).open(next);
        } else {
            minecraft.setScreen(at(page));
        }
    }

    /** One job, with the list of jobs behind it. */
    static Screen job(java.util.UUID id) {
        MenuFrame frame = front();
        JobsPage jobs = JobsPage.live();
        frame.open(jobs);
        frame.open(jobs.page(id));
        return frame;
    }

    /** The page of that name, or null when there is none. */
    @Nullable
    private static MenuPage page(String name) {
        MenuPage page = made(name);
        if (page != null) {
            last = name;
        }
        return page;
    }

    @Nullable
    private static MenuPage made(String name) {
        return switch (name) {
            case "build" -> new ToolPage(name, HoldMenuTree.lastBuild(), HoldMenuTree::build, MainMenu::open);
            case "place", "shape", "copy", "swap", "mirror" -> new ToolPage("build", name, HoldMenuTree::build, MainMenu::open);
            case "dig" -> new ToolPage(name, ToolViews.id(MineTool.style()), HoldMenuTree::build, MainMenu::open);
            case "blueprints" -> new BlueprintsPage(new PlanShelf(PacketDistributor::sendToServer), PlanActions::lock, new PlanActions());
            case "wrights", "jobs" -> JobsPage.live();
            case "settings" -> settings();
            case "research" -> new ResearchPage(ResearchPage::found);
            case "hangar" -> new HangarPage(HangarPage::live, PacketDistributor::sendToServer, PlanActions::holds);
            case "learn" -> new LearnPage(PacketDistributor::sendToServer, lesson -> lesson.lock(Minecraft.getInstance().player), () -> Minecraft.getInstance().setScreen(null));
            default -> null;
        };
    }
}
