package com.finsight;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class MoneyRulesTest extends IntegrationTest {

    @Test
    void bothSidesOfATransferAreRecordedAndBalancesMatchTheHistory() throws Exception {
        String token = registerUser("ledger@example.com");
        TestAccount from = openAccount(token, "100.00");
        TestAccount to = openAccount(token);
        MvcResult result = transfer(token, from, to, "25.50");
        send(post("/api/transactions/withdraw"), token, Map.of("accountId", to.id(), "amount", "5.50"));

        assertThat(body(result).at("/data/createdAt").asText()).isNotBlank();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM transactions
                WHERE transfer_id = (SELECT transfer_id FROM transactions WHERE type = 'TRANSFER_OUT')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM accounts a WHERE a.balance <> (
                    SELECT coalesce(sum(CASE WHEN t.type IN ('DEPOSIT', 'TRANSFER_IN')
                                             THEN t.amount ELSE -t.amount END), 0)
                    FROM transactions t WHERE t.account_id = a.id)
                """, Integer.class)).as("accounts whose balance disagrees with their history").isZero();
    }

    @Test
    void usersCannotReadOrSpendFromSomeoneElsesAccount() throws Exception {
        TestAccount victim = openAccount(registerUser("victim@example.com"), "100.00");
        String attacker = registerUser("attacker@example.com");
        TestAccount mine = openAccount(attacker);

        assertThat(status(fetch("/api/accounts/" + victim.id(), attacker))).isEqualTo(403);
        assertThat(status(fetch("/api/transactions/" + victim.id(), attacker))).isEqualTo(403);
        assertThat(status(transfer(attacker, victim, mine, "10.00"))).isEqualTo(403);
        assertThat(balanceOf(victim)).isEqualByComparingTo("100.00");
    }

    @Test
    void invalidTransfersAreRejectedWithoutChangingBalances() throws Exception {
        String token = registerUser("rules@example.com");
        TestAccount from = openAccount(token, "100.00");
        TestAccount to = openAccount(token);

        assertThat(status(transfer(token, from, to, "100.01"))).isEqualTo(400);
        assertThat(status(transfer(token, from, to, "0"))).isEqualTo(400);
        assertThat(status(transfer(token, from, to, "-5"))).isEqualTo(400);
        assertThat(status(transfer(token, from, to, "1.005"))).isEqualTo(400);
        assertThat(status(transfer(token, from, from, "5.00"))).isEqualTo(400);
        assertThat(status(transfer(token, from, new TestAccount(UUID.randomUUID(), "FS0"), "5.00"))).isEqualTo(404);
        assertThat(balanceOf(from)).isEqualByComparingTo("100.00");
    }

    @Test
    void databaseItselfRefusesANegativeBalance() throws Exception {
        TestAccount account = openAccount(registerUser("constraint@example.com"), "10.00");

        assertThatThrownBy(() -> jdbc.update("UPDATE accounts SET balance = -1 WHERE id = ?", account.id()))
                .hasMessageContaining("accounts_balance_not_negative");
    }
}
