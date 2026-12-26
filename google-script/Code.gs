/**
 * SMS2Telegram + KONTUR bridge with per-device approval.
 * Script Properties: BOT_TOKEN, TELEGRAM_CHAT_ID.
 * New devices request access; the operator approves via a private Telegram link.
 */
const CONFIG_KEYS = { token: "BOT_TOKEN", chatId: "TELEGRAM_CHAT_ID" };
const LIMITS = { messageChars: 3900, maxFiles: 10, maxFileBytes: 9 * 1024 * 1024, maxTotalBytes: 20 * 1024 * 1024 };
const DEVICE_PREFIX = "DEVICE_";
const PENDING_PREFIX = "PENDING_";

function doGet(e) {
  const p = (e && e.parameter) || {};
  if (p.approve && p.ticket) return approvalPage_(String(p.approve), String(p.ticket));
  const c = getConfig_();
  return json_({ ok: true, service: "SMS2Telegram device bridge", configured: Boolean(c.token && c.chatId) });
}

function doPost(e) {
  try {
    if (e && e.parameter && e.parameter.confirm === "yes") return approveDevice_(String(e.parameter.approve || ""), String(e.parameter.ticket || ""));\n    const body = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    const config = getConfig_();
    if (!config.token || !config.chatId) return json_({ ok: false, error: "Telegram bot is not configured", retryable: false });
    switch (String(body.kind || "")) {
      case "register": return registerDevice_(body, config);
      case "status": return deviceStatus_(body);
      case "test":
      case "sms":
      case "kontur":
        if (!isAuthorizedDevice_(String(body.device_key || ""))) return json_({ ok: false, error: "Device is not approved", retryable: false });
        if (body.kind === "test") return handleTest_(config);
        if (body.kind === "sms") return handleSms_(body, config);
        return handleKontur_(body, config);
      default: return json_({ ok: false, error: "Unknown request type", retryable: false });
    }
  } catch (err) {
    console.error(err && err.stack ? err.stack : err);
    return json_({ ok: false, error: safeError_(err), retryable: true });
  }
}

function registerDevice_(body, config) {
  const id = String(body.device_id || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 80);
  if (id.length < 16) return json_({ ok: false, error: "Invalid device ID", retryable: false });
  const props = PropertiesService.getScriptProperties();
  if (props.getProperty(DEVICE_PREFIX + id)) return json_({ ok: true, status: "approved" });
  const lock = LockService.getScriptLock(); lock.waitLock(10000);
  try {
    let pending = props.getProperty(PENDING_PREFIX + id);
    if (!pending) {
      const ticket = Utilities.getUuid().replace(/-/g, "") + Utilities.getUuid().replace(/-/g, "");
      pending = JSON.stringify({ ticket: sha256_(ticket), created: Date.now(), name: String(body.device_name || "Android").slice(0, 80) });
      props.setProperty(PENDING_PREFIX + id, pending);
      const url = ScriptApp.getService().getUrl();
      const approveUrl = url + "?approve=" + encodeURIComponent(id) + "&ticket=" + encodeURIComponent(ticket);
      const msg = "Запрос на подключение нового устройства к Базе СВО.\nУстройство: " + String(body.device_name || "Android").slice(0, 80) +
        "\nID: " + id + "\n\nРазрешить отправку SMS и заявок в этот чат:\n" + approveUrl +
        "\n\nЕсли запрос незнаком — ничего не нажимайте.";
      telegram_(config, "sendMessage", { chat_id: config.chatId, text: msg });
    }
  } finally { lock.releaseLock(); }
  return json_({ ok: true, status: "pending" });
}

function deviceStatus_(body) {
  const id = String(body.device_id || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 80);
  if (!id) return json_({ ok: false, error: "Missing device ID", retryable: false });
  const props = PropertiesService.getScriptProperties();
  const raw = props.getProperty(DEVICE_PREFIX + id);
  if (!raw) return json_({ ok: true, status: props.getProperty(PENDING_PREFIX + id) ? "pending" : "unknown" });
  const record = JSON.parse(raw);
  return json_({ ok: true, status: "approved", device_key: record.key });
}

function approvalPage_(id, ticket) {
  const safeId = String(id).replace(/[^a-zA-Z0-9_-]/g, "");
  const safeTicket = String(ticket).replace(/[^a-fA-F0-9]/g, "");
  const url = ScriptApp.getService().getUrl();
  const html = '<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head><body style="font-family:Arial,sans-serif;padding:24px;max-width:520px;margin:auto"><h2>Подтвердить устройство?</h2><p>Если вы узнаёте это устройство и разрешаете ему отправлять SMS и заявки в ваш Telegram, нажмите кнопку ниже.</p><form method="post" action="' + url + '"><input type="hidden" name="confirm" value="yes"><input type="hidden" name="approve" value="' + safeId + '"><input type="hidden" name="ticket" value="' + safeTicket + '"><button style="padding:14px 20px;font-size:16px" type="submit">Разрешить подключение</button></form></body></html>';
  return HtmlService.createHtmlOutput(html);
}

function approveDevice_(id, ticket) {
  id = String(id || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 80);
  const props = PropertiesService.getScriptProperties();
  const raw = props.getProperty(PENDING_PREFIX + id);
  if (!raw) return HtmlService.createHtmlOutput("Запрос не найден или уже обработан.");
  const pending = JSON.parse(raw);
  if (!constantTimeEquals_(sha256_(ticket), pending.ticket)) return HtmlService.createHtmlOutput("Недействительная ссылка.");
  const key = Utilities.getUuid() + Utilities.getUuid() + Utilities.getUuid();
  props.setProperty(DEVICE_PREFIX + id, JSON.stringify({ hash: sha256_(key), key: key, approved: Date.now() }));
  props.deleteProperty(PENDING_PREFIX + id);
  return HtmlService.createHtmlOutput("Устройство подключено. Можно вернуться в приложение — оно завершит настройку автоматически.");
}

function isAuthorizedDevice_(key) {
  if (!key) return false;
  const props = PropertiesService.getScriptProperties();
  const all = props.getProperties();
  const hash = sha256_(key);
  return Object.keys(all).some(function(k) {
    if (k.indexOf(DEVICE_PREFIX) !== 0) return false;
    try { return constantTimeEquals_(JSON.parse(all[k]).hash || "", hash); } catch (_) { return false; }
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
  const result = telegram_(config, "sendMessage", { chat_id: config.chatId, text: "Проверка связи: устройство База СВО подключено." });
  return result.ok ? json_({ ok: true }) : json_(telegramFailure_(result));
}
function handleKontur_(body, config) {
  const fields = body.fields || {};
  const fullName = String(fields.full_name || "").trim(), contact = String(fields.contact || "").trim();
  if (!fullName || !contact) return json_({ ok: false, error: "Укажите ФИО и контакт для связи", retryable: false });
  const files = Array.isArray(body.files) ? body.files : [];
  if (files.length > LIMITS.maxFiles) return json_({ ok: false, error: "Можно отправить не более 10 файлов", retryable: false });
  let totalBytes = 0;
  files.forEach(function(file) {
    const encoded = String(file.data || ""), size = Math.floor(encoded.length * 3 / 4);
    if (!file.name || !file.mime_type || !encoded) throw new Error("Некорректное вложение");
    if (size > LIMITS.maxFileBytes) throw new Error("Размер одного файла не должен превышать 9 МБ");
    totalBytes += size;
  });
  if (totalBytes > LIMITS.maxTotalBytes) return json_({ ok: false, error: "Общий размер файлов не должен превышать 20 МБ", retryable: false });
  const lines = ["НОВАЯ ЗАЯВКА КОНТУР","ФИО: " + fullName,"Дата рождения/возраст: " + valueOrDash_(fields.birth_date),
    "Когда видели: " + valueOrDash_(fields.last_seen),"Место: " + valueOrDash_(fields.location),
    "Приметы и обстоятельства: " + valueOrDash_(fields.description),"Заявитель: " + valueOrDash_(fields.applicant),
    "Контакт: " + contact,"Вложения: " + files.length];
  const message = telegram_(config, "sendMessage", { chat_id: config.chatId, text: lines.join("\n") });
  if (!message.ok) return json_(telegramFailure_(message));
  let failedFiles = 0;
  files.forEach(function(file, index) {
    try {
      const bytes = Utilities.base64Decode(String(file.data)), mime = String(file.mime_type).toLowerCase();
      if (!(mime.indexOf("image/") === 0 || mime === "application/pdf")) throw new Error("Неподдерживаемый тип файла");
      const name = safeFileName_(file.name, index), blob = Utilities.newBlob(bytes, mime, name);
      const method = mime.indexOf("image/") === 0 ? "sendPhoto" : "sendDocument";
      const field = method === "sendPhoto" ? "photo" : "document", payload = { chat_id: config.chatId, caption: "Вложение " + (index + 1) + ": " + name };
      payload[field] = blob;
      if (!telegram_(config, method, payload).ok) failedFiles++;
    } catch (err) { console.error("Attachment " + index + ": " + err); failedFiles++; }
  });
  if (failedFiles) telegram_(config, "sendMessage", { chat_id: config.chatId, text: "Не удалось переслать вложений: " + failedFiles + " из " + files.length + "." });
  return json_({ ok: true, failed_files: failedFiles });
}
function telegram_(config, method, payload) {
  try {
    const response = UrlFetchApp.fetch("https://api.telegram.org/bot" + config.token + "/" + method, { method:"post", payload:payload, muteHttpExceptions:true });
    const code = response.getResponseCode(), data = JSON.parse(response.getContentText() || "{}");
    return { ok: code >= 200 && code < 300 && data.ok === true, code:code, description:data.description || "" };
  } catch (err) { return { ok:false, code:503, description:safeError_(err) }; }
}
function telegramFailure_(r) { return { ok:false, error:r.description || ("Telegram error " + r.code), retryable:r.code === 408 || r.code === 429 || r.code >= 500 }; }
function getConfig_() { const p=PropertiesService.getScriptProperties(); return { token:p.getProperty(CONFIG_KEYS.token)||"", chatId:p.getProperty(CONFIG_KEYS.chatId)||"" }; }
function json_(v) { return ContentService.createTextOutput(JSON.stringify(v)).setMimeType(ContentService.MimeType.JSON); }
function sha256_(s) { return Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, s, Utilities.Charset.UTF_8).map(function(b){var v=(b+256)%256;return ("0"+v.toString(16)).slice(-2);}).join(""); }
function constantTimeEquals_(a,b) { if(a.length!==b.length)return false;let d=0;for(let i=0;i<a.length;i++)d|=a.charCodeAt(i)^b.charCodeAt(i);return d===0; }
function splitText_(s,n) { const a=[];let r=s;while(r.length>n){let c=r.lastIndexOf("\n",n);if(c<Math.floor(n*.6))c=r.lastIndexOf(" ",n);if(c<Math.floor(n*.6))c=n;a.push(r.slice(0,c));r=r.slice(c).replace(/^\s+/,"");}if(r)a.push(r);return a; }
function valueOrDash_(v) { const s=String(v||"").trim();return s||"—"; }
function safeFileName_(n,i) { const s=String(n||("attachment_"+(i+1))).replace(/[\\/:*?"<>|]/g,"_").slice(0,100);return s||("attachment_"+(i+1)); }
function safeError_(e) { return String(e&&e.message?e.message:e).slice(0,300); }
