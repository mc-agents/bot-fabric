package kr.junhyung.mcagents.botfabric.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.world.level.block.entity.SignTextSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * What a sign being edited currently says.
 *
 * <p>The four lines are kept in a private array that nothing on Screen exposes. Since 26.4 each line
 * is an edit box of its own and the cursor is in the focused one, so which line has it is read off
 * the screen's focus rather than from here. Without the array, typing into a sign could be done but
 * not reported, and clearing a line would mean sending backspaces until they stopped having an
 * effect.
 */
@Mixin(AbstractSignEditScreen.class)
public interface SignEditScreenAccessor {

    @Accessor("messages")
    String[] mcagents$messages();

    /** Which face is being written, which depends on the side the sign was clicked from. */
    @Accessor("slot")
    SignTextSlot mcagents$slot();
}
