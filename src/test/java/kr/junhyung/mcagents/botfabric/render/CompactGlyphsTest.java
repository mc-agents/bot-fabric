package kr.junhyung.mcagents.botfabric.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;
import java.util.function.ObjIntConsumer;
import org.junit.jupiter.api.Test;

class CompactGlyphsTest {

    @Test
    void everyGlyphIsFoundAndNothingElseIs() {
        CompactGlyphs<String> glyphs = CompactGlyphs.of(sink -> {
            for (int i = 0; i < 1000; i++) {
                sink.accept("glyph " + i, i * 3);
            }
            sink.accept("last", 0x10FFFF);
        });

        for (int i = 0; i < 1000; i++) {
            assertEquals("glyph " + i, glyphs.get(i * 3));
            assertNull(glyphs.get(i * 3 + 1));
        }
        assertEquals("last", glyphs.get(0x10FFFF));
        assertEquals(1001, glyphs.codepoints().size());
    }

    @Test
    void aFontWithNoGlyphsHasNone() {
        CompactGlyphs<String> glyphs = CompactGlyphs.of(sink -> { });

        assertNull(glyphs.get('a'));
        assertEquals(Set.of(), glyphs.codepoints());
    }

    /** The lookup is a binary search, which answers wrongly rather than failing on unsorted keys. */
    @Test
    void codepointsOutOfOrderAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> CompactGlyphs.of((ObjIntConsumer<String> sink) -> {
            sink.accept("b", 'b');
            sink.accept("a", 'a');
        }));
    }
}
