package kr.junhyung.mcagents.botfabric.mixin;

import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/**
 * Where a mouse click on a slot goes, rather than the packet it usually becomes.
 *
 * <p>For most windows the two are the same thing. Not for the creative inventory: its slots are an
 * item picker, and on its inventory tab a click is applied to the real inventory locally and sent as
 * the slot's new contents, not as a click. Sending the packet directly there clicked the picker's
 * slot number on the real inventory, which is a different slot, and reported it as done.
 *
 * <p>And the widgets the screen draws its slots as. Since 26.4 each slot is a {@link SlotWidget}
 * that keeps what the screen used to: whether the cursor is over it, the tooltip it builds, and
 * what a scroll over it does. They are kept in groups, one per section of the window, and read
 * rather than reproduced, so what hover-slot reports is what the frame shows.
 */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenInvoker {

    @Invoker("slotClicked")
    void mcagents$slotClicked(SlotWidget slot, int slotId, int button, ContainerInput input);

    /** Built by the screen's init, so a screen that was never initialised has none. */
    @Accessor("slotGroups")
    List<SlotGroup> mcagents$slotGroups();

    @Accessor("leftPos")
    int mcagents$leftPos();

    @Accessor("topPos")
    int mcagents$topPos();
}
