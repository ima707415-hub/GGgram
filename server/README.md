# GGgram Server (0.3)

Independent GGgram backend. It does not use Telegram API credentials.

## Authentication
- Registration with email, unique username, and password. The account is active immediately.
- Login uses email and password; no email confirmation or SMTP service is required.
- Passwords are hashed with bcrypt.
- Access tokens are signed JWTs with a seven-day expiry.

## Required environment
- `DATABASE_URL`: PostgreSQL connection string.
- `JWT_SECRET`: random secret of at least 32 characters.
- `PORT`: optional, defaults to 3000.
- `PGSSLMODE=disable`: only for a local PostgreSQL instance without TLS.

Never commit real credentials. Put them in the hosting provider's secret/environment settings.

## Database
Apply `src/schema.sql` in the PostgreSQL provider's SQL console.

## Run
1. Create a PostgreSQL database.
2. Apply the schema.
3. Configure `DATABASE_URL` and `JWT_SECRET`.
4. Run `npm install` and `npm start`.

## API
- `GET /health`
- `POST /auth/register` JSON: `{"email":"person@example.com","username":"android_pro","password":"at-least-10-characters"}`
- `POST /auth/login` JSON: `{"email":"person@example.com","password":"at-least-10-characters"}`
- `GET /users/search?q=android` with `Authorization: Bearer <token>`
- WebSocket `/ws?token=<token>`; send `{"type":"message","recipientId":123,"body":"Hello"}`

## Current limitations
This is an early development backend, not a public production service. Accounts are not protected by email ownership verification; use an email address you control. It has no password reset, end-to-end encryption, media uploads, push notifications, message history API, or multi-device synchronization yet. The WebSocket token currently travels in the query string and may appear in server logs; use short-lived connection tickets before public launch. Deploy only over HTTPS/WSS. Do not use real or sensitive conversations during testing.
