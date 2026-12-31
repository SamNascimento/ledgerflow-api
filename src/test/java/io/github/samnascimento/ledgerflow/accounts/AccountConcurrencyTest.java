package io.github.samnascimento.ledgerflow.accounts;

import static io.github.samnascimento.ledgerflow.shared.SupportedCurrency.BRL;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samnascimento.ledgerflow.TestcontainersConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Uma transação segura o lock da conta enquanto os bloqueios rodam em outras threads. Ela só faz
 * commit depois que o PostgreSQL mostra os concorrentes esperando, o que dispensa pausas fixas.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AccountConcurrencyTest {

    @Autowired
    private AccountService service;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void blockWaitsForOngoingMovementAndKeepsBothChanges() throws Exception {
        UUID id = accounts.save(Account.openCustomer(BRL)).getId();

        runWhileLocked(id, 1, account -> account.credit(500));

        Account reloaded = accounts.findById(id).orElseThrow();
        assertThat(reloaded.getBalanceCents()).isEqualTo(500);
        assertThat(reloaded.getStatus()).isEqualTo(AccountStatus.BLOCKED);
    }

    @Test
    void simultaneousBlocksAllSucceed() throws Exception {
        UUID id = accounts.save(Account.openCustomer(BRL)).getId();

        runWhileLocked(id, 2, account -> {
        });

        Account reloaded = accounts.findById(id).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(reloaded.getVersion()).isEqualTo(1);
    }

    private void runWhileLocked(UUID id, int blockers,
            Consumer<Account> change) throws Exception {
        try (var executor = Executors.newFixedThreadPool(blockers)) {
            List<Future<Account>> blocks = new ArrayList<>();
            transaction.executeWithoutResult(status -> {
                change.accept(accounts.findByIdForUpdate(id).orElseThrow());
                for (int i = 0; i < blockers; i++) {
                    blocks.add(executor.submit(() -> service.block(id)));
                }
                awaitLockWaiters(blockers);
            });
            for (Future<Account> block : blocks) {
                assertThat(block.get(10, TimeUnit.SECONDS).getStatus())
                        .isEqualTo(AccountStatus.BLOCKED);
            }
        }
    }

    private void awaitLockWaiters(int expected) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            // A consulta roda na transação atual, e pg_stat_activity é congelada por transação.
            jdbc.execute("SELECT pg_stat_clear_snapshot()");
            Integer waiting = jdbc.queryForObject("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock'
                    """, Integer.class);
            if (waiting >= expected) {
                return;
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Expected " + expected + " transaction(s) waiting for the lock");
    }
}
