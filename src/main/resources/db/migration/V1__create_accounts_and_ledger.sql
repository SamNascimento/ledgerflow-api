-- Contas e ledger de partidas dobradas.
-- Para toda conta vale: saldo = créditos - débitos.

CREATE TABLE accounts (
    id            uuid        NOT NULL,
    type          varchar(20) NOT NULL,
    status        varchar(20) NOT NULL,
    currency      varchar(3)  NOT NULL,
    balance_cents bigint      NOT NULL,
    version       bigint      NOT NULL,
    created_at    timestamptz NOT NULL,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT ck_accounts_type CHECK (type IN ('CUSTOMER', 'CLEARING')),
    CONSTRAINT ck_accounts_status CHECK (status IN ('ACTIVE', 'BLOCKED')),
    CONSTRAINT ck_accounts_currency CHECK (currency = 'BRL'),
    -- A conta de compensação fica negativa nos depósitos; a de cliente nunca pode ficar.
    CONSTRAINT ck_accounts_customer_balance CHECK (type <> 'CUSTOMER' OR balance_cents >= 0)
);

CREATE TABLE journal_entries (
    id         uuid        NOT NULL,
    created_at timestamptz NOT NULL,
    -- Quantidade de linhas com que o lançamento nasceu. Impede acrescentar linhas depois, mesmo
    -- um par balanceado, que passaria pela conferência de débitos e créditos.
    line_count integer     NOT NULL,
    CONSTRAINT pk_journal_entries PRIMARY KEY (id),
    CONSTRAINT ck_journal_entries_line_count CHECK (line_count >= 2)
);

CREATE TABLE ledger_lines (
    id                  uuid       NOT NULL,
    -- Ordem determinística do extrato. O horário não serve, pois pode empatar ou inverter.
    line_sequence       bigint     GENERATED ALWAYS AS IDENTITY,
    journal_entry_id    uuid       NOT NULL,
    account_id          uuid       NOT NULL,
    direction           varchar(6) NOT NULL,
    amount_cents        bigint     NOT NULL,
    currency            varchar(3) NOT NULL,
    balance_after_cents bigint     NOT NULL,
    CONSTRAINT pk_ledger_lines PRIMARY KEY (id),
    CONSTRAINT uq_ledger_lines_line_sequence UNIQUE (line_sequence),
    CONSTRAINT fk_ledger_lines_journal_entry
        FOREIGN KEY (journal_entry_id) REFERENCES journal_entries (id),
    CONSTRAINT fk_ledger_lines_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT ck_ledger_lines_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_lines_amount CHECK (amount_cents > 0),
    CONSTRAINT ck_ledger_lines_currency CHECK (currency = 'BRL')
);

CREATE INDEX ix_ledger_lines_journal_entry_id ON ledger_lines (journal_entry_id);

-- Imutabilidade: correções são feitas com um lançamento de estorno, nunca editando linhas.
-- O TRUNCATE entra porque não dispara triggers de DELETE.
CREATE FUNCTION reject_append_only_change() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION '% is append-only: % is not allowed', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER tg_ledger_lines_immutable
    BEFORE UPDATE OR DELETE OR TRUNCATE ON ledger_lines
    FOR EACH STATEMENT
EXECUTE FUNCTION reject_append_only_change();

CREATE TRIGGER tg_journal_entries_immutable
    BEFORE UPDATE OR DELETE OR TRUNCATE ON journal_entries
    FOR EACH STATEMENT
EXECUTE FUNCTION reject_append_only_change();

-- Balanceamento: conferido no COMMIT, porque entre a primeira e a última linha o lançamento está
-- necessariamente desbalanceado.
-- Só o INSERT é verificado porque as duas tabelas são somente de inserção. Se esse bloqueio for
-- removido, a verificação precisa passar a cobrir OLD e NEW journal_entry_id, e line_count deixa
-- de proteger contra linhas acrescentadas.
CREATE FUNCTION assert_journal_entry_balanced(entry_id uuid) RETURNS void
    LANGUAGE plpgsql
AS $$
DECLARE
    declared_count integer;
    actual_count   bigint;
    debit_total    numeric;
    credit_total   numeric;
BEGIN
    SELECT line_count INTO declared_count FROM journal_entries WHERE id = entry_id;

    SELECT count(*),
           coalesce(sum(amount_cents) FILTER (WHERE direction = 'DEBIT'), 0),
           coalesce(sum(amount_cents) FILTER (WHERE direction = 'CREDIT'), 0)
    INTO actual_count, debit_total, credit_total
    FROM ledger_lines
    WHERE journal_entry_id = entry_id;

    -- O mínimo de duas linhas vem de ck_journal_entries_line_count.
    IF actual_count <> declared_count OR debit_total <> credit_total THEN
        RAISE EXCEPTION
            'ck_journal_entries_balanced: entry % declares % line(s), has %, debits %, credits %',
            entry_id, declared_count, actual_count, debit_total, credit_total
            USING ERRCODE = 'check_violation';
    END IF;
END;
$$;

CREATE FUNCTION check_balance_of_inserted_line() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM assert_journal_entry_balanced(NEW.journal_entry_id);
    RETURN NULL;
END;
$$;

CREATE FUNCTION check_balance_of_inserted_entry() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM assert_journal_entry_balanced(NEW.id);
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER tg_ledger_lines_balanced
    AFTER INSERT ON ledger_lines
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
EXECUTE FUNCTION check_balance_of_inserted_line();

-- Cobre o lançamento gravado sem nenhuma linha, que o trigger acima não enxerga.
CREATE CONSTRAINT TRIGGER tg_journal_entries_balanced
    AFTER INSERT ON journal_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
EXECUTE FUNCTION check_balance_of_inserted_entry();
