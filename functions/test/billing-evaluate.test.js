'use strict';

const assert = require('assert');
const fixture = require('./fixtures/entitlement-cases.json');
const billing = require('../billing');

describe('billing.evaluate (shared fixture)', () => {
  it('has at least sixteen cases', () => {
    assert.ok(fixture.cases.length >= 16);
  });
  for (const c of fixture.cases) {
    it(c.name, () => {
      assert.strictEqual(billing.evaluate(c.billing, c.paired, c.nowMillis), c.state);
    });
  }
});

describe('billing constants and helpers', () => {
  it('the trial is fourteen days', () => {
    assert.strictEqual(billing.TRIAL_MILLIS, 1209600000);
  });
  it('maps every Play subscription state', () => {
    const map = {
      SUBSCRIPTION_STATE_ACTIVE: 'active',
      SUBSCRIPTION_STATE_IN_GRACE_PERIOD: 'grace',
      SUBSCRIPTION_STATE_CANCELED: 'canceled',
      SUBSCRIPTION_STATE_ON_HOLD: 'on_hold',
      SUBSCRIPTION_STATE_PAUSED: 'paused',
      SUBSCRIPTION_STATE_PENDING: 'pending',
      SUBSCRIPTION_STATE_EXPIRED: 'expired',
      SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED: 'expired',
      SUBSCRIPTION_STATE_UNSPECIFIED: 'expired',
    };
    for (const [play, state] of Object.entries(map)) {
      assert.strictEqual(billing.stateFromPlay(play), state, play);
    }
    assert.strictEqual(billing.stateFromPlay(undefined), 'expired');
  });
  it('isOpen is everything but locked', () => {
    for (const s of ['solo', 'unknown', 'comped', 'subscribed', 'trial']) {
      assert.strictEqual(billing.isOpen(s), true, s);
    }
    assert.strictEqual(billing.isOpen('locked'), false);
  });
  it('hashes with SHA-256 in lower-case hex', () => {
    assert.strictEqual(billing.sha256hex('a'),
        'ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb');
  });
});
