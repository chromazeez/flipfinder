package flipfinder;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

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

        // 71 is the key code for G.
        scanKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.flipfinder.scan",
                71,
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
            say(client, "Scan is on cooldown. Showing last results.", ChatFormatting.GRAY);
            showDeals(client, lastDeals);
            return;
        }
        lastScanMillis = now;
        say(client, "Scanning auction house...", ChatFormatting.GRAY);

        CompletableFuture.supplyAsync(() -> {
            try {
                AuctionClient api = new AuctionClient();
                var active = api.fetchActive(config.maxPagesActive);
                // Sold history comes from Coflnet, one request per candidate item.
                return new FlipAnalyzer(config).analyze(active, key -> {
                    try {
                        return api.fetchSoldPrices(key);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return List.<Long>of();
                    }
                });
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).whenComplete((deals, err) -> client.execute(() -> {
            if (err != null) {
                say(client, "Scan failed: " + err.getCause().getMessage(), ChatFormatting.RED);
                return;
            }
            lastDeals = deals;
            showDeals(client, deals);
        }));
    }

    private static void showDeals(Minecraft client, List<FlipAnalyzer.Deal> deals) {
        if (deals.isEmpty()) {
            say(client, "No deals passed your filters right now.", ChatFormatting.YELLOW);
            return;
        }
        say(client, "Top " + deals.size() + " deals (buy price vs. average sale price):", ChatFormatting.AQUA);
        for (FlipAnalyzer.Deal d : deals) {
            GameAdapter.sayDeal(client, d);
        }
    }

    private static void say(Minecraft client, String msg, ChatFormatting color) {
        if (client.player != null) {
            client.player.sendSystemMessage(
                    Component.literal("[FlipFinder] " + msg).withStyle(color));
        }
    }
}
