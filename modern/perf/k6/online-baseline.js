import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';
import {
  assertAuthenticatedScreen,
  assertBillPayConfirmed,
  assertSignonSuccess,
  assertTransactionAdded,
  formatAcctId,
  formatCardNum,
  formatTranId,
  parseJsonSafe,
} from './lib/assertions.js';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');
const SCALE = Math.max(1, parseInt(__ENV.SCALE || '1000', 10));
const MAX_ACCOUNTS = 50 * SCALE;
const MAX_TRANSACTIONS = 300 * SCALE;
const READ_VUS = Math.max(1, parseInt(__ENV.VUS || '10', 10));
const DURATION = __ENV.DURATION || '30s';
const WRITE_ITERATIONS = Math.max(1, parseInt(__ENV.WRITE_ITERATIONS || '20', 10));
const BILLPAY_START_ACCT = Math.max(1, parseInt(__ENV.BILLPAY_START_ACCT || '1', 10));
const USER_ID = __ENV.USER_ID || 'USER0001';
const ADMIN_ID = __ENV.ADMIN_ID || 'ADMIN001';
const PASSWORD = __ENV.PASSWORD || 'PASSWORD';
const SUMMARY_OUT = __ENV.SUMMARY_OUT || '';

const JSON_HEADERS = { 'Content-Type': 'application/json', Accept: 'application/json' };

// Custom metrics per CICS transaction flow
const txSignonMs = new Trend('tx_signon_ms', true);
const txMenuMs = new Trend('tx_menu_ms', true);
const txAcctViewMs = new Trend('tx_acct_view_ms', true);
const txCardListMs = new Trend('tx_card_list_ms', true);
const txCardDetailMs = new Trend('tx_card_detail_ms', true);
const txTranListMs = new Trend('tx_tran_list_ms', true);
const txTranViewMs = new Trend('tx_tran_view_ms', true);
const txTranAddMs = new Trend('tx_tran_add_ms', true);
const txBillPayMs = new Trend('tx_billpay_ms', true);
const txUserListMs = new Trend('tx_user_list_ms', true);
const sessionBounceCount = new Counter('session_bounce_count');
const businessCheckRate = new Rate('business_check_pass_rate');

export const options = {
  // CRITICAL: Keep JSESSIONID cookie across VU iterations so CardDemoCommarea stays authenticated.
  noCookiesReset: true,
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  scenarios: {
    online_read_mix: {
      executor: 'constant-vus',
      exec: 'onlineReadMix',
      vus: READ_VUS,
      duration: DURATION,
      tags: { scenario_group: 'online_read' },
    },
    online_write_tx: {
      executor: 'per-vu-iterations',
      exec: 'onlineWriteTx',
      vus: 1,
      iterations: WRITE_ITERATIONS,
      maxDuration: '5m',
      tags: { scenario_group: 'online_write' },
    },
    admin_user_list: {
      executor: 'constant-vus',
      exec: 'adminUserList',
      vus: 1,
      duration: DURATION,
      tags: { scenario_group: 'online_admin' },
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
    business_check_pass_rate: ['rate>0.99'],
    session_bounce_count: ['count==0'],
    'http_req_duration{scenario_group:online_read}': ['p(95)<500', 'p(99)<1000'],
    'http_req_duration{scenario_group:online_write}': ['p(95)<750', 'p(99)<1500'],
    tx_acct_view_ms: ['p(95)<400'],
    tx_tran_add_ms: ['p(95)<750'],
    tx_billpay_ms: ['p(95)<750'],
  },
};

function signonOnce(userId, expectedScreen) {
  const res = http.post(
    `${BASE_URL}/api/auth/signon`,
    JSON.stringify({ userId, password: PASSWORD }),
    { headers: JSON_HEADERS, tags: { tx: 'CC00_signon' } },
  );
  txSignonMs.add(res.timings.duration);
  const ok = assertSignonSuccess(res, expectedScreen);
  businessCheckRate.add(ok);
  return ok;
}

export function onlineReadMix() {
  if (__ITER === 0) {
    signonOnce(USER_ID, 'COMEN01C');
  }

  const acctIdx = ((__VU * 997 + __ITER * 31) % MAX_ACCOUNTS) + 1;
  const tranIdx = ((__VU * 4999 + __ITER * 173) % MAX_TRANSACTIONS) + 1;
  const acctId = formatAcctId(acctIdx);
  const cardNum = formatCardNum(acctIdx);
  const tranId = formatTranId(tranIdx);

  group('CM00 Main Menu', () => {
    const res = http.get(`${BASE_URL}/api/menu/main`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CM00_main_menu' },
    });
    txMenuMs.add(res.timings.duration);
    businessCheckRate.add(assertAuthenticatedScreen(res, 'CM00 menu', sessionBounceCount));
  });

  group('CAVW Account View', () => {
    const res = http.get(`${BASE_URL}/api/accounts/${acctId}`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CAVW_acct_view' },
    });
    txAcctViewMs.add(res.timings.duration);
    businessCheckRate.add(assertAuthenticatedScreen(res, 'CAVW account', sessionBounceCount));
  });

  group('CCLI Card List', () => {
    const res = http.get(`${BASE_URL}/api/cards?acctId=${acctId}`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CCLI_card_list' },
    });
    txCardListMs.add(res.timings.duration);
    // CCLI paging notices may carry severity ERROR, so allowPagingNotice=true
    businessCheckRate.add(
      assertAuthenticatedScreen(res, 'CCLI card-list', sessionBounceCount, {
        allowPagingNotice: true,
      }),
    );
  });

  group('CCDL Card Detail', () => {
    const res = http.get(`${BASE_URL}/api/cards/${cardNum}`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CCDL_card_detail' },
    });
    txCardDetailMs.add(res.timings.duration);
    businessCheckRate.add(assertAuthenticatedScreen(res, 'CCDL card-detail', sessionBounceCount));
  });

  group('CT00 Transaction List', () => {
    const res = http.get(`${BASE_URL}/api/transactions?searchTranId=${tranId}`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CT00_tran_list' },
    });
    txTranListMs.add(res.timings.duration);
    businessCheckRate.add(
      assertAuthenticatedScreen(res, 'CT00 tran-list', sessionBounceCount, {
        allowPagingNotice: true,
      }),
    );
  });

  group('CT01 Transaction View', () => {
    const res = http.get(`${BASE_URL}/api/transactions/${tranId}`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CT01_tran_view' },
    });
    txTranViewMs.add(res.timings.duration);
    businessCheckRate.add(assertAuthenticatedScreen(res, 'CT01 tran-view', sessionBounceCount));
  });

  sleep(0.05);
}

export function onlineWriteTx() {
  if (__ITER === 0) {
    signonOnce(USER_ID, 'COMEN01C');
  }

  const acctIdx = ((BILLPAY_START_ACCT + __ITER - 1) % MAX_ACCOUNTS) + 1;
  const acctId = formatAcctId(acctIdx);
  const cardNum = formatCardNum(acctIdx);

  group('CT02 Add Transaction', () => {
    const payload = {
      acctId,
      cardNum,
      tranTypeCd: '01',
      tranCatCd: '0001',
      tranSource: 'POS TERM',
      tranDesc: `k6 baseline purchase iter ${__ITER}`,
      tranAmt: '+00000042.50',
      tranOrigDate: '2026-06-15',
      tranProcDate: '2026-06-15',
      merchantId: '800000001',
      merchantName: 'Summit Grocery Mart',
      merchantCity: 'Austin',
      merchantZip: '78701',
      confirm: 'Y',
    };
    const res = http.post(`${BASE_URL}/api/transactions`, JSON.stringify(payload), {
      headers: JSON_HEADERS,
      tags: { tx: 'CT02_tran_add' },
    });
    txTranAddMs.add(res.timings.duration);
    businessCheckRate.add(assertTransactionAdded(res, sessionBounceCount));
  });

  group('CB00 Bill Payment', () => {
    const lookupRes = http.get(`${BASE_URL}/api/billpay/${acctId}`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CB00_billpay_lookup' },
    });
    const lookupOk = assertAuthenticatedScreen(lookupRes, 'CB00 lookup', sessionBounceCount, {
      allowPagingNotice: true,
    });
    businessCheckRate.add(lookupOk);

    const lookupBody = parseJsonSafe(lookupRes);
    const hasBalance =
      lookupBody &&
      typeof lookupBody.message === 'string' &&
      lookupBody.message !== 'You have nothing to pay...';

    const payRes = http.post(
      `${BASE_URL}/api/billpay/pay`,
      JSON.stringify({ acctId, confirm: 'Y' }),
      {
        headers: JSON_HEADERS,
        tags: { tx: 'CB00_billpay_confirm' },
        responseCallback: http.expectedStatuses(200, 400),
      },
    );
    txBillPayMs.add(payRes.timings.duration);
    businessCheckRate.add(
      assertBillPayConfirmed(payRes, sessionBounceCount, { requirePayment: hasBalance }),
    );
  });

  sleep(0.05);
}

export function adminUserList() {
  if (__ITER === 0) {
    signonOnce(ADMIN_ID, 'COADM01C');
  }

  group('CA00 Admin Menu & CU00 User List', () => {
    const menuRes = http.get(`${BASE_URL}/api/menu/admin`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CA00_admin_menu' },
    });
    businessCheckRate.add(assertAuthenticatedScreen(menuRes, 'CA00 admin-menu', sessionBounceCount));

    const listRes = http.get(`${BASE_URL}/api/users`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CU00_user_list' },
    });
    txUserListMs.add(listRes.timings.duration);
    // COUSR00 paging notices carry severity ERROR, so allowPagingNotice=true
    businessCheckRate.add(
      assertAuthenticatedScreen(listRes, 'CU00 user-list', sessionBounceCount, {
        allowPagingNotice: true,
      }),
    );

    const nextRes = http.get(`${BASE_URL}/api/users?direction=next`, {
      headers: JSON_HEADERS,
      tags: { tx: 'CU00_user_list_pf8' },
    });
    txUserListMs.add(nextRes.timings.duration);
    businessCheckRate.add(
      assertAuthenticatedScreen(nextRes, 'CU00 user-list-pf8', sessionBounceCount, {
        allowPagingNotice: true,
      }),
    );
  });

  sleep(0.1);
}

export function handleSummary(data) {
  const out = {};
  if (SUMMARY_OUT) {
    out[SUMMARY_OUT] = JSON.stringify(data, null, 2);
  }
  const metrics = data.metrics || {};
  const reqCount = metrics.http_reqs ? Number(metrics.http_reqs.values.count || 0) : 0;
  const reqRate = metrics.http_reqs ? Number(metrics.http_reqs.values.rate || 0) : 0;
  const p95 = metrics.http_req_duration ? Number(metrics.http_req_duration.values['p(95)'] || 0) : 0;
  const p99 = metrics.http_req_duration ? Number(metrics.http_req_duration.values['p(99)'] || 0) : 0;
  const failRate = metrics.http_req_failed ? Number(metrics.http_req_failed.values.rate || 0) : 0;
  const bounces = metrics.session_bounce_count ? Number(metrics.session_bounce_count.values.count || 0) : 0;

  out.stdout = [
    '',
    '=== CardDemo k6 Online Performance Baseline ===',
    `Base URL        : ${BASE_URL}`,
    `Dataset Scale   : x${SCALE} (${MAX_ACCOUNTS} accounts, ${MAX_TRANSACTIONS} transactions)`,
    `HTTP Requests   : ${reqCount} (${reqRate.toFixed(2)} req/s)`,
    `Latency p95/p99 : ${p95.toFixed(2)} ms / ${p99.toFixed(2)} ms`,
    `HTTP Fail Rate  : ${(failRate * 100).toFixed(3)}%`,
    `Session Bounces : ${bounces}`,
    '===============================================',
    '',
  ].join('\n');
  return out;
}
