import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { handleAdminApiRoute } from "@/lib/server-auth";

describe("server-side admin auth & isolation", () => {
  const savedEnv = { ...process.env };

  beforeEach(() => {
    process.env.ADMIN_PANEL_USERNAME = "ops-root";
    process.env.ADMIN_PANEL_PASSWORD = "Test-Strong-Password-2026!";
    process.env.ADMIN_SESSION_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
  });

  afterEach(() => {
    process.env = { ...savedEnv };
  });

  it("blocks unauthenticated access to /api/moviebox and /api/edge/health", async () => {
    const mbRes = await handleAdminApiRoute(new Request("https://panel.example.vercel.app/api/moviebox?action=trending"));
    expect(mbRes?.status).toBe(401);

    const edgeRes = await handleAdminApiRoute(
      new Request("https://panel.example.vercel.app/api/edge/health", {
        method: "POST",
        headers: { Host: "panel.example.vercel.app" },
        body: "{}",
      })
    );
    expect(edgeRes?.status).toBe(401);
  });

  it("rejects cross-origin POST mutations", async () => {
    const res = await handleAdminApiRoute(
      new Request("https://panel.example.vercel.app/api/auth/login", {
        method: "POST",
        headers: {
          Host: "panel.example.vercel.app",
          Origin: "https://evil.attacker.example",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ adminId: "ops-root", password: "Test-Strong-Password-2026!" }),
      })
    );
    expect(res?.status).toBe(403);
  });

  it("verifies password server-side, issues HttpOnly cookie, and blocks SSRF targets", async () => {
    const loginRes = await handleAdminApiRoute(
      new Request("https://panel.example.vercel.app/api/auth/login", {
        method: "POST",
        headers: {
          Host: "panel.example.vercel.app",
          Origin: "https://panel.example.vercel.app",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ adminId: "ops-root", password: "Test-Strong-Password-2026!" }),
      })
    );
    expect(loginRes?.status).toBe(200);
    const cookieHeader = loginRes?.headers.get("set-cookie") || "";
    expect(cookieHeader).toContain("maqi_admin_sid=");
    expect(cookieHeader).toContain("HttpOnly");
    expect(cookieHeader).toContain("Secure");

    const cookiePair = cookieHeader.split(";")[0]!;
    const sessionRes = await handleAdminApiRoute(
      new Request("https://panel.example.vercel.app/api/auth/session", {
        headers: { Cookie: cookiePair },
      })
    );
    const sessionJson = await sessionRes?.json();
    expect(sessionJson?.authenticated).toBe(true);

    // SSRF attempt to cloud metadata IP must be blocked cleanly
    const ssrfRes = await handleAdminApiRoute(
      new Request("https://panel.example.vercel.app/api/edge/health", {
        method: "POST",
        headers: {
          Host: "panel.example.vercel.app",
          Origin: "https://panel.example.vercel.app",
          Cookie: cookiePair,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ url: "http://169.254.169.254/latest/meta-data" }),
      })
    );
    expect(ssrfRes?.status).toBe(400);
  });
});
