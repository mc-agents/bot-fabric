package kr.junhyung.mcagents.botfabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import kr.junhyung.mcagents.botfabric.render.EncodedImage;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets go of a font's pixels once its glyphs have been measured.
 *
 * <p>The client keeps every font image decoded for as long as the pack is on, drawn or not. A pack
 * that is mostly fonts is 750MB that way and a few tens of megabytes as the PNGs it came in, so
 * the PNG is what is kept, and {@link BitmapImageMixin} decodes it again for the first glyph that
 * is drawn. The bytes and not the resource: a reload closes the packs before it replaces the fonts,
 * and a glyph first drawn in between would have nowhere to be read from.
 */
@Mixin(BitmapProvider.Definition.class)
public class BitmapProviderDefinitionMixin {

    @WrapOperation(method = "load", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/NativeImage;read(Ljava/io/InputStream;)Lcom/mojang/blaze3d/platform/NativeImage;"))
    private NativeImage botfabric$rememberPng(InputStream stream, Operation<NativeImage> read,
            @Share("image") LocalRef<NativeImage> measured) throws IOException {
        byte[] png = stream.readAllBytes();
        NativeImage image = read.call(new ByteArrayInputStream(png));
        ((EncodedImage) (Object) image).botfabric$png(png);
        measured.set(image);
        return image;
    }

    @Inject(method = "load", at = @At("RETURN"))
    private void botfabric$releasePixels(CallbackInfoReturnable<GlyphProvider> info,
            @Share("image") LocalRef<NativeImage> measured) {
        measured.get().close();
    }
}
