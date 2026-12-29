package io.github.samnascimento.ledgerflow.accounts;

public enum AccountType {
    CUSTOMER,
    /** Conta interna de compensação: contrapartida dos depósitos, com saldo que fica negativo. */
    CLEARING
}
