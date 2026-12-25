// Запуск на Cloudflare Workers.
import { handle } from "./handler.js";

export default {
  fetch(request, env) {
    return handle(request, env, async () => {
      const key = request.headers.get("cf-connecting-ip") ?? "unknown";
      return (await env.RATE_LIMITER.limit({ key })).success;
    });
  },
};
