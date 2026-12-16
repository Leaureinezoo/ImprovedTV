// Service de gestion à distance d'ImprovedTV (Cloudflare Workers + D1).
import page from './page.html';
import app from './page-app.js.txt';
import { handle, D1Store, CloudflareLimiter } from './api.js';

const SECURITY = {
  'content-security-policy': "default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; img-src data:; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
  'referrer-policy': 'no-referrer',
  'x-content-type-options': 'nosniff',
  'cache-control': 'no-store',
};

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (request.method === 'GET' && pathname === '/') {
      return new Response(page, { headers: { 'content-type': 'text/html; charset=utf-8', ...SECURITY } });
    }
    if (request.method === 'GET' && pathname === '/app.js') {
      return new Response(app, { headers: { 'content-type': 'text/javascript; charset=utf-8', ...SECURITY } });
    }
    if (pathname.startsWith('/api/')) {
      return handle(request, { store: new D1Store(env.DB), limiter: new CloudflareLimiter(env.LIMITER), now: () => Math.floor(Date.now() / 1000) });
    }
    return new Response('Introuvable', { status: 404 });
  },

  // Appareils inactifs depuis un an : supprimés (leur contenu chiffré ne sert plus).
  async scheduled(_event, env) {
    await new D1Store(env.DB).removeInactiveSince(Math.floor(Date.now() / 1000) - 365 * 86400);
  },
};
