package com.sxxm.stockknock.stock;

import com.sxxm.stockknock.stock.entity.Stock;
import com.sxxm.stockknock.stock.repository.StockRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@lombok.RequiredArgsConstructor
public class StockCatalog implements ApplicationRunner {
    private final StockRepository stocks;
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (stocks.count() != 0) return;
        add("000270", "기아", "KR", "KRW");
        add("000660", "SK하이닉스", "KR", "KRW");
        add("000990", "DB하이텍", "KR", "KRW");
        add("003670", "포스코퓨처엠", "KR", "KRW");
        add("005380", "현대자동차", "KR", "KRW");
        add("005490", "POSCO홀딩스", "KR", "KRW");
        add("005930", "삼성전자", "KR", "KRW");
        add("006400", "삼성SDI", "KR", "KRW");
        add("012330", "현대모비스", "KR", "KRW");
        add("028260", "삼성물산", "KR", "KRW");
        add("035420", "NAVER", "KR", "KRW");
        add("035720", "카카오", "KR", "KRW");
        add("051910", "LG화학", "KR", "KRW");
        add("055550", "신한지주", "KR", "KRW");
        add("066570", "LG전자", "KR", "KRW");
        add("068270", "셀트리온", "KR", "KRW");
        add("086790", "하나금융지주", "KR", "KRW");
        add("096770", "SK이노베이션", "KR", "KRW");
        add("105560", "KB금융", "KR", "KRW");
        add("207940", "삼성바이오로직스", "KR", "KRW");
        add("316140", "우리금융지주", "KR", "KRW");
        add("373220", "LG에너지솔루션", "KR", "KRW");
        add("AAPL", "Apple", "US", "USD");
        add("MSFT", "Microsoft", "US", "USD");
    }

    private void add(String symbol, String name, String country, String currency) {
        stocks.save(Stock.builder().symbol(symbol).name(name).country(country).currency(currency).build());
    }
}
