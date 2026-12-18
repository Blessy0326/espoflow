# EspoFlow

EspoFlow is an open source Java toolkit that works alongside an existing [EspoCRM](https://www.espocrm.com/) install. It is not a CRM. It talks to EspoCRM only through its REST API and webhooks.

It has three parts:

- **`espoflow-voice`**: a voice-driven agent that operates the EspoCRM web UI through a browser. Say "create a contact named Anna Meyer" and it fills in and saves the form. See [espoflow-voice/README.md](espoflow-voice/README.md).
- **`espoflow-sdk`**: a typed Java client for the EspoCRM REST API, with API key and HMAC auth, CRUD, search and webhook signature checks.
- **`espoflow-server`**: a Spring Boot service that receives EspoCRM webhooks and runs automation rules written in YAML, such as creating a follow-up task or sending a Telegram message.

> Status: early development. The voice agent prototype works end to end for creating contacts.

## Requirements

All free and open source:

- Java 21 (for example [Eclipse Temurin](https://adoptium.net/))
- Maven 3.9+
- Docker with Docker Compose

## Run a local EspoCRM

```bash
docker compose up -d
```

This starts:

| Service | What it is | Address |
| --- | --- | --- |
| `espocrm` | EspoCRM | http://localhost:8081 (user `admin`, password `admin_password`) |
| `espocrm-daemon` | EspoCRM's scheduled jobs, which send webhooks | none |
| `espocrm-db` | MariaDB for EspoCRM | internal |
| `espoflow-db` | PostgreSQL for EspoFlow | localhost:5432 |

The first start takes about a minute while EspoCRM installs itself. The passwords are for local development only.

Stop everything and delete the data with `docker compose down -v`.

## Build and test

```bash
mvn verify
```

Format the code with `mvn spotless:apply` before you commit.

## Run the server

```bash
mvn -pl espoflow-server -am spring-boot:run
```

The health check is at http://localhost:8080/actuator/health.

## Roadmap

1. Project setup: modules, license, CI, local EspoCRM in Docker
2. SDK core: API key and HMAC auth, CRUD, search, errors and retries
3. SDK extras: typed entities, webhook signature helper, first Maven Central release
4. Server intake: webhook endpoint, signature check, event storage, worker with retries
5. Rules and actions: YAML rules, create and update records, Telegram, email, HTTP
6. Polish: admin page, scheduled poller, docs, v1.0

## License

[Apache License 2.0](LICENSE). EspoCRM itself is licensed under AGPLv3; EspoFlow does not include any EspoCRM code.
