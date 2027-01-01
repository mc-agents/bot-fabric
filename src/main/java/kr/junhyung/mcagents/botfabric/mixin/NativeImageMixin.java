package kr.junhyung.mcagents.botfabric.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import kr.junhyung.mcagents.botfabric.render.EncodedImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(NativeImage.class)
public class NativeImageMixin implements EncodedImage {

    @Unique
    private byte[] botfabric$png;

    @Override
    public byte[] botfabric$png() {
        return botfabric$png;
    }

    @Override
    public void botfabric$png(byte[] png) {
        botfabric$png = png;
    }
}
