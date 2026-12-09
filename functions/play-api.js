'use strict';

/**
 * The Google Play Developer API calls the family subscription needs: read a subscription purchase
 * (`purchases.subscriptionsv2.get`), acknowledge it, and revoke it with a prorated refund when
 * the parent withdraws within 14 days. Called with the functions' own service
 * account, which the owner grants access in Play Console (spec §12); no key is stored anywhere.
 */

const {GoogleAuth} = require('google-auth-library');

const BASE = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications';
const SCOPE = 'https://www.googleapis.com/auth/androidpublisher';

/**
 * A Play API for one app.
 *
 * @param {{packageName: string}} options The app.
 * @return {{getSubscription: function(string): !Promise<!Object>,
 *     acknowledge: function(string, string): !Promise<void>,
 *     revokeWithProratedRefund: function(string): !Promise<void>}} The three calls.
 */
function createPlayApi(options) {
  const auth = new GoogleAuth({scopes: [SCOPE]});
  const pkg = encodeURIComponent(options.packageName);
  let clientPromise = null;
  const client = () => (clientPromise = clientPromise || auth.getClient());

  return {
    async getSubscription(token) {
      const url = `${BASE}/${pkg}/purchases/subscriptionsv2/tokens/${encodeURIComponent(token)}`;
      const res = await (await client()).request({url, method: 'GET'});
      return res.data;
    },
    async acknowledge(productId, token) {
      const url = `${BASE}/${pkg}/purchases/subscriptions/${encodeURIComponent(productId)}` +
          `/tokens/${encodeURIComponent(token)}:acknowledge`;
      await (await client()).request({url, method: 'POST', data: {}});
    },
    // A consumer's withdrawal within 14 days (terms §3a): Play ends the subscription at once and
    // refunds the part of the period not yet provided (`subscriptionsv2.revoke`).
    async revokeWithProratedRefund(token) {
      const url = `${BASE}/${pkg}/purchases/subscriptionsv2/tokens/${encodeURIComponent(token)}:revoke`;
      await (await client()).request({url, method: 'POST', data: {revokeContext: {proratedRefund: {}}}});
    },
  };
}

module.exports = {createPlayApi};
