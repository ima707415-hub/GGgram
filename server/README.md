# GGgram Server (0.1)

A first backend foundation for an independent GGgram messenger. It does not use Telegram API credentials.

## Included
- Username/password registration and login
- Password hashing with bcrypt
- Signed 7-day access tokens
- PostgreSQL user and message tables
- Authenticated WebSocket message delivery to connected users
- Basic HTTP security headers and authentication rate limiting

## Required environment
- `DATABASE_URL`: PostgreSQL connection string
- `JWT_SECRET`: long random secret (keep private; never commit it)
- `PORT`: optional, defaults to 3000
- `PGSSLMODE=disable`: only for a local PostgreSQL instance without TLS

## Run
1. Create a PostgreSQL database.
2. Apply `src/schema.sql` using your database provider's SQL console.
3. Install dependencies with `npm install`.
4. Set the environment variables above.
5. Run `npm start`.

## API
- `GET /health`
- `POST /auth/register` with JSON `{"username":"example","password":"a-long-password"}`
- `POST /auth/login` with the same fields
- `GET /users/search?q=exa` with `Authorization: Bearer <token>`
- WebSocket `/ws?token=<token>`; send `{"type":"message","recipientId":123,"body":"Hello"}`

## Current limitations
This is an early development backend, not a production-ready public service. It has no end-to-end encryption, media uploads, push notifications, account recovery, abuse reporting, or multi-device synchronization yet. WebSocket tokens in query strings can appear in server logs; use short-lived connection tickets before public launch. Deploy only over HTTPS/WSS, keep secrets in the hosting provider's secret manager, and do not use real or sensitive conversations during testing.
