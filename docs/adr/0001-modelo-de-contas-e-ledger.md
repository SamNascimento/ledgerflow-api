# ADR 0001: modelo de contas e ledger

- Status: aceito
- Data: 29/12/2026
- Issue: #2

## Contexto

Depósito, transferência e extrato dependem do modelo de partidas dobradas. Erros nesse modelo ficam caros depois que há dados gravados.

## Decisões

### 1. As entidades JPA são as entidades de domínio

`Account`, `JournalEntry` e `LedgerLine` têm a mesma forma no domínio e no banco. Modelos separados dobrariam as classes e exigiriam mapeadores sem proteger nenhuma invariante.

Consequências: o domínio conhece anotações do Jakarta Persistence e do Hibernate, e o Hibernate recarrega objetos sem passar pelas factories. Nesse caminho quem protege é o PostgreSQL. Revisitar se as formas divergirem.

### 2. Uma única fórmula de saldo

Para toda conta, `saldo = créditos - débitos`. Um depósito de R$ 100,00:

| Conta | Direção | Valor (centavos) | Saldo após |
|---|---|---|---|
| Compensação | `DEBIT` | 10000 | -10000 |
| Cliente | `CREDIT` | 10000 | 10000 |

A conta de compensação fica negativa, o que representa o total que entrou no ledger por depósitos. Somente a conta de cliente tem a constraint de saldo não negativo.

Consequências: a soma de todos os saldos é sempre zero e cada saldo deve ser igual à soma das linhas da conta, o que permite reconciliar com duas consultas. A leitura difere da contabilidade tradicional, em que uma conta devedora teria saldo positivo.

### 3. Balanceamento garantido também no PostgreSQL

`JournalEntry.post` valida o lançamento. Duas constraint triggers diferidas repetem a regra no `COMMIT`: débitos iguais aos créditos e quantidade de linhas igual a `journal_entries.line_count`, que um `CHECK` obriga a ser pelo menos 2. O diferimento é necessário porque, entre a primeira e a última linha, o lançamento está sempre desbalanceado. O trigger em `journal_entries` cobre o lançamento sem nenhuma linha.

`line_count` existe para o lançamento gravado não receber linhas novas. Só conferir débitos e créditos deixaria passar um par balanceado acrescentado depois. Guardar o ID da transação criadora resolveria o mesmo, mas esse número só vale no servidor que o gerou e poderia se repetir após um dump e restore.

Consequências:

- uma soma indexada por linha gravada e uma por lançamento;
- o erro aparece no commit, fora do método que montou o lançamento. Chegar a ele indica um bug, não um erro do cliente;
- se o trigger falha, a transação inteira é desfeita, inclusive os saldos;
- testes de persistência precisam fazer commit de verdade.

### 4. `journal_entries` e `ledger_lines` são somente de inserção

Um trigger em cada tabela rejeita `UPDATE`, `DELETE` e `TRUNCATE` (SQLState `23001`). Além deles, `JournalEntry` e `LedgerLine` não têm setters e são `@Immutable`.

Consequências:

- correções contábeis são feitas com um lançamento de estorno;
- tudo o que um lançamento precisa guardar, como a referência da operação na fase 3, deve ser gravado no `INSERT`;
- uma migration que precise preencher registros existentes terá de desabilitar o trigger explicitamente;
- **o trigger de balanceamento depende destes:** ele só verifica `INSERT`. Se o bloqueio for removido, ele precisa passar a cobrir `OLD` e `NEW` `journal_entry_id`, e `line_count` deixa de proteger contra acréscimos;
- o dono da tabela pode desabilitar o trigger, e hoje a aplicação usa esse usuário. A proteção vale contra erros e SQL avulso, não contra um administrador. Um usuário de aplicação sem posse das tabelas fica para a fase de segurança.

### 5. Saldo após o lançamento gravado na linha

`ledger_lines.balance_after_cents` guarda o saldo da conta depois da linha, e `line_sequence` (identidade do banco) define a ordem. O horário não serve para ordenar: pode empatar ou inverter entre transações concorrentes.

Consequências:

- o extrato não precisa recalcular saldos;
- a ordem só acompanha os saldos se quem grava travar a conta antes (fases 3 e 4);
- nada no banco obriga `balance_after_cents` a bater com `accounts.balance_cents`. Isso cabe ao caso de uso, com teste de reconciliação;
- pode haver buracos na sequência depois de um rollback;
- `lineSequence` só é preenchido em Java quando a linha é carregada, porque o Hibernate não lê valores gerados de uma entidade `@Immutable` logo após o `INSERT`.

## Fora desta decisão

- Aplicação do status `BLOCKED` nas movimentações (fase 3).
  - Atualização de 29/12/2026 (issue #4): antecipada para a fase 2.5. `Account.credit` e `Account.debit` recusam conta bloqueada, e a migration V2 impede o bloqueio da conta de compensação.
- Provisionamento e unicidade da conta de compensação (fase 3).
- Índice `(account_id, line_sequence)` para o extrato (fase 5).
