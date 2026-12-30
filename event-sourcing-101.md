# Event Sourcing 101 with `spring-boot-event-store`

This guide explains Event Sourcing fundamentals and how this framework keeps the implementation simple.

The target audience is developers who want the benefits of Event Sourcing without adopting a large framework-specific programming model.

---

## What this framework optimizes for

`spring-boot-event-store` is opinionated about one thing: keep application code simple and let the framework handle event-store plumbing.

In practice, that means:

- You write normal Spring Boot Kotlin/Java code
- Events are Avro records (`SpecificRecord`)
- Aggregates implement one small interface (`DomainState`)
- Command flow is explicit (`CommandService.apply` / `applyList`)

And the framework handles:

- Event persistence and state replay
- Optimistic concurrency retry on revision conflict
- Event publication after persistence
- Read-time schema evolution support (upcasting)
- Consistent response headers (`aggregate-id`, `revision`) in servlet apps

Performance and scalability are handled by the framework as well, and are opt-in through configuration:

- Snapshots (`@Snapshottable`) restore long-lived aggregates from a cached snapshot plus the newer events, instead of
  replaying the whole history. The cache can be local or shared (for example Redis), and a cache outage only costs
  performance, never availability
- Partitions (`event-store.partitions`) give each group of aggregates an id sequence of its own, so writes to different
  aggregates do not queue on one row

None of this adds to the programming model. Your aggregates and command handlers stay plain code, with or without
snapshots and partitions (the only code change is the `@Snapshottable` annotation on the state class), and the same code
runs unchanged when you scale out to more instances.

---

## Mental model in 30 seconds

Event Sourcing stores facts, not current state snapshots.

Instead of writing:

```text
Account(balance = 60)
```

you append facts:

```text
AccountOpenedEvent
MoneyDepositedEvent(amount = 100)
MoneyWithdrawnEvent(amount = 40)
```

Current state is reconstructed by replaying events in order.

This gives you:

- Complete history
- Deterministic replay
- Easier debugging of "what happened"
- Rebuildable read models

---

## Key framework abstractions

### `DomainState`

```kotlin
interface DomainState {
    fun onEvent(event: Event): DomainState
}
```

Your aggregate state class implements this and defines deterministic transitions for each event type.

`onEvent` usually returns an updated copy of the same class, as in the [example aggregate](#example-aggregate-from-demo) below. It is not required to,
though: it may also return an instance of a *different* `DomainState` implementation. This is the
[State pattern](https://en.wikipedia.org/wiki/State_pattern): instead of one class with conditional logic on a status
field (`if (status == CLOSED) ...`), each lifecycle stage is its own small class, and an event moves the aggregate from
one class to the next:

```kotlin
sealed interface AccountState : DomainState

data class OpenAccount(val balance: Int) : AccountState {
    constructor(event: AccountOpenedEvent) : this(0)

    override fun onEvent(event: Event): DomainState =
        when (event) {
            is MoneyDepositedEvent -> copy(balance = balance + event.amount)
            is MoneyWithdrawnEvent -> copy(balance = balance - event.amount)
            is AccountClosedEvent -> ClosedAccount
            else -> throw IllegalArgumentException("Unsupported event type")
        }
}

data object ClosedAccount : AccountState {
    override fun onEvent(event: Event): DomainState = throw IllegalStateException("A closed account cannot change")
}
```

Each class only handles the events that are valid in its stage, and a command handler can tell the stages apart by type
(`is OpenAccount`) instead of by inspecting fields. The classes share the `AccountState` sealed interface, which is what
you use as the type parameter of `CommandService`, since the state passed to your update function can be any of them.

### `RootStateProjector`

```kotlin
interface RootStateProjector {
    fun onEvent(event: Event): DomainState
}
```

Creates the initial `DomainState` from the first event of an aggregate. Every later event is applied with
`DomainState.onEvent`.

The default, `ReflectiveRootStateProjector`, works out of the box. It scans your application for `DomainState` classes
and uses every constructor that takes a single event as its argument, such as `constructor(event: AccountOpenedEvent)`
in the example below. This requires that each such event type is used by one constructor only, so the event type
identifies which `DomainState` class to create.

For more advanced cases, define your own `RootStateProjector` bean, which replaces the default. It can for instance
inspect the data in the event and return different `DomainState` implementations depending on it. The example below is
hypothetical, since the demo's `AccountOpenedEvent` has no `business` field:

```kotlin
@Service
class AccountRootStateProjector : RootStateProjector {
    override fun onEvent(event: Event): DomainState =
        when (event) {
            is AccountOpenedEvent -> if (event.business) BusinessAccount(event) else PrivateAccount(event)
            else -> throw IllegalArgumentException("Unsupported first event: ${event::class.java}")
        }
}
```

### `Event`

```kotlin
typealias Event = org.apache.avro.specific.SpecificRecord
```

Events are Avro generated records. This is the foundation for schema compatibility and upcasting.

### `AggregateId`

```kotlin
typealias AggregateId = java.util.function.Supplier<java.util.UUID>
```

Aggregate identity is UUID-based and strongly typed in domain code.

### `CommandService`

```kotlin
interface CommandService<T : DomainState> {
    fun apply(aggregateId: AggregateId, updateFunction: (T?) -> Event): Event
    fun applyList(aggregateId: AggregateId, updateFunction: (T?) -> List<Event>): List<Event>
    fun applyListWithoutState(aggregateId: AggregateId, updateFunction: () -> List<Event>): List<Event>
}
```

This is the main command execution API.

### `EventsService`

Use `EventsService.getEvents(aggregateId)` to read persisted events as JSON (`EventDto`) for diagnostics and history views.

---

## Example aggregate (from demo)

```kotlin
data class Account(val balance: Int = 0) : DomainState {
    constructor(event: AccountOpenedEvent) : this()

    private fun on(event: MoneyWithdrawnEvent) = copy(balance = balance - event.amount)

    private fun on(event: MoneyDepositedEvent) = copy(balance = balance + event.amount)

    override fun onEvent(event: Event): Account =
        when (event) {
            is MoneyWithdrawnEvent -> on(event)
            is MoneyDepositedEvent -> on(event)
            else -> throw IllegalArgumentException("Unsupported event type")
        }
}
```

What matters:

- State is immutable (`copy(...)`)
- Replay is deterministic (same stream => same state)
- First event initializes aggregate (`constructor(event: AccountOpenedEvent)`)

---

## Commands vs events (important)

- **Commands** are intent and can be rejected
- **Events** are facts and must not be mutated once persisted

Invariants belong in command handling, not in replay logic.

Example command handler:

```kotlin
class DepositMoneyCommandHandler(private val account: Account?) {
    fun handle(command: DepositMoneyCommand): MoneyDepositedEvent {
        checkNotNull(account) { "Account not found" }
        require(command.depositAmount > 0) { "Amount to deposit cannot be zero or negative" }
        return MoneyDepositedEvent(command.accountId, command.depositAmount)
    }
}
```

If bad data was historically persisted, fix forward with compensating events rather than mutating history.

---

## Command flow in this framework

Application service code stays small:

This is where your plain domain classes are plugged into the Spring and persistence infrastructure provided by the
library. `CommandService.apply` and `applyList` take an `aggregateId`, use it to read and replay the current aggregate
state, and then execute your command logic against that state to produce one or more events.

If the command handler fails its preconditions — for example through `checkNotNull(...)` or `require(...)` as in the
example above — no events are produced and nothing is persisted.

```kotlin
@Service
class AccountCommandService(private val commandService: CommandService<Account>) {
    fun apply(command: DepositMoneyCommand): Event =
        commandService.apply(command.accountId) { account -> DepositMoneyCommandHandler(account).handle(command) }
}
```

At runtime, `apply` and `applyList` does this:

1. read current event stream and reconstruct state
2. run your command logic against that state
3. append emitted event(s) with next revision(s) and persist them to the database
4. publish events transactionally to Spring listeners
5. set response headers `aggregate-id` and `revision` (servlet apps)

---

## Replay and projection mechanics

The internal replay algorithm is simple:

1. `RootStateProjector` creates initial state from the first event
2. remaining events are folded using `DomainState.onEvent`

This is implemented by `DomainStateProjector.currentState(events)`.

Because replay is deterministic, read models can be rebuilt from the event log whenever needed.

---

## Concurrency, idempotency, and revisions

### Optimistic concurrency

The event store enforces uniqueness on `(aggregate_id, revision)`.

If two writers race for the same next revision:

- One write succeeds
- One write fails with data integrity violation
- Framework retries automatically by reloading current state

This behavior is implemented in `CommandServiceImpl.retryOnDataIntegrityViolationException`.

### Revision as an integration contract

The `revision` header is useful for eventual consistency workflows.

Typical pattern:

1. command endpoint returns `revision`
2. client polls read-side status endpoint until read model has reached that revision

The demo query service exposes this as:

- `GET /accounts/{accountId}/revision/{revision}` -> `200` when caught up, otherwise `204`

### Idempotency note

For consumers/projections, revision-aware handling gives a clean way to guard against duplicates and out-of-order processing.

---

## Event schemas, versioning, and upcasting

Because events are Avro records, schema evolution is explicit.

Recommended setup:

- Subject naming strategy: `TopicRecordNameStrategy`
- Compatibility mode: `BACKWARD_TRANSITIVE`

When configured correctly:

- Incompatible schema changes are blocked at registration
- Old stored events remain readable by newer code
- Framework deserialization/upcasting keeps application code focused on latest event model

Schema Registry config example:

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

For local development without Kafka infrastructure, you can use:

```yaml
spring:
  kafka:
    properties:
      schema:
        registry:
          url: mock://localhost:8081
publish-events: false
```

---

## Operational tooling and debugging history

Two practical capabilities matter in production:

1. inspect event history quickly
2. explain aggregate behavior from facts

The demo command service exposes:

- `GET /events/{accountId}`

which returns a JSON list with event name, timestamp, revision, and payload.

This is enough to answer common questions like:

- What happened to this aggregate?
- In which order did events occur?
- Which revision introduced the current state?

---

## Quick hands-on flow

From repository root:

```bash
mvn clean install
java -jar account-command-service/target/account-command-service-1.0-SNAPSHOT.jar --spring.profiles.active=mock
```

Then use Swagger:

- `http://localhost:8085/account-command-service/swagger-ui.html`

Basic scenario:

1. `POST /accounts` (returns account id)
2. `PUT /accounts/{accountId}/deposit` with `{"amount": 100}`
3. `PUT /accounts/{accountId}/withdraw` with `{"amount": 40}`
4. `GET /events/{accountId}` to inspect history

---

## Common mistakes to avoid

- Validating business invariants inside replay methods (`onEvent`) instead of command handlers
- Mutating/deleting historical events instead of appending compensating events
- Treating projection/read models as source of truth
- Evolving Avro schemas without strict compatibility discipline
- Overusing Event Sourcing for simple CRUD domains

---

## How to think about this framework

Use it when you want Event Sourcing benefits with a lightweight development model:

- Explicit history and auditability
- Robust schema evolution over time
- Replayable state and rebuildable projections
- Clean eventual consistency contracts with revisions

In short: the framework should stay mostly invisible, while your domain model stays explicit and easy to reason about.
