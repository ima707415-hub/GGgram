const express = require("express");
const helmet = require("helmet");
const rateLimit = require("express-rate-limit");
const bcrypt = require("bcryptjs");
const jwt = require("jsonwebtoken");
const { Pool } = require("pg");
const { WebSocketServer } = require("ws");
const nodemailer = require("nodemailer");
const { randomInt, createHash } = require("node:crypto");
const http = require("node:http");

const required = ["DATABASE_URL", "JWT_SECRET", "SMTP_HOST", "SMTP_PORT", "SMTP_USER", "SMTP_PASS", "MAIL_FROM"];
for (const key of required) {
  if (!process.env[key]) {
    console.error(`Missing required environment variable: ${key}`);
    process.exit(1);
  }
}
if (process.env.JWT_SECRET.length < 32) {
  console.error("JWT_SECRET must contain at least 32 characters.");
  process.exit(1);
}

const pool = new Pool({
  connectionString: process.env.DATABASE_URL,
  ssl: process.env.PGSSLMODE === "disable" ? false : { rejectUnauthorized: false }
});
const mailer = nodemailer.createTransport({
  host: process.env.SMTP_HOST,
  port: Number(process.env.SMTP_PORT),
  secure: process.env.SMTP_SECURE === "true",
  auth: { user: process.env.SMTP_USER, pass: process.env.SMTP_PASS }
});
const app = express();
app.disable("x-powered-by");
app.use(helmet());
app.use(express.json({ limit: "16kb" }));
app.use("/auth", rateLimit({ windowMs: 15 * 60 * 1000, limit: 10 }));

const normalizeEmail = value => String(value || "").trim().toLowerCase();
const validEmail = value => value.length <= 254 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);
const hashCode = value => createHash("sha256").update(value).digest("hex");

function issueToken(user) {
  return jwt.sign({ sub: String(user.id), username: user.username }, process.env.JWT_SECRET, {
    expiresIn: "7d", issuer: "gggram", audience: "gggram-android"
  });
}
function authenticate(req, res, next) {
  const header = req.headers.authorization || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  try {
    req.auth = jwt.verify(token, process.env.JWT_SECRET, {
      issuer: "gggram", audience: "gggram-android"
    });
    next();
  } catch {
    res.status(401).json({ error: "Требуется авторизация" });
  }
}
async function sendVerification(email, code) {
  await mailer.sendMail({
    from: process.env.MAIL_FROM,
    to: email,
    subject: "Подтверждение электронной почты GGgram",
    text: `Код подтверждения GGgram: ${code}. Он действует 15 минут. Если вы не создавали аккаунт, проигнорируйте это письмо.`
  });
}

app.get("/health", (_req, res) => res.json({ ok: true, service: "gggram" }));

app.post("/auth/register", async (req, res) => {
  const email = normalizeEmail(req.body.email);
  const username = String(req.body.username || "").trim().toLowerCase();
  const password = String(req.body.password || "");
  if (!validEmail(email)) return res.status(400).json({ error: "Укажи корректный email" });
  if (!/^[a-z0-9_]{5,32}$/.test(username)) {
    return res.status(400).json({ error: "Username: 5–32 символа, латиница, цифры и _" });
  }
  if (password.length < 10 || password.length > 72) {
    return res.status(400).json({ error: "Пароль должен содержать 10–72 символа" });
  }
  const code = String(randomInt(100000, 1000000));
  const passwordHash = await bcrypt.hash(password, 12);
  const client = await pool.connect();
  try {
    await client.query("BEGIN");
    const result = await client.query(
      `INSERT INTO users (email, username, password_hash, email_verified, verification_code_hash, verification_expires_at)
       VALUES ($1, $2, $3, FALSE, $4, NOW() + INTERVAL '15 minutes')
       RETURNING id, email, username`,
      [email, username, passwordHash, hashCode(code)]
    );
    await sendVerification(email, code);
    await client.query("COMMIT");
    res.status(201).json({
      status: "verification_required",
      message: "Отправили код подтверждения на почту.",
      user: result.rows[0]
    });
  } catch (error) {
    await client.query("ROLLBACK");
    if (error.code === "23505") {
      return res.status(409).json({ error: "Этот email или username уже зарегистрирован" });
    }
    console.error("Registration failed:", error.message);
    res.status(500).json({ error: "Не удалось создать аккаунт или отправить письмо" });
  } finally {
    client.release();
  }
});

app.post("/auth/verify-email", async (req, res) => {
  const email = normalizeEmail(req.body.email);
  const code = String(req.body.code || "").trim();
  if (!validEmail(email) || !/^\d{6}$/.test(code)) {
    return res.status(400).json({ error: "Проверь email и шестизначный код" });
  }
  try {
    const result = await pool.query(
      `UPDATE users SET email_verified = TRUE, verification_code_hash = NULL,
       verification_expires_at = NULL
       WHERE email = $1 AND email_verified = FALSE
       AND verification_code_hash = $2 AND verification_expires_at > NOW()
       RETURNING id, email, username`,
      [email, hashCode(code)]
    );
    const user = result.rows[0];
    if (!user) return res.status(400).json({ error: "Код неверный или срок его действия истёк" });
    res.json({ token: issueToken(user), user });
  } catch (error) {
    console.error("Email verification failed:", error.message);
    res.status(500).json({ error: "Не удалось подтвердить email" });
  }
});

app.post("/auth/login", async (req, res) => {
  const email = normalizeEmail(req.body.email);
  const password = String(req.body.password || "");
  try {
    const result = await pool.query(
      "SELECT id, email, username, password_hash, email_verified FROM users WHERE email = $1",
      [email]
    );
    const user = result.rows[0];
    if (!user || !(await bcrypt.compare(password, user.password_hash))) {
      return res.status(401).json({ error: "Неверный email или пароль" });
    }
    if (!user.email_verified) {
      return res.status(403).json({ error: "Сначала подтверди email" });
    }
    res.json({
      token: issueToken(user),
      user: { id: user.id, email: user.email, username: user.username }
    });
  } catch (error) {
    console.error("Login failed:", error.message);
    res.status(500).json({ error: "Не удалось выполнить вход" });
  }
});

app.get("/users/search", authenticate, async (req, res) => {
  const query = String(req.query.q || "").trim().toLowerCase();
  if (query.length < 3) return res.json({ users: [] });
  try {
    const result = await pool.query(
      "SELECT id, username FROM users WHERE username LIKE $1 AND id <> $2 LIMIT 20",
      [`%${query.replace(/[\\%_]/g, "\\$&")}%`, req.auth.sub]
    );
    res.json({ users: result.rows });
  } catch (error) {
    console.error("User search failed:", error.message);
    res.status(500).json({ error: "Не удалось выполнить поиск" });
  }
});

const server = http.createServer(app);
const wss = new WebSocketServer({ noServer: true });
const sockets = new Map();
server.on("upgrade", (request, socket, head) => {
  const url = new URL(request.url, "http://localhost");
  if (url.pathname !== "/ws") return socket.destroy();
  try {
    request.user = jwt.verify(url.searchParams.get("token") || "", process.env.JWT_SECRET, {
      issuer: "gggram", audience: "gggram-android"
    });
    wss.handleUpgrade(request, socket, head, ws => wss.emit("connection", ws, request));
  } catch {
    socket.write("HTTP/1.1 401 Unauthorized\r\n\r\n");
    socket.destroy();
  }
});
wss.on("connection", (ws, request) => {
  const userId = String(request.user.sub);
  if (!sockets.has(userId)) sockets.set(userId, new Set());
  sockets.get(userId).add(ws);
  ws.on("message", async raw => {
    try {
      const data = JSON.parse(raw.toString());
      if (data.type !== "message") return;
      const recipientId = Number(data.recipientId);
      const body = String(data.body || "").trim();
      if (!Number.isSafeInteger(recipientId) || recipientId <= 0 ||
          recipientId === Number(userId) || !body || body.length > 4000) return;
      const exists = await pool.query("SELECT 1 FROM users WHERE id = $1 AND email_verified = TRUE", [recipientId]);
      if (!exists.rowCount) return;
      const saved = await pool.query(
        `INSERT INTO messages (sender_id, recipient_id, body)
         VALUES ($1, $2, $3)
         RETURNING id, sender_id, recipient_id, body, created_at`,
        [userId, recipientId, body]
      );
      const message = { type: "message", message: saved.rows[0] };
      for (const client of sockets.get(String(recipientId)) || []) {
        if (client.readyState === 1) client.send(JSON.stringify(message));
      }
      if (ws.readyState === 1) ws.send(JSON.stringify({ type: "sent", message: saved.rows[0] }));
    } catch (error) {
      console.error("WebSocket message failed:", error.message);
      if (ws.readyState === 1) ws.send(JSON.stringify({ type: "error", error: "Не удалось отправить сообщение" }));
    }
  });
  ws.on("close", () => {
    const userSockets = sockets.get(userId);
    if (!userSockets) return;
    userSockets.delete(ws);
    if (userSockets.size === 0) sockets.delete(userId);
  });
});

const port = Number(process.env.PORT || 3000);
server.listen(port, () => console.log(`GGgram server listening on ${port}`));
