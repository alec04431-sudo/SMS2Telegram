import assert from "node:assert/strict";
import { createServer } from "node:http";
import { after, before, beforeEach, test } from "node:test";
import { LIMITS, splitText } from "../handler.js";
import { createLimiter, start } from "../node.js";
import worker from "../worker.js";

const TOKEN = "test-token";
let telegram, sent, reply, env;

before(async () => {
  telegram = createServer(async (req, res) => {
    const chunks = [];
    for await (const chunk of req) chunks.push(chunk);
    const received = new Response(Buffer.concat(chunks), {
      headers: { "content-type": req.headers["content-type"] },
    });
    const form = req.headers["content-type"] === "application/json"
      ? new Map(Object.entries(await received.json()))
      : await received.formData();
    const call = { path: req.url, form };
    sent.push(call);
    const { status = 200, body = { ok: true } } = reply(call) ?? {};
    res.writeHead(status, { "content-type": "application/json" });
    res.end(JSON.stringify(body));
  });
  await new Promise((resolve) => telegram.listen(0, "127.0.0.1", resolve));
  env = {
    KONTUR_BOT_TOKEN: TOKEN,
    KONTUR_ADMIN_CHAT_ID: "42",
    TELEGRAM_API: `http://127.0.0.1:${telegram.address().port}`,
  };
});
after(() => telegram.close());
beforeEach(() => {
  sent = [];
  reply = () => {};
});

function form(fields = {}, files = []) {
  const body = new FormData();
  for (const [k, v] of Object.entries({ full_name: "Иванов Иван", contact: "@ivan", ...fields })) body.set(k, v);
  for (const [content, type] of files) body.append("files", new Blob([content], { type }), "x");
  return body;
}

async function withServer(run, overrides = {}) {
  const server = await start({ ...env, ...overrides }, 0, "127.0.0.1");
  try {
    return await run(`http://127.0.0.1:${server.address().port}`);
  } finally {
    server.closeAllConnections();
    server.close();
  }
}
const post = (base, body, headers) => fetch(`${base}/requests`, { method: "POST", body, headers });

test("текст и вложения доходят до администратора без искажений", () =>
  withServer(async (base) => {
    const bytes = new Uint8Array(300_000).map((_, i) => i % 251);
    const res = await post(base, form({ location: "Тверь <b>&" }, [[bytes, "image/jpeg"], ["%PDF", "application/pdf"]]));
    assert.equal(res.status, 200);
    assert.deepEqual(await res.json(), { ok: true, failed_files: 0 });
    assert.deepEqual(sent.map((s) => s.path), [
      `/bot${TOKEN}/sendMessage`, `/bot${TOKEN}/sendDocument`, `/bot${TOKEN}/sendDocument`,
    ]);
    const text = sent[0].form.get("text");
    assert.match(text, /ФИО: Иванов Иван/);
    assert.match(text, /Место: Тверь <b>&/);
    assert.match(text, /Заявитель: —/);
    assert.match(text, /Вложения: 2/);
    assert.equal(sent[0].form.get("chat_id"), "42");
    const photo = sent[1].form.get("document");
    assert.equal(photo.name, "kontur_1.jpg");
    assert.deepEqual(new Uint8Array(await photo.arrayBuffer()), bytes);
    assert.equal(sent[2].form.get("document").name, "kontur_2.pdf");
  }));

// OkHttp пишет Content-Length у текстовых частей, а запрос с файлами шлёт кусками без общей длины.
test("принимается запрос в формате OkHttp", () =>
  withServer(async (base) => {
    const field = (name, value) =>
      `--b-1\r\nContent-Disposition: form-data; name="${name}"\r\nContent-Length: ${Buffer.byteLength(value)}\r\n\r\n${value}\r\n`;
    const parts = [
      field("full_name", "Иванов Иван"), field("birth_date", ""), field("contact", "+7 900"),
      '--b-1\r\nContent-Disposition: form-data; name="files"; filename="file_1"\r\nContent-Type: image/jpeg\r\n\r\n',
      Buffer.from([0xff, 0xd8, 0x0d, 0x0a, 0x00]), "\r\n--b-1--\r\n",
    ].map((part) => Buffer.from(part));
    const res = await fetch(`${base}/requests`, {
      method: "POST", body: ReadableStream.from(parts), duplex: "half",
      headers: { "content-type": "multipart/form-data; boundary=b-1" },
    });
    assert.deepEqual(await res.json(), { ok: true, failed_files: 0 });
    assert.match(sent[0].form.get("text"), /ФИО: Иванов Иван\nДата рождения\/возраст: —/);
    assert.deepEqual([...new Uint8Array(await sent[1].form.get("document").arrayBuffer())], [0xff, 0xd8, 0x0d, 0x0a, 0x00]);
  }));

test("без обязательных полей заявка не уходит", () =>
  withServer(async (base) => {
    assert.equal((await post(base, form({ contact: "  " }))).status, 400);
    assert.equal(sent.length, 0);
  }));

test("чужие типы файлов, лишние файлы и не-форма отклоняются", () =>
  withServer(async (base) => {
    assert.equal((await post(base, form({}, [["x", "text/html"]]))).status, 415);
    assert.equal((await post(base, form({}, Array(11).fill(["x", "image/png"])))).status, 400);
    assert.equal((await post(base, "{}", { "content-type": "application/json" })).status, 415);
    assert.equal(sent.length, 0);
  }));

test("слишком большой запрос отклоняется и без Content-Length", () =>
  withServer(async (base) => {
    const chunk = new Uint8Array(1024 * 1024);
    let left = LIMITS.bodyBytes / chunk.length + 5;
    const stream = new ReadableStream({
      pull(c) { left-- > 0 ? c.enqueue(chunk) : c.close(); },
    });
    const outcome = await fetch(`${base}/requests`, {
      method: "POST", body: stream, duplex: "half",
      headers: { "content-type": "multipart/form-data; boundary=x" },
    }).then((r) => r.status, () => "closed");
    assert.ok([413, "closed"].includes(outcome), String(outcome));
    assert.equal(sent.length, 0);
    assert.equal((await fetch(`${base}/health`)).status, 200);
  }));

test("сбой вложения не теряет заявку и виден администратору", () =>
  withServer(async (base) => {
    reply = ({ path }) => path.endsWith("sendDocument") ? { status: 400, body: { ok: false, description: "bad" } } : undefined;
    const res = await post(base, form({}, [["x", "image/png"]]));
    assert.deepEqual(await res.json(), { ok: true, failed_files: 1 });
    assert.match(sent.at(-1).form.get("text"), /Не удалось переслать вложений: 1 из 1/);
  }));

test("ошибка Telegram возвращается без токена", () =>
  withServer(async (base) => {
    reply = () => ({ status: 401, body: { ok: false, description: "Unauthorized" } });
    const res = await post(base, form());
    assert.equal(res.status, 502);
    assert.ok(!(await res.text()).includes(TOKEN));
  }));

test("недоступный Telegram даёт 502", () =>
  withServer(async (base) => assert.equal((await post(base, form())).status, 502), {
    TELEGRAM_API: "http://127.0.0.1:1",
  }));

test("при 429 от Telegram отправка повторяется", () =>
  withServer(async (base) => {
    reply = () => sent.length === 1 ? { status: 429, body: { ok: false, parameters: { retry_after: 0 } } } : undefined;
    assert.equal((await post(base, form())).status, 200);
    assert.equal(sent.length, 2);
  }));

test("ненастроенный сервер сообщает об этом", () =>
  withServer(async (base) => {
    assert.equal((await fetch(`${base}/health`)).status, 503);
    assert.equal((await post(base, form())).status, 503);
  }, { KONTUR_ADMIN_CHAT_ID: "" }));

test("шестая заявка за минуту отклоняется", () =>
  withServer(async (base) => {
    const codes = [];
    for (let i = 0; i < 6; i++) codes.push((await post(base, form())).status);
    assert.deepEqual(codes, [200, 200, 200, 200, 200, 429]);
  }));

test("лимит снимается через минуту и считается по адресам", () => {
  const allow = createLimiter(1, 1000);
  assert.deepEqual([allow("a", 0), allow("a", 999), allow("b", 999), allow("a", 1000)], [true, false, true, true]);
});

test("длинный текст делится без потерь", () => {
  const parts = splitText("слово ".repeat(3000).trim());
  assert.ok(parts.every((p) => p.length <= 4096));
  assert.equal(parts.join(" "), "слово ".repeat(3000).trim());
  assert.ok(splitText("😀".repeat(5000)).every((p) => p.length <= 4096 && p.isWellFormed()));
});

test("вариант для Cloudflare отправляет заявку и учитывает лимит", async () => {
  const call = (success) => worker.fetch(
    new Request("https://x/requests", { method: "POST", body: form(), headers: { "cf-connecting-ip": "1.2.3.4" } }),
    { ...env, RATE_LIMITER: { limit: async ({ key }) => ({ success: success && key === "1.2.3.4" }) } },
  );
  assert.equal((await call(true)).status, 200);
  assert.equal((await call(false)).status, 429);
  assert.equal(sent.length, 1);
});
