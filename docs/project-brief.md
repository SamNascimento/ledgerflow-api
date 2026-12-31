# LedgerFlow API: definição do primeiro projeto

Data da decisão: 28/12/2026

## Objetivo

Criar uma API financeira transacional em Java para portfólio e estudo, simulando práticas de uma empresa grande sem transformar o primeiro projeto num sistema bancário completo.

O projeto deve demonstrar:

- Java moderno e Spring Boot
- modelagem de domínio financeiro
- transações e concorrência
- idempotência
- PostgreSQL, migrations e testes de integração
- Docker e CI
- revisão por pull request
- documentação de decisões

## Nome sugerido

`ledgerflow-api`

Nome de exibição: **LedgerFlow API**

Descrição sugerida para o GitHub:

> Transactional ledger API built with Java and Spring Boot, featuring double-entry accounting, idempotent transfers, PostgreSQL, and integration tests.

## Stack inicial

- Eclipse Temurin 25 LTS
- Spring Boot 4.2.1
- Gradle com Kotlin DSL e Gradle Wrapper
- Spring Web MVC
- Bean Validation
- Spring Data JPA
- PostgreSQL 18 em Docker
- Flyway
- Spring Boot Actuator
- OpenAPI
- JUnit 5, AssertJ, MockMvc e Testcontainers
- GitHub Actions
- Docker Compose para dependências locais

Redis fica para uma fase posterior, quando houver um caso concreto como rate limiting. Ele não será fonte de verdade para saldo ou idempotência.

## Arquitetura

Monólito modular, organizado por capacidade de negócio:

```text
src/main/java/.../
  accounts/
  transfers/
  ledger/
  shared/
```

Cada módulo separa, quando fizer sentido:

```text
api/
application/
domain/
infrastructure/
```

Não usar microsserviços no início. A complexidade principal do projeto é consistência transacional, não distribuição.

## Modelo financeiro

Usar contabilidade de partidas dobradas.

Conceitos principais:

- `Account`: conta do cliente ou conta interna de compensação
- `JournalEntry`: lançamento contábil
- `LedgerLine`: débito ou crédito de um lançamento
- `Transfer`: operação de transferência entre contas
- `IdempotencyRecord`: chave, hash da requisição e resultado já produzido

Regras:

- valores monetários em centavos, usando inteiro de 64 bits
- moeda inicial somente BRL
- nenhum valor em ponto flutuante
- todo lançamento tem débitos e créditos balanceados
- saldo nunca fica negativo numa conta de cliente
- depósito credita a conta do cliente e debita uma conta interna de compensação
- transferência debita a origem e credita o destino na mesma transação
- extrato vem das linhas do ledger, não de uma tabela solta de movimentações
- saldo pode ser materializado na conta para leitura rápida, mas precisa reconciliar com o ledger

## MVP

### Contas

- criar conta
- consultar conta e saldo
- bloquear e desbloquear conta (fase 2.5)
- conta bloqueada não recebe débito nem crédito
- a conta interna de compensação não pode ser bloqueada

### Depósito

- depositar valor positivo
- exigir `Idempotency-Key`
- repetir a mesma requisição sem duplicar o lançamento
- rejeitar a mesma chave com payload diferente

### Transferência

- transferir entre duas contas
- impedir transferência para a mesma conta
- impedir saldo insuficiente
- exigir `Idempotency-Key`
- executar débito e crédito atomicamente
- suportar requisições concorrentes sem saldo negativo ou lançamento duplicado

### Extrato

- listar lançamentos da conta com paginação
- mostrar direção, valor, saldo após o lançamento, data e referência da operação

### Operação

- health check
- logs estruturados com correlation ID
- erros HTTP padronizados, preferencialmente Problem Details
- documentação OpenAPI
- README com instruções para rodar localmente

## Endpoints iniciais

```http
POST /api/v1/accounts
GET  /api/v1/accounts/{accountId}
PATCH /api/v1/accounts/{accountId}/block
PATCH /api/v1/accounts/{accountId}/activate
POST /api/v1/accounts/{accountId}/deposits
POST /api/v1/transfers
GET  /api/v1/accounts/{accountId}/statement
GET  /actuator/health
```

Exemplo de transferência:

```http
POST /api/v1/transfers
Idempotency-Key: 7f4f6f52-7f2d-4d2f-9f2f-2f2f2f2f2f2f
Content-Type: application/json

{
  "sourceAccountId": "...",
  "destinationAccountId": "...",
  "amountCents": 15000,
  "description": "Payment for services"
}
```

## Concorrência e consistência

Estratégia inicial:

1. Abrir transação no banco.
2. Travar as contas envolvidas com `SELECT ... FOR UPDATE`.
3. Travar sempre em ordem determinística, por exemplo pelo ID da conta, para reduzir deadlock.
4. Validar status e saldo dentro da transação.
5. Gravar lançamento, linhas do ledger, saldos e registro de idempotência na mesma transação.
6. Usar constraints no PostgreSQL como última linha de defesa.

Constraints importantes:

- valor maior que zero
- saldo de conta de cliente maior ou igual a zero
- chave de idempotência única por operação e escopo definido
- débitos e créditos balanceados por lançamento, validado no domínio, garantido por constraint trigger diferida e conferido por testes
- referências íntegras entre contas, transferências e lançamentos

## Testes obrigatórios

- depósito aumenta saldo e cria lançamento balanceado
- transferência move saldo e cria débito e crédito
- saldo insuficiente não altera nenhuma conta
- mesma chave e mesmo payload retorna o resultado original
- mesma chave e payload diferente retorna conflito
- transferências concorrentes não geram saldo negativo
- extrato reflete os lançamentos em ordem
- migration sobe num PostgreSQL real via Testcontainers
- testes de API cobrem validação e formato de erro

## Fora do MVP

- Pix real
- cartão
- câmbio
- empréstimo
- juros
- tarifas complexas
- microsserviços
- Kafka
- front-end
- autenticação completa antes do núcleo transacional

Autenticação e autorização entram depois do MVP transacional, com Spring Security e testes de propriedade da conta.

## Fases e pull requests

1. **Bootstrap do repositório**
   - Spring Boot, Gradle Wrapper, Docker Compose com PostgreSQL, health check, README, `CLAUDE.md`, template de PR e CI.
2. **Modelo de contas e ledger**
   - migrations, entidades, constraints e testes de persistência.

- **Fase 2.5: API de contas e bloqueio** (incluída em 29/12/2026, issue #4)
   - criar, consultar, bloquear e ativar contas, recusar débito e crédito em conta bloqueada e responder erros em Problem Details.
   - motivo: o MVP já previa operações de conta, mas nenhuma fase as incluía.

3. **Depósito idempotente**
   - endpoint, caso de uso, lançamento balanceado e testes.
4. **Transferência transacional**
   - locks, saldo insuficiente, idempotência e testes concorrentes.
   - pendência da revisão da fase 2.5: `InsufficientBalanceException` ainda não tem tratamento em `AccountExceptionHandler` e responderia 500 `INTERNAL_ERROR`. Mapear para 422 com um código próprio, como `INSUFFICIENT_BALANCE`, e cobrir com teste de API.
5. **Extrato**
   - consulta paginada e saldo após cada lançamento.
6. **Qualidade e observabilidade**
   - correlation ID, métricas, OpenAPI e revisão do README. O formato Problem Details entrou na fase 2.5.
7. **Segurança**
   - autenticação, autorização e isolamento entre clientes.
8. **Redis com propósito**
   - rate limiting ou outro caso medido, sem virar fonte de verdade financeira.

Cada fase deve nascer de uma issue com critérios de aceite, ser feita numa branch separada e terminar em PR revisado antes do merge.

## Entrega

O repositório público se chama `ledgerflow-api`. A fase 1 entrega somente o bootstrap, com PostgreSQL no Docker Compose e CI. Ferramentas locais de inspeção do banco, como um MCP somente leitura, são configuradas fora do código da aplicação e nunca recebem credenciais de produção.
