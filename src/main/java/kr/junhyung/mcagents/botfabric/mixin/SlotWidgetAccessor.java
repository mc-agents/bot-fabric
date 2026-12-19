package kr.junhyung.mcagents.botfabric.mixin;

import net.minecraft.client.gui.ItemSlotMouseAction;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * What one slot of a window makes of the cursor, which 26.4 moved off the screen and onto the slot.
 *
 * <p>The tooltip comes from the slot's provider, which a screen chooses: the creative inventory and
 * the smithing table give theirs their own. A bundle's scroll handler is the slot's too, one per
 * slot rather than one per screen.
 */
@Mixin(SlotWidget.class)
public interface SlotWidgetAccessor {

    @Accessor("tooltipProvider")
    SlotWidget.TooltipProvider mcagents$tooltipProvider();

    @Accessor("itemSlotMouseAction")
    ItemSlotMouseAction mcagents$itemSlotMouseAction();

    /** Whether the slot still draws its stack's tooltip while the cursor holds something. */
    @Invoker("showTooltipWithItemInHand")
    boolean mcagents$showTooltipWithItemInHand();
}
