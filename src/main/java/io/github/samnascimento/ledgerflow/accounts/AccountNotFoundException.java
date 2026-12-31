package io.github.samnascimento.ledgerflow.accounts;

import java.util.UUID;

public class AccountNotFoundException extends RuntimeException {

    AccountNotFoundException(UUID accountId) {
        super("Account not found: " + accountId);
    }
}
