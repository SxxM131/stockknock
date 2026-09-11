package com.sxxm.stockknock.common.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationFailedEvent;
import org.springframework.context.ApplicationListener;

import java.net.UnknownHostException;
import java.sql.SQLException;

/**
 * 기동 중 DB 연결 실패를 한 줄로 남긴다. Spring Boot 기본 스택트레이스는 그대로 유지한다.
 * Bean이 만들어지기 전에 실패할 수 있어 {@code SpringApplication#addListeners}로 등록한다.
 */
public class DatabaseConnectionFailureListener implements ApplicationListener<ApplicationFailedEvent> {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConnectionFailureListener.class);

    @Override
    public void onApplicationEvent(ApplicationFailedEvent event) {
        if (!isDatabaseFailure(event.getException())) {
            return;
        }
        log.error("DB 연결 실패. DB_URL을 확인하세요: {}", sanitize(resolveJdbcUrl(event)));
    }

    private static String resolveJdbcUrl(ApplicationFailedEvent event) {
        String fromEnv = System.getenv("DB_URL");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }
        if (event.getApplicationContext() != null) {
            String fromProps = event.getApplicationContext().getEnvironment()
                    .getProperty("spring.datasource.url");
            if (fromProps != null && !fromProps.isBlank()) {
                return fromProps;
            }
        }
        return "";
    }

    static boolean isDatabaseFailure(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof UnknownHostException
                    || current instanceof SQLException
                    || current instanceof org.springframework.jdbc.CannotGetJdbcConnectionException) {
                return true;
            }
            String name = current.getClass().getName();
            if (name.contains("JDBCConnectionException") || name.contains("HikariPool")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    static String sanitize(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            return "(unset)";
        }
        return jdbcUrl.replaceAll("://([^/@]+):([^/@]+)@", "://$1:***@");
    }
}
