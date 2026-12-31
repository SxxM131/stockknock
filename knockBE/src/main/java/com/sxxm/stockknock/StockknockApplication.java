/**
 * Spring Boot 애플리케이션 진입점. 스케줄러 활성화.
 */
package com.sxxm.stockknock;

import com.sxxm.stockknock.common.config.DatabaseConnectionFailureListener;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication

public class StockknockApplication {
    @org.springframework.context.annotation.Configuration
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
            name = "app.scheduling.enabled", matchIfMissing = true)
    @EnableScheduling
    static class Scheduling {}


	public static void main(String[] args) {
		SpringApplication app = new SpringApplication(StockknockApplication.class);
		app.addListeners(new DatabaseConnectionFailureListener());
		app.run(args);
	}

}
