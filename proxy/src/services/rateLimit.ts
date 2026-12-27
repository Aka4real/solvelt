import type { Env } from "../types.js";

export interface RateLimitResult {
  allowed: boolean;
  remaining: number;
  retryAfterSec: number;
}

export function extractClientIp(request: Request): string | null {
  const cfIp = request.headers.get("cf-connecting-ip")?.trim();
  if (cfIp) return cfIp;
  const xff = request.headers.get("x-forwarded-for")?.split(",")[0]?.trim();
  if (xff) return xff;
  return null;
}

/**
 * KV-backed fixed-window rate limiter.
 * Fails open when KV is unavailable or errors so transient KV issues never block legitimate traffic.
 */
export async function checkRateLimit(
  env: Env,
  bucket: string,
  key: string,
  limit: number,
  windowSec: number,
): Promise<RateLimitResult> {
  if (!env.SOLVELT_KV || !key || limit <= 0 || windowSec <= 0) {
    return { allowed: true, remaining: limit, retryAfterSec: 0 };
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const windowId = Math.floor(nowSec / windowSec);
  const retryAfterSec = Math.max(1, (windowId + 1) * windowSec - nowSec);
  const kvKey = `rl:${bucket}:${key}:${windowId}`;

  try {
    const raw = await env.SOLVELT_KV.get(kvKey);
    const current = raw && /^\d+$/.test(raw) ? Number(raw) : 0;
    if (current >= limit) {
      return { allowed: false, remaining: 0, retryAfterSec };
    }
    const next = current + 1;
    // Cloudflare KV enforces a minimum expirationTtl of 60 seconds.
    await env.SOLVELT_KV.put(kvKey, String(next), {
      expirationTtl: Math.max(60, windowSec + 10),
    });
    return {
      allowed: true,
      remaining: Math.max(0, limit - next),
      retryAfterSec: 0,
    };
  } catch {
    return { allowed: true, remaining: limit, retryAfterSec: 0 };
  }
}
