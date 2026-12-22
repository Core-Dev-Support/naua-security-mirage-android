import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.39.8";
import { finlandEnsureNode } from "../_shared/finland-panel.ts";
import { allowRequest, clientIp, timingSafeEqual, verifyTelegramToken } from "../_shared/security.ts";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") || "";
const SUPABASE_ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY") || "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
};

type SubscriptionRow = {
  user_id: string;
  email: string | null;
  is_active: boolean;
  plan: string;
  paid_until: string | null;
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json" },
  });
}

function detectProtocolTag(link: string): string {
  if (link.startsWith("hysteria2://") || link.startsWith("hy2://")) {
    return "Hysteria 2";
  }
  if (link.startsWith("vless://")) {
    const lower = link.toLowerCase();
    if (lower.includes("type=xhttp") || lower.includes("network=xhttp") || lower.includes("xhttp")) {
      return "XHTTP";
    }
    return "VLESS";
  }
  return "";
}

function isAllowedProtocol(link: string): boolean {
  if (link.startsWith("hysteria2://") || link.startsWith("hy2://")) return true;
  if (link.startsWith("vless://")) {
    const lower = link.toLowerCase();
    return lower.includes("type=xhttp") || lower.includes("network=xhttp") || lower.includes("xhttp");
  }
  return false;
}

function nameFiLink(rawLink: string): string {
  const proto = detectProtocolTag(rawLink);
  const label = proto ? `🇫🇮 Финляндия (${proto})` : "🇫🇮 Финляндия (XHTTP)";
  return `${rawLink.split("#")[0]}#${encodeURIComponent(label)}`;
}

serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "GET") return json({ error: "Method not allowed" }, 405);

  const ip = clientIp(req);
  if (!allowRequest(`finland-config:ip:${ip}`, 30, 60_000)) {
    return json({ error: "Too many requests" }, 429);
  }

  try {
    if (!SUPABASE_URL || !SUPABASE_ANON_KEY || !SUPABASE_SERVICE_ROLE_KEY) {
      throw new Error("Supabase service configuration is incomplete");
    }

    const url = new URL(req.url);
    const requestedProto = (url.searchParams.get("proto") || "").toLowerCase();

    const authHeader = req.headers.get("Authorization") || "";
    const token = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    if (!token) return json({ error: "Missing bearer token" }, 401);

    let userId: string;
    let email: string;

    const tgSession = await verifyTelegramToken(token, SUPABASE_SERVICE_ROLE_KEY);
    if (tgSession) {
      userId = `tg_${tgSession.tgId}`;
      email = `Telegram: ${tgSession.tgId}`;
    } else if (
      timingSafeEqual(token, SUPABASE_SERVICE_ROLE_KEY) &&
      (url.searchParams.get("user_id") || url.searchParams.get("email"))
    ) {
      userId = url.searchParams.get("user_id") || "";
      email = url.searchParams.get("email") || "";
    } else {
      const userClient = createClient(SUPABASE_URL, SUPABASE_ANON_KEY, {
        auth: { persistSession: false, autoRefreshToken: false },
      });
      const { data: userData, error: userError } = await userClient.auth.getUser(token);
      if (userError || !userData?.user?.email) {
        return json({ error: "Invalid session" }, 401);
      }
      userId = userData.user.id;
      email = userData.user.email as string;
    }

    const service = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const { data: rows, error: subError } = await service
      .from("subscriptions")
      .select("user_id,email,is_active,plan,paid_until")
      .eq("user_id", userId)
      .limit(1);
    if (subError) throw new Error(`Subscription lookup failed: ${subError.message}`);

    const row = (rows && rows[0]) as SubscriptionRow | undefined;
    if (!row || !row.is_active) {
      return json({ error: "No active subscription" }, 403);
    }

    const paidUntil = row.paid_until ? new Date(row.paid_until) : null;
    if (!paidUntil || !Number.isFinite(paidUntil.getTime())) {
      return json({ error: "Subscription has no expiry" }, 403);
    }
    if (paidUntil.getTime() <= Date.now()) {
      return json({ error: "Subscription expired" }, 403);
    }

    const node = await finlandEnsureNode(email, row.paid_until);
    const rawLinks = node.links && node.links.length > 0 ? node.links : [node.link];
    const allowedLinks = rawLinks.filter(isAllowedProtocol);
    const namedLinks = (allowedLinks.length > 0 ? allowedLinks : rawLinks).map(nameFiLink);

    let chosenKey = namedLinks[0] || nameFiLink(node.link);
    if (requestedProto === "hysteria2" || requestedProto === "hy2") {
      const hy = namedLinks.find((l) => l.startsWith("hysteria2://") || l.startsWith("hy2://"));
      if (hy) chosenKey = hy;
    } else if (requestedProto === "xhttp") {
      const xh = namedLinks.find((l) => l.toLowerCase().includes("type=xhttp"));
      if (xh) chosenKey = xh;
    }

    return json({
      vlessKey: chosenKey,
      links: namedLinks,
      clientUuid: node.uuid,
      flow: "",
      trafficSeen: node.trafficSeen,
      paidUntil: row.paid_until,
      plan: row.plan,
    });
  } catch (error) {
    console.error(
      "finland-config failed:",
      error instanceof Error ? error.message : error,
    );
    return json({ error: "Unable to resolve the Finland node right now" }, 502);
  }
});
