package com.wrights.network;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import org.junit.jupiter.api.Test;

import com.wrights.crew.CrewChoice;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.HaulKind;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoute.Much;
import com.wrights.network.LogisticsPayloads.Ask;
import com.wrights.network.LogisticsPayloads.KindSet;
import com.wrights.network.LogisticsPayloads.RouteSet;
import com.wrights.network.LogisticsPayloads.RoutesControl;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LogisticsPayloadsTest {
    private static final CrewChoice SOME = new CrewChoice(CrewChoice.Mode.ONLY, Set.of(new UUID(4, 4)), Set.of(), false);

    private static GlobalPos at(int x) {
        return GlobalPos.of(Level.NETHER, new BlockPos(x, -20, -7));
    }

    private static HaulRoute route(GlobalPos from, Much much) {
        return new HaulRoute(new UUID(1, 2), new UUID(3, 4), "Iron to the furnace", from, at(9), List.of(Rule.take(ResourceLocation.parse("minecraft:raw_iron")),
                Rule.takeTag(ResourceLocation.parse("c:ores"))), much, 32, SOME, 2, true, at(0));
    }

    private static <T> T sent(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        codec.encode(buf, value);
        T back = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "Bytes were left over");
        return back;
    }

    @Test
    void everyKindOfRouteArrivesAsItWas() {
        for (Much much : Much.values()) {
            for (GlobalPos from : new GlobalPos[] {at(3), null}) {
                RouteSet set = new RouteSet(route(from, much));
                assertEquals(set, sent(RouteSet.STREAM_CODEC, set));
            }
        }
    }

    @Test
    void whatThePlayerAsksForArrives() {
        assertEquals(new Ask(Optional.of(at(2))), sent(Ask.STREAM_CODEC, new Ask(Optional.of(at(2)))));
        KindSet kind = new KindSet(at(1), HaulKind.MACHINE, true, SOME);
        assertEquals(kind, sent(KindSet.STREAM_CODEC, kind));
        for (int action : new int[] {RoutesControl.PAUSE, RoutesControl.RESUME, RoutesControl.DELETE, RoutesControl.UP, RoutesControl.DOWN}) {
            RoutesControl control = new RoutesControl(List.of(new UUID(1, 1), new UUID(2, 2)), action);
            assertEquals(control, sent(RoutesControl.STREAM_CODEC, control));
        }
    }

    @Test
    void aRouteWithSeveralBlocksAndSidesArrives() {
        RouteSet set = new RouteSet(new HaulRoute(new UUID(1, 2), new UUID(3, 4), "Many", List.of(new HaulRoute.End(at(1), 1), new HaulRoute.End(at(2))),
                List.of(new HaulRoute.End(at(3), 34), new HaulRoute.End(at(4)), new HaulRoute.End(at(5), 2)), List.of(), Much.ALL, 1, SOME, 0, false, at(0)));
        assertEquals(set, sent(RouteSet.STREAM_CODEC, set));
    }
}
