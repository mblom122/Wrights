package com.wrights.client;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.wrights.WrightsClientConfig;
import com.wrights.learn.Lesson;

/** Makes the main menu and knows which page each name opens. */
final class MainMenu {
    /** The page that was open when the menu was closed, with those behind it, or null when it was the front page. */
    @Nullable
    private static MenuTrail<MenuPage> last;

    private MainMenu() {
    }

    /** What the menu key opens. */
    static Screen key() {
        if (!WrightsClientConfig.menuIntroSeen()) {
            FrontPage front = frontPage();
            return new MenuFrame(front, new OfferPage(() -> {
                if (Minecraft.getInstance().screen instanceof MenuFrame frame) {
                    frame.swap(page("learn"));
                }
            }, () -> WrightsClientConfig.setMenuIntroSeen(true)));
        }
        return again(WrightsClientConfig.MENU_RETURN.get());
    }

    /** The page that was open last, or the closest one before it that can still be shown. Without that setting the front page. */
    static MenuFrame again(boolean remember) {
        if (remember && last != null) {
            last.cut(MenuPage::gone);
            if (!last.atFront()) {
                return new MenuFrame(last);
            }
        }
        return front();
    }

    /** The menu was closed there. */
    static void left(MenuTrail<MenuPage> trail) {
        if (trail.now() instanceof CrewAskPage) {
            // That is a question before a job, and not a place the player went to.
            return;
        }
        last = trail.atFront() ? null : trail;
    }

    /** Another world, so nothing was left there. */
    static void forget() {
        last = null;
        StorageTool.forget();
    }

    private static FrontPage frontPage() {
        return new FrontPage(FrontPage::look, () -> FrontPage.pads(HoldMenuTree.build(), StorageTool.allowed() || com.wrights.WrightsConfig.allowScan()), () -> Integer.bitCount(LearnState.news(MainMenu::lock)), MainMenu::open);
    }

    /** Why the player cannot take that lesson yet, or null. */
    @Nullable
    static Component lock(Lesson lesson) {
        return lesson.lock(Minecraft.getInstance().player);
    }

    private static SettingsPage settings() {
        SettingsViews views = new SettingsViews(PacketDistributor::sendToServer, () -> Minecraft.getInstance().player != null && Minecraft.getInstance().player.getAbilities().instabuild
                && !Minecraft.getInstance().player.isSpectator(),
                screen -> Minecraft.getInstance().setScreen(screen.apply(Minecraft.getInstance().screen)));
        return new SettingsPage(views, net.minecraft.Util::getMillis, SettingsViews.Category.LOOK);
    }

    static MenuFrame front() {
        FrontPage front = frontPage();
        return new MenuFrame(front, front);
    }

    /** Opened on that page; Back goes to the front page. */
    static Screen at(String page) {
        FrontPage front = frontPage();
        MenuPage next = page(page);
        return new MenuFrame(front, next == null ? front : next);
    }

    /** From a page of the menu, so Back comes back here. */
    static void open(String page) {
        if (page.equals("link_now")) {
            LinkPage.link();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        MenuPage next = minecraft.screen instanceof MenuFrame ? page(page) : null;
        if (next != null) {
            ((MenuFrame) minecraft.screen).open(next);
        } else {
            minecraft.setScreen(at(page));
        }
    }

    /** The research map with that project's card open. */
    static Screen research(com.wrights.research.ResearchNode node) {
        MenuFrame frame = front();
        ResearchPage page = new ResearchPage(ResearchPage::found);
        frame.open(page);
        page.showFirst(node);
        return frame;
    }

    /** Who goes on that kind of job; Back goes to the front page. */
    static Screen who(com.wrights.crew.JobType kind) {
        return new MenuFrame(frontPage(), CrewPage.live(CrewPage.View.WRIGHTS).on(CrewPage.View.JOBS, kind));
    }

    /** One job, with the list of jobs behind it. */
    static Screen job(java.util.UUID id) {
        MenuFrame frame = front();
        JobsPage jobs = JobsPage.live();
        frame.open(jobs);
        frame.open(jobs.page(id));
        return frame;
    }

    /** The chests of one placed port's net; Back goes to the front page. */
    static Screen storage(net.minecraft.core.GlobalPos port) {
        FrontPage front = frontPage();
        return new MenuFrame(front, StoragePage.live(port));
    }

    /** The ores round one placed port; Back goes to the front page. */
    static Screen ores(net.minecraft.core.GlobalPos port) {
        return new MenuFrame(frontPage(), OreMapPage.live(port));
    }

    /** The page of that name, or null when there is none. */
    @Nullable
    private static MenuPage page(String name) {
        return switch (name) {
            case "build" -> new ToolPage(name, HoldMenuTree.lastBuild(), HoldMenuTree::build, MainMenu::open);
            case "place", "shape", "copy", "swap", "mirror", "carry" -> new ToolPage("build", name, HoldMenuTree::build, MainMenu::open);
            case "dig" -> new ToolPage(name, ToolViews.id(HoldMenuTree.lastDig()), HoldMenuTree::build, MainMenu::open);
            case "blueprints" -> new BlueprintsPage(new PlanShelf(PacketDistributor::sendToServer), PlanActions::lock, new PlanActions());
            case "wrights" -> CrewPage.live(CrewPage.View.WRIGHTS);
            case "stock" -> new StockPage();
            case "link" -> new LinkPage(PacketDistributor::sendToServer, PlanActions::holds);
            case "jobs" -> JobsPage.live();
            case "storage" -> StorageTool.lockedKey() == null ? StoragePage.live(null) : null;
            case "ore_map" -> OreMapPage.locked() == null ? OreMapPage.live(null) : null;
            case "ore_orders" -> OreOrderPage.locked() == null ? OreOrdersPage.live() : null;
            case "routines" -> RoutinesPage.live();
            case "logistics" -> StorageTool.lockedKey() == null ? LogisticsPage.live() : null;
            case "harvest" -> HarvestListPage.live();
            case "harvest_tool" -> RoutineTabs.harvestTool();
            case "settings" -> settings();
            case "research" -> new ResearchPage(ResearchPage::found);
            case "hangar" -> new HangarPage(HangarPage::live, PacketDistributor::sendToServer, PlanActions::carries);
            case "learn" -> new LearnPage(PacketDistributor::sendToServer, MainMenu::lock, () -> Minecraft.getInstance().setScreen(null));
            default -> null;
        };
    }
}
