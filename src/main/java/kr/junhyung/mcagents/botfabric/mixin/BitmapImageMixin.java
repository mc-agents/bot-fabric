package kr.junhyung.mcagents.botfabric.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.io.IOException;
import java.io.UncheckedIOException;
import kr.junhyung.mcagents.botfabric.render.EncodedImage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Decodes a font image for as long as it takes to copy it into the buffer glyphs are drawn from.
 *
 * <p>The buffer is the client's own and stays, so an image is decoded once however many of its
 * glyphs are drawn. Width, height and format outlive the pixels, which is all else that is asked of
 * an image that has been let go of.
 */
@Mixin(targets = "net.minecraft.client.gui.font.providers.BitmapProvider$ImageDataHolder")
public class BitmapImageMixin {

    @Shadow
    @Final
    @Mutable
    private NativeImage image;

    @Shadow
    private GpuBuffer gpuBuffer;

    @WrapMethod(method = "gpuData")
    private GpuBuffer botfabric$decodeForUpload(Operation<GpuBuffer> upload) {
        byte[] png = ((EncodedImage) (Object) image).botfabric$png();
        if (gpuBuffer != null || png == null) {
            return upload.call();
        }
        NativeImage released = image;
        try (NativeImage decoded = NativeImage.read(png)) {
            image = decoded;
            return upload.call();
        } catch (IOException e) {
            throw new UncheckedIOException("a font image that decoded once did not decode again", e);
        } finally {
            image = released;
        }
    }
}
