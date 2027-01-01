package com.finsight;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class IdempotencyTest extends IntegrationTest {

    private String token;
    private TestAccount from;
    private TestAccount to;

    @BeforeEach
    void openAccounts() throws Exception {
        token = registerUser("retry@example.com");
        from = openAccount(token, "100.00");
        to = openAccount(token);
    }

    private MvcResult transferWithKey(String key, String amount) throws Exception {
        return send(post("/api/transactions/transfer").header("Idempotency-Key", key), token,
                transferBody(from, to, amount));
    }

    @Test
    void retryReturnsTheFirstResultWithoutMovingMoneyAgain() throws Exception {
        MvcResult first = transferWithKey("key-1", "30.00");
        MvcResult retry = transferWithKey("key-1", "30.00");

        assertThat(status(first)).isEqualTo(200);
        assertThat(status(retry)).isEqualTo(200);
        assertThat(body(retry).at("/data/id").asText()).isNotBlank().isEqualTo(body(first).at("/data/id").asText());
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
    }

    @Test
    void simultaneousRetriesMoveMoneyOnce() throws Exception {
        assertThat(runTogether(Collections.nCopies(8, () -> status(transferWithKey("same-key", "30.00")))))
                .containsOnly(200);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("30.00");
    }

    @Test
    void reusingAKeyForADifferentRequestIsRejected() throws Exception {
        transferWithKey("key-1", "30.00");

        assertThat(status(transferWithKey("key-1", "40.00"))).isEqualTo(422);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
    }

    @Test
    void failedRequestDoesNotUseUpItsKey() throws Exception {
        assertThat(status(transferWithKey("key-1", "150.00"))).isEqualTo(400);
        send(post("/api/transactions/deposit"), token,
                Map.of("accountId", from.id(), "amount", "100.00"));

        assertThat(status(transferWithKey("key-1", "150.00"))).isEqualTo(200);
        assertThat(balanceOf(from)).isEqualByComparingTo("50.00");
    }

    @Test
    void usersCanChooseTheSameKeyIndependently() throws Exception {
        transferWithKey("shared", "10.00");
        String otherToken = registerUser("other@example.com");
        TestAccount otherFrom = openAccount(otherToken, "50.00");

        MvcResult result = send(post("/api/transactions/transfer").header("Idempotency-Key", "shared"), otherToken,
                transferBody(otherFrom, to, "5.00"));

        assertThat(status(result)).isEqualTo(200);
        assertThat(balanceOf(otherFrom)).isEqualByComparingTo("45.00");
    }
}
