/**
 * SMS2Telegram + KONTUR bridge.
 * Script Properties: APP_SHARED_SECRET, BOT_TOKEN, TELEGRAM_CHAT_ID.
 */
const CONFIG_KEYS = { secret: "APP_SHARED_SECRET", token: "BOT_TOKEN", chatId: "TELEGRAM_CHAT_ID" };
const LIMITS = { messageChars: 3900, maxFiles: 10, maxFileBytes: 10 * 1024 * 1024, maxTotalBytes: 24 * 1024 * 1024 };

function doGet() {
  const c = getConfig_();
  return json_({ ok: true, service: "SMS2Telegram Google Apps Script bridge", configured: Boolean(c.token && c.chatId && c.secret) });
}

function doPost(e) {
  try {
    const body = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    const config = getConfig_();
    if (!config.secret || !constantTimeEquals_(String(body.secret || ""), config.secret))
      return json_({ ok: false, error: "Unauthorized", retryable: false });
    if (!config.token || !config.chatId)
      return json_({ ok: false, error: "Telegram bot is not configured in Script Properties", retryable: false });
    switch (String(body.kind || "")) {
      case "sms": return handleSms_(body, config);
      case "test": return handleTest_(config);
      case "kontur": return handleKontur_(body, config);
      default: return json_({ ok: false, error: "Unknown request type", retryable: false });
    }
  } catch (err) {
    console.error(err && err.stack ? err.stack : err);
    return json_({ ok: false, error: safeError_(err), retryable: true });
  }
}

function handleSms_(body, config) {
  const message = String(body.message || "");
  if (!message) return json_({ ok: false, error: "Empty SMS message", retryable: false });
  const messageId = String(body.message_id || "");
  const cache = CacheService.getScriptCache();
  const cacheKey = messageId ? "sms_" + messageId.replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 100) : "";
  if (cacheKey && cache.get(cacheKey)) return json_({ ok: true, duplicate: true });
  const chunks = splitText_(message, LIMITS.messageChars);
  for (let i = 0; i < chunks.length; i++) {
    const suffix = chunks.length > 1 ? "\n(" + (i + 1) + "/" + chunks.length + ")" : "";
    const result = telegram_(config, "sendMessage", { chat_id: config.chatId, text: chunks[i] + suffix });
    if (!result.ok) return json_(telegramFailure_(result));
  }
  if (cacheKey) cache.put(cacheKey, "1", 21600);
  return json_({ ok: true });
}

function handleTest_(config) {
  const result = telegram_(config, "sendMessage", {
    chat_id: config.chatId,
    text: "Проверка связи: приложение КОНТУР успешно подключено через Google Apps Script."
  });
  return result.ok ? json_({ ok: true }) : json_(telegramFailure_(result));
}

function handleKontur_(body, config) {
  const fields = body.fields || {};
  const fullName = String(fields.full_name || "").trim();
  const contact = String(fields.contact || "").trim();
  if (!fullName || !contact) return json_({ ok: false, error: "Укажите ФИО и контакт для связи", retryable: false });
  const files = Array.isArray(body.files) ? body.files : [];
  if (files.length > LIMITS.maxFiles) return json_({ ok: false, error: "Можно отправить не более 10 файлов", retryable: false });
  let totalBytes = 0;
  files.forEach(function(file) {
    const encoded = String(file.data || "");
    const size = Math.floor(encoded.length * 3 / 4);
    if (!file.name || !file.mime_type || !encoded) throw new Error("Некорректное вложение");
    if (size > LIMITS.maxFileBytes) throw new Error("Размер одного файла не должен превышать 10 МБ");
    totalBytes += size;
  });
  if (totalBytes > LIMITS.maxTotalBytes) return json_({ ok: false, error: "Общий размер файлов не должен превышать 24 МБ", retryable: false });

  const lines = [
    "НОВАЯ ЗАЯВКА КОНТУР",
    "ФИО: " + fullName,
    "Дата рождения/возраст: " + valueOrDash_(fields.birth_date),
    "Когда видели: " + valueOrDash_(fields.last_seen),
    "Место: " + valueOrDash_(fields.location),
    "Приметы и обстоятельства: " + valueOrDash_(fields.description),
    "Заявитель: " + valueOrDash_(fields.applicant),
    "Контакт: " + contact,
    "Вложения: " + files.length
  ];
  const message = telegram_(config, "sendMessage", { chat_id: config.chatId, text: lines.join("\n") });
  if (!message.ok) return json_(telegramFailure_(message));

  let failedFiles = 0;
  files.forEach(function(file, index) {
    try {
      const bytes = Utilities.base64Decode(String(file.data));
      const mime = String(file.mime_type).toLowerCase();
      if (!(mime.indexOf("image/") === 0 || mime === "application/pdf")) throw new Error("Неподдерживаемый тип файла");
      const name = safeFileName_(file.name, index);
      const blob = Utilities.newBlob(bytes, mime, name);
      const method = mime.indexOf("image/") === 0 ? "sendPhoto" : "sendDocument";
      const field = method === "sendPhoto" ? "photo" : "document";
      const payload = { chat_id: config.chatId, caption: "Вложение " + (index + 1) + ": " + name };
      payload[field] = blob;
      const result = telegram_(config, method, payload);
      if (!result.ok) failedFiles++;
    } catch (err) {
      console.error("Attachment " + index + ": " + err);
      failedFiles++;
    }
  });
  if (failedFiles > 0) telegram_(config, "sendMessage", {
    chat_id: config.chatId,
    text: "Внимание: не удалось переслать вложений: " + failedFiles + " из " + files.length + ". Сама заявка доставлена."
  });
  return json_({ ok: true, failed_files: failedFiles });
}

function telegram_(config, method, payload) {
  try {
    const response = UrlFetchApp.fetch("https://api.telegram.org/bot" + config.token + "/" + method, {
      method: "post", payload: payload, muteHttpExceptions: true
    });
    const code = response.getResponseCode();
    const data = JSON.parse(response.getContentText() || "{}");
    return { ok: code >= 200 && code < 300 && data.ok === true, code: code, description: data.description || "" };
  } catch (err) {
    return { ok: false, code: 503, description: safeError_(err) };
  }
}

function telegramFailure_(result) {
  return { ok: false, error: result.description || ("Telegram error " + result.code), retryable: result.code === 408 || result.code === 429 || result.code >= 500 };
}

function getConfig_() {
  const p = PropertiesService.getScriptProperties();
  return { secret: p.getProperty(CONFIG_KEYS.secret) || "", token: p.getProperty(CONFIG_KEYS.token) || "", chatId: p.getProperty(CONFIG_KEYS.chatId) || "" };
}
function json_(value) { return ContentService.createTextOutput(JSON.stringify(value)).setMimeType(ContentService.MimeType.JSON); }
function constantTimeEquals_(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
function splitText_(text, limit) {
  const parts = [];
  let rest = text;
  while (rest.length > limit) {
    let cut = rest.lastIndexOf("\n", limit);
    if (cut < Math.floor(limit * 0.6)) cut = rest.lastIndexOf(" ", limit);
    if (cut < Math.floor(limit * 0.6)) cut = limit;
    parts.push(rest.slice(0, cut));
    rest = rest.slice(cut).replace(/^\s+/, "");
  }
  if (rest) parts.push(rest);
  return parts;
}
function valueOrDash_(value) { const s = String(value || "").trim(); return s || "—"; }
function safeFileName_(name, index) {
  const cleaned = String(name || ("attachment_" + (index + 1))).replace(/[\\/:*?"<>|]/g, "_").slice(0, 100);
  return cleaned || ("attachment_" + (index + 1));
}
function safeError_(err) { return String(err && err.message ? err.message : err).slice(0, 300); }
