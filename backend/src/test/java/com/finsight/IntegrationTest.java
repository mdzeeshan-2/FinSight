package com.finsight;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Runs the real application against a real PostgreSQL database, through HTTP and the security filter chain. */
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
public abstract class IntegrationTest {

    protected record TestAccount(UUID id, String number) {
    }

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper json;
    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("TRUNCATE users, accounts, transactions, chat_messages CASCADE");
    }

    protected String registerUser(String email) throws Exception {
        MvcResult result = send(post("/api/auth/register"), null,
                Map.of("name", "Test User", "email", email, "password", "password123"));
        return body(result).at("/data/token").asText();
    }

    protected TestAccount openAccount(String token) throws Exception {
        JsonNode data = body(send(post("/api/accounts"), token, Map.of("type", "SAVINGS"))).get("data");
        return new TestAccount(UUID.fromString(data.get("id").asText()), data.get("accountNumber").asText());
    }

    protected TestAccount openAccount(String token, String openingDeposit) throws Exception {
        TestAccount account = openAccount(token);
        send(post("/api/transactions/deposit"), token, Map.of("accountId", account.id(), "amount", openingDeposit));
        return account;
    }

    protected MvcResult transfer(String token, TestAccount from, TestAccount to, String amount) throws Exception {
        return send(post("/api/transactions/transfer"), token, transferBody(from, to, amount));
    }

    protected Map<String, Object> transferBody(TestAccount from, TestAccount to, String amount) {
        return Map.of("fromAccountId", from.id(), "toAccountNumber", to.number(), "amount", amount);
    }

    protected MvcResult send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        request.contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.content(json.writeValueAsString(body));
        }
        return mvc.perform(request).andReturn();
    }

    protected MvcResult fetch(String path, String token) throws Exception {
        return send(get(path), token, null);
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    protected int status(MvcResult result) {
        return result.getResponse().getStatus();
    }

    protected BigDecimal balanceOf(TestAccount account) {
        return jdbc.queryForObject("SELECT balance FROM accounts WHERE id = ?", BigDecimal.class, account.id());
    }

    /** Starts every task at the same moment and returns the HTTP status of each. */
    protected List<Integer> runTogether(List<Callable<Integer>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Integer> results = new ArrayList<>();
            for (Future<Integer> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
