// Приём заявок КОНТУР и пересылка администратору в Telegram.
// Токен бота живёт только здесь, в переменных окружения сервера.

const MB = 1024 * 1024;
export const LIMITS = {
  files: 10,
  fileBytes: 20 * MB,
  // Лимит на весь запрос: у Cloudflare Workers всего 128 МБ памяти.
  bodyBytes: 40 * MB,
  fieldChars: 4000,
};

const TELEGRAM_TEXT_LIMIT = 4096;
const MAX_RETRY_AFTER_SECONDS = 30;

const FIELDS = [
  ["full_name", "ФИО"],
  ["birth_date", "Дата рождения/возраст"],
  ["last_seen", "Последний раз видели"],
  ["location", "Место"],
  ["description", "Приметы и обстоятельства"],
  ["applicant", "Заявитель"],
  ["contact", "Контакт"],
];
const REQUIRED = ["full_name", "contact"];

const EXTENSIONS = {
  "application/pdf": "pdf",
  "image/jpeg": "jpg",
  "image/png": "png",
  "image/webp": "webp",
  "image/heic": "heic",
  "image/heif": "heif",
};

class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

function json(status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

/**
 * @param {Request} request
 * @param {{KONTUR_BOT_TOKEN?: string, KONTUR_ADMIN_CHAT_ID?: string, TELEGRAM_API?: string}} env
 * @param {() => Promise<boolean> | boolean} allow  false, если с этого адреса слишком много заявок
 */
export async function handle(request, env, allow) {
  try {
    const { pathname } = new URL(request.url);
    const configured = Boolean(env.KONTUR_BOT_TOKEN?.trim() && env.KONTUR_ADMIN_CHAT_ID?.trim());

    if (pathname === "/health" && request.method === "GET") {
      return json(configured ? 200 : 503, { ok: configured });
    }
    if (pathname !== "/requests") throw new HttpError(404, "Не найдено");
    if (request.method !== "POST") throw new HttpError(405, "Нужен POST-запрос");
    if (!configured) throw new HttpError(503, "Сервер КОНТУР не настроен");
    if (!(await allow())) throw new HttpError(429, "Слишком много заявок. Попробуйте через минуту");

    const { fields, files } = await parse(request);
    for (const text of splitText(formatMessage(fields, files.length))) {
      await telegram(env, "sendMessage", { text });
    }

    // Текст заявки уже у администратора. Если сбойнёт вложение, не отвечаем ошибкой:
    // иначе заявитель отправит заявку повторно и получится дубль.
    let failedFiles = 0;
    for (const [index, file] of files.entries()) {
      try {
        const name = `kontur_${index + 1}.${EXTENSIONS[file.type] ?? "bin"}`;
        await telegram(env, "sendDocument", { file, name });
      } catch (error) {
        failedFiles++;
        console.error("Вложение не отправлено:", error.message);
      }
    }
    if (failedFiles > 0) {
      await telegram(env, "sendMessage", {
        text: `Не удалось переслать вложений: ${failedFiles} из ${files.length}. Запросите их у заявителя.`,
      }).catch((error) => console.error("Предупреждение не отправлено:", error.message));
    }
    return json(200, { ok: true, failed_files: failedFiles });
  } catch (error) {
    if (error instanceof HttpError) return json(error.status, { ok: false, error: error.message });
    console.error("Внутренняя ошибка:", error?.name);
    return json(500, { ok: false, error: "Внутренняя ошибка сервера" });
  }
}

async function parse(request) {
  const type = request.headers.get("content-type") ?? "";
  if (!type.toLowerCase().startsWith("multipart/form-data") || !request.body) {
    throw new HttpError(415, "Неверный формат заявки");
  }
  const tooLarge = () =>
    new HttpError(413, `Вложения слишком большие: всего можно до ${LIMITS.bodyBytes / MB} МБ`);
  if (Number(request.headers.get("content-length")) > LIMITS.bodyBytes) throw tooLarge();

  // Content-Length может не быть, поэтому считаем байты и по факту.
  let received = 0;
  const counter = new TransformStream({
    transform(chunk, controller) {
      received += chunk.byteLength;
      if (received > LIMITS.bodyBytes) controller.error(new Error("too large"));
      else controller.enqueue(chunk);
    },
  });

  let form;
  try {
    form = await new Response(request.body.pipeThrough(counter), {
      headers: { "content-type": type },
    }).formData();
  } catch {
    if (received > LIMITS.bodyBytes) throw tooLarge();
    throw new HttpError(400, "Не удалось прочитать заявку");
  }

  const fields = {};
  for (const [key, label] of FIELDS) {
    const value = form.get(key);
    fields[key] = typeof value === "string" ? value.trim() : "";
    if (fields[key].length > LIMITS.fieldChars) {
      throw new HttpError(400, `Слишком длинное поле «${label}»: до ${LIMITS.fieldChars} символов`);
    }
  }
  if (REQUIRED.some((key) => !fields[key])) {
    throw new HttpError(400, "Заполните ФИО пропавшего и контакт для связи");
  }

  const files = form.getAll("files").filter((item) => typeof item !== "string");
  if (files.length > LIMITS.files) throw new HttpError(400, `Можно до ${LIMITS.files} файлов`);
  for (const file of files) {
    if (file.size > LIMITS.fileBytes) {
      throw new HttpError(413, `Один файл может быть до ${LIMITS.fileBytes / MB} МБ`);
    }
    if (!file.type.startsWith("image/") && file.type !== "application/pdf") {
      throw new HttpError(415, "Можно прикреплять только изображения и PDF");
    }
  }
  return { fields, files };
}

function formatMessage(fields, fileCount) {
  return [
    "НОВАЯ ЗАЯВКА КОНТУР",
    ...FIELDS.map(([key, label]) => `${label}: ${fields[key] || "—"}`),
    `Вложения: ${fileCount}`,
  ].join("\n");
}

export function splitText(text, limit = TELEGRAM_TEXT_LIMIT) {
  const parts = [];
  while (text.length > limit) {
    let end = text.lastIndexOf("\n", limit);
    if (end < limit / 2) end = text.lastIndexOf(" ", limit);
    if (end < limit / 2) end = limit;
    // Не разрезаем эмодзи пополам.
    if (/[\uD800-\uDBFF]/.test(text[end - 1])) end--;
    parts.push(text.slice(0, end));
    text = text.slice(end).trimStart();
  }
  if (text) parts.push(text);
  return parts;
}

async function telegram(env, method, { text, file, name }, retried = false) {
  const chatId = env.KONTUR_ADMIN_CHAT_ID.trim();
  let body, headers;
  if (file) {
    body = new FormData();
    body.set("chat_id", chatId);
    body.set("document", file, name);
  } else {
    // Именно JSON: FormData заменил бы переносы строк на \r\n.
    body = JSON.stringify({ chat_id: chatId, text });
    headers = { "content-type": "application/json" };
  }

  let response, result;
  try {
    const api = env.TELEGRAM_API || "https://api.telegram.org";
    response = await fetch(`${api}/bot${env.KONTUR_BOT_TOKEN.trim()}/${method}`, {
      method: "POST",
      headers,
      body,
      signal: AbortSignal.timeout(60_000),
    });
    result = await response.json();
  } catch (error) {
    // Текст ошибки не пишем: в нём может оказаться адрес с токеном.
    console.error(`Telegram ${method}: нет связи (${error.name})`);
    throw new HttpError(502, "Нет связи с Telegram. Попробуйте позже");
  }
  if (response.ok && result.ok) return;

  const wait = result.parameters?.retry_after;
  if (response.status === 429 && !retried && wait <= MAX_RETRY_AFTER_SECONDS) {
    await new Promise((resolve) => setTimeout(resolve, wait * 1000));
    return telegram(env, method, { text, file, name }, true);
  }
  console.error(`Telegram ${method}: ${response.status} ${result.description ?? ""}`);
  throw new HttpError(502, "Telegram не принял заявку. Попробуйте позже");
}
