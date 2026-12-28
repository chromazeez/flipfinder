package flipfinder;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * The ONLY file that touches version-specific Minecraft APIs (chat components,
 * click events, colors). When a new Minecraft version renames something,
 * fix it here and nowhere else.
 */
final class GameAdapter {
    private GameAdapter() {}

    private static final NumberFormat NUM = NumberFormat.getIntegerInstance(Locale.US);

    /** Formats a deal as a colored block: name, prices, profit, warnings, then a copy line. */
    static void sayDeal(Minecraft client, FlipAnalyzer.Deal d) {
        if (client.player == null) return;

        MutableComponent header = Component.literal("  " + d.itemName())
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        client.player.sendSystemMessage(header);

        client.player.sendSystemMessage(line(
                "    Buy: ", ChatFormatting.GRAY,
                coins(d.buyPrice()), ChatFormatting.YELLOW));

        client.player.sendSystemMessage(line(
                "    Avg sale: ", ChatFormatting.GRAY,
                coins(d.avgSale()), ChatFormatting.AQUA,
                "   Median: ", ChatFormatting.GRAY,
                coins(d.medianSale()), ChatFormatting.AQUA));

        String roi = String.format(Locale.US, "%.0f%%", d.roi() * 100);
        client.player.sendSystemMessage(line(
                "    Est. profit: ", ChatFormatting.GRAY,
                "+" + coins(d.estimatedProfit()) + " (" + roi + ")", ChatFormatting.GREEN,
                "   Sales: ", ChatFormatting.GRAY,
                String.valueOf(d.soldCount()), ChatFormatting.WHITE));

        client.player.sendSystemMessage(line(
                "    Max bid for your minimum profit: ", ChatFormatting.GRAY,
                coins(d.maxBid()), ChatFormatting.LIGHT_PURPLE));

        for (String w : d.warnings()) {
            client.player.sendSystemMessage(
                    Component.literal("    ! " + w).withStyle(ChatFormatting.RED));
        }

        // Clickable copy line. Clicking copies the command; paste and press Enter yourself.
        String command = "/viewauction " + d.uuid();
        MutableComponent copy = Component.literal("    [Copy " + command + "]")
                .withStyle(ChatFormatting.DARK_AQUA)
                .withStyle(s -> s.withClickEvent(new ClickEvent.CopyToClipboard(command)));
        client.player.sendSystemMessage(copy);
    }

    private static String coins(long v) {
        return NUM.format(v);
    }

    /** Builds a line from alternating text and color pairs. */
    private static MutableComponent line(Object... parts) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < parts.length; i += 2) {
            out.append(Component.literal(String.valueOf(parts[i]))
                    .withStyle((ChatFormatting) parts[i + 1]));
        }
        return out;
    }
}
