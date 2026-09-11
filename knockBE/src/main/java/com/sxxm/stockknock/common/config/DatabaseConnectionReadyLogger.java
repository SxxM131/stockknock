package com.sxxm.stockknock.common.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 기동 성공 시 JDBC URL(비밀번호 마스킹)을 한 줄 남긴다. Render 배포 로그 확인용. */
@Component
public class DatabaseConnectionReadyLogger {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConnectionReadyLogger.class);

    @Value("${spring.datasource.url:}")
    private String jdbcUrl;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        log.info("DB 연결 성공. jdbcUrl={}", DatabaseConnectionFailureListener.sanitize(jdbcUrl));
    }
}
