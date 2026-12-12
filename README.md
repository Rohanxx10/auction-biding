# Nilaam: online auction, Spring Boot + Spring Cloud microservices (backend only)

This repository is the **backend**. The web frontend is a separate project that talks to the gateway at
**http://localhost:8080**. Endpoints, WebSocket topics and error format: see **[API.md](API.md)**.

```
 your frontend (own origin, e.g. :5173) ---> api-gateway :8080  (JWT check, CORS, routing, rate limits, circuit breakers, WebSocket proxy)
                                                  |
   +----------------------+-----------------------+------------------+
   v                      v                       v                  v
 user-service      auction-service         payment-service    notification-service
 :8084             :8081                   :8082              :8083
 register,         items, pictures,        WALLET, ledger,    inbox + live push
 login (JWT)       bids, scheduler,        escrow, payouts
                   SAGA orchestrator
   PostgreSQL :5432 (one database per service: users, auction, payments, notifications)
   Kafka: auction-events, payment-commands, payment-events      Redis: bid gate + rate limiter
   discovery-server :8761 (Eureka)   config-server :8888 (config-repo/)   zipkin :9411
```
Settings live in **config-server :8888**, which serves the files in `config-repo/` (shared `application.yml` + one file per service).
There is **no shared `common` module**: each service has its own event classes and its own error class. The three services that use
Kafka each carry a small copy of `DomainEvent` (same JSON shape) in their own `event` package.

## What a user can do
| Feature | How it works |
|---|---|
| **Register / sign in** | `user-service` stores users (BCrypt hashed passwords) and signs a JWT. The gateway only verifies it. 3 failed-login floods are slowed by a per-IP rate limit. |
| **Wallet ("bids account")** | `payment-service`. Add tokens (practice gateway, no real money), see balance and a statement, withdraw earnings. 1 token = 1 rupee in the demo. |
| **Sell an item** | Title, description, category, condition, location, **1-5 pictures**, starting price, **minimum raise**, optional hidden **reserve price**, length (2 minutes to 30 days). Seller can cancel while there are no bids. |
| **Browse** | Search, category filter, sort (ending soon, newest, most bids, price), paging. Pictures open full size. |
| **Bid** | Must be at least the starting price, then at least *current + minimum raise*. Sellers cannot bid on their own item. A bid in the last minute extends the auction by a minute. Live updates over WebSocket. |
| **Pay** | When the auction ends the top bidder gets a notification and a payment deadline (default 15 min). They pay **from the wallet**. Not enough tokens: the page offers "Add X tokens and pay". |
| **Winner does not pay** | Pressed *I do not want this item*, or the deadline passed: all their bids on it are cancelled and the item is **offered to the next highest bidder at that bidder's own bid**, who gets a "second chance" notification. Repeats down the list. No one left (or best remaining offer is below the reserve) = unsold. |
| **Money safety** | Pay = wallet debit + payment `COMPLETED` (held, escrow). Only after the saga confirms the sale is the seller credited (minus 5% platform fee). A late payment that arrives after the item moved on is refunded automatically. |
| **Notifications** | Outbid, you won / second chance, you did not pay, item sold, item unsold. Saved in an inbox (works when you were offline) and pushed live. |
| **Readable times** | The API returns ISO times; the frontend formats them and can use the `Date` response header for countdowns. Texts written by the server (notifications) use `DISPLAY_ZONE` (default Asia/Kolkata). |
| **Privacy** | Other bidders appear as `a***e`. The reserve price is never sent to browsers. |

## Run
```bash
docker compose up -d            # PostgreSQL + Kafka + Redis + Zipkin
./run-all.sh                    # builds, starts config-server, Eureka, the 4 services, then the gateway (logs in ./logs)  |  ./stop-all.sh
```
or by hand, in this order (config-server first, the gateway last, the four services in any order):
```bash
mvn clean install -DskipTests
mvn -pl config-server        spring-boot:run     # 1. config first
mvn -pl discovery-server     spring-boot:run     # 2. Eureka
mvn -pl user-service         spring-boot:run     # 3. business services
mvn -pl auction-service      spring-boot:run
mvn -pl payment-service      spring-boot:run
mvn -pl notification-service spring-boot:run
mvn -pl api-gateway          spring-boot:run     # 4. gateway
```
Check http://localhost:8761 (all UP), then point your frontend at http://localhost:8080.

### Try the whole story in the browser (about 5 minutes)
With your frontend (or curl, see below) use three users: `alice` (seller), `bob`, `carol`.
1. Register all three. `bob` and `carol`: Wallet, add tokens (for example 5,000).
2. `alice`: Sell an item with a picture, length **2 minutes**, starting price 500, raise 50.
3. `bob` bids 500, `carol` bids 600, `bob` bids 700. Watch the price update live in all windows.
4. Auction ends. `bob` (highest) sees **Pay now**. Press **I do not want this item** (or wait out the payment time; start auction-service with `PAYMENT_WINDOW=30s` to speed this up).
5. `carol` gets "Second chance" and pays 600 from her wallet. `alice`'s wallet receives 570 (600 minus 5%).
Check `GET /api/payments/mine`, `GET /api/wallet/transactions` and `GET /api/notifications` for each account.

### Same thing with curl
```bash
curl -XPOST localhost:8080/auth/register -H 'Content-Type: application/json' \
  -d '{"username":"alice","email":"a@x.in","fullName":"Alice A","password":"secret123"}'      # returns {"token": ...}
TOKEN=...   # or: curl -XPOST localhost:8080/auth/login -H 'Content-Type: application/json' -d '{"username":"alice","password":"secret123"}'
curl -XPOST localhost:8080/api/auctions -H "Authorization: Bearer $TOKEN" \
  -F title='Vintage camera' -F description='Works well, includes strap' -F category=ELECTRONICS -F condition=USED \
  -F startingPrice=500 -F minIncrement=50 -F reservePrice=800 -F durationSeconds=120 -F images=@photo.jpg
curl localhost:8080/api/auctions                                   # public list (?q= ?category= ?sort= ?page=)
curl -XPOST localhost:8080/api/auctions/1/bids -H "Authorization: Bearer $BOB" -H 'Content-Type: application/json' -d '{"amount":600}'
curl -XPOST localhost:8080/api/wallet/topup   -H "Authorization: Bearer $BOB" -H 'Content-Type: application/json' -d '{"amount":5000}'
curl -XPOST localhost:8080/api/payments/1/pay -H "Authorization: Bearer $BOB"          # 402 when the balance is too low
curl -XPOST localhost:8080/api/payments/1/decline -H "Authorization: Bearer $BOB"      # next bidder is asked right away
```
Errors are always `{"error": "readable sentence"}`. `token.sh` was removed: tokens now come from a real login.

## Money rules (all in whole tokens)
* First bid >= starting price; later bids >= `highest + minIncrement`. Redis keeps the **floor** (smallest acceptable next bid) and a Lua script raises it atomically, so 100 equal simultaneous bids produce exactly one winner. The conditional SQL `UPDATE ... WHERE next_min_bid <= :amount AND status='OPEN' AND end_time > now` is the source of truth.
* Bidding does **not** lock tokens. Tokens are needed only when you must pay. A winner without enough tokens can top up inside the payment window; otherwise the item moves to the next bidder.
* Wallet debit is one atomic `UPDATE ... WHERE balance >= :amt`, so two payments at once can never overdraw. Every movement writes a statement line in the same transaction.
* Payment states: `PENDING -> COMPLETED (held) -> SETTLED (seller paid)`, or `FAILED / EXPIRED / CANCELLED`, or `REFUNDED`.

## Saga (in auction-service)
```
AUCTION_CLOSED -> best remaining bidder (and >= reserve) -> PAYMENT_REQUESTED, WINNER_SELECTED(attempt n)
   PAYMENT_COMPLETED in time ......... SOLD, ITEM_SOLD, PAYOUT_REQUESTED -> seller credited minus fee
   PAYMENT_FAILED (declined) or deadline passed:
        all bids of that bidder DEFAULTED, PAYMENT_CANCELLED, notify bidder, ask the NEXT bidder (attempt n+1)
   nobody left / below reserve ....... UNSOLD
   payment arrives after the saga moved on ... REFUND_REQUESTED
```
`SagaInstance` carries `@Version` so "paid" and "timeout" at the same instant cannot both win.

## Configuration (config-repo/)
Each service has a tiny local `application.yml` (its name and the config server address, `CONFIG_SERVER_URL`, default `http://localhost:8888`).
All real settings are in `config-repo/`: `application.yml` (shared: Eureka, tracing, Kafka, JWT secret, time zone) and
`<service-name>.yml` (port, database, service rules).

Change a value: edit the file in `config-repo/`, restart the service, or for `app.*` values of a running service call
`POST http://localhost:<port>/actuator/refresh` (no rebuild needed).

| Setting | File | Default |
|---|---|---|
| `app.payment-window` (use `30s` while testing), `app.snipe-window`, `app.upload-dir`, `app.max-images` | `auction-service.yml` | 15m, 1m, `./uploads`, 5 |
| `app.platform-fee-percent`, `app.max-top-up` | `payment-service.yml` | 5, 100000 |
| `app.jwt-secret`, `app.jwt-ttl`, `app.display-zone` | `application.yml` (shared) | dev secret (**change it**), 8h, Asia/Kolkata |
| CORS origins of your frontend | `api-gateway.yml` (`globalcors`) | localhost :3000, :4200, :5173 |

## Database
PostgreSQL (docker compose, user/password `nilaam`), one database per service: `users`, `auction`, `payments`, `notifications`
(created by `docker/init-db.sql` the first time the container starts). Data is kept in the `pgdata` volume, so it survives restarts.
Tables are created automatically (`ddl-auto: update`). Reset everything: `docker compose down -v`.
No Docker for Postgres? Each `config-repo/<service>.yml` has the in-memory H2 url as a comment; swap the `url` line (the H2 driver is still included).

## Not included on purpose (next steps for production)
* Real payment provider (Razorpay/Stripe/UPI) behind `/api/wallet/topup`; KYC and bank details for withdrawals.
* Replace the shared HS256 secret by an identity provider (Keycloak/Auth0); refresh tokens; email verification; password reset; authenticate the WebSocket handshake (notification topics are currently guessable by username).
* Bid-time deposit/hold (today only the winner's payment is checked), strikes or bans for repeat non-payers, proxy ("maximum") bidding, buy-it-now, delivery and ratings.
* Schema migrations (Flyway/Liquibase) instead of `ddl-auto: update`, object storage for pictures, transactional outbox, STOMP relay for several instances, a Git-backed config server (`spring.cloud.config.server.git.uri`).
* `load-test.sh` registers/logs in 100 users through the gateway and bids at the same instant.

## What changed in this version
* PostgreSQL added (driver in every service, container + init script in `docker-compose.yml`, used by default). H2 still works as a fallback.
* Removed the built-in web pages (`index.html` in the gateway, `live.html` in auction-service) and their gateway routes; the gateway no longer serves any static content.
* Gateway CORS is now configured in `config-repo/api-gateway.yml` and exposes `X-Correlation-Id`, so a separate frontend works out of the box.
* Removed the `common` module: each service has its own `event` package (`DomainEvent`, `EventTypes`, `Topics`, only what it uses) and its own `ApiException`.
* Kept the config server and `config-repo` (shared file + one file per service), updated for the above.
* New `GET /api/auctions/meta` so the frontend builds its filters and sell form from server rules instead of hard-coding them.
* New `API.md`, `run-all.sh` / `stop-all.sh`, `.gitignore`.
