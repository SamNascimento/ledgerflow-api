package io.github.samnascimento.ledgerflow.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.samnascimento.ledgerflow.TestcontainersConfiguration;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Grava direto por SQL, contornando o domínio, para provar que o PostgreSQL recusa sozinho. As
 * linhas não podem ser apagadas, por isso cada teste cria e consulta os próprios registros.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LedgerSchemaConstraintsTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String RESTRICT_VIOLATION = "23001";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @Test
    void negativeBalanceIsRejectedForCustomerAccount() {
        assertViolation(() -> insertAccount("CUSTOMER", "ACTIVE", "BRL", -1),
                CHECK_VIOLATION, "ck_accounts_customer_balance");
    }

    @Test
    void negativeBalanceIsAcceptedForClearingAccount() {
        UUID id = insertAccount("CLEARING", "ACTIVE", "BRL", -10_000);

        assertThat(jdbc.queryForObject(
                "SELECT balance_cents FROM accounts WHERE id = ?", Long.class, id))
                .isEqualTo(-10_000);
    }

    @Test
    void blockedClearingAccountIsRejected() {
        assertViolation(() -> insertAccount("CLEARING", "BLOCKED", "BRL", 0),
                CHECK_VIOLATION, "ck_accounts_clearing_active");
    }

    @ParameterizedTest
    @CsvSource({
            "SAVINGS,  ACTIVE, BRL, ck_accounts_type",
            "CUSTOMER, CLOSED, BRL, ck_accounts_status",
            "CUSTOMER, ACTIVE, USD, ck_accounts_currency"
    })
    void invalidAccountValuesAreRejected(String type, String status, String currency,
            String constraint) {
        assertViolation(() -> insertAccount(type, status, currency, 0),
                CHECK_VIOLATION, constraint);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void nonPositiveLineAmountIsRejected(long amount) {
        UUID account = insertAccount("CUSTOMER", "ACTIVE", "BRL", 0);

        assertViolation(() -> insertInNewEntry(account, "DEBIT", amount, "BRL"),
                CHECK_VIOLATION, "ck_ledger_lines_amount");
    }

    @ParameterizedTest
    @CsvSource({
            "OTHER, BRL, ck_ledger_lines_direction",
            "DEBIT, USD, ck_ledger_lines_currency"
    })
    void invalidLineValuesAreRejected(String direction, String currency, String constraint) {
        UUID account = insertAccount("CUSTOMER", "ACTIVE", "BRL", 0);

        assertViolation(() -> insertInNewEntry(account, direction, 100, currency),
                CHECK_VIOLATION, constraint);
    }

    @Test
    void lineForUnknownAccountIsRejected() {
        assertViolation(() -> insertInNewEntry(UUID.randomUUID(), "DEBIT", 100, "BRL"),
                FOREIGN_KEY_VIOLATION, "fk_ledger_lines_account");
    }

    @Test
    void lineForUnknownJournalEntryIsRejected() {
        UUID account = insertAccount("CUSTOMER", "ACTIVE", "BRL", 0);

        assertViolation(() -> insertLine(UUID.randomUUID(), account, "DEBIT", 100, "BRL"),
                FOREIGN_KEY_VIOLATION, "fk_ledger_lines_journal_entry");
    }

    @Test
    void balancedEntryIsCommitted() {
        UUID entry = insertBalancedEntry();

        assertThat(linesOf(entry)).hasSize(2);
    }

    @Test
    void entryWithoutLinesIsRejectedOnCommit() {
        UUID entry = UUID.randomUUID();

        assertViolation(() -> transaction.executeWithoutResult(status -> insertEntry(entry, 2)),
                CHECK_VIOLATION, "ck_journal_entries_balanced");
        assertThat(entryExists(entry)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "100,  0",
            "100, 99"
    })
    void incompleteOrUnbalancedEntryIsRejectedOnCommit(long debit, long credit) {
        UUID account = insertAccount("CLEARING", "ACTIVE", "BRL", 0);
        UUID entry = UUID.randomUUID();

        assertViolation(() -> transaction.executeWithoutResult(status -> {
            insertEntry(entry, 2);
            insertLine(entry, account, "DEBIT", debit, "BRL");
            if (credit > 0) {
                insertLine(entry, account, "CREDIT", credit, "BRL");
            }
        }), CHECK_VIOLATION, "ck_journal_entries_balanced");
        assertThat(entryExists(entry)).isFalse();
        assertThat(linesOf(entry)).isEmpty();
    }

    @Test
    void lineAppendedToCommittedEntryIsRejected() {
        UUID entry = insertBalancedEntry();
        UUID account = insertAccount("CUSTOMER", "ACTIVE", "BRL", 0);

        assertViolation(() -> insertLine(entry, account, "CREDIT", 1, "BRL"),
                CHECK_VIOLATION, "ck_journal_entries_balanced");
        assertThat(linesOf(entry)).hasSize(2);
    }

    @Test
    void balancedPairAppendedToCommittedEntryIsRejected() {
        UUID entry = insertBalancedEntry();
        UUID account = insertAccount("CLEARING", "ACTIVE", "BRL", 0);
        List<Map<String, Object>> before = linesOf(entry);

        assertViolation(() -> transaction.executeWithoutResult(status -> {
            insertLine(entry, account, "DEBIT", 50, "BRL");
            insertLine(entry, account, "CREDIT", 50, "BRL");
        }), CHECK_VIOLATION, "ck_journal_entries_balanced");
        assertThat(linesOf(entry)).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({
            "3, 1",
            "2, 2"
    })
    void balancedEntryWithAnotherNumberOfLinesIsRejectedOnCommit(int declared, int pairs) {
        UUID account = insertAccount("CLEARING", "ACTIVE", "BRL", 0);
        UUID entry = UUID.randomUUID();

        assertViolation(() -> transaction.executeWithoutResult(status -> {
            insertEntry(entry, declared);
            for (int i = 0; i < pairs; i++) {
                insertLine(entry, account, "DEBIT", 100, "BRL");
                insertLine(entry, account, "CREDIT", 100, "BRL");
            }
        }), CHECK_VIOLATION, "ck_journal_entries_balanced");
        assertThat(entryExists(entry)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void declaredLineCountBelowTwoIsRejected(int declared) {
        assertViolation(() -> insertEntry(UUID.randomUUID(), declared),
                CHECK_VIOLATION, "ck_journal_entries_line_count");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE journal_entries SET created_at = '2020-01-01' WHERE id = ?",
            "UPDATE journal_entries SET line_count = 4 WHERE id = ?",
            "DELETE FROM journal_entries WHERE id = ?"
    })
    void committedEntriesCannotBeUpdatedOrDeleted(String sql) {
        UUID entry = insertBalancedEntry();
        Map<String, Object> before = entryRow(entry);

        assertViolation(() -> jdbc.update(sql, entry), RESTRICT_VIOLATION, "append-only");
        assertThat(entryRow(entry)).isEqualTo(before);
    }

    @Test
    void explicitRollbackDoesNotRunTheBalanceCheck() {
        UUID entry = UUID.randomUUID();

        transaction.executeWithoutResult(status -> {
            insertEntry(entry, 2);
            status.setRollbackOnly();
        });

        assertThat(entryExists(entry)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE ledger_lines SET amount_cents = amount_cents + 1 WHERE journal_entry_id = ?",
            "DELETE FROM ledger_lines WHERE journal_entry_id = ?"
    })
    void committedLinesCannotBeUpdatedOrDeleted(String sql) {
        UUID entry = insertBalancedEntry();
        List<Map<String, Object>> before = linesOf(entry);

        assertViolation(() -> jdbc.update(sql, entry), RESTRICT_VIOLATION, "append-only");
        assertThat(linesOf(entry)).isEqualTo(before);
    }

    @Test
    void committedLineCannotBeMovedToAnotherEntry() {
        UUID source = insertBalancedEntry();
        UUID target = insertBalancedEntry();
        List<Map<String, Object>> before = linesOf(source);

        assertViolation(() -> jdbc.update(
                "UPDATE ledger_lines SET journal_entry_id = ? WHERE journal_entry_id = ?",
                target, source), RESTRICT_VIOLATION, "append-only");
        assertThat(linesOf(source)).isEqualTo(before);
        assertThat(linesOf(target)).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "TRUNCATE ledger_lines",
            "TRUNCATE journal_entries CASCADE"
    })
    void ledgerLinesCannotBeTruncated(String sql) {
        UUID entry = insertBalancedEntry();

        assertViolation(() -> jdbc.execute(sql), RESTRICT_VIOLATION, "append-only");
        assertThat(linesOf(entry)).hasSize(2);
    }

    private static void assertViolation(ThrowingCallable action, String sqlState, String detail) {
        assertThatThrownBy(action)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class,
                        e -> assertThat(e.getSQLState()).isEqualTo(sqlState))
                .hasMessageContaining(detail);
    }

    private UUID insertAccount(String type, String status, String currency, long balance) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO accounts (id, type, status, currency, balance_cents, version, created_at)
                VALUES (?, ?, ?, ?, ?, 0, now())
                """, id, type, status, currency, balance);
        return id;
    }

    private void insertEntry(UUID id, int lineCount) {
        jdbc.update("INSERT INTO journal_entries (id, created_at, line_count) VALUES (?, now(), ?)",
                id, lineCount);
    }

    private void insertLine(UUID entry, UUID account, String direction, long amount,
            String currency) {
        jdbc.update("""
                INSERT INTO ledger_lines (id, journal_entry_id, account_id, direction,
                                          amount_cents, currency, balance_after_cents)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                """, UUID.randomUUID(), entry, account, direction, amount, currency);
    }

    /** Lançamento e linha na mesma transação, para a falha vir da constraint da linha. */
    private void insertInNewEntry(UUID account, String direction, long amount, String currency) {
        transaction.executeWithoutResult(status -> {
            UUID entry = UUID.randomUUID();
            insertEntry(entry, 2);
            insertLine(entry, account, direction, amount, currency);
        });
    }

    private UUID insertBalancedEntry() {
        UUID clearing = insertAccount("CLEARING", "ACTIVE", "BRL", -100);
        UUID customer = insertAccount("CUSTOMER", "ACTIVE", "BRL", 100);
        UUID entry = UUID.randomUUID();
        transaction.executeWithoutResult(status -> {
            insertEntry(entry, 2);
            insertLine(entry, clearing, "DEBIT", 100, "BRL");
            insertLine(entry, customer, "CREDIT", 100, "BRL");
        });
        return entry;
    }

    private boolean entryExists(UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM journal_entries WHERE id = ?", Long.class, id) > 0;
    }

    private Map<String, Object> entryRow(UUID id) {
        return jdbc.queryForMap("SELECT * FROM journal_entries WHERE id = ?", id);
    }

    private List<Map<String, Object>> linesOf(UUID entry) {
        return jdbc.queryForList(
                "SELECT * FROM ledger_lines WHERE journal_entry_id = ? ORDER BY line_sequence",
                entry);
    }
}
