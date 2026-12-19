import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.39.8";
import { allowRequest, clientIp } from "../_shared/security.ts";

// Public proxy/aggregator for free-tier VLESS nodes.
//
// Reads the upstream provider URL from Deno env (`FREE_API_URL`) so no
// third-party hostname is committed to git. Reads optional `app_config` row
// (`free_config`) to control attempt count, region priority (so NL can always
// be prioritized over US), and optional extra server-managed free nodes without
// rebuilding the Android APK.
//
// Deploy with --no-verify-jwt.

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const FREE_API_URL = (Deno.env.get("FREE_API_URL") ?? "").trim();

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Content-Type": "application/json",
};

const UUID_PATTERN =
  /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;

type FreeConfig = {
  maxAttempts: number;
  regionPriority: string[];
  targetRegions: string[];
  maxServers: number;
  extraServers: Array<Record<string, unknown> | string>;
};

const DEFAULT_FREE_CONFIG: FreeConfig = {
  maxAttempts: 4,
  regionPriority: ["nl", "de", "fi", "fr", "pl", "gb", "tr", "us"],
  targetRegions: ["nl", "us"],
  maxServers: 6,
  extraServers: [],
};

const REGION_LABELS: Record<string, string> = {
  nl: "🇳🇱 Нидерланды",
  de: "🇩🇪 Германия",
  fi: "🇫🇮 Финляндия",
  fr: "🇫🇷 Франция",
  pl: "🇵🇱 Польша",
  gb: "🇬🇧 Великобритания",
  ch: "🇨🇭 Швейцария",
  se: "🇸🇪 Швеция",
  tr: "🇹🇷 Турция",
  us: "🇺🇸 США",
};

let cachedConfig: FreeConfig | null = null;
let cacheExpiry = 0;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: CORS });
}

async function loadFreeConfig(): Promise<FreeConfig> {
  const now = Date.now();
  if (cachedConfig && now < cacheExpiry) return cachedConfig;

  let cfg: FreeConfig = { ...DEFAULT_FREE_CONFIG };
  if (SUPABASE_URL && SUPABASE_SERVICE_ROLE_KEY) {
    try {
      const client = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
        auth: { persistSession: false, autoRefreshToken: false },
      });
      const { data } = await client
        .from("app_config")
        .select("payload")
        .eq("id", "free_config")
        .maybeSingle();

      if (data?.payload && typeof data.payload === "object") {
        const p = data.payload as Record<string, unknown>;
        const attempts = Number(p.max_attempts);
        if (Number.isInteger(attempts) && attempts >= 1 && attempts <= 8) {
          cfg.maxAttempts = attempts;
        }
        const maxServers = Number(p.max_servers);
        if (Number.isInteger(maxServers) && maxServers >= 1 && maxServers <= 12) {
          cfg.maxServers = maxServers;
        }
        if (Array.isArray(p.region_priority)) {
          const clean = p.region_priority
            .map((v) => String(v).trim().toLowerCase())
            .filter((v) => v.length > 0 && v.length <= 8);
          if (clean.length > 0) cfg.regionPriority = clean;
        }
        if (Array.isArray(p.target_regions)) {
          const clean = p.target_regions
            .map((v) => String(v).trim().toLowerCase())
            .filter((v) => v.length > 0 && v.length <= 8);
          if (clean.length > 0) cfg.targetRegions = clean;
        }
        if (Array.isArray(p.extra_servers)) {
          cfg.extraServers = p.extra_servers as Array<Record<string, unknown> | string>;
        }
      }
    } catch (e) {
      console.warn("free-servers: failed to read app_config.free_config", e);
    }
  }

  cachedConfig = cfg;
  cacheExpiry = now + 60_000;
  return cfg;
}

function detectRegion(tag: string, address: string): string {
  const hay = `${tag} ${address}`.toLowerCase();
  if (/(?:^|[-_.\s])nl(?:[-_.\s\d]|$)|nether|amster|нидерланд/.test(hay)) return "nl";
  if (/(?:^|[-_.\s])de(?:[-_.\s\d]|$)|german|frankfurt|германи/.test(hay)) return "de";
  if (/(?:^|[-_.\s])fi(?:[-_.\s\d]|$)|finland|helsinki|финлянд/.test(hay)) return "fi";
  if (/(?:^|[-_.\s])fr(?:[-_.\s\d]|$)|france|paris|франци/.test(hay)) return "fr";
  if (/(?:^|[-_.\s])pl(?:[-_.\s\d]|$)|poland|warsaw|польш/.test(hay)) return "pl";
  if (/(?:^|[-_.\s])(gb|uk)(?:[-_.\s\d]|$)|london|britain|великобрит/.test(hay)) return "gb";
  if (/(?:^|[-_.\s])ch(?:[-_.\s\d]|$)|swiss|zurich|швейцар/.test(hay)) return "ch";
  if (/(?:^|[-_.\s])se(?:[-_.\s\d]|$)|sweden|stockholm|швеци/.test(hay)) return "se";
  if (/(?:^|[-_.\s])tr(?:[-_.\s\d]|$)|turkey|istanbul|турци/.test(hay)) return "tr";
  if (/(?:^|[-_.\s])us(?:[-_.\s\d]|$)|america|usa|сша/.test(hay)) return "us";
  // Generic provider nodes without a country infix (e.g. "*-x2.*") default to US.
  if (/-x\d+\./.test(address.toLowerCase())) return "us";
  return "other";
}

function labelForRegion(region: string, fallbackTag: string): string {
  if (REGION_LABELS[region]) return REGION_LABELS[region];
  const cleaned = fallbackTag.replace(/^\[|\]$/g, "").trim();
  return cleaned || "🌍 Сервер";
}

function extractUuid(raw: unknown): string {
  if (typeof raw !== "string") return "";
  return raw.match(/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}/)?.[0] ?? "";
}

function parseVlessUriToOutbound(uri: string): Record<string, unknown> | null {
  try {
    const trimmed = uri.trim();
    if (!trimmed.startsWith("vless://")) return null;
    const hashIdx = trimmed.indexOf("#");
    const base = hashIdx >= 0 ? trimmed.slice(0, hashIdx) : trimmed;
    const rawTag = hashIdx >= 0 ? decodeURIComponent(trimmed.slice(hashIdx + 1)) : "";
    const u = new URL(base);
    const uuid = decodeURIComponent(u.username || "");
    const address = u.hostname;
    const port = Number(u.port || 443);
    if (!address || !uuid || !Number.isFinite(port)) return null;

    const params = u.searchParams;
    const rawNet = (params.get("type") || "tcp").toLowerCase();
    const network = rawNet === "splithttp" ? "xhttp" : rawNet;
    const security = (params.get("security") || "none").toLowerCase();

    const streamSettings: Record<string, unknown> = { network, security };
    if (security === "reality") {
      streamSettings.realitySettings = {
        publicKey: params.get("pbk") || "",
        fingerprint: params.get("fp") || "chrome",
        serverName: params.get("sni") || params.get("host") || "",
        shortId: params.get("sid") || "",
        spiderX: params.get("spx") || "/",
      };
    }
    if (network === "xhttp") {
      streamSettings.xhttpSettings = {
        path: params.get("path") || "/",
        host: params.get("host") || "",
        mode: params.get("mode") || "auto",
      };
    }

    const user: Record<string, unknown> = { id: uuid, encryption: "none" };
    const flow = params.get("flow");
    if (flow) user.flow = flow;

    const region = detectRegion(rawTag, address);
    return {
      tag: rawTag || labelForRegion(region, address),
      region,
      protocol: "vless",
      settings: { vnext: [{ address, port, users: [user] }] },
      streamSettings,
    };
  } catch {
    return null;
  }
}

async function fetchUpstreamOutbounds(
  deviceId: string,
): Promise<{ sharedUuid: string; outbounds: Record<string, unknown>[] }> {
  const response = await fetch(FREE_API_URL, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "User-Agent":
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36",
    },
    body: JSON.stringify({ deviceId }),
    signal: AbortSignal.timeout(4500),
  });
  if (!response.ok) return { sharedUuid: "", outbounds: [] };
  const root = await response.json().catch(() => null) as Record<string, unknown> | null;
  if (!root || typeof root !== "object") return { sharedUuid: "", outbounds: [] };

  const sharedUuid = extractUuid(root.v2rayKey);
  const cfg = (root.config && typeof root.config === "object"
    ? root.config
    : root) as Record<string, unknown>;
  const rawOutbounds = Array.isArray(cfg.outbounds) ? cfg.outbounds : [];
  const outbounds = rawOutbounds.filter((o): o is Record<string, unknown> =>
    Boolean(o && typeof o === "object" && (o as Record<string, unknown>).protocol === "vless")
  );
  return { sharedUuid, outbounds };
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
  if (req.method !== "GET" && req.method !== "POST") {
    return json({ error: "Method not allowed" }, 405);
  }
  if (!allowRequest(`free-servers:ip:${clientIp(req)}`, 40, 60_000)) {
    return json({ error: "Too many requests" }, 429);
  }

  try {
    const url = new URL(req.url);
    let deviceId = (url.searchParams.get("device_id") || "").trim();
    if (!deviceId && req.method === "POST") {
      const body = await req.json().catch(() => null) as Record<string, unknown> | null;
      if (body && typeof body.deviceId === "string") deviceId = body.deviceId.trim();
    }
    if (!UUID_PATTERN.test(deviceId)) {
      deviceId = crypto.randomUUID();
    }

    const cfg = await loadFreeConfig();
    const byEndpoint = new Map<string, Record<string, unknown>>();
    const foundRegions = new Set<string>();
    let firstSharedUuid = "";

    // 1. Optional server-managed extra free nodes (always first).
    for (const entry of cfg.extraServers) {
      let outbound: Record<string, unknown> | null = null;
      if (typeof entry === "string") {
        outbound = parseVlessUriToOutbound(entry);
      } else if (entry && typeof entry === "object" && entry.protocol === "vless") {
        outbound = entry;
      }
      if (!outbound) continue;
      const vnext = (((outbound.settings as Record<string, unknown> | undefined)
        ?.vnext as Array<Record<string, unknown>> | undefined) ?? [])[0];
      const address = String(vnext?.address || "");
      const port = Number(vnext?.port || 443);
      if (!address) continue;
      const key = `${address}:${port}`;
      if (byEndpoint.has(key)) continue;
      const region = typeof outbound.region === "string"
        ? outbound.region.toLowerCase()
        : detectRegion(String(outbound.tag || ""), address);
      outbound = { ...outbound, region, tag: String(outbound.tag || labelForRegion(region, "")) };
      byEndpoint.set(key, outbound);
      foundRegions.add(region);
    }

    // 2. Upstream free pool: retry with fresh UUIDs until target regions (e.g. NL + US) are found.
    if (FREE_API_URL) {
      for (let i = 0; i < cfg.maxAttempts; i++) {
        const attemptDeviceId = i === 0 ? deviceId : crypto.randomUUID();
        const { sharedUuid, outbounds } = await fetchUpstreamOutbounds(attemptDeviceId).catch(() => ({
          sharedUuid: "",
          outbounds: [] as Record<string, unknown>[],
        }));
        if (!firstSharedUuid && sharedUuid) firstSharedUuid = sharedUuid;

        for (const raw of outbounds) {
          const settings = raw.settings as Record<string, unknown> | undefined;
          const vnextList = Array.isArray(settings?.vnext) ? settings!.vnext : [];
          const vnext = vnextList[0] as Record<string, unknown> | undefined;
          const address = String(vnext?.address || "");
          const port = Number(vnext?.port || 443);
          if (!address) continue;
          const key = `${address}:${port}`;
          if (byEndpoint.has(key)) continue;

          // Ensure each outbound carries its own UUID so nodes from different
          // upstream registrations work independently in the same response.
          const users = Array.isArray(vnext?.users) ? vnext!.users : [];
          const existingUser = (users[0] && typeof users[0] === "object")
            ? (users[0] as Record<string, unknown>)
            : null;
          const nodeUuid = String(existingUser?.id || sharedUuid || "").trim();
          if (!nodeUuid) continue;

          const rawTag = String(raw.tag || "");
          const region = detectRegion(rawTag, address);
          const normalizedUser = existingUser
            ? { ...existingUser, id: nodeUuid }
            : { id: nodeUuid, encryption: "none" };
          const normalizedVnext = { ...vnext, users: [normalizedUser] };
          const normalized: Record<string, unknown> = {
            ...raw,
            tag: labelForRegion(region, rawTag),
            region,
            settings: { ...settings, vnext: [normalizedVnext] },
          };
          byEndpoint.set(key, normalized);
          foundRegions.add(region);
        }

        const hasAllTargets = cfg.targetRegions.every((r) => foundRegions.has(r));
        if (hasAllTargets && byEndpoint.size >= 2) break;
      }
    }

    const priorityIndex = (region: string): number => {
      const idx = cfg.regionPriority.indexOf(region);
      return idx >= 0 ? idx : cfg.regionPriority.length + 10;
    };

    const sorted = Array.from(byEndpoint.values())
      .sort((a, b) => priorityIndex(String(a.region || "")) - priorityIndex(String(b.region || "")))
      .slice(0, cfg.maxServers);

    return json({
      v2rayKey: firstSharedUuid,
      config: { outbounds: sorted },
      regions: Array.from(foundRegions),
    });
  } catch (error) {
    console.error("free-servers failed:", error instanceof Error ? error.message : error);
    return json({ error: "Unable to load free servers right now" }, 502);
  }
});
