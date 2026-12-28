package flipfinder;

import flipfinder.AuctionClient.Listing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Pure logic, no Minecraft imports.
 *
 * Price basis: we don't trust one listing or one sale. We use sold-auction
 * history and only the middle 50% of sales (between the 25th and 75th
 * percentile), so a single fake listing or one-off sale can't set the price.
 */
public final class FlipAnalyzer {

    /** Max items to check against sold history per scan (each check is one API call). */
    static final int MAX_ITEMS_TO_CHECK = 40;

    public record Deal(
            String uuid,
            String itemName,
            long buyPrice,
            long medianSale,
            long avgSale,          // trimmed average (middle 50% of sales)
            long estimatedProfit,  // after fee, using the lower of median and avg
            double roi,            // profit / buy price
            int soldCount,
            long maxBid,           // most you should pay and still hit your minimum profit
            List<String> warnings) {}

    private final FlipConfig cfg;

    public FlipAnalyzer(FlipConfig cfg) {
        this.cfg = cfg;
    }

    /** soldFetcher returns sold-auction prices for an internal item id. */
    public List<Deal> analyze(List<Listing> active, Function<String, List<Long>> soldFetcher) {
        // Cheapest BIN listing per item.
        Map<String, Listing> cheapest = new HashMap<>();
        for (Listing l : active) {
            if (l.price() > cfg.maxBudget) continue;
            cheapest.merge(l.key(), l, (a, b) -> a.price() <= b.price() ? a : b);
        }

        // Check the cheapest listings first; each check costs one API call.
        List<Listing> candidates = new ArrayList<>(cheapest.values());
        candidates.sort(Comparator.comparingLong(Listing::price));
        if (candidates.size() > MAX_ITEMS_TO_CHECK) {
            candidates = candidates.subList(0, MAX_ITEMS_TO_CHECK);
        }

        List<Deal> deals = new ArrayList<>();
        for (Listing l : candidates) {
            List<Long> raw = soldFetcher.apply(l.key());
            int n = raw.size();
            if (n < cfg.minRecentSales) continue;

            List<String> warnings = new ArrayList<>();

            boolean risky = cfg.riskyKeywords.stream().anyMatch(k -> l.itemName().contains(k));
            if (risky && n < cfg.riskyMinSales) continue;

            long[] sorted = raw.stream().mapToLong(Long::longValue).sorted().toArray();
            long median = sorted[n / 2];
            long q1 = sorted[n / 4];
            long q3 = sorted[(3 * n) / 4];

            // Unstable prices: the middle half is too spread out to trust.
            if (q1 <= 0 || (double) q3 / q1 > cfg.volatilityLimit) continue;

            // Trimmed average: mean of the middle 50% only.
            long sum = 0;
            int count = 0;
            for (long v : sorted) {
                if (v >= q1 && v <= q3) {
                    sum += v;
                    count++;
                }
            }
            long avg = count > 0 ? sum / count : median;

            // Spike warning: one sale far above the middle means the top end may be inflated.
            if (sorted[n - 1] > 5L * median) {
                warnings.add("Some sales far above normal");
            }

            // Listing far below typical sales can be a trap or an unusual roll.
            if (l.price() * 2 < median) {
                warnings.add("Listed far below average: check the item");
            }

            // Use the lower of median and average: the more conservative number.
            long target = Math.min(median, avg);
            // Auction tax is tiered: 1% under 10M, 2% from 10M to 100M (per Coflnet's guide).
            double taxRate = target < 10_000_000L ? cfg.feeRate : 0.02;
            long fee = Math.round(target * taxRate);
            long profit = target - fee - l.price();
            if (profit < cfg.minProfit) continue;

            double roi = l.price() > 0 ? (double) profit / l.price() : 0;
            // Coflnet's guide says to reject suspiciously large margins: flag them instead.
            if (roi > 1.5) {
                warnings.add("Margin over 150%: verify before buying");
            }
            // Coflnet's formula: max bid = target after tax - desired profit.
            long maxBid = Math.round(target * (1 - taxRate)) - cfg.minProfit;
            deals.add(new Deal(l.uuid(), l.itemName(), l.price(), median, avg, profit, roi, n, maxBid, warnings));
        }

        deals.sort(Comparator.comparingLong(Deal::estimatedProfit).reversed());
        return deals.size() > cfg.topN ? deals.subList(0, cfg.topN) : deals;
    }
}
