// H1 panel client for the paid Germany node.
//
// Credentials are read from env (GERMANY_PANEL_URL, GERMANY_PANEL_TOKEN) and
// can be overridden at runtime via the app_config table ('germany_panel' row)
// so changing servers doesn't require redeploying Edge Functions.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.39.8";
import {
  extractLinkHost,
  overrideHysteria2Host,
  overrideVlessXhttpHost,
  resolveNodeHosts,
} from "./node-hosts.ts";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") || "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";

let cachedPanelUrl = "";
let cachedPanelToken = "";
let cacheExpiry = 0;

async function resolvePanelCredentials(): Promise<{ url: string; token: string }> {
  const now = Date.now();
  if (cachedPanelUrl && cachedPanelToken && now < cacheExpiry) {
    return { url: cachedPanelUrl, token: cachedPanelToken };
  }

  let url = (Deno.env.get("GERMANY_PANEL_URL") || "").replace(/\/+$/, "");
  let token = Deno.env.get("GERMANY_PANEL_TOKEN") || "";

  if (SUPABASE_URL && SUPABASE_SERVICE_ROLE_KEY) {
    try {
      const client = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
        auth: { persistSession: false, autoRefreshToken: false },
      });
      const { data } = await client
        .from("app_config")
        .select("payload")
        .eq("id", "germany_panel")
        .maybeSingle();

      if (data?.payload && typeof data.payload === "object") {
        const payload = data.payload as Record<string, unknown>;
        if (typeof payload.url === "string" && payload.url.trim()) {
          url = payload.url.trim().replace(/\/+$/, "");
        }
        if (typeof payload.token === "string" && payload.token.trim()) {
          token = payload.token.trim();
        }
      }
    } catch (e) {
      console.warn("germany-panel: failed to check app_config for panel credentials", e);
    }
  }

  if (url && token) {
    cachedPanelUrl = url;
    cachedPanelToken = token;
    cacheExpiry = now + 60_000;
  }

  return { url, token };
}

const CLIENT_DEVICES = 0;
const CLIENT_TRAFFIC_GB = 0;
const API_TIMEOUT_MS = 8_000;
const TOTAL_PANEL_BUDGET_MS = 14_000;
const UUID_PATTERN =
  /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;

type H1Client = {
  name: string;
  uuid: string;
  status?: string;
  banned?: boolean;
  expires_at?: number;
  left_days?: number;
  traffic_used_bytes?: number;
};

type H1InboundLink = {
  id?: string;
  tag?: string;
  link?: string;
};

class PanelBudget {
  private readonly deadline: number;
  constructor(totalMs: number) {
    this.deadline = Date.now() + totalMs;
  }
  remaining(): number {
    return this.deadline - Date.now();
  }
  expired(): boolean {
    return this.remaining() <= 300;
  }
}

async function panelCall(
  method: string,
  path: string,
  body: unknown,
  budget: PanelBudget,
): Promise<{ status: number; parsed: Record<string, unknown> }> {
  const { url, token } = await resolvePanelCredentials();
  if (!url) throw new Error("Germany panel address is not configured");
  if (!token) throw new Error("Germany panel token is not configured");
  if (budget.expired()) throw new Error("Germany panel did not respond in time");

  const headers: Record<string, string> = {
    Accept: "application/json",
    Authorization: `Bearer ${token}`,
  };
  if (body !== undefined) headers["Content-Type"] = "application/json";

  const response = await fetch(`${url}/api${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(Math.min(API_TIMEOUT_MS, budget.remaining())),
  });
  const text = await response.text();
  let parsed: Record<string, unknown> = {};
  try {
    parsed = text ? JSON.parse(text) : {};
  } catch {
    throw new Error(`Germany panel returned a non-JSON reply to ${method} ${path}`);
  }
  return { status: response.status, parsed };
}

function asClient(value: unknown): H1Client | null {
  return value && typeof value === "object" ? (value as H1Client) : null;
}

async function listClients(budget: PanelBudget): Promise<H1Client[]> {
  const { status, parsed } = await panelCall("GET", "/clients", undefined, budget);
  if (status !== 200 || parsed.ok === false) {
    throw new Error(`Germany panel client list failed with HTTP ${status}`);
  }
  const clients = parsed.clients;
  return Array.isArray(clients) ? (clients as H1Client[]) : [];
}

async function fetchClient(name: string, budget: PanelBudget): Promise<H1Client | null> {
  const { status, parsed } = await panelCall(
    "GET",
    `/info?name=${encodeURIComponent(name)}`,
    undefined,
    budget,
  );
  if (status !== 200 || parsed.ok === false) return null;
  return asClient(parsed.client);
}

async function createPanelClient(
  name: string,
  days: number,
  budget: PanelBudget,
): Promise<{ client: H1Client | null; nameTaken: boolean }> {
  const { status, parsed } = await panelCall(
    "POST",
    "/create",
    {
      name,
      days,
      devices: CLIENT_DEVICES,
      traffic_gb: CLIENT_TRAFFIC_GB,
    },
    budget,
  );
  if (status === 409) return { client: null, nameTaken: true };
  if (status !== 200 && status !== 201) {
    throw new Error(
      `Germany panel refused to create a client with HTTP ${status}: ${String(parsed.error ?? "unknown")}`,
    );
  }
  return { client: asClient(parsed.client), nameTaken: false };
}

async function extendPanelClient(
  name: string,
  days: number,
  budget: PanelBudget,
): Promise<H1Client> {
  const { status, parsed } = await panelCall("PATCH", "/edit", { name, days }, budget);
  if (status !== 200) {
    throw new Error(
      `Germany panel refused to extend a client with HTTP ${status}: ${String(parsed.error ?? "unknown")}`,
    );
  }
  const client = asClient(parsed.client);
  if (!client) throw new Error("Germany panel did not return the extended client");
  return client;
}

function needsExtension(client: H1Client, days: number, paidUntilMs: number): boolean {
  if (client.banned === true) return false;
  const status = (client.status || "").toLowerCase();
  if (status !== "active") return true;

  const expiresAt = typeof client.expires_at === "number" ? client.expires_at * 1000 : 0;
  if (expiresAt > 0) {
    return expiresAt < paidUntilMs - 6 * 60 * 60 * 1000;
  }

  const left = typeof client.left_days === "number" ? client.left_days : Number(client.left_days);
  return !Number.isFinite(left) || left < days;
}

async function ensureClientCoversSubscription(
  client: H1Client,
  days: number,
  paidUntilMs: number,
  budget: PanelBudget,
): Promise<H1Client> {
  if (!client.name) throw new Error("Germany panel returned a client without a name");
  if (!needsExtension(client, days, paidUntilMs)) return client;
  const expiresAt = typeof client.expires_at === "number" ? client.expires_at * 1000 : 0;
  const status = (client.status || "").toLowerCase();
  const deltaDays =
    status === "active" && expiresAt > Date.now()
      ? Math.max(1, Math.ceil((paidUntilMs - expiresAt) / 86_400_000))
      : days;
  try {
    return await extendPanelClient(client.name, deltaDays, budget);
  } catch (error) {
    console.warn(
      "germany-panel: could not extend the client:",
      error instanceof Error ? error.message : error,
    );
    return client;
  }
}

function clientNameCandidates(baseName: string): string[] {
  return [
    baseName,
    `${baseName}_v2`,
    `${baseName}_v3`,
    `${baseName}_v4`,
    `${baseName}_v5`,
    `${baseName}_v6`,
  ];
}

function fingerprint(text: string): string {
  let hash = 0x811c9dc5;
  for (let i = 0; i < text.length; i++) {
    hash ^= text.charCodeAt(i);
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  return hash.toString(16).padStart(8, "0");
}

function clientNameFor(email: string): string {
  const lowered = email.trim().toLowerCase();
  const safe = lowered.replace(/[^a-z0-9._-]+/g, "_").slice(0, 46);
  return `mrge_${safe}_${fingerprint(lowered)}`;
}

function daysUntil(paidUntil: string | null): number {
  if (!paidUntil) return 0;
  const target = new Date(paidUntil).getTime();
  if (!Number.isFinite(target)) return 0;
  const remaining = target - Date.now();
  if (remaining <= 0) return 0;
  return Math.max(1, Math.ceil(remaining / 86_400_000));
}

function pickLink(client: Record<string, unknown>): string {
  const direct = typeof client.link === "string" ? client.link : "";
  if (direct.startsWith("vless://")) return direct;

  const links = client.links;
  if (links && typeof links === "object" && !Array.isArray(links)) {
    for (const value of Object.values(links as Record<string, unknown>)) {
      if (typeof value === "string" && value.startsWith("vless://")) return value;
    }
  }

  const inbounds = client.inbound_links;
  if (Array.isArray(inbounds)) {
    for (const entry of inbounds) {
      const link = (entry as H1InboundLink)?.link;
      if (typeof link === "string" && link.startsWith("vless://")) return link;
    }
  }
  return "";
}

function collectLinks(client: Record<string, unknown>): string[] {
  const result: string[] = [];
  const inbounds = client.inbound_links;
  if (Array.isArray(inbounds)) {
    for (const entry of inbounds) {
      const link = (entry as H1InboundLink)?.link;
      if (
        typeof link === "string" &&
        (link.startsWith("vless://") || link.startsWith("hysteria2://") || link.startsWith("hy2://"))
      ) {
        result.push(link);
      }
    }
  }
  if (result.length === 0) {
    const single = pickLink(client);
    if (single) result.push(single);
  }
  return result;
}

export type GermanyNode = {
  link: string;
  links: string[];
  uuid: string;
  trafficSeen: boolean;
  paidUntil: string | null;
};

export async function germanyEnsureNode(
  email: string,
  paidUntil: string | null,
): Promise<GermanyNode> {
  const days = daysUntil(paidUntil);
  if (days <= 0) throw new Error("Subscription has no remaining paid period");
  const parsedPaidUntil = paidUntil ? new Date(paidUntil).getTime() : NaN;
  const paidUntilMs = Number.isFinite(parsedPaidUntil)
    ? parsedPaidUntil
    : Date.now() + days * 86_400_000;
  const budget = new PanelBudget(TOTAL_PANEL_BUDGET_MS);

  const clients = await listClients(budget);
  const byName = new Map<string, H1Client>();
  for (const client of clients) {
    if (client.name) byName.set(client.name.toLowerCase(), client);
  }

  const baseName = clientNameFor(email);
  for (const candidate of clientNameCandidates(baseName)) {
    const existing = byName.get(candidate.toLowerCase());
    let client = existing ?? null;

    if (!client) {
      const result = await createPanelClient(candidate, days, budget);
      if (result.client) {
        client = result.client;
      } else if (result.nameTaken) {
        continue;
      } else {
        throw new Error("The Germany panel client could not be created or found");
      }
    }

    const ensured = await ensureClientCoversSubscription(client, days, paidUntilMs, budget);
    const fresh = await fetchClient(ensured.name || candidate, budget) ??
      await fetchClient(candidate, budget);
    if (!fresh) continue;

    if (fresh.banned === true) {
      throw new Error("The Germany panel client for this account is banned");
    }
    const statusText = typeof fresh.status === "string" ? fresh.status : "";
    if (statusText && statusText !== "active") {
      throw new Error(`The Germany panel client for this account is ${statusText}`);
    }

    const freshRecord = fresh as unknown as Record<string, unknown>;
    const rawLink = pickLink(freshRecord);
    if (!rawLink) continue;
    const rawAllLinks = collectLinks(freshRecord);
    const uuid = rawLink.replace(/^vless:\/\//, "").split("@")[0].split("?")[0].trim();
    if (!UUID_PATTERN.test(uuid)) {
      throw new Error("The Germany panel link does not carry a usable client identifier");
    }

    const hosts = await resolveNodeHosts();
    const link = overrideVlessXhttpHost(rawLink, hosts.deXhttpHost);
    // H1 leaves public_host empty on custom Hysteria 2 inbounds and falls back to the
    // node's direct h1cloud domain, which times out from Russia. Reuse the working
    // XHTTP public host (or optional app_config.node_hosts.de_hy2_host override).
    const hy2TargetHost = hosts.deHy2Host || extractLinkHost(link);
    const allLinks = rawAllLinks.map((l) => {
      if (l.startsWith("hysteria2://") || l.startsWith("hy2://")) {
        return hy2TargetHost ? overrideHysteria2Host(l, hy2TargetHost) : l;
      }
      return overrideVlessXhttpHost(l, hosts.deXhttpHost);
    });
    return {
      link,
      links: allLinks,
      uuid,
      trafficSeen: Number(fresh.traffic_used_bytes || 0) > 0,
      paidUntil,
    };
  }

  throw new Error("The Germany panel client could not be created or found");
}
