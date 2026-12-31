-- A conta de compensação é a contrapartida de todos os depósitos e não pode ser bloqueada.
ALTER TABLE accounts
    ADD CONSTRAINT ck_accounts_clearing_active CHECK (type <> 'CLEARING' OR status = 'ACTIVE');
