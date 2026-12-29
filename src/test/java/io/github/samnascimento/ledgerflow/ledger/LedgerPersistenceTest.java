package io.github.samnascimento.ledgerflow.ledger;

import static io.github.samnascimento.ledgerflow.shared.SupportedCurrency.BRL;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samnascimento.ledgerflow.TestcontainersConfiguration;
import io.github.samnascimento.ledgerflow.accounts.Account;
import io.github.samnascimento.ledgerflow.accounts.AccountRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Usa transações reais, com commit, para que o trigger diferido de balanceamento seja executado. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LedgerPersistenceTest {

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private JournalEntryRepository journalEntries;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void firstMigrationIsApplied() {
        Boolean success = jdbc.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '1'", Boolean.class);

        assertThat(success).isTrue();
    }

    @Test
    void accountsEntryAndLinesAreReloadedUnchanged() {
        record Saved(Account clearing, Account customer, JournalEntry entry) {
        }
        Saved saved = transaction.execute(status -> {
            Account clearing = accounts.save(Account.openClearing(BRL));
            Account customer = accounts.save(Account.openCustomer(BRL));
            clearing.debit(10_000);
            customer.credit(10_000);
            JournalEntry entry = journalEntries.save(JournalEntry.post(List.of(
                    LedgerLine.debit(clearing.getId(), 10_000, BRL, clearing.getBalanceCents()),
                    LedgerLine.credit(customer.getId(), 10_000, BRL, customer.getBalanceCents()))));
            return new Saved(clearing, customer, entry);
        });

        transaction.executeWithoutResult(status -> {
            assertSameAccount(saved.clearing());
            assertSameAccount(saved.customer());

            JournalEntry reloaded = journalEntries.findById(saved.entry().getId()).orElseThrow();
            assertThat(reloaded).isNotSameAs(saved.entry());
            assertThat(reloaded.getCreatedAt()).isEqualTo(saved.entry().getCreatedAt());
            assertThat(reloaded.getLines())
                    .usingRecursiveFieldByFieldElementComparatorIgnoringFields(
                            "journalEntry", "lineSequence")
                    .containsExactlyElementsOf(saved.entry().getLines());
            assertThat(reloaded.getLines()).extracting(LedgerLine::getBalanceAfterCents)
                    .containsExactly(-10_000L, 10_000L);
            assertThat(reloaded.getLines()).extracting(LedgerLine::getLineSequence)
                    .doesNotContainNull();
        });
    }

    @Test
    void lineSequenceFollowsInsertionOrder() {
        UUID entryId = transaction.execute(status -> {
            UUID clearing = accounts.save(Account.openClearing(BRL)).getId();
            UUID customer = accounts.save(Account.openCustomer(BRL)).getId();
            return journalEntries.save(JournalEntry.post(List.of(
                    LedgerLine.debit(clearing, 300, BRL, -300),
                    LedgerLine.credit(customer, 100, BRL, 100),
                    LedgerLine.credit(customer, 200, BRL, 300)))).getId();
        });

        transaction.executeWithoutResult(status -> {
            List<LedgerLine> lines = journalEntries.findById(entryId).orElseThrow().getLines();
            assertThat(lines).extracting(LedgerLine::getLineSequence)
                    .doesNotContainNull()
                    .isSorted();
            assertThat(lines).extracting(LedgerLine::getAmountCents)
                    .containsExactly(300L, 100L, 200L);
        });
    }

    @Test
    void balanceChangeIncrementsAccountVersion() {
        UUID id = transaction.execute(status -> accounts.save(Account.openCustomer(BRL)).getId());

        transaction.executeWithoutResult(
                status -> accounts.findById(id).orElseThrow().credit(500));

        Account reloaded = accounts.findById(id).orElseThrow();
        assertThat(reloaded.getBalanceCents()).isEqualTo(500);
        assertThat(reloaded.getVersion()).isEqualTo(1);
    }

    private void assertSameAccount(Account expected) {
        Account reloaded = accounts.findById(expected.getId()).orElseThrow();
        assertThat(reloaded).isNotSameAs(expected);
        assertThat(reloaded).usingRecursiveComparison().isEqualTo(expected);
    }
}
