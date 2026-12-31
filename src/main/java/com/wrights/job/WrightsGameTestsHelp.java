package com.wrights.job;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.BlockEntity;

/** What the tests ask of the game in another way in each version. */
public final class WrightsGameTestsHelp {
    private WrightsGameTestsHelp() {
    }

    /** The block's contents, in the test's own coordinates. */
    @SuppressWarnings("unchecked")
    public static <T extends BlockEntity> T blockEntity(GameTestHelper helper, BlockPos pos) {
        return (T) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    /** To throw when a test has failed. */
    public static GameTestAssertException wrong(String message) {
        //? if >=26.1 {
        /*return new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
        *///?} else {
        return WrightsGameTestsHelp.wrong(message);
        //?}
    }
}
