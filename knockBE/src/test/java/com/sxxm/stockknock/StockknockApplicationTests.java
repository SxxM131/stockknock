package com.sxxm.stockknock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StockknockApplicationTests {
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;

    String register(String name) throws Exception {
        var response = http.perform(post("/api/auth/register").contentType("application/json")
                .content("""
                    {"username":"%s","email":"%s@example.org","password":"test-password","nickname":"Test"}
                    """.formatted(name, name))).andExpect(status().isOk()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsByteArray()).get("token").asText();
    }

    @Test
    void healthSearchAndAccess() throws Exception {
        http.perform(get("/health")).andExpect(status().isOk());
        http.perform(get("/api/stocks/search?keyword=aapl")).andExpect(jsonPath("$[0].symbol").value("AAPL"));
        http.perform(get("/api/auth/profile")).andExpect(status().isUnauthorized());
        http.perform(post("/api/internal/fallback-verify/youtube")).andExpect(status().isUnauthorized());
        http.perform(post("/api/admin/youtube/channels").header("Authorization", register("member")))
                .andExpect(status().isForbidden());
    }

    @Test
    void alertsArePrivate() throws Exception {
        String owner = register("owner");
        String other = register("other");
        var response = http.perform(post("/api/alerts?stockSymbol=005930&alertType=TARGET&targetPrice=10")
                .header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.user").doesNotExist()).andReturn().getResponse();
        String path = "/api/alerts/" + json.readTree(response.getContentAsByteArray()).get("id");
        http.perform(delete(path).header("Authorization", other)).andExpect(status().isNotFound());
        http.perform(delete(path).header("Authorization", owner)).andExpect(status().isNoContent());
    }

    @Test
    void portfolioOwnerAndMissingPrice() throws Exception {
        String owner = register("owner");
        String other = register("other");
        var response = http.perform(post("/api/portfolio").header("Authorization", owner)
                .contentType("application/json").content("""
                    {"stockSymbol":"005930","quantity":2,"avgBuyPrice":50000}
                    """)).andExpect(status().isOk()).andExpect(jsonPath("$.profitLoss").doesNotExist())
                .andReturn().getResponse();
        String path = "/api/portfolio/" + json.readTree(response.getContentAsByteArray()).get("id");
        http.perform(put(path + "?quantity=3").header("Authorization", other)).andExpect(status().is4xxClientError());
        http.perform(delete(path).header("Authorization", other)).andExpect(status().is4xxClientError());
        http.perform(get("/api/portfolio").header("Authorization", owner)).andExpect(jsonPath("$[0].quantity").value(2));
        http.perform(delete(path).header("Authorization", owner)).andExpect(status().isOk());
    }
}
