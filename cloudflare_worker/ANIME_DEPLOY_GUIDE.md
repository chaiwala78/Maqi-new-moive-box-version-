# MaQi Anime Cloudflare Worker Deployment & Security Guide

## 1. Cloudflare Dashboard me Worker Banana
1. [Cloudflare Dashboard](https://dash.cloudflare.com/) me login karein.
2. Left sidebar me **Workers & Pages** -> **Overview** -> **Create application** par click karein.
3. **Create Worker** select karein.
4. Name rakhein (jaise: `maqi-anime-edge` ya koi bhi pasand ka naam) aur **Deploy** par click karein.
5. Fir **Edit code** par click karein.
6. Editor me pura purana code delete karke `cloudflare_worker/anime-worker.js` ka code paste karein aur **Deploy** button press karein.

---

## 2. Secrets & Environment Variables (High Security)
Worker ki Settings me ja kar **Variables and Secrets** tab me jayein:

1. **`ANIME_AUTH_TOKEN`** (Secret):
   - Value: `maqi_sec_786_auth_gate_v1` (Default app token).
   - *(Note: Android app internally yahi secret token attach karti hai, isliye ye request ko authorize karega).*

2. **`ADMIN_PURGE_KEY`** (Secret - Optional):
   - Value: `maqi_admin_purge_secret_99` (Cache manual refresh karne ke liye).

---

## 3. KV Namespace Setup (High Performance & Offline Resilience - Optional lekin Recommended)
Agar aap chahte hain ki GitHub server agar kabhi down ho ya rate-limit kare, tab bhi aapka anime catalog 100% chalte rahe:
1. Cloudflare dashboard me **Workers & Pages** -> **KV** me jayein.
2. **Create a namespace** par click karein -> Name rakhein: `ANIME_KV`.
3. Worker ki **Settings** -> **Bindings** -> **Add binding** -> **KV Namespace**:
   - Variable name: `ANIME_KV`
   - KV Namespace: `ANIME_KV` select karein aur Save karein.

---

## 4. Endpoints List
* `GET /` -> Stealth Decoy (200 OK, koi private data leak nahi hoga).
* `GET /api/anime` -> Full anime catalog (Edge-cached 24 Hours, ETag enabled, 304 Not Modified).
* `GET /api/anime/item/:id` -> Single anime details by ID.
* `GET /api/anime/search?q=naruto` -> Fast edge search.
* `GET /api/anime/categories` -> Categorized lists (Action, Romance, etc.).
* `POST /api/anime/purge` -> Cache purge (requires header `X-Admin-Key: maqi_admin_purge_secret_99`).

---

## 5. New URL Copy Karke Dena
Deploy hone ke baad aapko jo URL milega (jaise: `https://maqi-anime-edge.yoursubdomain.workers.dev`), wo URL chat me bhej dijiyega. Hum app me turant update kar denge!
