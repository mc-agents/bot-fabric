package kr.junhyung.mcagents.botfabric.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Where the handler last put the pointer, in window pixels.
 *
 * <p>A move hands the handler the distance travelled as well as the place, and the distance is
 * measured from here. 26.4 took away the getters, leaving only the GUI-scaled position, which is
 * the pixels already divided down.
 */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {

    @Accessor("xpos")
    double mcagents$xpos();

    @Accessor("ypos")
    double mcagents$ypos();
}
