/**
 * 사용자 포트폴리오 관리 API. 조회, 추가, 수정, 삭제 및 AI 분석.
 */
package com.sxxm.stockknock.portfolio.controller;

import com.sxxm.stockknock.portfolio.dto.PortfolioDto;
import com.sxxm.stockknock.portfolio.dto.PortfolioAnalysisDto;
import com.sxxm.stockknock.portfolio.dto.AddPortfolioRequest;
import com.sxxm.stockknock.portfolio.service.PortfolioService;
import com.sxxm.stockknock.common.util.JwtUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/portfolio")
public class PortfolioController {

    @Autowired
    private PortfolioService portfolioService;

    @Autowired
    private JwtUtil jwtUtil;

    @GetMapping
    public ResponseEntity<?> getPortfolio(@RequestHeader("Authorization") String token) {
        try {
            if (token == null || token.length() < 7) {
                return ResponseEntity.status(401).build();
            }
            Long userId = jwtUtil.getUserIdFromToken(token.substring(7));
            List<PortfolioDto> portfolio = portfolioService.getUserPortfolio(userId);
            return ResponseEntity.ok(portfolio);
        } catch (Exception e) {
            return ResponseEntity.status(500).body("요청을 처리하지 못했습니다.");
        }
    }

    @PostMapping
    public ResponseEntity<?> addToPortfolio(
            @RequestHeader("Authorization") String token,
            @RequestBody AddPortfolioRequest request) {
        try {
            if (request == null) {
                return ResponseEntity.badRequest().body("Request body is null");
            }


            Long userId = jwtUtil.getUserIdFromToken(token.substring(7));

            // 파라미터 검증
            if (request.getStockSymbol() == null || request.getStockSymbol().isEmpty()) {
                return ResponseEntity.badRequest().body("stockSymbol is required");
            }

            BigDecimal quantity;
            BigDecimal avgBuyPrice;
            try {
                quantity = request.getQuantityAsBigDecimal();
                if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
                    return ResponseEntity.badRequest().body("quantity must be greater than 0");
                }
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body("Invalid quantity format");
            }

            try {
                avgBuyPrice = request.getAvgBuyPriceAsBigDecimal();
                if (avgBuyPrice == null || avgBuyPrice.compareTo(BigDecimal.ZERO) <= 0) {
                    return ResponseEntity.badRequest().body("avgBuyPrice must be greater than 0");
                }
            } catch (NumberFormatException e) {
                return ResponseEntity.badRequest().body("Invalid avgBuyPrice format");
            }

            PortfolioDto portfolio = portfolioService.addToPortfolio(
                userId,
                request.getStockSymbol(),
                quantity,
                avgBuyPrice
            );
            return ResponseEntity.ok(portfolio);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("요청을 처리하지 못했습니다.");
        }
    }

    @PutMapping("/{portfolioId}")
    public ResponseEntity<PortfolioDto> updatePortfolio(
            @RequestHeader("Authorization") String token,
            @PathVariable Long portfolioId,
            @RequestParam(required = false) BigDecimal quantity,
            @RequestParam(required = false) BigDecimal avgBuyPrice) {
        try {
            Long userId = jwtUtil.getUserIdFromToken(token.substring(7));
            PortfolioDto portfolio = portfolioService.updatePortfolio(userId, portfolioId, quantity, avgBuyPrice);
            return ResponseEntity.ok(portfolio);
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @DeleteMapping("/{portfolioId}")
    public ResponseEntity<Void> deletePortfolio(
            @RequestHeader("Authorization") String token,
            @PathVariable Long portfolioId) {
        try {
            Long userId = jwtUtil.getUserIdFromToken(token.substring(7));
            portfolioService.deletePortfolio(userId, portfolioId);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @GetMapping("/analysis")
    public ResponseEntity<?> analyzePortfolio(
            @RequestHeader("Authorization") String token,
            @RequestParam(required = false, defaultValue = "false") boolean forceRefresh) {
        try {
            Long userId = jwtUtil.getUserIdFromToken(token.substring(7));

            // forceRefresh가 true면 캐시 삭제 후 재분석
            if (forceRefresh) {
                portfolioService.clearPortfolioAnalysisCache(userId);
            }

            PortfolioAnalysisDto analysis = portfolioService.analyzePortfolio(userId);
            return ResponseEntity.ok(analysis);
        } catch (Exception e) {
            return ResponseEntity.status(503).body("시세 또는 분석을 사용할 수 없습니다.");
        }
    }
}
