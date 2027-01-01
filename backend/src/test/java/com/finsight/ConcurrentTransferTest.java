package com.finsight;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;

class ConcurrentTransferTest extends IntegrationTest {

    @Test
    void simultaneousTransfersNeverLoseAnUpdate() throws Exception {
        String token = registerUser("parallel@example.com");
        TestAccount from = openAccount(token, "1000.00");
        TestAccount to = openAccount(token);

        List<Callable<Integer>> tasks =
                Collections.nCopies(20, () -> status(transfer(token, from, to, "10.00")));

        assertThat(runTogether(tasks)).containsOnly(200);
        assertThat(balanceOf(from)).isEqualByComparingTo("800.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("200.00");
    }

    @Test
    void simultaneousTransfersCannotOverdrawAnAccount() throws Exception {
        String token = registerUser("overdraw@example.com");
        TestAccount from = openAccount(token, "100.00");
        TestAccount to = openAccount(token);

        List<Callable<Integer>> tasks =
                Collections.nCopies(10, () -> status(transfer(token, from, to, "50.00")));
        List<Integer> statuses = runTogether(tasks);

        assertThat(Collections.frequency(statuses, 200)).isEqualTo(2);
        assertThat(Collections.frequency(statuses, 400)).isEqualTo(8);
        assertThat(balanceOf(from)).isEqualByComparingTo("0.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("100.00");
    }

    @Test
    void oppositeTransfersDoNotDeadlockAndPreserveTheTotal() throws Exception {
        String token = registerUser("opposite@example.com");
        TestAccount a = openAccount(token, "500.00");
        TestAccount b = openAccount(token, "500.00");

        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> status(transfer(token, a, b, "10.00")));
            tasks.add(() -> status(transfer(token, b, a, "5.00")));
        }

        assertThat(runTogether(tasks)).containsOnly(200);
        assertThat(balanceOf(a)).isEqualByComparingTo("450.00");
        assertThat(balanceOf(b)).isEqualByComparingTo("550.00");
    }
}
