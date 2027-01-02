# Spring Boot Event Store

[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE.txt)
![Java 21](https://img.shields.io/badge/Java-21-orange.svg)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-brightgreen.svg)

Use Event Sourcing in normal Spring Boot applications without learning a heavy framework abstraction, and without giving up performance or scalability.

This project focuses on a simple programming model:

- Kotlin/Java domain code
- Avro event schemas
- A few framework interfaces
- Production-ready plumbing handled for you

Simple does not mean slow. The event store is built to be fast and to scale out:

- **Cheap writes**: one short transaction per command. The ids for all events of a command come from a single sequence
  update, and there are no distributed locks, only optimistic concurrency on aggregate id + `revision`
- **Writes that scale with [partitions](#partitions-optional)**: each group of aggregates gets an id sequence of its own, so
  commands for aggregates in different partitions are written concurrently instead of queueing on one row. The
  partition of an aggregate is calculated like Kafka does it, so it can match the Kafka partition of its events
- **Fast reads with [snapshots](#snapshots-optional)**: a long-lived aggregate is restored from a snapshot plus the newer
  events instead of its whole history. The snapshots can live in Redis or Hazelcast and be shared by all instances
- **Cheap conflict retries**: when two commands collide, only the events that are new since the first read are loaded
  before your handler runs again
- **Scale out by adding instances**: instances coordinate only through the database, and the framework works in both
  Spring MVC and Spring WebFlux applications
- **Independent read side**: CQRS with Kafka keeps queries away from the event store, so the read side scales on its own

The result is a practical path to Event Sourcing and CQRS that keeps complexity in check!

## Why this framework exists

Many teams like Event Sourcing in theory, but avoid it because of framework complexity and migration risk.

`spring-boot-event-store` is designed to remove that barrier by handling the difficult parts out of the box:

| Capability | What you get |
| --- | --- |
| Command handling | [`CommandService`](#your-pojo-logic-the-frameworks-magic-commandservice-connects-them) rebuilds the state, runs your handler and saves the resulting event(s) atomically |
| Optimistic concurrency | Writes are unique on aggregate id + `revision`. On a conflict only the new events are read and your handler runs again on the fresh state |
| [Eventual consistency](#eventual-consistency-with-revision) | Every command response and every published event carries a `revision`, so a client can wait until the read model has caught up. Consumers can also use it to detect duplicates and out-of-order delivery |
| Event versioning and [automatic upcasting](#automatic-upcasting-key-differentiator) | Avro + Schema Registry with `BACKWARD_TRANSITIVE`: old events are read as the current schema version, without hand-written migrations |
| Projections and rebuilding | Persisted events are published as Spring events and to Kafka, and the events stay the source of truth, so read models can be rebuilt |
| [Snapshots](#snapshots-optional) (optional) | Faster restore of long-lived aggregates from a local or distributed Spring cache, selected per aggregate with `@Snapshottable` |
| [Partitions](#partitions-optional) (optional) | An id sequence per partition, so writes to different aggregates do not queue on one row |
| Operational visibility | Event history through `EventsService`, events as JSON, and Micrometer timers for reads, saves and commands |

## Architecture at a glance

<p align="center">
  <img src="doc/framework.svg" width="70%" alt="Commands enter the Spring Boot Event Store, which keeps the events in partitions, publishes them through Kafka Connect to Kafka, where relational, graph and search read models are built">
</p>

The framework is a library inside your own command-side Spring Boot service, not a separate server to operate:

1. **Commands in.** A controller or listener in your service hands a command to `CommandService`. The domain state,
   the commands and the events are your own classes, and the events are Avro generated records.
2. **Inside the event store.** The framework rebuilds the current state (from an optional [snapshot](#snapshots-optional)
   plus the newer events), runs your command handler and saves the resulting events in one transaction. Avro and the
   Schema Registry serialize the events and upcast old ones to the current schema. With
   [partitions](#partitions-optional) the events are spread over several id sequences (four in the picture, which is
   `event-store.partitions: 4`), so writes to different partitions do not wait for each other.
3. **Out to Kafka.** The `EVENTS` table is the source of truth. Kafka Connect reads the new rows and produces them to
   the Kafka topic, with the aggregate id as key and the `revision` as header. During local development the framework
   can publish directly instead, see [Decide how events reach Kafka](#4-decide-how-events-reach-kafka).
4. **Read models.** Consumers of the topic build the query models they need, independently of each other and of the
   write side: for example a relational model for business queries (the demo query service does this and exposes it
   with GraphQL), a graph for relationships, or a search index for full-text search. A read model can be rebuilt by
   replaying the events, and the `revision` tells it, and its callers, how far it has come, see
   [Eventual consistency with `revision`](#eventual-consistency-with-revision).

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

## Why this is simpler and quick to adopt

Many event-sourcing frameworks ask you to learn a lot of framework-specific concepts before you can write a single
domain rule. This project takes a lighter approach:

- **Plain domain model**: it stays testable and easy to understand, because the framework supports your model instead
  of reshaping it
- **Minimal surface area**: `DomainState`, command handlers, Avro events and a few services (`CommandService`,
  `DomainStateRepository`) instead of a large framework vocabulary
- **A natural part of Spring Boot**: you add a few well-defined pieces, and the framework stays in the background
  instead of becoming a new application model you must learn from scratch
- **Fast first success**: run with the `mock` profile and start testing commands in minutes
- **Production-oriented defaults**: Liquibase schema, transactional command flow, retries
- **Built-in evolution story**: event versioning and automatic upcasting mean old events are transparently read as the
  current schema version, without custom migration code
- **Optional Kafka**: use it when you need it, skip it when you do not

That makes it easier to get started, easier to test, and easier to keep the domain code focused on business behavior.

## 5-minute quick start

### Prerequisites

- Java 21
- Maven 3.8+

The framework is built for Spring Boot 4.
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
4. `GET /events/{accountId}` to inspect the persisted events of the account in JSON format

The responses to the deposit and withdraw commands carry the headers `aggregate-id` and `revision`. See
[Eventual consistency with `revision`](#eventual-consistency-with-revision) for what they are used for.

Optional H2 console:

- `http://localhost:8085/account-command-service/h2-console`
- Username: `sa`
- Password: `password`

## The model in one picture

The state of an aggregate is never stored as such. It is rebuilt by replaying its events: the first event creates the
initial state through the `RootStateProjector`, and every later event moves the state forward through
`DomainState.onEvent`. A command handler decides against that current state and answers with a new event.

<p align="center">
  <img src="doc/model.svg" width="70%" alt="Events are replayed through the RootStateProjector and onEvent to rebuild the current state, which the CommandHandler uses to turn a command into a new event and a new current state">
</p>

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

The secondary constructor is how an aggregate comes into existence: the first event of an aggregate
(`AccountOpenedEvent`) creates the initial state, and every later event goes through `onEvent`. You do not register
these constructors. On startup the framework scans the packages of your `@SpringBootApplication` class for `DomainState`
classes and picks every constructor that takes a single event. To control this yourself, define your own
`RootStateProjector` bean and the scanning is skipped.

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

<details>
<summary>The same in Java</summary>

Domain code does not have to be Kotlin. `Event` is a Kotlin type alias for Avro's `SpecificRecord`, and the Avro
generated event classes are plain Java:

```java
public record Account(int balance) implements DomainState {
  public Account(AccountOpenedEvent event) {
    this(0);
  }

  @Override
  public Account onEvent(SpecificRecord event) {
    if (event instanceof MoneyDepositedEvent deposited) {
      return new Account(balance + deposited.getAmount());
    } else if (event instanceof MoneyWithdrawnEvent withdrawn) {
      return new Account(balance - withdrawn.getAmount());
    }
    throw new IllegalArgumentException("Unsupported event type");
  }
}
```

```java
commandService.apply(accountId, account -> {
  if (account == null) throw new IllegalStateException("Account not found");
  if (amount <= 0) throw new IllegalArgumentException("Amount to deposit cannot be zero or negative");
  return new MoneyDepositedEvent(Instant.now(), accountId, amount);
});
```

</details>

## One command, start to finish

The picture follows a single command through the command side, from the request to the new event in the event store. The
numbers match the phases in the picture.

<p align="center">
  <img src="doc/event-sourcing-command-cycle.svg" width="100%" alt="A command goes to the command handler. The stored events are read from the event store, decoded by Avro and replayed into the current DomainState, which the handler uses to produce new events. Avro serializes the events and they are appended to the event store">
</p>

1. **Command.** A command is a plain object that states what is requested, such as `DepositMoneyCommand`. It is handed to
   your command handler, which makes the business decision. The handler cannot decide anything yet, since it needs to
   know the current state of the aggregate first.
2. **Rebuild the state.** The framework reads the events of the aggregate from the event store and replays them:
   - **Read:** the stored events come back as serialized Avro payloads, in `revision` order. With
     [snapshots](#snapshots-optional) only the events after the snapshot are read.
   - **Avro:** each payload is decoded into a typed `Event`. Events written with an older schema are read as the current
     schema version ([automatic upcasting](#automatic-upcasting-key-differentiator)).
   - **Replay:** the first event creates the initial state through the `RootStateProjector`, and every later event goes
     through `DomainState.onEvent`. The result is the current `DomainState`, or `null` if the aggregate has no events
     yet, which is the case for the first command of a new aggregate, such as opening an account.
3. **Append the events.** The handler validates the command against the current state and returns one or more new events,
   or throws to reject the command, in which case nothing is written. Avro serializes the events and they are appended to
   the event store with the next revision numbers. Once committed, they are published as Spring events and reach Kafka
   (see [how events reach Kafka](#4-decide-how-events-reach-kafka)).

Only the events are ever written. The state is never stored, so the next command rebuilds it from the events again, which
is why the picture says that events are the source of truth. If another command appended an event to the same aggregate
in the meantime, step 3 is rejected by the unique constraint on aggregate id and `revision`. The framework then reads only
the new events, applies them to the state it already has and runs the handler again, so your handler never works on stale
state. The next section shows how little of this you have to write.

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

`CommandService` has three entry points for different situations:

| Method | Use it when |
| --- | --- |
| `apply(aggregateId) { state -> event }` | A command produces one event |
| `applyList(aggregateId) { state -> events }` | A command produces several events. They are saved together, with consecutive revisions, in one transaction |
| `applyListWithoutState(aggregateId) { events }` | The decision does not depend on the current state. No state is rebuilt and only the current revision is read |

## Reading the current state outside a command

`DomainStateRepository` returns the current state of an aggregate without writing anything, for code that needs the
state but does not produce events. It uses the same projection (and snapshots) as `CommandService`:

```kotlin
val account = domainStateRepository.getById(accountId) as Account       // fails if the aggregate does not exist
val maybeAccount = domainStateRepository.findById(accountId) as Account? // null if the aggregate does not exist
```

Data for display belongs in a projection on the query side, not in the `DomainState`.

## Eventual consistency with `revision`

Every event has a `revision`: 1 for the first event of an aggregate, then 2, 3 and so on. Together with the aggregate id
it is the optimistic concurrency token, and it is also what makes an asynchronously updated read side easy to reason about:

1. **The command response says what was written.** When a command is saved inside a web request, the framework adds the
   headers `aggregate-id` and `revision` (the revision of the last event saved) to the HTTP response. No controller code
   is needed, and it works in both Spring MVC (Servlet) and Spring WebFlux applications. In a WebFlux application the
   framework registers a `WebFilter` and enables Reactor's automatic context propagation for this, so the command can
   be applied in a plain blocking call or from a `Mono` on another scheduler.
2. **Every published event carries its own revision.** The Kafka record has the aggregate id as key and a `revision`
   header with that event's revision (1, 2, 3, ... per aggregate), whether the event is published directly by the
   framework or by Kafka Connect.
3. **The read side records how far it has come.** The demo query service stores the last processed revision per account
   and exposes it as `GET /accounts/{accountId}/revision/{revision}`: `204` until the read model has reached that
   revision, `200` after that.
4. **Clients wait only when they need to.** The demo gateway `account-bff` turns the two headers into a `poll-url`
   response header, and `account-ui` polls it before refetching, so the screen shows the result of the command.

```mermaid
sequenceDiagram
    participant UI as account-ui
    participant BFF as account-bff
    participant Cmd as account-command-service
    participant Kafka
    participant Query as account-query-service
    UI->>BFF: PUT deposit
    BFF->>Cmd: PUT deposit
    Cmd-->>BFF: 204 with aggregate-id and revision headers
    BFF-->>UI: 204 with poll-url header
    Cmd-)Kafka: event with key and revision header
    Kafka-)Query: event
    Query->>Query: update read model and revision
    loop until 200
        UI->>BFF: GET poll-url
        BFF->>Query: GET revision status
        Query-->>BFF: 204 not yet, 200 caught up
        BFF-->>UI: same status
    end
    UI->>BFF: GraphQL query
```

The same revision lets any consumer ignore duplicates and detect out-of-order delivery.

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
snapshot is never an error. All cache operations (read, write and eviction) are best-effort: if the cache is unavailable,
for example during a Redis outage, the failure is logged and the state is rebuilt from the events, so an outage affects
performance but not availability. Events must not be deleted or rewritten, since existing snapshots would then be stale.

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

The library is auto-configured, so nothing else needs to be registered. It requires Java 21 and Spring Boot 4.

### 2) Include Liquibase changelog

```yaml
databaseChangeLog:
  - include:
      file: classpath:/se/sbab/eventsourcing/db/liquibase/eventsourcing-changelog.yaml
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

### 4) Decide how events reach Kafka

Persisted events are always published as Spring events (the event payload and the `EventEntity`). Publishing to Kafka is
optional: if you only need the events inside your own service, for example to update projections with Spring event
listeners, leave `publish-events` unset and do not set up a connector. No Kafka broker is then needed, but Schema Registry
is still used for the Avro serialization of the events. To get the events onto the Kafka topic
`event-store.payload-topic` there are two options:

- **Kafka Connect (the production route)**: leave `publish-events` unset. A Kafka Connect source connector reads the new
  rows of the `EVENTS` table and produces them to the topic. Since the table is the source, every committed event is
  delivered, also if Kafka is temporarily unavailable. Choose the kind of source connector that suits you:
  - **CDC (for example Debezium)**: reads the database transaction log, so events reach Kafka with a short latency and
    the table is not polled. It requires more setup of the database, since the connector needs access to its log.
  - **Polling JDBC**: queries the table for rows with an `ID` higher than the last one it has seen. It is simpler to set
    up and works with any JDBC database, but the latency is at least the poll interval. The example
    [`account-events-oracle-connector.json`](account-command-service/account-events-oracle-connector.json) is this variant,
    using the Confluent JDBC source connector.

  Either way, the connector must use the aggregate id as record key, set the `revision` header and send the `PAYLOAD`
  column unchanged as the record value.
- **Direct publishing (convenient for local development)**: set `publish-events: true`. The framework sends each event
  to the topic with the same key and header, after the transaction has committed. That is not atomic with the database
  write, which is why the demo only enables it in its `dev` profile. It needs Kafka and Schema Registry to be running.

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

| Module | Role | Port |
| --- | --- | --- |
| [`spring-boot-event-store`](spring-boot-event-store) | Reusable library artifact | |
| [`account-command-service`](account-command-service) | Write side (REST + event store) | 8085 |
| [`account-query-service`](account-query-service) | Read side projection (GraphQL) | 9090 |
| [`account-event-stream-processor`](account-event-stream-processor) | Optional Kafka Streams processor | random |
| [`account-bff`](account-bff) | Gateway for eventual consistency using `revision` | 8888 |
| [`account-ui`](account-ui) | React web UI (TanStack Query + GraphQL + Axios) that talks to `account-bff` | 3000 |

### Run the whole demo

The quick start above runs only the command side. The read side, the gateway and the UI also need Kafka and Schema
Registry, see [Local Kafka](#local-kafka-optional). With Kafka on `localhost:9092` and Schema Registry on
`localhost:8081`, build the repository with `mvn clean install` and start each service in its own terminal:

```bash
# Default profile "dev": publishes events directly to Kafka
java -jar account-command-service/target/account-command-service-1.0-SNAPSHOT.jar

java -jar account-query-service/target/account-query-service-1.0-SNAPSHOT.jar
java -jar account-bff/target/account-bff-1.0-SNAPSHOT.jar

cd account-ui && npm install && npm run dev
```

Then open the UI on `http://localhost:3000` (the UI needs Node 20+). The `account-event-stream-processor` is optional and
not needed for the demo. Handy developer URLs:

- Swagger UI of the command side: `http://localhost:8085/account-command-service/swagger-ui.html`
- GraphiQL of the query side: `http://localhost:9090/account-query-service/graphiql`
- GraphQL schema explorer (Voyager): `http://localhost:9090/account-query-service/voyager`
- H2 consoles: `/h2-console` under the context path of the command service and the query service

See [`account-ui/README.md`](account-ui/README.md) for how the UI waits for the read model after a command.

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

- Conference talk: [Building a scalable event-driven architecture from a simple Event Store](https://www.youtube.com/watch?v=xSG8u3UM9-I&list=PLUQORQEatnJezysGP4J-EZm34u-OyILC2&index=10)
  (Peter Knuts, Jfokus). A recording of the presentation on the ideas behind this project.
- Event Sourcing fundamentals: [`event-sourcing-101.md`](event-sourcing-101.md)
- JSON logical types and formatting: [`json-logical-types.md`](json-logical-types.md)
- The demo web UI: [`account-ui/README.md`](account-ui/README.md)
- Oracle Kafka Connect example: [`account-events-oracle-connector.json`](account-command-service/account-events-oracle-connector.json)
- License: [Apache 2.0](LICENSE.txt)

---

The framework and the demo modules are written in Kotlin. Domain code can be written in Kotlin or Java.
