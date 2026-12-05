#!/data/data/com.termux/files/usr/bin/bash
# Stark Family M21d: ek hi script. Usage: bash push_m21d.sh [zip_path] [repo_dir]
# Default zip: ~/storage/downloads ka sabse naya stark-family-m21d*.zip ; default repo: ~/stark-family2
set -euo pipefail
ZIP="${1:-}"
if [ -z "$ZIP" ]; then
  ZIP="$(ls -t "$HOME"/storage/downloads/stark-family-m21d*.zip 2>/dev/null | head -1 || true)"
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
# safety: pehle purane code ka tag, taaki M21c par wapas ja sako
git tag -f pre-m21d >/dev/null 2>&1 || true
TMP="$(mktemp -d)"; unzip -oq "$ZIP" -d "$TMP"
# naye files purane ke upar; debug.keystore aur zip me na hone wali files same rehti hain
cp -a "$TMP"/. "$REPO"/; rm -rf "$TMP"
git config user.name >/dev/null 2>&1 || git config user.name "stark-user"
git config user.email >/dev/null 2>&1 || git config user.email "stark-user@users.noreply.github.com"
git add -A
if git diff --cached --quiet; then
  echo "कुछ नया नहीं।"
else
  git commit -m "M21d: relay keep-awake pings, numbers 1-99 and more time phrases"
fi
git push -u origin main
git push -f origin pre-m21d >/dev/null 2>&1 || true
echo "✅ Push हो गया।"
echo "1) GitHub > Actions: APK build हरा होने तक रुकिए (fail हो तो log भेजिए)।"
echo "2) इस बार relay भी बदला है (m21d): Render अपने-आप Deploy करेगा (Auto-Deploy बंद हो तो Manual Deploy दबाइए)। Logs में \"STARTUP keepalive every 60s\" दिखना चाहिए। APK भी नया है (1.12.3)।"
echo "3) APK लगाइए; 🛡 Security Center में 🔔 पंक्ति देखिए। पूरी जाँच-सूची CHANGELOG के M21d में है।"
echo "4) M21c पर वापस जाना हो तो: git reset --hard pre-m21d && git push -f origin main"
