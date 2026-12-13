import { Hono } from "hono";
import { normalizeSha256Fingerprint } from "../constants.js";
import type { Env } from "../types.js";

/**
 * Generates a valid, deterministic 32x32 RGBA PNG icon (SolVelt violet -> teal badge)
 * using uncompressed DEFLATE stored blocks so zero native/image dependencies are required.
 */
function buildSolVeltIconPng(): Uint8Array {
  const width = 32;
  const height = 32;

  // Build raw scanlines: 1 filter byte (0 = None) + width * 4 RGBA bytes per row.
  const rowStride = 1 + width * 4;
  const raw = new Uint8Array(rowStride * height);
  for (let y = 0; y < height; y++) {
    const rowStart = y * rowStride;
    raw[rowStart] = 0;
    for (let x = 0; x < width; x++) {
      const dx = x - 15.5;
      const dy = y - 15.5;
      const dist = Math.sqrt(dx * dx + dy * dy);
      const t = (x + y) / (width + height - 2);
      // Brand violet (#5B3FD9) -> teal (#006B5E) with subtle ring highlight.
      const isRing = dist >= 7.2 && dist <= 9.6;
      const r = isRing ? 255 : Math.round(0x5b * (1 - t) + 0x00 * t);
      const g = isRing ? 255 : Math.round(0x3f * (1 - t) + 0x6b * t);
      const b = isRing ? 255 : Math.round(0xd9 * (1 - t) + 0x5e * t);
      const a = dist <= 15.2 ? 255 : 0;
      const p = rowStart + 1 + x * 4;
      raw[p] = r;
      raw[p + 1] = g;
      raw[p + 2] = b;
      raw[p + 3] = a;
    }
  }

  // Wrap raw scanlines in zlib stored DEFLATE stream (valid for payloads <= 65535 bytes).
  const len = raw.length;
  const nlen = ~len & 0xffff;
  const zlib = new Uint8Array(2 + 5 + len + 4);
  zlib[0] = 0x78; // CMF
  zlib[1] = 0x01; // FLG (no dict, fastest)
  zlib[2] = 0x01; // BFINAL=1, BTYPE=00 (stored)
  zlib[3] = len & 0xff;
  zlib[4] = (len >>> 8) & 0xff;
  zlib[5] = nlen & 0xff;
  zlib[6] = (nlen >>> 8) & 0xff;
  zlib.set(raw, 7);

  // Adler-32 checksum of raw data.
  let s1 = 1;
  let s2 = 0;
  for (let i = 0; i < len; i++) {
    s1 = (s1 + raw[i]) % 65521;
    s2 = (s2 + s1) % 65521;
  }
  const adlerOffset = 7 + len;
  zlib[adlerOffset] = (s2 >>> 8) & 0xff;
  zlib[adlerOffset + 1] = s2 & 0xff;
  zlib[adlerOffset + 2] = (s1 >>> 8) & 0xff;
  zlib[adlerOffset + 3] = s1 & 0xff;

  const ihdr = new Uint8Array(13);
  const ihdrView = new DataView(ihdr.buffer);
  ihdrView.setUint32(0, width);
  ihdrView.setUint32(4, height);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // color type RGBA
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;

  const sig = new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10]);
  const c1 = pngChunk("IHDR", ihdr);
  const c2 = pngChunk("IDAT", zlib);
  const c3 = pngChunk("IEND", new Uint8Array(0));

  const out = new Uint8Array(sig.length + c1.length + c2.length + c3.length);
  let pos = 0;
  for (const part of [sig, c1, c2, c3]) {
    out.set(part, pos);
    pos += part.length;
  }
  return out;
}

function pngChunk(type: string, data: Uint8Array): Uint8Array {
  const chunk = new Uint8Array(12 + data.length);
  const view = new DataView(chunk.buffer);
  view.setUint32(0, data.length);
  for (let i = 0; i < 4; i++) {
    chunk[4 + i] = type.charCodeAt(i);
  }
  chunk.set(data, 8);
  view.setUint32(8 + data.length, crc32(chunk.subarray(4, 8 + data.length)));
  return chunk;
}

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) {
      c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    }
    table[n] = c >>> 0;
  }
  return table;
})();

function crc32(bytes: Uint8Array): number {
  let c = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) {
    c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

const SOLVELT_ICON_PNG = buildSolVeltIconPng();

export const wellKnownRoutes = new Hono<{ Bindings: Env }>();

wellKnownRoutes.get("/.well-known/assetlinks.json", (c) => {
  const packageName = c.env.ANDROID_PACKAGE_NAME?.trim() || "com.solvelt.app";
  const fingerprints = Array.from(
    new Set(
      [
        normalizeSha256Fingerprint(c.env.ANDROID_DEBUG_SHA256),
        normalizeSha256Fingerprint(c.env.ANDROID_RELEASE_SHA256),
      ].filter((fp): fp is string => fp !== null),
    ),
  );

  const statement = [
    {
      relation: ["delegate_permission/common.handle_all_urls"],
      target: {
        namespace: "android_app",
        package_name: packageName,
        sha256_cert_fingerprints: fingerprints,
      },
    },
  ];

  return c.json(statement, 200, {
    "Cache-Control": "public, max-age=300",
  });
});

wellKnownRoutes.get("/icon.png", () => {
  return new Response(SOLVELT_ICON_PNG.buffer as ArrayBuffer, {
    status: 200,
    headers: {
      "Content-Type": "image/png",
      "Cache-Control": "public, max-age=86400",
    },
  });
});
