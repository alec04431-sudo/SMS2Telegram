// Запуск на обычном сервере: node --env-file=.env node.js
import { createServer } from "node:http";
import { Readable } from "node:stream";
import { pathToFileURL } from "node:url";
import { handle } from "./handler.js";

const LIMIT = 5;
const PERIOD_MS = 60_000;

export function createLimiter(limit = LIMIT, period = PERIOD_MS) {
  const hits = new Map();
  return (key, now = Date.now()) => {
    for (const [k, times] of hits) if (now - times.at(-1) >= period) hits.delete(k);
    const recent = (hits.get(key) ?? []).filter((time) => now - time < period);
    if (recent.length >= limit) return false;
    hits.set(key, [...recent, now]);
    return true;
  };
}

function clientAddress(req, env) {
  // Заголовку верим, только если сервер стоит за своим прокси: иначе его легко подделать.
  if (env.TRUST_PROXY === "1") {
    const forwarded = req.headers["x-forwarded-for"]?.split(",").at(-1)?.trim();
    if (forwarded) return forwarded;
  }
  return req.socket.remoteAddress ?? "unknown";
}

export function start(env, port, host) {
  const allow = createLimiter();
  const server = createServer(async (req, res) => {
    try {
      const hasBody = req.method !== "GET" && req.method !== "HEAD";
      const headers = new Headers();
      for (const name of ["content-type", "content-length"]) {
        if (req.headers[name]) headers.set(name, req.headers[name]);
      }
      const request = new Request(new URL(req.url, "http://localhost"), {
        method: req.method,
        headers,
        ...(hasBody && { body: Readable.toWeb(req), duplex: "half" }),
      });
      const response = await handle(request, env, () => allow(clientAddress(req, env)));
      // Если тело не дочитано (например, 413), соединение нельзя использовать повторно.
      if (!req.complete) res.setHeader("connection", "close");
      res.writeHead(response.status, Object.fromEntries(response.headers));
      res.end(await response.text());
    } catch (error) {
      console.error("Ошибка запроса:", error?.name);
      if (!res.headersSent) res.writeHead(400);
      res.end();
    }
  });
  return new Promise((resolve) => server.listen(port, host, () => resolve(server)));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT) || 8080;
  await start(process.env, port, process.env.HOST || "0.0.0.0");
  console.log(`КОНТУР слушает порт ${port}`);
}
