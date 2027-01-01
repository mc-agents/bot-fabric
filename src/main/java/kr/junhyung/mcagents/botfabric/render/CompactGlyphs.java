package kr.junhyung.mcagents.botfabric.render;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.util.Arrays;
import java.util.function.ObjIntConsumer;
import java.util.function.Consumer;

/**
 * The glyphs of one font provider, in two arrays as long as there are glyphs.
 *
 * <p>The client's own map starts with a slot for every 256 codepoints there could be, which is
 * about 20KB before the first glyph. One font does not notice. A resource pack that draws its
 * interface out of fonts has a provider per picture, and thirty thousand of them held 576MiB of
 * heap to find eight glyphs each.
 *
 * <p>Nothing is added after a provider is loaded, so there is no way to add anything.
 */
public final class CompactGlyphs<T> {

    private final int[] codepoints;
    private final Object[] glyphs;

    private CompactGlyphs(int[] codepoints, Object[] glyphs) {
        this.codepoints = codepoints;
        this.glyphs = glyphs;
    }

    /** Takes what {@code source} hands over, which has to be in ascending order of codepoint. */
    public static <T> CompactGlyphs<T> of(Consumer<ObjIntConsumer<T>> source) {
        Collector<T> collector = new Collector<>();
        source.accept(collector);
        return new CompactGlyphs<>(
                Arrays.copyOf(collector.codepoints, collector.size),
                Arrays.copyOf(collector.glyphs, collector.size));
    }

    /** The glyph, or null where there is none. */
    @SuppressWarnings("unchecked")
    public T get(int codepoint) {
        int index = Arrays.binarySearch(codepoints, codepoint);
        return index < 0 ? null : (T) glyphs[index];
    }

    public IntSet codepoints() {
        return IntSets.unmodifiable(new IntOpenHashSet(codepoints));
    }

    private static final class Collector<T> implements ObjIntConsumer<T> {
        private int[] codepoints = new int[8];
        private Object[] glyphs = new Object[8];
        private int size;

        @Override
        public void accept(T glyph, int codepoint) {
            if (size > 0 && codepoints[size - 1] >= codepoint) {
                throw new IllegalArgumentException("codepoint " + codepoint + " after " + codepoints[size - 1]);
            }
            if (size == codepoints.length) {
                codepoints = Arrays.copyOf(codepoints, size * 2);
                glyphs = Arrays.copyOf(glyphs, size * 2);
            }
            codepoints[size] = codepoint;
            glyphs[size++] = glyph;
        }
    }
}
