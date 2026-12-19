package kr.junhyung.mcagents.botfabric.mixin;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * The lines of a tooltip before they are wrapped to its width.
 *
 * <p>An item's tooltip keeps its first line, the name, apart from the rest; the two together are the
 * list the screen built it from.
 */
@Mixin(Tooltip.class)
public interface TooltipAccessor {

    @Accessor("title")
    Component mcagents$title();

    @Accessor("messages")
    List<Component> mcagents$messages();
}
