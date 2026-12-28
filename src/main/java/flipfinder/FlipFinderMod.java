package flipfinder;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Press the key (default: G) to scan the auction house and list deals in chat.
 * Each deal shows a /viewauction command you can click to copy. Nothing is
 * bought or sent automatically: you read the list, copy a command, and buy yourself.
 */
public class FlipFinderMod implements ClientModInitializer {
    private static KeyMapping scanKey;
    private static FlipConfig config;
    private static long lastScanMillis = 0;
    private static List<FlipAnalyzer.Deal> lastDeals = List.of();

    @Override
    public void onInitializeClient() {
        config = FlipConfig.load(Path.of("config", "flipfinder.json"));

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("flipfinder", "main"));

        scanKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.flipfinder.scan",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (scanKey.consumeClick()) {
                startScan(client);
            }
        });
    }

    private static void startScan(Minecraft client) {
        long now = System.currentTimeMillis();
        long cooldown = config.cacheSeconds * 1000L;
        if (now - lastScanMillis < cooldown) {
            say(client, "Scan is on cooldown. Showing last results.");
            showDeals(client, lastDeals);
            return;
        }
        lastScanMillis = now;
        say(client, "Scanning auction house...");

        CompletableFuture.supplyAsync(() -> {
            try {
                AuctionClient api = new AuctionClient();
                var active = api.fetchActive(config.maxPagesActive);
                var sales = api.fetchRecentSales();
                return new FlipAnalyzer(config).analyze(active, sales);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).whenComplete((deals, err) -> client.execute(() -> {
            if (err != null) {
                say(client, "Scan failed: " + err.getCause().getMessage());
                return;
            }
            lastDeals = deals;
            showDeals(client, deals);
        }));
    }

    private static void showDeals(Minecraft client, List<FlipAnalyzer.Deal> deals) {
        if (deals.isEmpty()) {
            say(client, "No deals passed your filters right now.");
            return;
        }
        for (FlipAnalyzer.Deal d : deals) {
            String warn = d.warnings().isEmpty() ? "" : " [" + String.join(", ", d.warnings()) + "]";
            say(client, String.format("%s | buy %,d | median sale %,d | profit ~%,d | %d sales%s",
                    d.itemName(), d.price(), d.medianSale(), d.estimatedProfit(), d.recentSales(), warn));
            // Chat click-to-copy. See GameAdapter for the version-specific part.
            GameAdapter.sayCopyable(client, "  /viewauction " + d.uuid(), "/viewauction " + d.uuid());
        }
    }

    private static void say(Minecraft client, String msg) {
        if (client.player != null) {
            client.player.displayClientMessage(Component.literal("[FlipFinder] " + msg), false);
        }
    }
}
