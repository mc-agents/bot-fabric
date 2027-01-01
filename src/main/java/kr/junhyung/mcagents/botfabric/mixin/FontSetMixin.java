package kr.junhyung.mcagents.botfabric.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.gui.font.CodepointMap;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.GlyphStitcher;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.client.gui.font.glyphs.SpecialGlyphs;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives a font its first texture when something is drawn with it, rather than when it is loaded.
 *
 * <p>The client draws two glyphs of its own into every font on a reload, the box for a missing
 * glyph and the white one underlines are cut from, and the first glyph in a font allocates a 256x256
 * texture. That is 256KB a font, in system memory here, and a pack with two thousand fonts paid
 * half a gigabyte for fonts nothing had been drawn with.
 *
 * <p>The three places that read the two glyphs make them first. All of them are on the way to
 * drawing, where the font's other glyphs are baked as well.
 */
@Mixin(FontSet.class)
public class FontSetMixin {

    @Shadow
    @Final
    private GlyphStitcher stitcher;

    @Shadow
    @Final
    private Int2ObjectMap<IntList> glyphsByWidth;

    @Shadow
    @Final
    private CodepointMap<?> glyphCache;

    @Shadow
    private BakedGlyph missingGlyph;

    @Shadow
    private EffectGlyph whiteGlyph;

    /**
     * @author mc-agents
     * @reason everything it did except bake the two glyphs, which waits until one is asked for
     */
    @Overwrite
    private void resetTextures() {
        stitcher.reset();
        glyphCache.clear();
        glyphsByWidth.clear();
        missingGlyph = null;
        whiteGlyph = null;
    }

    @Inject(method = "whiteGlyph", at = @At("HEAD"))
    private void botfabric$bakeForEffect(CallbackInfoReturnable<EffectGlyph> info) {
        botfabric$bakeSpecialGlyphs();
    }

    /* lambda$new$0 is missingGlyphGetter's. */
    @Inject(method = {"getRandomGlyph", "lambda$new$0"}, at = @At("HEAD"))
    private void botfabric$bakeForMissing(CallbackInfoReturnable<BakedGlyph> info) {
        botfabric$bakeSpecialGlyphs();
    }

    @Unique
    private void botfabric$bakeSpecialGlyphs() {
        if (missingGlyph == null) {
            missingGlyph = SpecialGlyphs.MISSING.bake(stitcher);
            whiteGlyph = SpecialGlyphs.WHITE.bake(stitcher);
        }
    }
}
