const express = require("express");
const helmet = require("helmet");
const rateLimit = require("express-rate-limit");
const bcrypt = require("bcryptjs");
const jwt = require("jsonwebtoken");
const { Pool } = require("pg");
const { WebSocketServer } = require("ws");
const http = require("http");

const required = ["DATABASE_URL", "JWT_SECRET"];
for (const key of required) {
  if (!process.env[key]) {
    console.error(`Missing required environment variable: ${key}`);
    process.exit(1);
  }
}

const pool = new Pool({
  connectionString: process.env.DATABASE_URL,
  ssl: process.env.PGSSLMODE === "disable" ? false : { rejectUnauthorized: false }
});

const app = express();
app.disable("x-powered-by");
app.use(helmet());
app.use(express.json({ limit: "16kb" }));
app.use("/auth", rateLimit({ windowMs: 15 * 60 * 1000, limit: 20 }));

function issueToken(user) {
  return jwt.sign({ sub: String(user.id), username: user.username }, process.env.JWT_SECRET, {
    expiresIn: "7d",
    issuer: "gggram"
  });
}

function authenticate(req, res, next) {
  const header = req.headers.authorization || "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  try {
    req.auth = jwt.verify(token, process.env.JWT_SECRET, { issuer: "gggram" });
    next();
  } catch {
    res.status(401).json({ error: "Требуется авторизация" });
  }
}

app.get("/health", (_req, res) => res.json({ ok: true, service: "gggram" }));

app.post("/auth/register", async (req, res) => {
  const username = String(req.body.username || "").trim().toLowerCase();
  const password = String(req.body.password || "");
  if (!/^[a-z0-9_]{5,32}$/.test(username)) {
    return res.status(400).json({ error: "Имя: 5–32 символа, латиница, цифры и _" });
  }
  if (password.length < 10 || password.length > 72) {
    return res.status(400).json({ error: "Пароль должен содержать 10–72 символа" });
  }
  try {
    const hash = await bcrypt.hash(password, 12);
    const result = await pool.query(
      "INSERT INTO users (username, password_hash) VALUES ($1, $2) RETURNING id, username",
      [username, hash]
    );
    const user = result.rows[0];
    res.status(201).json({ token: issueToken(user), user: { id: user.id, username: user.username } });
  } catch (error) {
    if (error.code === "23505") return res.status(409).json({ error: "Это имя уже занято" });
    console.error("Registration failed:", error.message);
    res.status(500).json({ error: "Не удалось создать аккаунт" });
  }
});

app.post("/auth/login", async (req, res) => {
  const username = String(req.body.username || "").trim().toLowerCase();
  const password = String(req.body.password || "");
  try {
    const result = await pool.query(
      "SELECT id, username, password_hash FROM users WHERE username = $1",
      [username]
    );
    const user = result.rows[0];
    if (!user || !(await bcrypt.compare(password, user.password_hash))) {
      return res.status(401).json({ error: "Неверное имя пользователя или пароль" });
    }
    res.json({ token: issueToken(user), user: { id: user.id, username: user.username } });
  } catch (error) {
    console.error("Login failed:", error.message);
    res.status(500).json({ error: "Не удалось выполнить вход" });
  }
});

app.get("/users/search", authenticate, async (req, res) => {
  const query = String(req.query.q || "").trim().toLowerCase();
  if (query.length < 3) return res.json({ users: [] });
  const result = await pool.query(
    "SELECT id, username FROM users WHERE username LIKE $1 AND id <> $2 LIMIT 20",
    [`%${query.replace(/[%_\\]/g, "\\$&")}%`, req.auth.sub]
  );
  res.json({ users: result.rows });
});

const server = http.createServer(app);
const wss = new WebSocketServer({ noServer: true });
const sockets = new Map();

server.on("upgrade", (request, socket, head) => {
  const url = new URL(request.url, "http://localhost");
  if (url.pathname !== "/ws") return socket.destroy();
  try {
    request.user = jwt.verify(url.searchParams.get("token") || "", process.env.JWT_SECRET, { issuer: "gggram" });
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
      if (!Number.isSafeInteger(recipientId) || recipientId <= 0 || recipientId === Number(userId)) return;
      if (!body || body.length > 4000) return;

      const saved = await pool.query(
        "INSERT INTO messages (sender_id, recipient_id, body) VALUES ($1, $2, $3) RETURNING id, sender_id, recipient_id, body, created_at",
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
