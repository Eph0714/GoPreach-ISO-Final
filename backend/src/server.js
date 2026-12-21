import { config } from './config.js';
import { createStore } from './store.js';
import { createApp } from './app.js';
import { smtpMailer } from './loginApproval.js';
import { purgeCompanionDocs } from './companion.js';
import { purgeGroupActivity } from './groupActivity.js';

/**
 * The server starts listening FIRST and connects to the database in the background, so a wrong database setting shows up
 * on /v1/health (as a short error code — never the password) instead of the whole app crashing with a bare 503.
 */
let store = null;
let dbStatus = 'connecting';

/**
 * Hostinger stops an idle app and starts it again on the next request, so the first request after a quiet spell (usually someone
 * signing in) arrives while the database is still connecting. It used to fail at once ("Server temporarily unavailable" on the phone,
 * fine on the second try); now it waits for the connection, up to STARTUP_WAIT_MS (below the app's 15-second sign-in limit).
 */
const STARTUP_WAIT_MS = 12_000;
let connectedWaiters = [];
function whenConnected(ms) {
  if (store) return Promise.resolve();
  return new Promise((resolve) => {
    const done = () => { clearTimeout(timer); resolve(); };
    const timer = setTimeout(() => { connectedWaiters = connectedWaiters.filter((w) => w !== done); resolve(); }, ms);
    connectedWaiters.push(done);
  });
}

const lazyStore = new Proxy({}, {
  get(target, prop) {
    // app.js wraps transaction (to wake the change feed after each save) by assigning onto this object: that wrapper must be the one
    // returned, or saves never wake waiting phones and they only notice changes on the 3-second fallback check.
    if (Object.hasOwn(target, prop)) return target[prop];
    if (prop === 'then') return undefined; // not a promise: `await lazyStore` must not call into the database
    return async (...args) => {
      if (!store) await whenConnected(STARTUP_WAIT_MS);
      if (!store) throw Object.assign(new Error('Database not connected'), { code: 'DB_NOT_CONNECTED' });
      return store[prop](...args);
    };
  },
});

async function connect() {
  try {
    store = await createStore();
    dbStatus = 'ok';
    console.log('Database connected.');
    const waiting = connectedWaiters;
    connectedWaiters = [];
    for (const wake of waiting) wake();
  } catch (e) {
    store = null;
    dbStatus = `error: ${e.code ?? e.name ?? 'unknown'}`;
    console.error('Database connection failed:', e.code ?? e.message);
    setTimeout(connect, 15_000); // keep trying (e.g. the database was just created)
  }
}
connect();

// Mail for the sign-in e-mail code: only when SMTP is configured (and nodemailer installed); otherwise that method is simply not offered.
const mailer = smtpMailer();

const app = createApp(lazyStore, { devAuth: process.env.AUTH_MODE === 'dev', health: () => ({ db: dbStatus }), authOptions: { mailer } });

// Hostinger's Node.js hosting passes the port in PORT and fronts the app with its own HTTPS proxy.
const server = app.listen(config.port, () => console.log(`GoPreach API listening on ${config.port} (${config.nodeEnv}, store=${config.store})`));

// Hourly housekeeping: login requests and e-mail codes live minutes; they are dropped an hour after they expire.
// Ministry Coordinates Tracker: link requests are kept 30 days after their last change, replayed-write results (opId) 90 days.
const purgeTimer = setInterval(() => {
  store?.purgeChallenges?.().catch((e) => console.error('Challenge cleanup failed:', e.code ?? e.message));
  purgeCompanionDocs(store).catch((e) => console.error('Companion cleanup failed:', e.code ?? e.message));
  purgeGroupActivity(store).catch((e) => console.error('Activity log cleanup failed:', e.code ?? e.message)); // kept about 13 months
}, 3_600_000);
purgeTimer.unref();

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => server.close(async () => { await store?.close(); process.exit(0); }));
}
