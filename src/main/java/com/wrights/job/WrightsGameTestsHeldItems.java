package com.wrights.job;

import static com.wrights.job.WrightsGameTestsOrders.*;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.MineLaunch;
import com.wrights.dig.DigMode;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Chunks;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

/** A job that holds something it dug, while its chest, its port or the land goes away. Every item is there once, all the way. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHeldItems {
    private static final int WANT = 5;

    private WrightsGameTestsHeldItems() {
    }

    /** A port, a chest and a vein, each in the chunk it is given, and a bag full of dirt. */
    private static final class Site {
        final Camp camp;
        final boolean order;
        final ChunkPos dig;
        BlockPos chest;
        BuildJob job;
        /** Raw iron that the test took away. */
        int taken;

        /** @param digAt how many chunks from the port the vein lies, and {@code chestAt} the same for the chest */
        Site(GameTestHelper helper, int number, boolean order, int digAt, int chestAt) {
            this.order = order;
            camp = camp(helper, number, 2);
            ResearchLedger.get(camp.level.getServer()).finish(camp.id, ResearchNode.MINING);
            dig = new ChunkPos(Chunks.x(camp.middle) + digAt, Chunks.z(camp.middle));
            chest = chestAt(camp.at.pos()).offset(chestAt * 16, 0, 0);
            hold(true);
            if (chestAt != 0) {
                camp.level.removeBlock(chestAt(camp.at.pos()), false);
                camp.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                camp.port.setSupplyChest(chest);
            }
            for (int slot = 1; slot < 36; slot++) {
                Players.items(camp.player.getInventory()).set(slot, new ItemStack(Items.DIRT, 64));
            }
            fill();
            for (int i = 0; i < VEIN; i++) {
                camp.level.setBlockAndUpdate(ore(i), Blocks.IRON_ORE.defaultBlockState());
            }
            if (order) {
                survey(camp, 2);
            }
        }

        void hold(boolean on) {
            for (ChunkPos chunk : List.of(dig, Chunks.at(chest))) {
                if (chunk.getChessboardDistance(camp.middle) > 1) {
                    camp.hold(chunk, on);
                }
            }
        }

        BlockPos ore(int index) {
            return dig.getBlockAt(4 + index % 6, 94 + index / 6, 8);
        }

        @Nullable
        Container chest() {
            return camp.level.isLoaded(chest) && camp.level.getBlockEntity(chest) instanceof Container there ? there : null;
        }

        /** The chest is full of dirt. */
        void fill() {
            Container chest = chest();
            taken += chest.countItem(Items.RAW_IRON);
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, new ItemStack(Items.DIRT, 64));
            }
        }

        /** The chest has no free slot, but a stack of raw iron that is not full. */
        void half() {
            chest().setItem(0, new ItemStack(Items.RAW_IRON, 40));
            taken -= 40;
        }

        /** What the test took lies in the chest again, and there is room beside it. An order counts what is in stock. */
        void giveBack() {
            chest().setItem(0, new ItemStack(Items.RAW_IRON, taken));
            taken = 0;
        }

        void ready() {
            camp.check(awake(camp) && (!order || camp.count(camp.middle, IRON) == VEIN), "Not ready");
        }

        void start() {
            if (order) {
                camp.check(order(camp, camp.at, DigMode.KEEP, Map.of(IRON, WANT)), "No order was made");
                return;
            }
            MineLaunch.mine(camp.player, new BlueprintPayloads.MineArea(ore(0), ore(VEIN - 1), BlueprintPayloads.MineArea.QUARRY, DigMode.KEEP, 0, false));
            camp.check(running() != null, "The quarry did not start");
        }

        @Nullable
        BuildJob running() {
            return SchematicLibrary.get(camp.level.getServer()).jobsFor(camp.id).stream().filter(each -> !each.finished()).findFirst().orElse(null);
        }

        int dug() {
            return (int) java.util.stream.IntStream.range(0, VEIN).filter(i -> !camp.level.getBlockState(ore(i)).is(Blocks.IRON_ORE)).count();
        }

        int held() {
            return job.allHeld().stream().mapToInt(ItemStack::getCount).sum();
        }

        int ground() {
            return camp.level.getEntitiesOfClass(ItemEntity.class, new AABB(camp.at.pos()).inflate(80), each -> each.getItem().is(Items.RAW_IRON)).stream().mapToInt(each -> each.getItem().getCount()).sum();
        }

        int bag() {
            return camp.player.getInventory().countItem(Items.RAW_IRON);
        }

        String where(int dug) {
            Container chest = chest();
            return "dug " + dug + ", held " + held() + ", chest " + (chest == null ? "gone" : chest.countItem(Items.RAW_IRON)) + ", taken " + taken + ", bag " + bag() + ", ground " + ground()
                    + ", waits " + job.waitKind() + ", queued " + job.queued() + ", hands " + job.hands().size() + ", finished " + job.finished() + (order(camp) == null ? "" : ", the order says " + order(camp).text().getString());
        }

        /** Everything that is dug is somewhere, and once. */
        void exact(int dug) {
            Container chest = chest();
            camp.check(dug == held() + (chest == null ? 0 : chest.countItem(Items.RAW_IRON)) + taken + bag() + ground(), "Not all is there once: " + where(dug));
        }

        void over() {
            hold(false);
            WrightsGameTestsOrders.over(camp);
        }
    }

    /** Digs until {@code dug} blocks are gone and the last one finds the chest full, so that the job holds it. */
    private static net.minecraft.gametest.framework.GameTestSequence holds(GameTestHelper helper, Site site, int dug) {
        boolean[] full = {false};
        Consumer<BlockDropsEvent> fills = event -> {
            if (!full[0] && Chunks.at(event.getPos()).equals(site.dig) && event.getState().is(Blocks.IRON_ORE) && site.dug() == dug - 1) {
                full[0] = true;
                site.fill();
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockDropsEvent.class, fills);
        return helper.startSequence()
                .thenWaitUntil(site::ready)
                .thenExecute(() -> {
                    site.chest().setItem(0, ItemStack.EMPTY);
                    site.start();
                })
                .thenWaitUntil(() -> {
                    site.job = site.running() == null ? site.job : site.running();
                    site.camp.check(full[0], "Dug " + site.dug() + (site.job == null ? "" : ", " + site.where(site.dug())));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(fills);
                    site.camp.check(site.held() == 1 && site.dug() == dug, "It holds nothing: " + site.where(site.dug()));
                    site.exact(dug);
                    says(site, BuildJob.WAIT_CHEST_FULL);
                });
    }

    private static void says(Site site, int kind) {
        site.camp.check(site.job.waitKind() == kind && !site.job.finished(), "It does not say " + kind + ": " + site.where(site.dug()));
    }

    private static void done(Site site) {
        int all = site.order ? WANT : VEIN;
        site.camp.check(site.running() == null && site.dug() == all, "It goes on: " + site.where(site.dug()));
        site.exact(all);
        site.camp.check(site.held() == 0 && site.ground() == 0, "Not put away: " + site.where(all));
    }

    /** Only half a stack has room, from the start: that is enough to dig. */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void aHalfFullStackIsRoomEnoughToDig(GameTestHelper helper) {
        Site site = new Site(helper, 700, false, 0, 0);
        helper.startSequence()
                .thenWaitUntil(site::ready)
                .thenExecute(() -> {
                    site.half();
                    site.start();
                    site.job = site.running();
                })
                .thenWaitUntil(() -> done(site))
                .thenExecute(site::over)
                .thenSucceed();
    }

    /** The last item fits on a stack that is not full. The job is over then, and lets its wrights go. */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void theLastItemGoesOnAHalfFullStack(GameTestHelper helper) {
        lets(helper, 710, VEIN, site -> site.half());
    }

    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void theLastItemTakesTheOnlyFreeSlot(GameTestHelper helper) {
        lets(helper, 720, VEIN, site -> site.chest().setItem(3, ItemStack.EMPTY));
    }

    /** It was paused while it waited to dig a block that is gone now. */
    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void theLastItemIsPutAwayAlsoWhenTheJobWaitedBefore(GameTestHelper helper) {
        lets(helper, 725, VEIN, site -> {
            site.job.portWaits.put(site.camp.at.pos(), new BuildJob.PortWait(BuildJob.WAIT_CHEST_FULL, List.of(new ItemStack(Items.DIAMOND))));
            site.chest().setItem(3, ItemStack.EMPTY);
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 1800)
    public static void anItemHeldMidwayTakesTheOnlyFreeSlotAndTheRestFollows(GameTestHelper helper) {
        lets(helper, 730, 4, site -> site.chest().setItem(3, ItemStack.EMPTY));
    }

    private static void lets(GameTestHelper helper, int number, int dug, Consumer<Site> room) {
        Site site = new Site(helper, number, false, 0, 0);
        holds(helper, site, dug)
                .thenExecute(() -> room.accept(site))
                .thenWaitUntil(() -> done(site))
                .thenExecute(site::over)
                .thenSucceed();
    }

    // ------------------------------------------------------------------ the chest goes

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aQuarryKeepsWhatItHoldsWhenItsChestIsBroken(GameTestHelper helper) {
        chestBroken(helper, 740, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void anOrderKeepsWhatItHoldsWhenItsChestIsBroken(GameTestHelper helper) {
        chestBroken(helper, 750, true);
    }

    private static void chestBroken(GameTestHelper helper, int number, boolean order) {
        Site site = new Site(helper, number, order, 0, 0);
        holds(helper, site, 4)
                .thenExecute(() -> {
                    site.chest().clearContent();
                    site.camp.level.removeBlock(site.chest, false);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    site.camp.check(site.held() == 1 && site.dug() == 4, "It dug or lost something: " + site.where(site.dug()));
                    site.exact(4);
                    says(site, BuildJob.WAIT_CHEST_GONE);
                    site.camp.level.setBlockAndUpdate(site.chest, Blocks.CHEST.defaultBlockState());
                    site.camp.port.setSupplyChest(site.chest);
                    site.giveBack();
                })
                .thenWaitUntil(() -> done(site))
                .thenExecute(site::over)
                .thenSucceed();
    }

    // ------------------------------------------------------------------ the port goes

    /** Its wrights have nowhere to live. What it holds goes to the bag as soon as that has room. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void whatIsHeldGoesToTheBagWhenThePortIsBroken(GameTestHelper helper) {
        portBroken(helper, 760, false, VEIN, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aQuarryGoesOnFromANewPort(GameTestHelper helper) {
        portBroken(helper, 770, false, 4, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theLastItemIsPutAwayFromANewPort(GameTestHelper helper) {
        portBroken(helper, 780, false, VEIN, true);
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void anOrderGoesOnWhenItsPortIsPutBack(GameTestHelper helper) {
        portBroken(helper, 790, true, 4, true);
    }

    private static void portBroken(GameTestHelper helper, int number, boolean order, int dug, boolean back) {
        Site site = new Site(helper, number, order, 0, 0);
        BlockPos at = site.camp.at.pos();
        // The same wrights live in the new port, as when they are put back in it.
        com.wrights.drone.Swarm[] crew = {null};
        holds(helper, site, dug)
                .thenExecute(() -> {
                    crew[0] = site.camp.port.swarm();
                    site.camp.level.destroyBlock(at, true, site.camp.player);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    site.camp.check(site.held() == 1 && site.dug() == dug, "It dug or lost something: " + site.where(site.dug()));
                    site.exact(dug);
                    says(site, BuildJob.WAIT_FULL);
                    if (!back) {
                        Players.items(site.camp.player.getInventory()).set(20, ItemStack.EMPTY);
                        return;
                    }
                    site.camp.level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                    var port = (WrightportBlockEntity) site.camp.level.getBlockEntity(at);
                    port.assignOwner(site.camp.id, "Holder");
                    port.setSupplyChest(site.chest);
                    port.setSwarm(crew[0]);
                    port.energyStorage().loadAmount(1_000_000);
                    site.giveBack();
                })
                .thenWaitUntil(() -> done(site))
                .thenExecute(site::over)
                .thenSucceed();
    }

    // ------------------------------------------------------------------ the land is not loaded

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void whatIsHeldIsThereAfterTheDigSiteWasUnloaded(GameTestHelper helper) {
        unloaded(helper, 800, false, 3, 0);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void whatIsHeldIsThereAfterTheChestWasUnloaded(GameTestHelper helper) {
        unloaded(helper, 810, false, 0, 3);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void whatIsHeldIsThereAfterBothWereUnloaded(GameTestHelper helper) {
        unloaded(helper, 820, false, 3, -3);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void whatAnOrderHoldsIsThereAfterTheChestWasUnloaded(GameTestHelper helper) {
        unloaded(helper, 830, true, 0, 3);
    }

    /** The port itself stays: a job that waits looks at its port all the time, and that keeps its chunk. */
    private static void unloaded(GameTestHelper helper, int number, boolean order, int digAt, int chestAt) {
        Site site = new Site(helper, number, order, digAt, chestAt);
        BlockPos home = site.camp.player.blockPosition();
        java.util.function.BooleanSupplier gone = () -> (digAt == 0 || !site.camp.level.isLoaded(site.ore(0))) && (chestAt == 0 || !site.camp.level.isLoaded(site.chest));
        holds(helper, site, 4)
                .thenExecute(() -> {
                    BlockPos away = helper.absolutePos(BlockPos.ZERO);
                    Players.teleport(site.camp.player, site.camp.level, away.getX(), 200, away.getZ(), 0, 0);
                    site.camp.hold(false);
                    site.hold(false);
                    site.camp.hold(site.camp.middle, true);
                })
                .thenWaitUntil(() -> site.camp.check(gone.getAsBoolean(), "It stays loaded"))
                .thenIdle(200)
                .thenExecute(() -> {
                    site.camp.check(gone.getAsBoolean(), "It is loaded again");
                    site.camp.check(site.held() == 1, "It holds something else: " + site.where(4));
                    says(site, chestAt == 0 ? BuildJob.WAIT_CHEST_FULL : BuildJob.WAIT_CHUNK);
                    site.camp.hold(true);
                    site.hold(true);
                    Players.teleport(site.camp.player, site.camp.level, home.getX(), home.getY(), home.getZ(), 0, 0);
                })
                .thenWaitUntil(() -> site.camp.check(awake(site.camp) && site.chest() != null && site.camp.level.isLoaded(site.ore(0)), "Not loaded again"))
                .thenExecute(() -> {
                    site.exact(4);
                    site.giveBack();
                })
                .thenWaitUntil(() -> done(site))
                .thenExecute(site::over)
                .thenSucceed();
    }
}
