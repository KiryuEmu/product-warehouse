// Product Warehouse production frontend gateway.
// Zero npm dependencies: serves frontend/dist and proxies backend/runtime API paths.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(process.env.APP_FRONTEND_DIST || path.join(here, '..', 'frontend', 'dist'));
const host = process.env.FRONTEND_HOST || '127.0.0.1';
const port = Number(process.env.FRONTEND_PORT || 5173);
const backendPort = Number(process.env.SERVER_PORT || 8080);
const backendHost = '127.0.0.1';
const PROXY_ROOTS = ['/api', '/actuator', '/v3/api-docs', '/swagger-ui'];
const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.gif': 'image/gif',
  '.webp': 'image/webp', '.ico': 'image/x-icon', '.woff': 'font/woff', '.woff2': 'font/woff2',
  '.ttf': 'font/ttf', '.mp4': 'video/mp4', '.webm': 'video/webm', '.wasm': 'application/wasm',
  '.map': 'application/json; charset=utf-8', '.txt': 'text/plain; charset=utf-8',
};

if (!Number.isInteger(port) || port < 1 || port > 65535 || !Number.isInteger(backendPort) || backendPort < 1 || backendPort > 65535) {
  console.error('[frontend] invalid FRONTEND_PORT or SERVER_PORT');
  process.exit(1);
}

function isProxyPath(pathname) {
  return PROXY_ROOTS.some((prefix) => pathname === prefix || pathname.startsWith(prefix + '/'));
}

function proxy(req, res) {
  const headers = { ...req.headers, host: `${backendHost}:${backendPort}`, 'x-forwarded-host': req.headers.host || '' };
  const upstream = http.request({ hostname: backendHost, port: backendPort, path: req.url, method: req.method, headers }, (response) => {
    res.writeHead(response.statusCode || 502, response.headers);
    response.pipe(res);
  });
  upstream.setTimeout(360000, () => upstream.destroy(new Error('backend request timed out')));
  upstream.on('error', () => {
    if (!res.headersSent) {
      res.writeHead(503, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
      res.end(JSON.stringify({ code: 503, message: '后端服务暂不可用，请查看启动器日志。' }));
    } else {
      res.destroy();
    }
  });
  req.on('aborted', () => upstream.destroy());
  req.pipe(upstream);
}

function sendText(res, status, text, extra = {}) {
  res.writeHead(status, { 'Content-Type': 'text/plain; charset=utf-8', 'X-Content-Type-Options': 'nosniff', ...extra });
  res.end(text);
}

async function serveStatic(req, res, pathname) {
  if (req.method !== 'GET' && req.method !== 'HEAD') return sendText(res, 405, 'Method Not Allowed');
  let relative;
  try {
    relative = decodeURIComponent(pathname);
  } catch {
    return sendText(res, 400, 'Bad Request');
  }
  if (relative.includes('\0') || relative.includes('\\')) return sendText(res, 400, 'Bad Request');
  const candidate = path.resolve(root, `.${relative}`);
  if (candidate !== root && !candidate.startsWith(root + path.sep)) return sendText(res, 403, 'Forbidden');
  let target = candidate;
  try {
    const stat = await fs.promises.stat(target);
    if (stat.isDirectory()) target = path.join(target, 'index.html');
  } catch {
    // Vue Router history fallback; missing hashed assets remain a real 404.
    if (path.extname(relative) || !(req.headers.accept || '').includes('text/html')) return sendText(res, 404, 'Not Found');
    target = path.join(root, 'index.html');
  }
  if (!target.startsWith(root + path.sep)) return sendText(res, 403, 'Forbidden');
  try {
    const stat = await fs.promises.stat(target);
    if (!stat.isFile()) return sendText(res, 404, 'Not Found');
    const isHtml = target.endsWith('.html');
    const etag = `W/"${stat.size.toString(16)}-${Math.trunc(stat.mtimeMs).toString(16)}"`;
    if (req.headers['if-none-match'] === etag) {
      res.writeHead(304, { ETag: etag, 'Cache-Control': isHtml ? 'no-cache' : 'public, max-age=31536000, immutable' });
      return res.end();
    }
    res.writeHead(200, {
      'Content-Type': MIME[path.extname(target).toLowerCase()] || 'application/octet-stream',
      'Content-Length': stat.size,
      ETag: etag,
      'Cache-Control': isHtml ? 'no-cache' : 'public, max-age=31536000, immutable',
      'X-Content-Type-Options': 'nosniff',
      'Referrer-Policy': 'strict-origin-when-cross-origin',
    });
    if (req.method === 'HEAD') return res.end();
    fs.createReadStream(target).on('error', () => res.destroy()).pipe(res);
  } catch {
    return sendText(res, 404, 'Not Found');
  }
}

if (!fs.existsSync(path.join(root, 'index.html'))) {
  console.error(`[frontend] missing compiled frontend: ${root}`);
  process.exit(1);
}

const server = http.createServer((req, res) => {
  let pathname;
  try { pathname = new URL(req.url || '/', 'http://localhost').pathname; } catch { return sendText(res, 400, 'Bad Request'); }
  if (isProxyPath(pathname)) return proxy(req, res);
  serveStatic(req, res, pathname).catch(() => { if (!res.headersSent) sendText(res, 500, 'Internal Server Error'); else res.destroy(); });
});
server.requestTimeout = 600000;
server.headersTimeout = 65000;
server.keepAliveTimeout = 65000;
server.on('error', (error) => {
  console.error(`[frontend] ${error.code || 'ERROR'}: ${error.message}`);
  process.exit(1);
});
server.listen(port, host, () => console.log(`[frontend] http://${host}:${port} -> backend ${backendHost}:${backendPort}; dist=${root}`));
for (const signal of ['SIGINT', 'SIGTERM']) process.on(signal, () => server.close(() => process.exit(0)));
