package flipfinder;

import flipfinder.AuctionClient.Listing;
import flipfinder.AuctionClient.Sale;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure logic, no Minecraft imports. Easy to test and survives game updates.
 */
public final class FlipAnalyzer {

    public record Deal(
            String uuid,
            String itemName,
            long price,
            long medianSale,
            long estimatedProfit,
            int recentSales,
            List<String> warnings) {}

    private final FlipConfig cfg;

    public FlipAnalyzer(FlipConfig cfg) {
        this.cfg = cfg;
    }

    public List<Deal> analyze(List<Listing> active, List<Sale> sales) {
        // Group BIN sales by item name.
        Map<String, List<Long>> salePrices = new HashMap<>();
        for (Sale s : sales) {
            if (!s.bin()) continue;
            salePrices.computeIfAbsent(s.itemName(), k -> new ArrayList<>()).add(s.price());
        }

        // Keep only the cheapest listing per item, so one item doesn't flood the list.
        Map<String, Listing> cheapest = new HashMap<>();
        for (Listing l : active) {
            if (l.price() > cfg.maxBudget) continue;
            cheapest.merge(l.itemName(), l, (a, b) -> a.price() <= b.price() ? a : b);
        }

        List<Deal> deals = new ArrayList<>();
        for (Listing l : cheapest.values()) {
            List<Long> prices = salePrices.get(l.itemName());
            if (prices == null) continue;
            int n = prices.size();
            if (n < cfg.minRecentSales) continue;

            List<String> warnings = new ArrayList<>();
            boolean risky = cfg.riskyKeywords.stream().anyMatch(k -> l.itemName().contains(k));
            if (risky && n < cfg.riskyMinSales) {
                warnings.add("Risky category with thin sales (" + n + " recent)");
                continue;
            }

            long[] sorted = prices.stream().mapToLong(Long::longValue).sorted().toArray();
            long median = sorted[n / 2];
            long q1 = sorted[n / 4];
            long q3 = sorted[(3 * n) / 4];

            // Spread check: a wide middle range means the price is unstable.
            if (q1 > 0 && (double) q3 / q1 > cfg.volatilityLimit) {
                warnings.add("Volatile prices (middle range is wide)");
                continue;
            }

            long fee = Math.round(median * cfg.feeRate);
            long profit = median - fee - l.price();
            if (profit < cfg.minProfit) continue;

            deals.add(new Deal(l.uuid(), l.itemName(), l.price(), median, profit, n, warnings));
        }

        deals.sort(Comparator.comparingLong(Deal::estimatedProfit).reversed());
        return deals.size() > cfg.topN ? deals.subList(0, cfg.topN) : deals;
    }
}
