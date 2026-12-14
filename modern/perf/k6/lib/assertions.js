import { check } from 'k6';

/**
 * Shared CardDemo k6 assertions and deterministic key helpers.
 *
 * Key invariant: HTTP 200 alone can hide CICS session bounces back to COSGN00/COSGN00C.
 * Every authenticated check explicitly asserts `nextScreen !== 'COSGN00' && nextScreen !== 'COSGN00C'`.
 */

export function parseJsonSafe(res) {
  try {
    return res.json();
  } catch (_) {
    return null;
  }
}

export function isSignonBounce(body) {
  if (!body || !body.nextScreen) {
    return false;
  }
  const screen = String(body.nextScreen).trim().toUpperCase();
  return screen === 'COSGN00' || screen === 'COSGN00C';
}

export function formatAcctId(idx) {
  return String(idx).padStart(11, '0');
}

export function formatCardNum(idx) {
  return '4000' + String(idx).padStart(12, '0');
}

export function formatTranId(idx) {
  return String(idx).padStart(16, '0');
}

export function assertSignonSuccess(res, expectedScreen) {
  const body = parseJsonSafe(res);
  return check(res, {
    'signon: HTTP 200': (r) => r.status === 200,
    'signon: valid JSON': () => body !== null,
    'signon: nextScreen != COSGN00/COSGN00C': () => body !== null && !isSignonBounce(body),
    [`signon: nextScreen is ${expectedScreen}`]: () =>
      body !== null && body.nextScreen === expectedScreen,
    'signon: commarea userId set': () =>
      body !== null && body.commarea && Boolean(body.commarea.userId),
  });
}

export function assertAuthenticatedScreen(
  res,
  label,
  bounceCounter,
  { expectedStatuses = [200], allowPagingNotice = false } = {},
) {
  const body = parseJsonSafe(res);
  const bounced = isSignonBounce(body);
  if (bounced && bounceCounter) {
    bounceCounter.add(1);
  }

  const checks = {
    [`${label}: HTTP status ok`]: (r) => expectedStatuses.includes(r.status),
    [`${label}: valid JSON`]: () => body !== null,
    [`${label}: nextScreen != COSGN00/COSGN00C`]: () => body !== null && !bounced,
  };

  if (!allowPagingNotice) {
    checks[`${label}: severity not ERROR`] = () =>
      body !== null && body.messageSeverity !== 'ERROR';
  }

  return check(res, checks);
}

export function assertTransactionAdded(res, bounceCounter) {
  const body = parseJsonSafe(res);
  const bounced = isSignonBounce(body);
  if (bounced && bounceCounter) {
    bounceCounter.add(1);
  }

  return check(res, {
    'CT02 add-tx: HTTP 201': (r) => r.status === 201,
    'CT02 add-tx: valid JSON': () => body !== null,
    'CT02 add-tx: nextScreen != COSGN00/COSGN00C': () => body !== null && !bounced,
    'CT02 add-tx: severity SUCCESS': () => body !== null && body.messageSeverity === 'SUCCESS',
    'CT02 add-tx: message contains "Transaction added successfully"': () =>
      body !== null &&
      typeof body.message === 'string' &&
      body.message.includes('Transaction added successfully'),
    'CT02 add-tx: tranId returned': () =>
      body !== null && body.fields && Boolean(body.fields.tranId),
  });
}

export function assertBillPayConfirmed(res, bounceCounter, { requirePayment = false } = {}) {
  const body = parseJsonSafe(res);
  const bounced = isSignonBounce(body);
  if (bounced && bounceCounter) {
    bounceCounter.add(1);
  }

  const msg = body && typeof body.message === 'string' ? body.message : '';
  const paid = res.status === 200 && msg.includes('Payment successful');
  const nothingToPay = res.status === 400 && msg === 'You have nothing to pay...';

  return check(res, {
    'CB00 billpay: valid JSON': () => body !== null,
    'CB00 billpay: nextScreen != COSGN00/COSGN00C': () => body !== null && !bounced,
    'CB00 billpay: confirmed business message': () =>
      requirePayment ? paid : paid || nothingToPay,
  });
}
