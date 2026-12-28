package flipfinder;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * The ONLY file that touches version-specific Minecraft APIs (chat components,
 * click events, screen code). When a new Minecraft version renames something,
 * fix it here and nowhere else.
 */
final class GameAdapter {
    private GameAdapter() {}

    /** Sends a chat line that copies `command` to the clipboard when clicked. */
    static void sayCopyable(Minecraft client, String label, String command) {
        if (client.player == null) return;
        Component line = Component.literal(label).setStyle(
                Style.EMPTY.withClickEvent(new ClickEvent.CopyToClipboard(command)));
        client.player.displayClientMessage(line, false);
    }
}
