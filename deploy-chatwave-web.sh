#!/usr/bin/env bash
set -euo pipefail

PROJECT_ID="gen-lang-client-0334424259"

echo "=== ChatWave Backend & Desktop Web Deployer ==="
if ! command -v firebase >/dev/null 2>&1; then
  echo "Installing Firebase CLI..."
  npm install -g firebase-tools
fi

echo "1) Checking Firebase login..."
if ! firebase projects:list >/dev/null 2>&1; then
  if [ -n "${CLOUD_SHELL:-}" ] || [ -z "${DISPLAY:-}" ]; then
    firebase login --no-localhost
  else
    firebase login
  fi
fi

echo "2) Deploying Web Companion Hosting (live URL)..."
firebase deploy --only hosting --project "$PROJECT_ID"

echo "3) Deploying Storage rules (if Firebase Storage is enabled)..."
firebase deploy --only storage --project "$PROJECT_ID" || echo "Skipped Storage rules (enable Firebase Storage in Console -> Get Started, then re-run)."

echo "4) Installing Cloud Functions dependencies & deploying (requires Blaze plan)..."
(cd functions && npm install) && firebase deploy --only functions --project "$PROJECT_ID" || echo "Skipped Cloud Functions (requires Blaze plan; Hosting is already live!)."

echo ""
echo "DONE! Desktop Web Companion is live at:"
echo "https://${PROJECT_ID}.web.app"
