# FinSight

A full-stack digital banking demo. The focus is on moving money correctly: transfers stay correct under concurrent requests, and a retried request never runs twice. All data is synthetic.

- **Accounts and transfers** with a paginated transaction history
- **JWT authentication** with access and refresh tokens
- **Dashboard** with monthly income, expenses and recent activity
- **Chat assistant** backed by an OpenAI-compatible LLM API, with a per-user hourly limit

## Live Demo

| | |
|---|---|
| **Live app** | **https://mdzeeshan-finsight.vercel.app** |
| **Demo email** | `demo@finsight.com` |
| **Demo password** | `password123` |

### How to try it

1. Open **https://mdzeeshan-finsight.vercel.app**
2. Click **Sign In**
3. Use the demo credentials above
4. Explore **Dashboard**, **Accounts**, **Transactions**, **Transfer**, and **AI Chat**

You can also register a new account from the **Register** page.

## How a transfer works

```mermaid
sequenceDiagram
    participant UI as React client
    participant API as Spring Boot API
    participant DB as PostgreSQL
    UI->>API: POST /api/transactions/transfer + Idempotency-Key
    API->>DB: BEGIN, claim the key
    API->>DB: SELECT both accounts FOR UPDATE, in id order
    API->>API: Check the balance
    API->>DB: Update balances, insert TRANSFER_OUT and TRANSFER_IN
    API->>DB: Store the result against the key, COMMIT
    API-->>UI: Transaction
```

### Design decisions

| Problem | Approach | Trade-off |
|---|---|---|
| Two transfers read the same balance and one update is lost | Pessimistic row locks, taken before the balance is read | Transfers on one account run one at a time. Optimistic locking would avoid waiting, but needs retries under contention |
| Opposite transfers deadlock | Both rows are always locked in id order | None that matters at this size |
| The client retries after a lost response | The `Idempotency-Key` is claimed in the same transaction as the money movement | Keys are kept indefinitely; a cleanup job is not implemented |
| A bug bypasses the service checks | `CHECK (balance >= 0)` in the database | Added as `NOT VALID`, so rows from before the migration are not checked |
| The schema changes over time | Flyway migrations; Hibernate only validates | Databases created earlier by `ddl-auto` are baselined at version 1 |
| A slow LLM call ties up the database | The chat request runs outside any transaction, with a 20 second timeout | A failed reply leaves the user's message saved |

## Tests

The backend suite runs the real application against PostgreSQL. It covers concurrent transfers, overdraft attempts, opposite transfers, simultaneous retries, account ownership, token refresh and upgrading an existing database.

```bash
createdb -h localhost -U postgres finsight_test
cd backend && mvn verify
```

Override the connection with `TEST_DATABASE_URL`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD`. GitHub Actions runs the same suite, the frontend build and the container build on every pull request.

## Known limitations

- Balances are stored on the account and updated with each transaction. This is not a full double-entry ledger.
- The chat limit is held in memory, so it applies per server instance.
- Tokens are kept in browser local storage, and refresh tokens cannot be revoked.
- The assistant does not see account data; it answers general questions only.
- There are no frontend unit tests.

## Project Structure

```
finsight/
├── backend/     # Spring Boot REST API (Java 21)
├── frontend/    # React + Vite UI (TypeScript)
└── README.md
```

## Tech Stack

| Layer | Technologies |
|-------|-------------|
| **Frontend** | React 18, TypeScript, Vite, Tailwind CSS, shadcn/ui, Zustand, TanStack Query, Recharts |
| **Backend** | Java 21, Spring Boot 3.2, PostgreSQL, Flyway, JWT, OpenAI-compatible API |
| **Deploy** | Vercel (frontend) · Railway (backend) |

## Local Development

### Prerequisites

- JDK **21**, Maven 3.9+, Node.js 18+, Docker

### 1. Start PostgreSQL

```bash
cd backend
docker compose up -d
```

### 2. Run backend (Terminal 1)

```bash
cd backend
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
export JWT_SECRET='local-dev-secret-key-minimum-32-characters-long'
export DB_USERNAME='postgres'
export DB_PASSWORD='password'
export DATABASE_URL='jdbc:postgresql://localhost:5432/finsight'
export CORS_ALLOWED_ORIGINS='http://localhost:5173'
./start-local.sh
```

API: http://localhost:8080 · Swagger: http://localhost:8080/swagger-ui.html

### 3. Run frontend (Terminal 2)

```bash
cd frontend
cp .env.example .env.local
npm install
npm run dev
```

## Author

**Md Zeeshan** — [GitHub](https://github.com/mdzeeshan-2)
