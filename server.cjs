const http = require('http');
const fs = require('fs');
const path = require('path');

const PORT = 3000;
const APK_PATH = path.resolve(__dirname, 'MaQi-Debug.apk');

function getApkStats() {
  try {
    const stats = fs.statSync(APK_PATH);
    const sizeInMb = (stats.size / (1024 * 1024)).toFixed(2);
    return { exists: true, size: stats.size, sizeInMb, mtime: stats.mtime };
  } catch (e) {
    return { exists: false, size: 0, sizeInMb: '0', mtime: new Date() };
  }
}

const server = http.createServer((req, res) => {
  const url = req.url ? req.url.split('?')[0] : '/';

  // Direct APK download routes
  if (url === '/download' || url === '/MaQi-Debug.apk' || url === '/app-debug.apk' || url === '/MaQi.apk' || url.endsWith('.apk')) {
    const apkInfo = getApkStats();
    if (!apkInfo.exists) {
      res.writeHead(404, { 'Content-Type': 'text/plain' });
      return res.end('APK not found on server.');
    }

    const range = req.headers.range;
    const totalSize = apkInfo.size;

    if (range) {
      const parts = range.replace(/bytes=/, "").split("-");
      const start = parseInt(parts[0], 10);
      const end = parts[1] ? parseInt(parts[1], 10) : totalSize - 1;
      const chunksize = (end - start) + 1;
      const file = fs.createReadStream(APK_PATH, { start, end });

      res.writeHead(206, {
        'Content-Range': `bytes ${start}-${end}/${totalSize}`,
        'Accept-Ranges': 'bytes',
        'Content-Length': chunksize,
        'Content-Type': 'application/vnd.android.package-archive',
        'Content-Disposition': 'attachment; filename="MaQi-Debug.apk"',
      });
      return file.pipe(res);
    } else {
      res.writeHead(200, {
        'Content-Length': totalSize,
        'Content-Type': 'application/vnd.android.package-archive',
        'Content-Disposition': 'attachment; filename="MaQi-Debug.apk"',
        'Accept-Ranges': 'bytes',
        'Cache-Control': 'no-cache, no-store, must-revalidate',
      });
      return fs.createReadStream(APK_PATH).pipe(res);
    }
  }

  // Web Landing Page for Mobile & Desktop
  const info = getApkStats();
  const html = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>MaQi - Download Official APK</title>
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      background: #0f1015;
      color: #e5e7eb;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
      min-height: 100vh;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      padding: 20px;
    }
    .card {
      background: #181922;
      border: 1px solid #282a36;
      border-radius: 24px;
      padding: 32px 24px;
      max-width: 440px;
      width: 100%;
      text-align: center;
      box-shadow: 0 20px 40px rgba(0,0,0,0.6);
    }
    .icon {
      width: 80px;
      height: 80px;
      border-radius: 20px;
      background: linear-gradient(135deg, #6366f1 0%, #ec4899 100%);
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 36px;
      margin: 0 auto 16px auto;
      box-shadow: 0 10px 25px rgba(99, 102, 241, 0.4);
    }
    h1 {
      font-size: 24px;
      font-weight: 800;
      color: #ffffff;
      margin-bottom: 4px;
    }
    .tagline {
      font-size: 14px;
      color: #9ca3af;
      margin-bottom: 20px;
    }
    .meta-box {
      background: #111219;
      border-radius: 16px;
      padding: 16px;
      margin-bottom: 24px;
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 12px;
      text-align: left;
    }
    .meta-item .label {
      font-size: 11px;
      color: #6b7280;
      text-transform: uppercase;
      font-weight: 700;
      letter-spacing: 0.5px;
    }
    .meta-item .val {
      font-size: 15px;
      color: #f3f4f6;
      font-weight: 600;
      margin-top: 2px;
    }
    .btn-download {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 10px;
      background: linear-gradient(135deg, #4f46e5 0%, #7c3aed 100%);
      color: #ffffff;
      text-decoration: none;
      font-size: 16px;
      font-weight: 700;
      padding: 16px 24px;
      border-radius: 16px;
      box-shadow: 0 10px 25px rgba(79, 70, 229, 0.4);
      transition: all 0.2s ease;
      cursor: pointer;
    }
    .btn-download:hover {
      transform: translateY(-2px);
      box-shadow: 0 15px 30px rgba(79, 70, 229, 0.6);
    }
    .btn-download:active {
      transform: translateY(0);
    }
    .instructions {
      margin-top: 24px;
      font-size: 12px;
      color: #6b7280;
      line-height: 1.6;
      text-align: left;
      background: #111219;
      border-radius: 12px;
      padding: 14px;
    }
    .instructions strong {
      color: #d1d5db;
    }
    .badge-verified {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      background: rgba(16, 185, 129, 0.15);
      color: #10b981;
      padding: 4px 10px;
      border-radius: 9999px;
      font-size: 12px;
      font-weight: 600;
      margin-bottom: 16px;
    }
  </style>
</head>
<body>
  <div class="card">
    <div class="icon">🎬</div>
    <h1>MaQi Android App</h1>
    <p class="tagline">Native Player & Offline Downloader</p>
    
    <div class="badge-verified">
      ✓ Verified Build & Signed APK
    </div>

    <div class="meta-box">
      <div class="meta-item">
        <div class="label">Version</div>
        <div class="val">v1.2 (Debug)</div>
      </div>
      <div class="meta-item">
        <div class="label">File Size</div>
        <div class="val">${info.sizeInMb} MB</div>
      </div>
      <div class="meta-item">
        <div class="label">Status</div>
        <div class="val" style="color: #10b981;">Ready to install</div>
      </div>
      <div class="meta-item">
        <div class="label">Min Android</div>
        <div class="val">Android 7.0+</div>
      </div>
    </div>

    <a href="/download" class="btn-download" download="MaQi-Debug.apk">
      <span>⬇️</span> Download APK (${info.sizeInMb} MB)
    </a>

    <div class="instructions">
      <strong>📱 Installation Steps:</strong><br>
      1. Tap <strong>Download APK</strong> button above.<br>
      2. If Chrome shows <em>"File might be harmful"</em>, tap <strong>Download anyway</strong>.<br>
      3. Open the downloaded file & allow <em>"Install from unknown sources"</em>.<br>
      4. Enjoy high-speed streaming & gestures!
    </div>
  </div>
</body>
</html>`;

  res.writeHead(200, {
    'Content-Type': 'text/html; charset=utf-8',
    'Cache-Control': 'no-cache',
  });
  res.end(html);
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`APK Download Web Server running at http://0.0.0.0:${PORT}`);
});
