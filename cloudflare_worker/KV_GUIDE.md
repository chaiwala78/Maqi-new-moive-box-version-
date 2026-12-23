# 🚀 MaQi Cloudflare KV Guide (Ultra-Clean & Minimal Format)

Ye sabse **clean aur simple format** hai — koi unnecessary field nahi, sirf zaroori data!

---

## 1. Key: `hero_tmdb_id` (Hero Banner Carousel)
Top home slider me jo titles dikhane hain, unki TMDB IDs comma laga kar daal do:

- **Key:** `hero_tmdb_id`
- **Value (Text):**
```text
579974, 93405, 299536, 110316, 1263337
```

---

## 2. Key: `streaming_servers` (Streaming Servers & Embed URLs)
Sirf **name, movie URL, aur tv URL** — koi extra faltu field nahi!

- **Key:** `streaming_servers`
- **Value (JSON):**
```json
{
  "FILMU": {
    "name": "FILMU Embed",
    "movie": "https://embed.filmu.in/movie/{id}",
    "tv": "https://embed.filmu.in/tv/{id}/{season}/{episode}"
  },
  "1EMBED": {
    "name": "1EMBED",
    "movie": "https://1embed.cc/embed/movie/{id}",
    "tv": "https://1embed.cc/embed/tv/{id}/{season}/{episode}"
  },
  "ZXCSTREAM": {
    "name": "ZXCSTREAM",
    "movie": "https://zxcstream.xyz/player/movie/{id}?dubLang={lang}&server=auto&fallbackServer=auto&autoplay=true&back=true&color={color}",
    "tv": "https://zxcstream.xyz/player/tv/{id}/{season}/{episode}?dubLang={lang}&server=auto&fallbackServer=auto&autoplay=true&back=true&color={color}"
  },
  "SCREENSCAPE": {
    "name": "Screenscape",
    "movie": "https://screenscape.me/embed?tmdb={id}&type=movie&lan=Hindi",
    "tv": "https://screenscape.me/embed?tmdb={id}&type=tv&s={season}&e={episode}&lan=Hindi"
  },
  "NITROCINE": {
    "name": "Nitro Cine",
    "movie": "https://vidfast.vc/movie/{id}?server=cine&fullscreenButton=false&chromecast=false",
    "tv": "https://vidfast.vc/tv/{id}/{season}/{episode}?server=cine&autoPlay=true&nextButton=true&autoNext=true&fullscreenButton=false&chromecast=false"
  },
  "VIDLINK": {
    "name": "VidLink Pro",
    "movie": "https://vidlink.pro/movie/{id}?primaryColor={color}&secondaryColor=1e1e1e&iconColor=ffffff&autoplay=true",
    "tv": "https://vidlink.pro/tv/{id}/{season}/{episode}?primaryColor={color}&secondaryColor=1e1e1e&iconColor=ffffff&autoplay=true"
  }
}
```

---

## 3. Key: `curated_collections` (Ranked Collections)
Har collection me sirf **title, badge, aur uske 50 IDs** comma laga kar daal sakte ho! Worker automatically inko **Rank #1, Rank #2, Rank #3...** bana dega!

- **Key:** `curated_collections`
- **Value (JSON):**
```json
[
  {
    "title": "SURVIVAL GAME",
    "badge": "SURVIVAL",
    "ids": "93405, 110316, 245842, 99966, 9659, 3176, 70160, 522681, 15260, 69050"
  },
  {
    "title": "DARK FANTASY",
    "badge": "DARK FANTASY",
    "ids": "1429, 95479, 114410, 46298, 202250, 85937, 94605, 71024, 61374, 13916"
  },
  {
    "title": "MARVEL CINEMATIC (MCU)",
    "badge": "MARVEL",
    "ids": "299536, 299534, 284054, 284053, 271110, 634649, 24428, 1726"
  },
  {
    "title": "SOUTH INDIAN ACTION",
    "badge": "SOUTH ACTION",
    "ids": "579974, 693134, 256040, 76600, 783461, 882059"
  }
]
```

*(Dekho kitna clean hai! 50 IDs add karni ho to bas comma laga kar aage number likhte jao, koi bada JSON object likhne ki zaroorat nahi!)*

---

## 4. Key: `app_notice` (Optional: Pop-up / Notice)
Agar kabhi users ko notice ya koi link dikhana ho:

- **Key:** `app_notice`
- **Value (JSON):**
```json
{
  "enabled": false,
  "title": "Welcome",
  "message": "Enjoy 4K Streaming!"
}
```
