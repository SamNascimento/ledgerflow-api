package io.github.samnascimento.ledgerflow.accounts;

import java.util.Currency;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final AccountRepository accounts;

    AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /** A API só abre contas de cliente; a de compensação é interna. */
    @Transactional
    public Account openCustomer(Currency currency) {
        return accounts.save(Account.openCustomer(currency));
    }

    @Transactional(readOnly = true)
    public Account get(UUID id) {
        return accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    @Transactional
    public Account block(UUID id) {
        Account account = getForUpdate(id);
        account.block();
        return account;
    }

    @Transactional
    public Account activate(UUID id) {
        Account account = getForUpdate(id);
        account.activate();
        return account;
    }

    private Account getForUpdate(UUID id) {
        return accounts.findByIdForUpdate(id)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }
}
