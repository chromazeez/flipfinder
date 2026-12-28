package flipfinder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * User settings, stored as JSON so you can tune filters without recompiling.
 * File: <minecraft>/config/flipfinder.json
 */
public final class FlipConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public long minProfit = 100_000;          // coins, after estimated fee
    public long maxBudget = 50_000_000;       // coins
    public int minRecentSales = 20;           // sales in the ended-auction window
    public int maxPagesActive = 25;           // active auction pages to scan
    public int topN = 10;                     // deals shown per refresh
    public int cacheSeconds = 60;             // don't refetch more often than this
    public double feeRate = 0.01;             // estimated auction fee
    public double volatilityLimit = 1.5;      // reject if IQR-based spread is wider
    public List<String> riskyKeywords = List.of("Skin", "Pet", "Dye", "Rune");
    public double riskyMinSales = 50;         // risky categories need this many sales

    public static FlipConfig load(Path path) {
        try {
            if (Files.exists(path)) {
                return GSON.fromJson(Files.readString(path), FlipConfig.class);
            }
            FlipConfig defaults = new FlipConfig();
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(defaults));
            return defaults;
        } catch (IOException | RuntimeException e) {
            // Bad JSON or unreadable file: fall back to defaults rather than crashing the game.
            return new FlipConfig();
        }
    }
}
