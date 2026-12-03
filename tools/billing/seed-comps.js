#!/usr/bin/env node
'use strict';

/**
 * Puts the testers' addresses on the family subscription's comp list: one
 * `billing_comps/{lowercased address}` document each, which `onBillingCompWritten` turns into a
 * comped family. Run by the owner from a machine with application default credentials:
 *
 *   node tools/billing/seed-comps.js --project <firebase project id> --file <local file> [--dry-run]
 *
 * The file holds one address per line (blank lines and lines starting with # are skipped). It must
 * live outside this repository: the repository is public, and the addresses are personal data. The
 * script prints counts only, never an address.
 */

const fs = require('fs');
const path = require('path');

const repoRoot = path.resolve(__dirname, '..', '..');

function argValue(args, name) {
  const i = args.indexOf(name);
  return i >= 0 && i + 1 < args.length ? args[i + 1] : '';
}

/**
 * The addresses a file lists, lower-cased and de-duplicated.
 *
 * @param {string} text The file's text.
 * @return {!Array<string>} The addresses.
 */
function addressesOf(text) {
  const out = new Set();
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const email = line.toLowerCase();
    if (!email.includes('@') || email.includes('/') || email.length > 254) {
      throw new Error('A line is not an address (the line itself is not printed).');
    }
    out.add(email);
  }
  return Array.from(out);
}

/**
 * Whether [file] is inside the repository, where an address list must never be kept.
 *
 * @param {string} file The path given.
 * @return {boolean} The answer.
 */
function insideRepository(file) {
  const resolved = path.resolve(file);
  return resolved === repoRoot || resolved.startsWith(repoRoot + path.sep);
}

async function main(argv) {
  const project = argValue(argv, '--project');
  const file = argValue(argv, '--file');
  const dryRun = argv.includes('--dry-run');
  if (!project || !file) {
    console.error('Usage: node tools/billing/seed-comps.js --project <id> --file <path> [--dry-run]');
    return 2;
  }
  if (insideRepository(file)) {
    console.error('Refused: keep the address list outside the repository, which is public.');
    return 2;
  }
  const addresses = addressesOf(fs.readFileSync(file, 'utf8'));
  if (dryRun) {
    console.log(`${addresses.length} addresses would be comped (dry run, nothing written).`);
    return 0;
  }
  const adminPath = require.resolve('firebase-admin', {paths: [path.join(repoRoot, 'functions')]});
  const admin = require(adminPath);
  const {FieldValue} = require(require.resolve('firebase-admin/firestore',
      {paths: [path.join(repoRoot, 'functions')]}));
  admin.initializeApp({projectId: project});
  const db = admin.firestore();
  let written = 0;
  for (const email of addresses) {
    await db.collection('billing_comps').doc(email).set({addedAt: FieldValue.serverTimestamp()});
    written += 1;
  }
  console.log(`${written} addresses comped.`);
  return 0;
}

if (require.main === module) {
  main(process.argv.slice(2)).then((code) => process.exit(code), (err) => {
    console.error(err.message);
    process.exit(1);
  });
}

module.exports = {addressesOf, insideRepository};
