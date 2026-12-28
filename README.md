# Spring Boot Event Store

Use Event Sourcing in normal Spring Boot applications without learning a heavy framework abstraction.

This project focuses on a simple programming model:

- Kotlin/Java domain code
- Avro event schemas
- A few framework interfaces
- Production-ready plumbing handled for you

The result is a practical path to Event Sourcing and CQRS that keeps complexity in check!

## Why this framework exists

Many teams like Event Sourcing in theory, but avoid it because of framework complexity and migration risk.

`spring-boot-event-store` is designed to remove that barrier by handling difficult parts out of the box:

- Event versioning
- Automatic upcasting
- Projections and projection rebuilding
- Eventual consistency support via `revision`
- Idempotency and optimistic concurrency behavior
- Optional snapshots of aggregate state in a local or distributed Spring cache, selected per aggregate with `@Snapshottable`
- Schema evolution with Avro + Schema Registry
- Operational visibility through event history APIs and JSON event reads

## The core promise

**Event Sourcing without a framework tax.**

You keep your normal Spring Boot and domain programming model. The framework handles event-store mechanics,
replay/projection flow, concurrency retries, and event publication.

**Design principle: the framework stays in the background while your domain model stays front and center.**

## Framework-neutral domain model (POJO first)

This framework is fully POJO based.

- Your domain classes do not need to extend framework base classes
- Your domain classes do not need framework annotations to work
- Your domain model can run and be tested without runtime coupling to framework internals

Think of it as the same shift many teams made from older container-heavy models (for example classic JEE entity bean
style) to lighter models where your own classes stay in control.

This design keeps the learning curve lower, reduces framework lock-in risk, and makes migration/refactoring easier over
time.

If you are coming from heavier Event Sourcing stacks, the goal here is intentionally different: keep your domain model
plain, and let the framework stay mostly invisible.

## Why this is simpler

Many event-sourcing frameworks ask you to learn a lot of framework-specific concepts before you can write a single
domain rule.

This project takes a lighter approach:

- Your domain model stays plain, testable, and easy to understand
- You work with a small set of interfaces instead of a large framework vocabulary
- Built-in event versioning and automatic upcasting reduce the need for custom migration code
- The learning curve stays lower because the framework supports your model instead of reshaping it

It also feels like a natural part of Spring Boot: you add a few well-defined pieces, and the framework stays in the
background instead of becoming a new application model you must learn from scratch.

That makes it easier to get started, easier to test, and easier to keep the domain code focused on business behavior.

## Why developers adopt this quickly

- **Fast first success**: run with the `mock` profile and start testing commands in minutes
- **Minimal surface area**: `DomainState` + command handlers + Avro events
- **Production-oriented defaults**: Liquibase schema, transactional command flow, retries
- **Built-in evolution story**: old events are transparently read as current schema versions
- **Optional Kafka**: use it when you need it, skip it when you do not

## 5-minute quick start

### Prerequisites

- Java 21
- Maven 3.8+

### 1) Build from repo root

```bash
mvn clean install
```

### 2) Run the command demo service

```bash
java -jar account-command-service/target/account-command-service-1.0-SNAPSHOT.jar --spring.profiles.active=mock
```

The `mock` profile uses:

- In-memory H2 database
- Mock Schema Registry (`mock://localhost:8081`)
- `publish-events: false`

No local Kafka or Schema Registry setup is required for this path.

### 3) Try the API in Swagger

- `http://localhost:8085/account-command-service/swagger-ui.html`

Try this flow:

1. `POST /accounts`
2. `PUT /accounts/{accountId}/deposit` with `{"amount": 100}`
3. `PUT /accounts/{accountId}/withdraw` with `{"amount": 40}`
4. `GET /events` to inspect persisted events in JSON format

Optional H2 console:

- `http://localhost:8085/account-command-service/h2-console`
- Username: `sa`
- Password: `password`

## What it looks like in code

The application model remains simple. A domain aggregate implements `DomainState` and reacts to events.

```kotlin
data class Account(val balance: Int = 0) : DomainState {
  constructor(event: AccountOpenedEvent) : this()

  override fun onEvent(event: Event): Account =
    when (event) {
      is MoneyDepositedEvent -> copy(balance = balance + event.amount)
      is MoneyWithdrawnEvent -> copy(balance = balance - event.amount)
      else -> throw IllegalArgumentException("Unsupported event type")
    }
}
```

> **Keep the state small.** A `DomainState` class only holds what the command handlers need to make business decisions,
> such as the balance used to reject a withdrawal. Data that is only displayed, such as an account name, belongs in
> the events and is projected on the query side. Leave it out of the `DomainState` class. This keeps the state cheap to
> rebuild and snapshot, and it means a new display field never forces a change to your command-side code. Don't add
> state "just in case": the events keep all the data, so a field can be added to the state whenever a command handler
> needs it, and it is filled in from the existing events.

A command handler is a plain class. It takes the current state, validates the command and returns the event to persist:

```kotlin
class DepositMoneyCommandHandler(private val account: Account?) {
  fun handle(command: DepositMoneyCommand): MoneyDepositedEvent {
    checkNotNull(account) { "Account not found" }
    require(command.depositAmount > 0) { "Amount to deposit cannot be zero or negative" }
    return MoneyDepositedEvent(Instant.now(), command.accountId, command.depositAmount)
  }
}
```

## Your POJO logic, the framework's magic: `CommandService` connects them

The `CommandService` is the bridge between your plain domain code and the event store. You give it an aggregate id and a
lambda. The lambda receives the aggregate's current state and returns the event(s) to persist:

```kotlin
commandService.apply(command.accountId) { account ->
  DepositMoneyCommandHandler(account).handle(command)
}
```

Here `DepositMoneyCommandHandler` is the plain class shown above. It contains only business logic: no framework
dependencies, no database calls and no event handling plumbing. Everything around it is done by `apply`:

1. **State reconstruction**: The events of the aggregate are read from the event store and replayed through
   `DomainState.onEvent` to build the current state, which is passed to your lambda as `account`. The revision of the last
   event read is remembered.
2. **Command execution**: Your handler runs against that state and returns an event, so it is easy to unit test in isolation.
3. **Event persistence**: The returned event is saved atomically with the next revision number and a schema-checked Avro
   payload.
4. **Optimistic concurrency**: If another thread saved an event for the same aggregate in the meantime, the save is rejected
   by the unique constraint on aggregate id and revision. `apply` then reads only the events newer than the revision it
   already has, applies them to the state it already holds, and runs your handler again against the fresh state. This is
   repeated until the save succeeds.
5. **Event publication**: Persisted events are published through Spring events for projection updates and downstream systems.
6. **Metrics**: The whole flow is instrumented for observability.

The result: your business logic stays ignorant of all this complexity, while still getting industrial-strength event sourcing for free.

## What the framework handles for you

For each command:

1. Load current aggregate state by replaying events
2. Execute command handler against current state
3. Persist emitted event(s) atomically
4. Publish persisted event payload and `EventEntity` through Spring events

This gives predictable command flow while keeping domain logic in your own code.

## Snapshots (optional)

Aggregates with long event histories can be restored faster from a snapshot. Mark the state class with `@Snapshottable`
and enable the feature:

```kotlin
@Snapshottable
data class Account(val balance: Int = 0) : DomainState { /* ... */ }
```

```yaml
event-store:
  snapshot:
    enabled: true
    every-n-revisions: 100          # default: snapshot when 100 events have been projected since the last snapshot
    projection-time-threshold: 200ms # default: or when reading and projecting the state took 200 ms. 0 disables a criterion
```

- **Cache provider**: Snapshots are stored in a standard [Spring cache](https://docs.spring.io/spring-boot/reference/io/caching.html)
  named `event-store-snapshots` (`event-store.snapshot.cache-name`). Choose the provider with `spring.cache.type` and the
  matching dependency, for example Caffeine for a local cache, or Redis or Hazelcast to share snapshots between several
  instances of the service. `@EnableCaching` is applied automatically.
- **Per class overrides**: The interval criteria can be overridden for a single state class with annotation arguments,
  for example `@Snapshottable(everyNRevisions = 20, projectionTimeThresholdMs = 100)`. Arguments that are not set use the
  values from `application.yml` (or the defaults), and 0 disables a criterion for that class.
- **Serialization**: The state is stored as JSON using Jackson, so Kotlin data classes work without any extra code and the
  state does not need to be `Serializable`.
- **Signature**: Each snapshot carries a hash of the structure of the state class (field names and types, recursively) and
  `@Snapshottable(version)`. If the class has changed since the snapshot was written, for example after a deployment of a
  new version, the snapshot is discarded and the state is rebuilt from the events. Increase `version` when the meaning of
  the state changes without a structural change.
- **Reads**: The state is built from the cached snapshot plus the events with a higher revision, or from all events if
  there is no valid snapshot. This applies to both `CommandService` and `DomainStateRepository`.

Snapshots are only a performance optimization: events remain the source of truth, and a missing, evicted or unreadable
snapshot is never an error. Events must not be deleted or rewritten, since existing snapshots would then be stale.

## Partitions (optional)

Every event gets an id from a sequence in the `SEQUENCES` table, and the sequence row is locked until the transaction
commits. With a single sequence, all writes of the event store are serialized on that row. Partitions give each group of
aggregates a sequence of its own, so commands for aggregates in different partitions are written concurrently:

```yaml
event-store:
  partitions: 8 # default: 1
```

- **Partition of an aggregate**: Calculated from the aggregate id exactly like the default partitioner of the Kafka
  producer does for a record with the aggregate id as key (`murmur2(utf8(uuid)) & 0x7fffffff % partitions`). With the same
  number of partitions in the event store and in the payload topic, the events of an aggregate end up in the Kafka partition
  with the same number as the event store partition.
- **Schema**: `EVENTS` has the primary key (`ID`, `PARTITION_ID`), so `ID` is only unique within a partition. `SEQUENCES`
  has one row per partition, named `EVENTID_0`, `EVENTID_1` and so on, which is what lets transactions for different
  partitions fetch their ids without waiting for each other. The unique constraint on `AGGREGATE_ID` and `REVISION` is
  unchanged.
- **Fixed after the first events**: The sequences are created when the application starts the first time, while the event
  store is empty. After that the number of partitions can not be changed without a manual migration, since the partition of
  an aggregate depends on it. The application fails to start if `event-store.partitions` does not match the partitions of an
  event store that contains events.
- **Existing applications**: The Liquibase changelog adds `PARTITION_ID` with the default value 0 and renames the existing
  `EVENTID` sequence to `EVENTID_0`, so existing events and the existing sequence belong to partition 0. An existing
  application works unchanged with the default of one partition.
- **Kafka Connect**: The JDBC source connector in `account-events-oracle-connector.json` uses `ID` as its incrementing column,
  which is only correct for one partition. With more partitions, run one connector per partition that selects
  `WHERE PARTITION_ID = n`. Publishing directly with `publish-events: true` is not affected.

## Automatic upcasting (key differentiator)

As event schemas evolve, old events remain usable.

With Avro + Schema Registry and `BACKWARD_TRANSITIVE` compatibility:

- Incompatible schema changes are rejected at registration time
- Old events can still be deserialized by newer services
- The application works with the latest event schema without hand-written migration code for every change

This is central to long-term maintainability in event-sourced systems.

## Avro events feel like normal generated domain records

Another practical benefit is that the Avro-based domain events can be reused across services with no extra code.

They also support:

- Custom logical types for value objects such as IDs and other domain-specific types
- Kotlin null safety through Avro's `createNullSafeAnnotations`
  [configuration](https://issues.apache.org/jira/browse/AVRO-3641) support

That means the generated events can feel like a natural equivalent of Java records or Kotlin data classes, while still
having the extra capabilities needed for serialization, deserialization, and on-the-fly upcasting.

## Minimal integration in your own service

### 1) Add dependency

```xml
<dependency>
  <groupId>se.sbab.tnt</groupId>
  <artifactId>spring-boot-event-store</artifactId>
  <version>1.0-SNAPSHOT</version>
</dependency>
```

### 2) Include Liquibase changelog

```yaml
databaseChangeLog:
  - include:
      file: classpath:/se/sbab/credit/eventsourcing/db/liquibase/eventsourcing-changelog.yaml
```

### 3) Add Schema Registry settings

```yaml
spring:
  kafka:
    properties:
      schema:
        registry:
          url: http://localhost:8081
      auto.register.schemas: true
event-store:
  payload-topic: account-events
```

Recommended for domain events:

- Subject naming strategy: `TopicRecordNameStrategy`
- Compatibility mode: `BACKWARD_TRANSITIVE`

## Where BPMN fits

This framework pairs well with BPMN orchestration engines (for example CIB seven or Camunda-based setups) when your
domain includes long-running workflows.

A common split is:

- Event Sourcing: facts and state history
- Kafka: event transport/integration
- BPMN: process orchestration
- Projections: query models

This separation keeps each concern clear while still enabling end-to-end process visibility.

## Demo modules in this repository

- [`spring-boot-event-store`](spring-boot-event-store): reusable library artifact
- [`account-command-service`](account-command-service): write side (REST + event store)
- [`account-query-service`](account-query-service): read side projection (GraphQL)
- [`account-event-stream-processor`](account-event-stream-processor): optional Kafka Streams processor
- [`account-bff`](account-bff): eventual consistency gateway using `revision`
- [`account-ui`](account-ui): React web UI (TanStack Query + GraphQL + Axios) that talks to `account-bff`

## When to use this framework

Great fit when you need:

- Strong audit/history requirements
- Evolving integration contracts over time
- Explicit handling of eventual consistency
- The ability to rebuild read models safely

Less compelling when your use case is simple CRUD with limited domain behavior.

## Local Kafka (optional)

For local Kafka clusters, use Confluent `cp-all-in-one`:

- [cp-all-in-one docker-compose.yml (v8.4.1)](https://github.com/confluentinc/cp-all-in-one/blob/v8.4.1/cp-all-in-one/docker-compose.yml)

To inspect topics visually, you can use Kafbat UI:

- [Kafbat UI](https://github.com/kafbat/kafka-ui)

## Learn more

- Event Sourcing fundamentals: [`event-sourcing-101.md`](event-sourcing-101.md)
- JSON logical types and formatting: [`json-logical-types.md`](json-logical-types.md)
- Oracle Kafka Connect example: [`account-events-oracle-connector.json`](account-command-service/account-events-oracle-connector.json)
- License: [Apache 2.0](LICENSE.txt)

---

Tested with Kotlin and Java.
