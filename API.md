# API for the frontend

Everything goes through the **api-gateway** at `http://localhost:8080`. The frontend is a separate project served from its
own origin; the gateway already allows `http://localhost:3000`, `:4200` and `:5173`. For another origin add it to `globalcors` in
`config-repo/api-gateway.yml` and restart the gateway.

* **Auth:** `Authorization: Bearer <token>` (token from register/login). Missing/invalid token on a protected route = `401`.
* **Errors:** always `{"error": "readable sentence"}`. Payment 402 also has `balance`, `required`, `shortfall`.
* **Money:** whole tokens (numbers, no decimals). **Times:** ISO-8601 UTC strings; format them in the browser. For countdowns
  use the `Date` response header (server clock) to correct a wrong laptop clock.
* **Pictures:** `images` in an auction are *relative* (`/api/auctions/7/images/xxxx.jpg`); prefix them with the API base URL.
  They are public, so a plain `<img src>` works (no header needed).
* **Rate limits** (gateway, 429 when exceeded): auth 2/s per IP, bids 5/s per user, create auction 1/s, others 5-100/s.
* Every response carries `X-Correlation-Id` (exposed to JS) - show it in "something went wrong" screens.

## Auth (public)
| Call | Body | Result |
|---|---|---|
| `POST /auth/register` | `{username, email, fullName, phone?, password}` | `201 {token, expiresAt, user}` |
| `POST /auth/login` | `{username, password}` | `{token, expiresAt, user}` |
| `GET /api/users/me` 🔒 | - | `{username, email, fullName, phone, joinedAt}` |

Username `a-z 0-9 _` (3-20). Password 8-72 chars with a letter and a number. Tokens last 8 h (no refresh token yet:
on `401` send the user to the login page).

## Auctions
| Call | Notes |
|---|---|
| `GET /api/auctions/meta` | categories, conditions, sorts, limits (max pictures, price, duration...). Build forms from this. |
| `GET /api/auctions?status=OPEN&category=ART&q=cam&sort=ending&page=0&size=12` | public; `status=ALL` for every status; sorts: `ending newest priceAsc priceDesc popular`. Returns `{items, page, size, total, totalPages}` |
| `GET /api/auctions/{id}` | one auction (see fields below) |
| `GET /api/auctions/{id}/bids` | bid history, bidder names masked (`a***e`), `mine: true` on your own |
| `POST /api/auctions` 🔒 | **multipart/form-data**: `title, description, category, condition, location?, startingPrice, reservePrice?, minIncrement, durationSeconds, images` (1-5 files, 5 MB each, JPG/PNG/WEBP/GIF) |
| `POST /api/auctions/{id}/bids` 🔒 | `{amount}` -> `200 {accepted:true,...}` or `409 {accepted:false, message}` (too low / outbid / ended) |
| `POST /api/auctions/{id}/cancel` 🔒 | seller only, only while there are no bids. `204` |
| `GET /api/auctions/my/selling` 🔒 | items I sell (all statuses) |
| `GET /api/auctions/my/bids` 🔒 | items I bid on, each with my `viewerState` |

Auction fields: `id, title, description, category, condition, location, sellerId, images[], startingPrice, currentPrice,
minIncrement, nextMinBid, bidCount, highestBidder (masked), hasReserve, reserveMet, createdAt, endTime, status, winner,
payment, viewerState`.

* `status`: `OPEN -> CLOSED (waiting for payment) -> SOLD | UNSOLD`, or `CANCELLED`.
* `viewerState` (null when signed out): `SELLER LEADING OUTBID MUST_PAY WAITING WON DEFAULTED LOST NONE` - drive your buttons from it.
* `payment` (only while CLOSED and waiting): `{payer, amount, deadline, attempt, viewerMustPay}`.

## Wallet and payments 🔒
| Call | Body / result |
|---|---|
| `GET /api/wallet` | `{userId, balance, maxTopUp}` |
| `POST /api/wallet/topup` | `{amount}` -> `{balance}` (fake gateway, always succeeds) |
| `POST /api/wallet/withdraw` | `{amount}` -> `{balance}`, `402` if more than the balance |
| `GET /api/wallet/transactions?page=0&size=20` | statement, newest first |
| `GET /api/payments/mine` | my payments: `PENDING COMPLETED SETTLED FAILED CANCELLED EXPIRED REFUNDED` |
| `POST /api/payments/{auctionId}/pay` | `200 {status:"COMPLETED", balance}`; `402` not enough tokens (offer top-up of `shortfall`); `410` time is over |
| `POST /api/payments/{auctionId}/decline` | "I do not want it": next bidder is asked immediately |

## Notifications 🔒
`GET /api/notifications` (last 50), `GET /api/notifications/unread-count` -> `{count}`, `POST /api/notifications/read-all` -> `204`.

## Live updates (WebSocket + STOMP)
Use `@stomp/stompjs` with `brokerURL`:
* `ws://localhost:8080/ws/auctions` -> subscribe `/topic/auctions/{id}`. Payload `{type, auctionId, amount, deadline}` where
  type is `BID_PLACED AUCTION_EXTENDED AUCTION_CLOSED AUCTION_CANCELLED WINNER_SELECTED PAYMENT_DEFAULTED AUCTION_SOLD AUCTION_UNSOLD`.
  Simplest handling: re-fetch `GET /api/auctions/{id}` when one arrives.
* `ws://localhost:8080/ws/notifications` -> subscribe `/topic/notifications/{username}`. Payload = one notification
  `{id, kind, auctionId, message, createdAt, seen}`.
* The WebSocket handshake is **not** authenticated yet (topics are guessable by username) - see README "Next steps".
* Reconnect after a drop and re-fetch the REST state; messages sent while offline are not replayed (the inbox endpoint is).
