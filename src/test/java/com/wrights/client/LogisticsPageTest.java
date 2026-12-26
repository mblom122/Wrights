package com.wrights.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.contents.TranslatableContents;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.wrights.TestConfigs;
import com.wrights.logistics.StorageBoard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogisticsPageTest {
    private StorageBoard.Counts counts;
    private int asked;
    private final List<String> went = new ArrayList<>();
    private final LogisticsPage page = new LogisticsPage(() -> counts, () -> asked++, went::add);

    @BeforeEach
    void fresh() {
        TestConfigs.fresh();
    }

    private String key(LogisticsPage.Kind kind) {
        return ((TranslatableContents) page.state(kind).getContents()).getKey();
    }

    @Test
    void eachKindSaysForHowManyChestsItRuns() {
        assertEquals("menu.wrights.storage_asking", key(LogisticsPage.Kind.DUMP));
        MenuChecks.page(ToolPageTest.parts(page).all());
        counts = new StorageBoard.Counts(1, 0, false, List.of(1, 5, 0, 3, 0));
        MenuChecks.page(ToolPageTest.parts(page).all());
        assertEquals("menu.wrights.logistics_dump_one", key(LogisticsPage.Kind.DUMP));
        assertEquals("menu.wrights.logistics_request_many", key(LogisticsPage.Kind.REQUEST));
        assertEquals("menu.wrights.logistics_none_machine", key(LogisticsPage.Kind.MACHINE));
    }

    @Test
    void itAsksOnceASecondAndLeadsToStorage() {
        for (int i = 0; i < StoragePage.ASK_TICKS + 1; i++) {
            page.tick();
        }
        assertEquals(2, asked);
        ToolPageTest.part(ToolPageTest.parts(page), "storage").click().run();
        assertEquals(List.of("storage"), went);
        assertTrue(ToolPageTest.parts(page).all().stream().anyMatch(part -> part.id().equals("tab/logistics")));
    }
}
