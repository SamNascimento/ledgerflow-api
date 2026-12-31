package io.github.samnascimento.ledgerflow.accounts;

import java.time.Instant;
import java.util.UUID;

/** Contrato público da conta: a entidade tem campos, como {@code version}, que não saem daqui. */
public record AccountResponse(UUID id, AccountType type, AccountStatus status, String currency,
        long balanceCents, Instant createdAt) {

    static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getType(), account.getStatus(),
                account.getCurrency().getCurrencyCode(), account.getBalanceCents(),
                account.getCreatedAt());
    }
}
