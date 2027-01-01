package com.sxxm.stockknock.stock.scheduler;

import com.sxxm.stockknock.stock.service.StockPriceService;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.mockito.Mockito.*;

class StockPriceSchedulerTest {
    private final StockPriceService prices = mock(StockPriceService.class);
    private final StockPriceScheduler scheduler = new StockPriceScheduler(prices);

    @Test
    void wakeUpOnWeekendCatchesUpBothMarketsWithoutPollingEveryMinute() {
        Instant wake = Instant.parse("2027-01-02T02:00:00Z");
        scheduler.refreshAt(wake);
        scheduler.refreshAt(wake.plusSeconds(60));
        verify(prices).updateStockPrices("KR");
        verify(prices).updateStockPrices("US");
        scheduler.refreshAt(wake.plusSeconds(1800));
        verify(prices, times(2)).updateStockPrices("KR");
        verify(prices, times(2)).updateStockPrices("US");
    }

    @Test
    void refreshesOnOpenAndAfterCloseForDelayedQuotes() {
        scheduler.refreshAt(Instant.parse("2027-01-03T23:59:00Z"));
        scheduler.refreshAt(Instant.parse("2027-01-04T00:00:00Z"));
        scheduler.refreshAt(Instant.parse("2027-01-04T06:30:00Z"));
        scheduler.refreshAt(Instant.parse("2027-01-04T06:31:00Z"));
        verify(prices, times(4)).updateStockPrices("KR");
        verify(prices, times(2)).updateStockPrices("US");
    }

    @Test
    void usesNewYorkDaylightSavingTime() {
        scheduler.refreshAt(Instant.parse("2027-07-06T13:29:00Z"));
        scheduler.refreshAt(Instant.parse("2027-07-06T13:30:00Z"));
        verify(prices, times(2)).updateStockPrices("US");
        verify(prices).updateStockPrices("KR");
    }
}
