# account-ui

A small web UI for the account demo, built with **React**, **TanStack Query**, **GraphQL** and **Axios**.

- `/` lists all accounts (id and balance) with pagination, and lets you open a new account.
- `/accounts/:accountId` shows the account's balance and transactions, and lets you deposit and withdraw money.

The UI never talks to the backend services directly. **Every request goes through `account-bff`.**

## Running it

Prerequisites: Node 20+ and the backend running (`account-command-service` on 8085, `account-query-service` on 9090,
`account-bff` on 8888 — see the root README).

```sh
npm install
npm run dev      # generates the GraphQL hooks, then starts http://localhost:3000
npm run build    # generates hooks, type checks and builds into dist/
npm test         # unit tests
```

During development Vite proxies `/account-bff/**` to `http://localhost:8888` (see `vite.config.ts`), so the UI and the
BFF share an origin and no CORS configuration is needed. If you host the UI on a different origin, configure CORS in
`account-bff` and make sure the `poll-url` response header is exposed (`Access-Control-Expose-Headers: poll-url`).

## How it works

### Reading: GraphQL (display only)

```
React view → generated TanStack hook → Axios POST /account-bff/api/v1/graphql → account-bff → account-query-service
```

- `schema.graphql` is a manual copy of the schema in `account-query-service/src/main/resources/graphql`. Update it when
  that schema changes.
- The queries the UI needs are in `src/graphql/*.graphql`.
- `npm run codegen` (run automatically before `dev` and `build`) uses
  [GraphQL Code Generator](https://the-guild.dev/graphql/codegen) (`codegen.yml`) to generate typed TanStack Query hooks
  into `src/generated/graphql.ts` (git-ignored): `useAccountsQuery` and `useAccountQuery`. The views just call these hooks.
- The generated hooks call `src/api/graphqlFetcher.ts`, which POSTs the query using the shared Axios client.

### Writing: commands, not GraphQL

```
Deposit/Withdraw button → Axios PUT /account-bff/api/v1/command/accounts/{id}/deposit|withdraw → account-bff → account-command-service
```

The hooks in `src/api/commands.ts` (`useOpenAccount`, `useMoneyCommand`) are TanStack Query mutations that send commands.

### Eventual consistency: the `poll-url` header and the Axios interceptor

The command side and the GraphQL read model are eventually consistent. When a command succeeds,
`account-command-service` returns the `aggregate-id` and `revision` of the new event, and `account-bff` turns these into
a `poll-url` response header pointing at the query service (`/api/v1/accounts/{id}/revision/{revision}`). That endpoint
returns `204` until the read model has processed that revision, and `200` when it has.

`src/api/ResponseDataAvailableInterceptor.ts` is an Axios response interceptor registered on the shared client in
`src/api/apiClient.ts`:

1. A command response arrives with a `poll-url` header.
2. The interceptor polls that URL every 500 ms (max 40 attempts) until it no longer gets `204`.
3. Only then does the original request's promise resolve.

Because the mutation only completes after the read model is up to date, `onSuccess` can safely invalidate the TanStack
queries (`Account`, `Accounts`, `AccountEvents`) and the views refetch fresh data. No view needs to know about polling.

The Axios client has `baseURL: '/account-bff'`. The `poll-url` header does not include that prefix, so using `baseURL`
makes polling hit `account-bff` like every other request.

### Transactions

The transactions are read through GraphQL: the `Account` query (`src/graphql/account.graphql`) fetches
`account.transactions { transactionType occurredAt amount }`, and `Transactions.tsx` renders them. `transactionType` is `DEPOSIT` or
`WITHDRAWAL`, and `amount` is negative for withdrawals.

### Raw events (developer help)

The account page ends with a collapsed **Raw events** panel (`AccountEvents.tsx`). When expanded it fetches the account's
event history from the event store through `account-bff` with `GET /account-bff/api/v1/account-events/{id}`
(`useAccountEvents` in `src/api/events.ts`) and shows it as pretty printed, highlighted JSON (`JsonView.tsx`) with a
copy button. The events are not fetched until the panel is opened.

## Styling

Styling uses [Tailwind CSS](https://tailwindcss.com) v4 with the [daisyUI](https://daisyui.com) component plugin.
Tailwind is wired in with `@tailwindcss/vite` (`vite.config.ts`) and configured in `src/styles.css`, which also enables
daisyUI's `light` theme and a `dark` theme that follows the OS setting. There is no custom CSS: views use daisyUI classes
such as `card`, `table`, `btn`, `stat`, `badge` and `join` directly. To change the look, change the theme in
`src/styles.css` (see the [daisyUI themes](https://daisyui.com/docs/themes/)).

## Project layout

```
schema.graphql          Copy of the account-query-service GraphQL schema
codegen.yml             GraphQL Code Generator config (TanStack Query hooks)
vite.config.ts          Vite config + dev proxy to account-bff
src/graphql/            GraphQL queries used by the UI
src/generated/          Generated hooks (git-ignored)
src/api/                Axios client, interceptor, GraphQL fetcher, command and event hooks
src/pages/              Account list, account details, deposit/withdraw form, transactions, raw events panel
src/styles.css          Tailwind + daisyUI setup
```

## Note on dependency versions

`@graphql-codegen/typescript-react-query` 6.x is only compatible with `@graphql-codegen/cli` 5.x (and the matching
`typescript` / `typescript-operations` 4.x plugins), and with `graphql` 16. Keep these pinned when upgrading.
