package io.github.samnascimento.ledgerflow.accounts;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface AccountRepository extends Repository<Account, UUID> {

    Account save(Account account);

    Optional<Account> findById(UUID id);
}
