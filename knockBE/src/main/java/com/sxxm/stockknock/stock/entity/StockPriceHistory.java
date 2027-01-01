package com.sxxm.stockknock.stock.entity;

/**
 * 주식 가격 이력 엔티티
 * 
 * 역할:
 * - 주식 가격의 시계열 데이터 저장
 * - 종목별, 시간별 가격 기록
 * - 현재가 조회 시 캐시로 활용
 */
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_price_history", 
       uniqueConstraints = @UniqueConstraint(columnNames = {"stock_symbol", "timestamp"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockPriceHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "stock_symbol", nullable = false, referencedColumnName = "symbol")
    private Stock stock;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal price; // 종가/현재가

    @Column(precision = 18, scale = 4)
    private BigDecimal open;

    @Column(name = "previous_close", precision = 18, scale = 4)
    private BigDecimal previousClose;

    @Column(precision = 18, scale = 4)
    private BigDecimal high;

    @Column(precision = 18, scale = 4)
    private BigDecimal low;

    private Long volume;

    @Column(nullable = false)
    private LocalDateTime timestamp; // Yahoo 제공 시세 기준 시각 (서버 시간대)

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}

