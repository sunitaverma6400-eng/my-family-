#!/data/data/com.termux/files/usr/bin/bash
# Stark Family M26: ek hi script. Usage: bash push_m26.sh [zip_path] [repo_dir]
# Default zip: ~/storage/downloads ka sabse naya stark-family-m26*.zip ; default repo: ~/stark-family2
set -euo pipefail
ZIP="${1:-}"
if [ -z "$ZIP" ]; then
  ZIP="$(ls -t "$HOME"/storage/downloads/stark-family-m26*.zip 2>/dev/null | head -1 || true)"
fi
REPO="${2:-$HOME/stark-family2}"
pkg install -y git unzip >/dev/null 2>&1 || true
[ -n "$ZIP" ] && [ -f "$ZIP" ] || { echo "ZIP नहीं मिला। termux-setup-storage चलाइए, zip को Downloads में रखिए, या पूरा रास्ता दीजिए।"; exit 1; }
echo "ZIP: $ZIP"
if [ ! -d "$REPO/.git" ]; then
  read -r -p "GitHub repo का URL (https://github.com/<user>/<repo>.git): " URL
  git clone "$URL" "$REPO"
fi
cd "$REPO"
git checkout -B main >/dev/null 2>&1 || true
# safety: pehle purane code ka tag, taaki M23 par wapas ja sako
git tag -f pre-m26 >/dev/null 2>&1 || true
TMP="$(mktemp -d)"; unzip -oq "$ZIP" -d "$TMP"
# naye files purane ke upar; debug.keystore aur zip me na hone wali files same rehti hain
cp -a "$TMP"/. "$REPO"/; rm -rf "$TMP"
git config user.name >/dev/null 2>&1 || git config user.name "stark-user"
git config user.email >/dev/null 2>&1 || git config user.email "stark-user@users.noreply.github.com"
git add -A
if git diff --cached --quiet; then
  echo "कुछ नया नहीं।"
else
  git commit -m "M26: 21 more tools (91 total): briefing, translate, currency, calls/SMS, scan, vault, schedule, home; relay m26"
fi
git push -u origin main
git push -f origin pre-m26 >/dev/null 2>&1 || true
echo "✅ Push हो गया।"
echo "1) GitHub > Actions: APK build हरा होने तक रुकिए (fail हो तो log भेजिए)।"
echo "2) ⚠ is baar RELAY BHI BADLA hai (m26): Render par redeploy karo (Manual Deploy > Deploy latest commit). Phir https://<tumhara-relay>/health me version m26 dikhna chahiye."
echo "3) APK lagaiye (1.17.0): Dashboard > 🧰 me 91 tool. Setup me Call-log aur SMS ki anumati dena na bhoolna. Poori jaanch-list CHANGELOG ke M26 me hai."
echo "4) M25 par wapas jana ho to: git reset --hard pre-m26 && git push -f origin main  (relay ko bhi Render par redeploy karna padega)"
