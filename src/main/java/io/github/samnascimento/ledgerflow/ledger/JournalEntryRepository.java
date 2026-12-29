package io.github.samnascimento.ledgerflow.ledger;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Expõe somente gravação e leitura: lançamentos não são alterados nem excluídos. */
public interface JournalEntryRepository extends Repository<JournalEntry, UUID> {

    JournalEntry save(JournalEntry entry);

    Optional<JournalEntry> findById(UUID id);
}
