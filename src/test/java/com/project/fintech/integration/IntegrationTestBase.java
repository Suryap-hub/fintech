package com.project.fintech.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Full application (all layers, real infrastructure). @ServiceConnection points Spring Boot's
 * datasource, Redis and Kafka settings at the containers automatically.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
public abstract class IntegrationTestBase {

    @ServiceConnection
    static final PostgreSQLContainer<?> postgres = Containers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> redis = Containers.REDIS;

    @ServiceConnection
    static final KafkaContainer kafka = Containers.KAFKA;

    private static final AtomicInteger USER_SEQ = new AtomicInteger();

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    protected static final String PASSWORD = "Str0ng@Pass";

    /** Registers a fresh user and returns (id, access token, refresh token). */
    protected TestUser newUser() throws Exception {
        String email = "user" + USER_SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 8)
                + "@example.com";
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                        + "\",\"fullName\":\"Test User\",\"phone\":\"+919999999999\"}"));
        return login(email, PASSWORD);
    }

    protected TestUser login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")).andReturn();
        JsonNode data = json(result).get("data");
        return new TestUser(data.get("user").get("id").asLong(), email, data.get("accessToken").asText(),
                data.get("refreshToken").asText());
    }

    protected JsonNode createAccount(TestUser user, String currency) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/accounts").header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"SAVINGS\",\"currency\":\"" + currency + "\"}")).andReturn();
        return json(result).get("data");
    }

    protected MvcResult deposit(TestUser user, long accountId, String amount) throws Exception {
        return mockMvc.perform(post("/api/v1/transactions/deposit").header("Authorization", user.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountId\":" + accountId + ",\"amount\":" + amount + "}")).andReturn();
    }

    protected String balance(TestUser user, long accountId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/accounts/" + accountId + "/balance")
                .header("Authorization", user.bearer())).andReturn();
        // asText() avoids double rounding; stripTrailingZeros makes "700.00" compare as "700"
        return new java.math.BigDecimal(json(result).get("data").get("availableBalance").asText())
                .stripTrailingZeros().toPlainString();
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    protected record TestUser(long id, String email, String accessToken, String refreshToken) {
        String bearer() {
            return "Bearer " + accessToken;
        }
    }
}
