# Сервер заявок КОНТУР

Принимает заявки из приложения и пересылает их администратору в Telegram.
Токен бота хранится только на сервере. Сами заявки сервер не сохраняет.

Ограничения: 5 заявок в минуту с одного адреса, до 10 файлов (изображения и PDF),
до 20 МБ на файл и 40 МБ на всю заявку.

## Вариант 1. Cloudflare Workers

Свой сервер не нужен. Из папки `server`:

    npx wrangler@4 login
    npx wrangler@4 deploy
    npx wrangler@4 secret put KONTUR_BOT_TOKEN
    npx wrangler@4 secret put KONTUR_ADMIN_CHAT_ID

После `deploy` появится адрес вида `https://kontur.<имя>.workers.dev`.
Если заявки отправляют из России, проверьте отправку с фотографиями через мобильный
интернет: доступ к Cloudflare там может быть ограничен. Тогда подойдёт вариант 2.

## Вариант 2. Свой сервер

Нужны Node.js 22+ и доступ с сервера к `api.telegram.org`. Из папки `server`:

    cp .env.example .env    # впишите токен и ID чата
    npm start

Приложение работает только по HTTPS, поэтому перед Node нужен прокси с сертификатом,
например Caddy или nginx. В `.env` поставьте `TRUST_PROXY=1`: иначе лимит заявок будет
общим на всех. Порт Node при этом закройте снаружи. В nginx задайте
`client_max_body_size 45m;` и
`proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;`.

## Подключение приложения

1. Откройте `https://<адрес>/health`: должно быть `{"ok":true}`.
2. В GitHub: Settings → Secrets and variables → Actions → вкладка **Variables** →
   добавьте `KONTUR_SERVER_URL` с этим адресом (без `/requests` на конце).
3. Удалите из **Secrets** старые `KONTUR_BOT_TOKEN` и `KONTUR_ADMIN_CHAT_ID`.

## Проверка

    npm test
