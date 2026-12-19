package kr.junhyung.mcagents.botfabric.mixin;

import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * What pressing a trade in the list does, without pressing it.
 *
 * <p>The buttons sit in a scrolling list and a press only reaches the one a frame has laid out under
 * the cursor, which a bot with its frames budgeted away may never draw. So the tool runs what the
 * button runs, with the trade's index. Sending the packet alone would leave the payment slots empty
 * on this side until the server's copy arrived, and the result slot would read empty for a trade
 * that worked.
 */
@Mixin(MerchantScreen.class)
public interface MerchantScreenInvoker {

    @Invoker("selectTrade")
    void mcagents$selectTrade(int index);
}
