package flipfinder;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads Hypixel's public SkyBlock auction endpoints. No API key needed.
 * Keep request volume low: Hypixel rate-limits public endpoints.
 */
public final class AuctionClient {
    private static final String BASE = "https://api.hypixel.net/v2/skyblock";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /** itemName is the display name (for chat); key is the internal id (for matching). */
    public record Listing(String uuid, String itemName, String key, long price, boolean bin) {}
    public record Sale(String key, long price, boolean bin) {}

    /** Active listings, across up to maxPages pages. */
    public List<Listing> fetchActive(int maxPages) throws IOException, InterruptedException {
        List<Listing> out = new ArrayList<>();
        JsonObject first = getJson(BASE + "/auctions?page=0");
        int totalPages = Math.min(first.get("totalPages").getAsInt(), maxPages);
        readListings(first.getAsJsonArray("auctions"), out);
        for (int page = 1; page < totalPages; page++) {
            Thread.sleep(250); // stay well under the rate limit
            readListings(getJson(BASE + "/auctions?page=" + page).getAsJsonArray("auctions"), out);
        }
        return out;
    }

    /** Recently ended auctions: the sales history used for price medians. */
    public List<Sale> fetchRecentSales() throws IOException, InterruptedException {
        JsonObject body = getJson(BASE + "/auctions_ended");
        List<Sale> out = new ArrayList<>();
        for (var el : body.getAsJsonArray("auctions")) {
            JsonObject a = el.getAsJsonObject();
            // auctions_ended has no item_name, so match on the internal id from item_bytes.
            if (!a.has("item_bytes")) continue;
            String key = NbtItem.internalId(a.get("item_bytes").getAsString());
            if (key == null) continue;
            out.add(new Sale(
                    key,
                    a.get("price").getAsLong(),
                    a.has("bin") && a.get("bin").getAsBoolean()));
        }
        return out;
    }

    private static void readListings(JsonArray arr, List<Listing> out) {
        for (var el : arr) {
            JsonObject a = el.getAsJsonObject();
            // Only buy-it-now listings are useful for flipping.
            if (!a.has("bin") || !a.get("bin").getAsBoolean()) continue;
            if (!a.has("item_bytes")) continue;
            String key = NbtItem.internalId(a.get("item_bytes").getAsString());
            if (key == null) continue;
            out.add(new Listing(
                    a.get("uuid").getAsString(),
                    a.get("item_name").getAsString(),
                    key,
                    a.get("starting_bid").getAsLong(),
                    true));
        }
    }

    private static JsonObject getJson(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json")
                .header("User-Agent", "flipfinder/0.1")
                .GET().build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            throw new IOException("Hypixel API returned HTTP " + res.statusCode() + " for " + url);
        }
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }
}
