package io.github.samnascimento.ledgerflow.accounts;

import java.util.UUID;

public class AccountBlockedException extends RuntimeException {

    AccountBlockedException(UUID accountId) {
        super("Account is blocked: " + accountId);
    }
}
