# MaQi MovieBox Cloudflare Worker — 2-Minute Mobile Deploy Guide

Deploy your **own private, unkillable MovieBox Edge API** on Cloudflare Workers (100,000 free requests/day, zero cold start, zero dependency on public Vercel servers, and 100% isolated from your live `modi` and `anime` workers).

## Quick Deploy From Phone (No PC Required)
1. Open [Cloudflare Dashboard](https://dash.cloudflare.com/) in your phone browser and log into your Cloudflare account.
2. Go to **Workers & Pages** → **Create** → **Create Worker**.
3. Give it a name like `maqi-moviebox` and tap **Deploy** (with default hello-world code first).
4. Tap **Edit Code**, select all default code, **delete it**, and paste the entire contents of `cloudflare_worker/moviebox-worker.js`.
5. Tap **Deploy** (top-right).
6. Copy your new Worker URL (e.g. `https://maqi-moviebox.<your-subdomain>.workers.dev`).

## Connect Inside MaQi App
1. Open MaQi → **MovieBox** tab → tap the top-right **Engine Pill** (`FastAPI` / `Direct BFF`).
2. Select **Custom FastAPI** mode.
3. Paste your new Cloudflare Worker URL and tap **Apply & Reconnect**.

## Quick Test URLs (Open in Browser)
- `https://<your-worker>/health` → returns `{"status":"ok",...}`
- `https://<your-worker>/home` → returns full MovieBox catalog shelves
- `https://<your-worker>/search?q=panchayat` → returns full search results
