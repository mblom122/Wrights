package com.wrights.job;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import com.wrights.blueprint.BlueprintActions;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads.CapturePick;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Corner 1, corner 2, and the copy hangs at the crosshair: the whole chain, with a player who is really on the server. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsCopyPaste {
    private static final BlockPos A = new BlockPos(0, 1, 0);
    private static final BlockPos B = new BlockPos(1, 1, 0);
    private static final BlockPos TO = new BlockPos(0, 1, 2);

    private WrightsGameTestsCopyPaste() {
    }

    /** A creative player with a controller in hand and the Copy tool out. */
    private static final class Copier {
        final GameTestHelper helper;
        final ServerPlayer player;

        Copier(GameTestHelper helper) {
            this.helper = helper;
            var server = helper.getLevel().getServer();
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "Copier"), false);
            player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.CREATIVE);
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 3, 1.5));
            Players.teleport(player, helper.getLevel(), at.x, at.y, at.z, 0, 0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(2, 2, 2))) {
                helper.setBlock(pos, Blocks.AIR);
            }
            helper.setBlock(A, Blocks.STONE);
            helper.setBlock(B, Blocks.GOLD_BLOCK);
            session().setInstantJobs(true);
            BlueprintActions.startCapture(player);
        }

        BlueprintSessions.BlueprintSession session() {
            return BlueprintSessions.get(player);
        }

        SchematicLibrary library() {
            return SchematicLibrary.get(player.level().getServer());
        }

        void pick(BlockPos pos, int action) {
            BlueprintActions.pick(player, helper.absolutePos(pos), action);
        }

        void copy() {
            BlueprintActions.quickCopy(player, true, true, false, false, false);
        }

        void save(String name) {
            BlueprintActions.saveSession(player, name, true, false, false, false, true, false, false);
        }

        void copyBoth() {
            pick(A, CapturePick.CORNER);
            pick(B, CapturePick.SECOND);
            copy();
        }

        void paste() {
            Schematic copy = session().draft();
            BlueprintActions.launch(player, session().buildId(), helper.absolutePos(TO), copy.sizeX(), copy.sizeY(), copy.sizeZ(), 0, 0, 0);
        }

        /** What is saved as a blueprint from this place, by anyone. */
        List<Schematic> blueprints() {
            BlockPos min = helper.absolutePos(BlockPos.ZERO);
            return library().schematics().stream().filter(s -> !s.ephemeral() && s.hasSource() && s.sourceMin().closerThan(min, 6)).toList();
        }

        boolean mode(BlueprintSessions.Mode mode) {
            return session().mode() == mode;
        }

        void corners(BlockPos a, BlockPos b, String when) {
            check(mode(BlueprintSessions.Mode.CAPTURE), when + ": the mode is " + session().mode());
            check(java.util.Objects.equals(session().cornerA(), a == null ? null : helper.absolutePos(a)), when + ": corner 1 is " + session().cornerA());
            check(java.util.Objects.equals(session().cornerB(), b == null ? null : helper.absolutePos(b)), when + ": corner 2 is " + session().cornerB());
        }

        void check(boolean ok, String what) {
            if (!ok) {
                leave();
                helper.fail(what);
            }
        }

        void copyInHand() {
            check(mode(BlueprintSessions.Mode.BUILD), "The mode is " + session().mode());
            check(session().copyInHand() && session().draft() != null && session().draft().blockCount() == 2, "The copy is not in hand");
        }

        void pasted(Block first, Block second) {
            check(helper.getBlockState(TO).is(first) && helper.getBlockState(TO.east()).is(second),
                    "There: " + helper.getBlockState(TO) + " and " + helper.getBlockState(TO.east()));
        }

        void leave() {
            for (BuildJob job : List.copyOf(library().jobsFor(player.getUUID()))) {
                library().removeJob(job);
            }
            for (Schematic made : blueprints()) {
                library().removeSchematic(made.id());
            }
            player.level().getServer().getPlayerList().remove(player);
        }

        void done() {
            leave();
            helper.succeed();
        }
    }

    @GameTest(template = "test_empty")
    public static void twoCornersGoOnToPasteAndTheCopyStaysInHand(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        helper.startSequence().thenExecuteAfter(5, () -> {
            copier.copyInHand();
            copier.check(copier.blueprints().isEmpty(), "A copy is no blueprint until it is saved");
            copier.paste();
        }).thenExecuteAfter(20, () -> {
            copier.pasted(Blocks.STONE, Blocks.GOLD_BLOCK);
            copier.copyInHand();
            BuildJob job = copier.library().jobsFor(copier.player.getUUID()).stream().filter(BuildJob::hasRefunds).findFirst().orElse(null);
            copier.check(job != null, "The paste can not be undone");
            JobManager.control(copier.player, job.id(), com.wrights.network.BlueprintPayloads.JobControl.UNDO);
        }).thenExecuteAfter(20, () -> {
            copier.pasted(Blocks.AIR, Blocks.AIR);
            copier.copyInHand();
            copier.done();
        });
    }

    @GameTest(template = "test_empty")
    public static void leftClickGoesBackOneStepAtATime(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        helper.startSequence().thenExecuteAfter(5, () -> {
            copier.copyInHand();
            BlueprintActions.copyBack(copier.player);
            copier.corners(A, B, "From paste");
            // And on again: the same box is copied once more.
            copier.copy();
        }).thenExecuteAfter(5, () -> {
            copier.copyInHand();
            BlueprintActions.copyBack(copier.player);
            BlueprintActions.copyBack(copier.player);
            copier.corners(A, null, "Two steps");
            BlueprintActions.copyBack(copier.player);
            copier.corners(null, null, "Three steps");
            BlueprintActions.copyBack(copier.player);
            copier.corners(null, null, "Nothing left to undo");
            copier.done();
        });
    }

    @GameTest(template = "test_empty")
    public static void goingBackWhileItCopiesKeepsTheBox(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        copier.check(copier.mode(BlueprintSessions.Mode.SAVING), "It is not copying");
        BlueprintActions.copyBack(copier.player);
        copier.corners(A, B, "While copying");
        helper.runAfterDelay(5, () -> {
            copier.corners(A, B, "Later");
            copier.check(copier.library().jobsFor(copier.player.getUUID()).isEmpty(), "The copying went on");
            copier.done();
        });
    }

    @GameTest(template = "test_empty")
    public static void anEmptyBoxKeepsTheFirstCorner(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.pick(new BlockPos(0, 2, 0), CapturePick.CORNER);
        copier.pick(new BlockPos(1, 2, 0), CapturePick.SECOND);
        copier.copy();
        helper.runAfterDelay(5, () -> {
            copier.corners(new BlockPos(0, 2, 0), null, "Nothing in the box");
            copier.pick(A, CapturePick.SECOND);
            copier.copy();
            helper.runAfterDelay(5, () -> {
                copier.check(copier.mode(BlueprintSessions.Mode.BUILD) && copier.session().draft().blockCount() == 1, "The new corner 2 did not copy");
                copier.done();
            });
        });
    }

    @GameTest(template = "test_empty")
    public static void aBoxTooBigOrTooFarKeepsTheFirstCorner(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.pick(A, CapturePick.CORNER);
        copier.pick(A.east(WrightsConfig.MAX_AXIS.getAsInt() + 5), CapturePick.SECOND);
        copier.copy();
        copier.corners(A, null, "Too big");
        copier.pick(B, CapturePick.SECOND);
        Vec3 home = copier.player.position();
        copier.player.setPos(home.x, home.y + WrightsConfig.MAX_RANGE.getAsInt() * 2 + 50, home.z);
        copier.copy();
        copier.corners(A, B, "Too far");
        copier.player.setPos(home.x, home.y, home.z);
        copier.copy();
        helper.runAfterDelay(5, () -> {
            copier.copyInHand();
            copier.done();
        });
    }

    @GameTest(template = "test_empty")
    public static void anotherToolBetweenTheCornersStartsOver(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.pick(A, CapturePick.CORNER);
        BlueprintActions.cancel(copier.player);
        // The late clicks of the old tool do nothing.
        copier.pick(B, CapturePick.SECOND);
        copier.copy();
        copier.check(copier.mode(BlueprintSessions.Mode.NONE), "The old tool went on");
        BlueprintActions.startCapture(copier.player);
        copier.corners(null, null, "Back again");
        // And another tool while it copies.
        copier.copyBoth();
        BlueprintActions.cancel(copier.player);
        helper.runAfterDelay(5, () -> {
            copier.check(copier.mode(BlueprintSessions.Mode.NONE), "The copy came anyway");
            copier.check(copier.blueprints().isEmpty(), "It left a blueprint behind");
            copier.done();
        });
    }

    @GameTest(template = "test_empty")
    public static void theBoxAndOneBlockGoOnToPasteToo(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.pick(A, CapturePick.BOX_BEGIN);
        copier.pick(A, CapturePick.BOX_COMMIT);
        copier.copy();
        helper.runAfterDelay(5, () -> {
            copier.check(copier.session().copyInHand() && copier.session().draft().blockCount() == 1, "One block was not copied");
            copier.done();
        });
    }

    /** Move needs its box: with nothing in it, the box stays where it is. */
    @GameTest(template = "test_empty")
    public static void movingToAnEmptyPlaceKeepsTheBox(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.pick(new BlockPos(0, 2, 0), CapturePick.CORNER);
        copier.pick(new BlockPos(1, 2, 0), CapturePick.SECOND);
        BlueprintActions.quickCopy(copier.player, true, true, false, false, true);
        helper.runAfterDelay(5, () -> {
            copier.corners(new BlockPos(0, 2, 0), new BlockPos(1, 2, 0), "Empty move");
            copier.done();
        });
    }

    @GameTest(template = "test_empty")
    public static void aCopyInHandIsSavedAsABlueprintOnce(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        helper.runAfterDelay(5, () -> {
            copier.copyInHand();
            copier.save("My tower");
            copier.save("My tower");
            copier.check(copier.blueprints().size() == 1, "Saved " + copier.blueprints().size() + " times");
            Schematic saved = copier.blueprints().get(0);
            copier.check(saved.blockCount() == 2 && saved.name().equals("My tower"), "Saved " + saved.name() + " with " + saved.blockCount());
            copier.copyInHand();
            copier.paste();
            helper.runAfterDelay(20, () -> {
                copier.pasted(Blocks.STONE, Blocks.GOLD_BLOCK);
                BlueprintActions.copyBack(copier.player);
                copier.corners(A, B, "After saving");
                copier.check(copier.blueprints().size() == 1, "Going back took the blueprint");
                copier.done();
            });
        });
    }

    /** The editor for a copy: Cancel gives it back as it was, also what is placed next. */
    @GameTest(template = "test_empty")
    public static void cancellingTheEditorKeepsTheCopyAsItWas(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        helper.runAfterDelay(5, () -> {
            Schematic before = copier.session().draft();
            BlueprintActions.beginEdit(copier.player, before.id());
            BlueprintActions.editCell(copier.player, before.id(), 0, 0, 0, 0, true);
            copier.check(copier.session().draft().blockCount() == 1, "The editor took no block away");
            BlueprintActions.finishEdit(copier.player, false);
            copier.check(copier.session().draft() == before && copier.session().copy().schematic() == before, "The copy is changed");
            copier.copyInHand();
            copier.check(copier.blueprints().isEmpty(), "Cancel saved it");
            copier.paste();
            helper.runAfterDelay(20, () -> {
                copier.pasted(Blocks.STONE, Blocks.GOLD_BLOCK);
                copier.done();
            });
        });
    }

    /** What is changed in the editor is saved with the name, and is what is placed after. The next edit starts from there. */
    @GameTest(template = "test_empty")
    public static void theEditorSavesTheChangedCopyAndPlacingGoesOn(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        helper.runAfterDelay(5, () -> {
            UUID id = copier.session().buildId();
            BlueprintActions.beginEdit(copier.player, id);
            BlueprintActions.setAnchor(copier.player, id, 1, 0, 0);
            copier.save("Changed tower");
            copier.check(copier.blueprints().size() == 1, "Saved " + copier.blueprints().size() + " times");
            Schematic saved = copier.blueprints().get(0);
            copier.check(saved.name().equals("Changed tower") && saved.anchorX() == 1, "Saved " + saved.name() + " with its anchor at " + saved.anchorX());
            copier.check(copier.session().editBaseline() == null, "The editor is still open for the server");
            copier.copyInHand();
            copier.paste();
            helper.runAfterDelay(20, () -> {
                copier.pasted(Blocks.STONE, Blocks.GOLD_BLOCK);
                copier.done();
            });
        });
    }

    /** The hologram is the same one after the save. An empty name keeps the copy's own, and a taken one gets a number. */
    @GameTest(template = "test_empty")
    public static void aSavedCopyKeepsItsHologramAndGetsAFreeName(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        // Tests beside this one save theirs in the same library.
        copier.session().setName("Own " + copier.player.getUUID().toString().substring(0, 8));
        copier.copyBoth();
        String[] first = new String[1];
        helper.startSequence().thenExecuteAfter(5, () -> {
            UUID id = copier.session().buildId();
            String own = copier.session().draft().name();
            copier.save("  ");
            copier.check(copier.blueprints().size() == 1 && !own.isBlank() && copier.blueprints().get(0).name().equals(own), "An empty name did not keep " + own);
            copier.check(id.equals(copier.session().buildId()), "The hologram is another one");
            first[0] = copier.blueprints().get(0).name();
            BlueprintActions.copyBack(copier.player);
            copier.copy();
        }).thenExecuteAfter(5, () -> {
            copier.copyInHand();
            copier.save(first[0]);
            copier.check(copier.blueprints().stream().map(Schematic::name).distinct().count() == 2, "Two blueprints have one name");
            copier.done();
        });
    }

    /** Another tool, and back to the paste tool: the last copy is still there. */
    @GameTest(template = "test_empty")
    public static void theCopyIsStillThereAfterAnotherTool(GameTestHelper helper) {
        Copier copier = new Copier(helper);
        copier.copyBoth();
        helper.runAfterDelay(5, () -> {
            UUID id = copier.session().buildId();
            BlueprintActions.beginBuild(copier.player, null);
            copier.check(!copier.session().copyInHand(), "Shape holds the copy");
            BlueprintActions.beginBuild(copier.player, id);
            copier.copyInHand();
            copier.done();
        });
    }
}
