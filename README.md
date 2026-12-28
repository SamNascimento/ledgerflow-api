# LedgerFlow API

API de ledger transacional em Java e Spring Boot. O escopo, as regras de domínio e as fases de entrega estão em [`docs/project-brief.md`](docs/project-brief.md).

O projeto está na fase 1 (bootstrap): a aplicação sobe, conecta no PostgreSQL e expõe um health check. Ainda não há regras de negócio financeiras.

## Pré-requisitos

- JDK 25 (Eclipse Temurin), com `JAVA_HOME` apontando para ele
- Docker com Docker Compose, em execução
- Git

Não é preciso instalar o Gradle: o projeto usa o Gradle Wrapper.

Os comandos abaixo são para PowerShell. No Linux ou macOS, use `./gradlew` no lugar de `.\gradlew.bat` e `cp` no lugar de `Copy-Item`.

## Configuração

Crie o arquivo `.env` a partir do exemplo e troque a senha:

```powershell
Copy-Item .env.example .env
```

O `.env` é usado pelo Docker Compose e pela API, e não é versionado. Use apenas letras e números na senha, porque as duas ferramentas interpretam caracteres como `$` e `\` de formas diferentes. Variáveis de ambiente com o mesmo nome têm precedência sobre o arquivo.

## Subir o banco

```powershell
docker compose up -d --wait
```

O PostgreSQL 18 fica disponível apenas em `127.0.0.1:5432`.

Para parar o banco, mantendo os dados:

```powershell
docker compose down
```

A senha é gravada quando o volume é criado. Para trocá-la depois, é preciso recriar o volume, o que **apaga todos os dados locais**:

```powershell
docker compose down -v
```

## Rodar os testes

```powershell
.\gradlew.bat test
```

Os testes criam um PostgreSQL temporário com Testcontainers. O Docker precisa estar em execução, mas não é necessário `.env` nem o banco do Compose.

## Iniciar a API

Com o banco no ar:

```powershell
.\gradlew.bat bootRun
```

A API responde na porta 8080. Para conferir o health check:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

A resposta esperada tem `status` igual a `UP`.

## Integração contínua

O workflow em [`.github/workflows/ci.yml`](.github/workflows/ci.yml) compila o projeto e roda os testes com Java 25 Temurin em cada pull request e em cada push na `main`.
