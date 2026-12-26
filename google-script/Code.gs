/**
 * SMS2Telegram + KONTUR bridge with automatic per-device registration.
 * Script Properties: BOT_TOKEN, TELEGRAM_CHAT_ID.
 * DEVICE_KEY_<device-id> properties are managed automatically by this script.
 */
const CONFIG_KEYS = { token: "BOT_TOKEN", chatId: "TELEGRAM_CHAT_ID", devicePrefix: "DEVICE_KEY_" };
const LIMITS = { messageChars: 3900, maxFiles: 10, maxFileBytes: 9 * 1024 * 1024, maxTotalBytes: 20 * 1024 * 1024 };
const MAX_DEVICES = 300;
const MAX_REGISTRATIONS_PER_DAY = 20;

function doGet() {
  const c = getConfig_();
  return json_({ ok: true, service: "SMS2Telegram Google Apps Script bridge", configured: Boolean(c.token && c.chatId), registration_enabled: true });
}

function doPost(e) {
  try {
    const body = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    const config = getConfig_();
    if (!config.token || !config.chatId)
      return json_({ ok: false, error: "Telegram bot is not configured in Script Properties", retryable: false });

    if (String(body.kind || "") === "register") return registerDevice_(body);

    if (!isValidDeviceKey_(String(body.device_key || "")))
      return json_({ ok: false, error: "Устройство не зарегистрировано. Подключите приложение заново.", retryable: false });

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

function registerDevice_(body) {
  const deviceId = String(body.device_id || "");
  if (!/^[a-f0-9-]{36}$/i.test(deviceId)) return json_({ ok: false, error: "Некорректный идентификатор устройства", retryable: false });
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const props = PropertiesService.getScriptProperties();
    const propertyName = CONFIG_KEYS.devicePrefix + deviceId;
    const existingHash = props.getProperty(propertyName);
    const suppliedKey = String(body.device_key || "");
    if (existingHash) {
      if (suppliedKey && constantTimeEquals_(existingHash, sha256_(suppliedKey)))
        return json_({ ok: true, device_key: suppliedKey, existing: true });
      return json_({ ok: false, error: "Устройство уже зарегистрировано. Сбросьте подключение в приложении.", retryable: false });
    }
    const count = Object.keys(props.getProperties()).filter(function(name) { return name.indexOf(CONFIG_KEYS.devicePrefix) === 0; }).length;
    if (count >= MAX_DEVICES) return json_({ ok: false, error: "Достигнут лимит зарегистрированных устройств", retryable: false });
    const day = Utilities.formatDate(new Date(), "UTC", "yyyyMMdd");
    const dailyKey = "device_registrations_" + day;
    const cache = CacheService.getScriptCache();
    const dailyCount = Number(cache.get(dailyKey) || 0);
    if (dailyCount >= MAX_REGISTRATIONS_PER_DAY)
      return json_({ ok: false, error: "Достигнут дневной лимит подключений. Попробуйте завтра.", retryable: false });
    const newKey = Utilities.getUuid().replace(/-/g, "") + Utilities.getUuid().replace(/-/g, "");
    props.setProperty(propertyName, sha256_(newKey));
    cache.put(dailyKey, String(dailyCount + 1), 86400);
    return json_({ ok: true, device_key: newKey, existing: false });
  } finally {
    lock.releaseLock();
  }
}

function isValidDeviceKey_(key) {
  if (!key) return false;
  const props = PropertiesService.getScriptProperties().getProperties();
  const hash = sha256_(key);
  return Object.keys(props).some(function(name) {
    return name.indexOf(CONFIG_KEYS.devicePrefix) === 0 && constantTimeEquals_(props[name], hash);
  });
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
  const result = telegram_(config, "sendMessage", { chat_id: config.chatId, text: "Проверка связи: приложение КОНТУР успешно подключено." });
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
    if (size > LIMITS.maxFileBytes) throw new Error("Размер одного файла не должен превышать 9 МБ");
    totalBytes += size;
  });
  if (totalBytes > LIMITS.maxTotalBytes) return json_({ ok: false, error: "Общий размер файлов не должен превышать 20 МБ", retryable: false });
  const lines = [
    "НОВАЯ ЗАЯВКА КОНТУР", "ФИО: " + fullName,
    "Дата рождения/возраст: " + valueOrDash_(fields.birth_date),
    "Когда видели: " + valueOrDash_(fields.last_seen), "Место: " + valueOrDash_(fields.location),
    "Приметы и обстоятельства: " + valueOrDash_(fields.description),
    "Заявитель: " + valueOrDash_(fields.applicant), "Контакт: " + contact, "Вложения: " + files.length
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
      if (!telegram_(config, method, payload).ok) failedFiles++;
    } catch (err) { console.error("Attachment " + index + ": " + err); failedFiles++; }
  });
  if (failedFiles > 0) telegram_(config, "sendMessage", { chat_id: config.chatId, text: "Внимание: не удалось переслать вложений: " + failedFiles + " из " + files.length + ". Сама заявка доставлена." });
  return json_({ ok: true, failed_files: failedFiles });
}

function telegram_(config, method, payload) {
  try {
    const response = UrlFetchApp.fetch("https://api.telegram.org/bot" + config.token + "/" + method, { method: "post", payload: payload, muteHttpExceptions: true });
    const code = response.getResponseCode();
    const data = JSON.parse(response.getContentText() || "{}");
    return { ok: code >= 200 && code < 300 && data.ok === true, code: code, description: data.description || "" };
  } catch (err) { return { ok: false, code: 503, description: safeError_(err) }; }
}
function telegramFailure_(result) { return { ok: false, error: result.description || ("Telegram error " + result.code), retryable: result.code === 408 || result.code === 429 || result.code >= 500 }; }
function getConfig_() {
  const p = PropertiesService.getScriptProperties();
  return { token: p.getProperty(CONFIG_KEYS.token) || "", chatId: p.getProperty(CONFIG_KEYS.chatId) || "" };
}
function sha256_(value) { return Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, value).map(function(b) { const v = (b < 0 ? b + 256 : b).toString(16); return v.length === 1 ? "0" + v : v; }).join(""); }
function json_(value) { return ContentService.createTextOutput(JSON.stringify(value)).setMimeType(ContentService.MimeType.JSON); }
function constantTimeEquals_(a, b) { if (a.length !== b.length) return false; let diff = 0; for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i); return diff === 0; }
function splitText_(text, limit) {
  const parts = []; let rest = text;
  while (rest.length > limit) { let cut = rest.lastIndexOf("\n", limit); if (cut < Math.floor(limit * 0.6)) cut = rest.lastIndexOf(" ", limit); if (cut < Math.floor(limit * 0.6)) cut = limit; parts.push(rest.slice(0, cut)); rest = rest.slice(cut).replace(/^\s+/, ""); }
  if (rest) parts.push(rest); return parts;
}
function valueOrDash_(value) { const s = String(value || "").trim(); return s || "—"; }
function safeFileName_(name, index) { const cleaned = String(name || ("attachment_" + (index + 1))).replace(/[\\/:*?"<>|]/g, "_").slice(0, 100); return cleaned || ("attachment_" + (index + 1)); }
function safeError_(err) { return String(err && err.message ? err.message : err).slice(0, 300); }
