package com.sxxm.stockknock.stock.scheduler;

import com.sxxm.stockknock.stock.service.StockPriceService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

@Component
public class StockPriceScheduler {
    private final StockPriceService prices;
    private final Map<String, Instant> lastAttempt = new HashMap<>();

    public StockPriceScheduler(StockPriceService prices) {
        this.prices = prices;
    }

    // One worker: no overlapping startup, close and regular batches. A fresh
    // process always catches up both markets even if history already exists.
    @Scheduled(initialDelay = 1000, fixedRate = 60_000)
    public void refresh() {
        refreshAt(Instant.now());
    }

    void refreshAt(Instant now) {
        refreshMarket("KR", "Asia/Seoul", LocalTime.of(9, 0), LocalTime.of(15, 30), now);
        refreshMarket("US", "America/New_York", LocalTime.of(9, 30), LocalTime.of(16, 0), now);
    }

    private void refreshMarket(String country, String zone, LocalTime open, LocalTime close, Instant now) {
        var local = now.atZone(ZoneId.of(zone));
        var time = local.toLocalTime();
        // Allow delayed quotes to arrive after the closing bell. Outside this
        // window check less often; only newer provider timestamps are stored.
        boolean active = local.getDayOfWeek().getValue() <= DayOfWeek.FRIDAY.getValue()
                && !time.isBefore(open) && time.isBefore(close.plusMinutes(40));
        Instant last = lastAttempt.get(country);
        if (last != null && now.isBefore(last.plusSeconds(active ? 55 : 1800))) return;
        lastAttempt.put(country, now);
        prices.updateStockPrices(country);
    }
}
