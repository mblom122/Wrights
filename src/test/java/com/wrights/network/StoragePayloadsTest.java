package com.wrights.network;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;

import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestRole;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StoragePayloadsTest {
    private static final BlockPos POS = new BlockPos(-12, 70, 345);
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation COAL = ResourceLocation.parse("minecraft:coal");
    private static final ResourceLocation ORES = ResourceLocation.parse("c:ores");

    private static <T> T sent(StreamCodec<FriendlyByteBuf, T> codec, T value) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(buf, value);
        T back = codec.decode(buf);
        assertEquals(0, buf.readableBytes(), "Bytes were left over");
        return back;
    }

    @Test
    void aRoleAndNoTagBothArrive() {
        for (ChestRole role : ChestRole.values()) {
            assertEquals(new StoragePayloads.SetRole(POS, role), sent(StoragePayloads.SetRole.STREAM_CODEC, new StoragePayloads.SetRole(POS, role)));
        }
        assertNull(sent(StoragePayloads.SetRole.STREAM_CODEC, new StoragePayloads.SetRole(POS, null)).role());
    }

    @Test
    void aFilterArrivesWithItsItemsAndTagsInOrder() {
        var filter = new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, List.of(IRON, COAL), List.of(ORES));
        assertEquals(filter, sent(StoragePayloads.SetFilter.STREAM_CODEC, filter));
        var remember = new StoragePayloads.SetFilter(POS, ChestFilter.Mode.REMEMBER, List.of(), List.of());
        assertEquals(remember, sent(StoragePayloads.SetFilter.STREAM_CODEC, remember));
    }

    @Test
    void aFilterWithTooManyNamesIsCut() {
        List<ResourceLocation> many = new ArrayList<>();
        for (int i = 0; i < StoragePayloads.MAX_NAMES + 20; i++) {
            many.add(ResourceLocation.parse("minecraft:item_" + i));
        }
        var back = sent(StoragePayloads.SetFilter.STREAM_CODEC, new StoragePayloads.SetFilter(POS, ChestFilter.Mode.PICK, many, List.of()));
        assertEquals(many.subList(0, StoragePayloads.MAX_NAMES), back.items());
    }

    @Test
    void aWantedCountAndAPriorityArrive() {
        assertEquals(new StoragePayloads.SetWant(POS, COAL, 64), sent(StoragePayloads.SetWant.STREAM_CODEC, new StoragePayloads.SetWant(POS, COAL, 64)));
        assertEquals(StoragePayloads.MAX_COUNT,
                sent(StoragePayloads.SetWant.STREAM_CODEC, new StoragePayloads.SetWant(POS, COAL, Integer.MAX_VALUE)).count());
        assertEquals(new StoragePayloads.SetPriority(POS, -3), sent(StoragePayloads.SetPriority.STREAM_CODEC, new StoragePayloads.SetPriority(POS, -3)));
    }

    @Test
    void thePlayersTagsArriveWithEveryKindOfFilter() {
        Map<ResourceLocation, Integer> wanted = new LinkedHashMap<>();
        wanted.put(COAL, 64);
        wanted.put(IRON, 16);
        var tags = new StoragePayloads.Tags(List.of(
                new StoragePayloads.TagView(POS, Optional.of(POS.east()), ChestRole.STORAGE, ChestFilter.pick(List.of(IRON), List.of(ORES)), 2),
                new StoragePayloads.TagView(POS.above(), Optional.empty(), ChestRole.STORAGE, ChestFilter.remember(List.of(COAL, IRON)), 0),
                new StoragePayloads.TagView(POS.below(), Optional.empty(), ChestRole.STORAGE, ChestFilter.remember(List.of()), 0),
                new StoragePayloads.TagView(POS.north(), Optional.empty(), ChestRole.DUMP, ChestFilter.any(), -1),
                new StoragePayloads.TagView(POS.south(), Optional.empty(), ChestRole.REQUEST, ChestFilter.request(wanted), 0),
                new StoragePayloads.TagView(POS.west(), Optional.empty(), ChestRole.REQUEST, ChestFilter.request(Map.of()), 0)));
        assertEquals(tags, sent(StoragePayloads.Tags.STREAM_CODEC, tags));
    }

    @Test
    void noMoreTagsThanTheCapAreSent() {
        List<StoragePayloads.TagView> many = new ArrayList<>();
        for (int i = 0; i < StoragePayloads.MAX_TAGS + 10; i++) {
            many.add(new StoragePayloads.TagView(POS.above(i), Optional.empty(), ChestRole.SUPPLY, ChestFilter.any(), 0));
        }
        assertEquals(many.subList(0, StoragePayloads.MAX_TAGS), sent(StoragePayloads.Tags.STREAM_CODEC, new StoragePayloads.Tags(many)).tags());
    }
}
