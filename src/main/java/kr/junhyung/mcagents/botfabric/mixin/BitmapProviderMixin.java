package kr.junhyung.mcagents.botfabric.mixin;

import com.mojang.blaze3d.font.UnbakedGlyph;
import it.unimi.dsi.fastutil.ints.IntSet;
import kr.junhyung.mcagents.botfabric.render.CompactGlyphs;
import net.minecraft.client.gui.font.CodepointMap;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Swaps the map a bitmap font is loaded into for one the size of the font. */
@Mixin(BitmapProvider.class)
public class BitmapProviderMixin {

    @Shadow
    @Final
    @Mutable
    private CodepointMap<UnbakedGlyph> glyphs;

    @Unique
    private CompactGlyphs<UnbakedGlyph> botfabric$glyphs;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void botfabric$compact(CallbackInfo info) {
        CodepointMap<UnbakedGlyph> loaded = glyphs;
        botfabric$glyphs = CompactGlyphs.of(sink ->
                loaded.forEach((codepoint, glyph) -> sink.accept(glyph, codepoint)));
        glyphs = null;
    }

    /**
     * @author mc-agents
     * @reason the map this read is gone
     */
    @Overwrite
    public UnbakedGlyph getGlyph(int codepoint) {
        return botfabric$glyphs.get(codepoint);
    }

    /**
     * @author mc-agents
     * @reason the map this read is gone
     */
    @Overwrite
    public IntSet getSupportedGlyphs() {
        return botfabric$glyphs.codepoints();
    }
}
