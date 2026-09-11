package com.sxxm.stockknock.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.CannotGetJdbcConnectionException;

import java.net.UnknownHostException;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class DatabaseConnectionFailureListenerTest {

    @Test
    void sanitizeMasksPasswordInJdbcUrl() {
        String raw = "jdbc:postgresql://myuser:s3cret@db.example.com:5432/stockknockdb?sslmode=require";
        assertThat(DatabaseConnectionFailureListener.sanitize(raw))
                .isEqualTo("jdbc:postgresql://myuser:***@db.example.com:5432/stockknockdb?sslmode=require");
    }

    @Test
    void sanitizeLeavesUrlWithoutUserInfo() {
        String raw = "jdbc:postgresql://db.example.com:5432/stockknockdb?sslmode=require";
        assertThat(DatabaseConnectionFailureListener.sanitize(raw)).isEqualTo(raw);
    }

    @Test
    void unknownHostAndSqlAreDatabaseFailures() {
        assertThat(DatabaseConnectionFailureListener.isDatabaseFailure(
                new RuntimeException(new UnknownHostException("db.example.com")))).isTrue();
        assertThat(DatabaseConnectionFailureListener.isDatabaseFailure(
                new SQLException("The connection attempt failed."))).isTrue();
        assertThat(DatabaseConnectionFailureListener.isDatabaseFailure(
                new CannotGetJdbcConnectionException("fail"))).isTrue();
        assertThat(DatabaseConnectionFailureListener.isDatabaseFailure(
                new IllegalStateException("unrelated"))).isFalse();
    }
}
