// Runtime host overrides for paid XHTTP nodes.
//
// H1 panels occasionally return internal or Russia-throttled domains in the
// VLESS authority (while Reality SNI must keep the panel's configured SNI).
// Reading overrides from `app_config` ('node_hosts' row) lets us switch the
// connection host without redeploying Edge Functions, with safe defaults.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.39.8";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") || "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";

const DEFAULT_NL_XHTTP_HOST = "";
const DEFAULT_TR_XHTTP_HOST = "";
const DEFAULT_DE_XHTTP_HOST = "";

export type NodeHostsConfig = {
  nlXhttpHost: string;
  trXhttpHost: string;
  deXhttpHost: string;
};

let cachedHosts: NodeHostsConfig | null = null;
let cacheExpiry = 0;

export async function resolveNodeHosts(): Promise<NodeHostsConfig> {
  const now = Date.now();
  if (cachedHosts && now < cacheExpiry) {
    return cachedHosts;
  }

  let nlXhttpHost = DEFAULT_NL_XHTTP_HOST;
  let trXhttpHost = DEFAULT_TR_XHTTP_HOST;
  let deXhttpHost = DEFAULT_DE_XHTTP_HOST;

  if (SUPABASE_URL && SUPABASE_SERVICE_ROLE_KEY) {
    try {
      const client = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
        auth: { persistSession: false, autoRefreshToken: false },
      });
      const { data } = await client
        .from("app_config")
        .select("payload")
        .eq("id", "node_hosts")
        .maybeSingle();

      if (data?.payload && typeof data.payload === "object") {
        const payload = data.payload as Record<string, unknown>;
        if (typeof payload.nl_xhttp_host === "string" && payload.nl_xhttp_host.trim()) {
          nlXhttpHost = payload.nl_xhttp_host.trim();
        }
        if (typeof payload.tr_xhttp_host === "string" && payload.tr_xhttp_host.trim()) {
          trXhttpHost = payload.tr_xhttp_host.trim();
        }
        if (typeof payload.de_xhttp_host === "string" && payload.de_xhttp_host.trim()) {
          deXhttpHost = payload.de_xhttp_host.trim();
        }
      }
    } catch (e) {
      console.warn("node-hosts: failed to read app_config.node_hosts", e);
    }
  }

  cachedHosts = { nlXhttpHost, trXhttpHost, deXhttpHost };
  cacheExpiry = now + 60_000;
  return cachedHosts;
}

/**
 * Replaces the server host in a `vless://` URI while preserving UUID, port,
 * query parameters (including Reality `sni`, `pbk`, `sid`), and fragment.
 */
export function overrideVlessXhttpHost(rawLink: string, newHost: string): string {
  const host = newHost.trim();
  if (!host || !rawLink.startsWith("vless://")) return rawLink;
  const lower = rawLink.toLowerCase();
  if (!lower.includes("type=xhttp") && !lower.includes("network=xhttp") && !lower.includes("xhttp")) {
    return rawLink;
  }

  const hashIdx = rawLink.indexOf("#");
  const base = hashIdx >= 0 ? rawLink.slice(0, hashIdx) : rawLink;
  const frag = hashIdx >= 0 ? rawLink.slice(hashIdx) : "";
  const queryIdx = base.indexOf("?");
  const authority = queryIdx >= 0 ? base.slice(0, queryIdx) : base;
  const query = queryIdx >= 0 ? base.slice(queryIdx) : "";
  const atIdx = authority.indexOf("@");
  if (atIdx < 0) return rawLink;

  const prefix = authority.slice(0, atIdx + 1);
  const hostPort = authority.slice(atIdx + 1);
  let portPart = "";
  if (hostPort.startsWith("[")) {
    const closeBracket = hostPort.indexOf("]");
    if (closeBracket >= 0) {
      portPart = hostPort.slice(closeBracket + 1);
    }
  } else {
    const colonIdx = hostPort.lastIndexOf(":");
    if (colonIdx >= 0) {
      portPart = hostPort.slice(colonIdx);
    }
  }

  return `${prefix}${host}${portPart}${query}${frag}`;
}
