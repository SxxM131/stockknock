package com.sxxm.stockknock.stock.scheduler;

import com.sxxm.stockknock.stock.service.StockPriceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class StockPriceScheduler {
    @Autowired
    private StockPriceService stockPriceService;

    @Scheduled(cron = "0 * 9-15 * * MON-FRI", zone = "Asia/Seoul")
    public void refreshKorea() {
        var now = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Seoul"));
        if (now.getHour() < 15 || now.getMinute() <= 30) stockPriceService.updateStockPrices("KR");
    }

    @Scheduled(cron = "0 * 9-16 * * MON-FRI", zone = "America/New_York")
    public void refreshUS() {
        var now = java.time.LocalTime.now(java.time.ZoneId.of("America/New_York"));
        if ((now.getHour() > 9 || now.getMinute() >= 30) &&
                (now.getHour() < 16 || now.getMinute() == 0)) stockPriceService.updateStockPrices("US");
    }

    @Autowired
    private com.sxxm.stockknock.stock.repository.StockPriceHistoryRepository prices;

    @Scheduled(initialDelay = 30000)
    public void initializeEmptyHistory() {
        if (prices.count() == 0) {
            stockPriceService.updateStockPrices("KR");
            stockPriceService.updateStockPrices("US");
        }
    }

    @Scheduled(cron = "0 5 16 * * MON-FRI", zone = "Asia/Seoul")
    public void closingPrices() {
        stockPriceService.updateStockPrices("KR");
    }
}
