#!/data/data/com.termux/files/usr/bin/bash
# Stark Family M17a: ek hi script. Usage: bash push_m17.sh [zip_path] [repo_dir]
# Default zip: ~/storage/downloads ka sabse naya stark-family-m21a*.zip ; default repo: ~/stark-family2
set -euo pipefail
ZIP="${1:-}"
if [ -z "$ZIP" ]; then
  ZIP="$(ls -t "$HOME"/storage/downloads/stark-family-m21a*.zip 2>/dev/null | head -1 || true)"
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
# safety: pehle purane code ka tag, taaki M16 par wapas ja sako
git tag -f pre-m21a >/dev/null 2>&1 || true
TMP="$(mktemp -d)"; unzip -oq "$ZIP" -d "$TMP"
# naye files purane ke upar; debug.keystore aur zip me na hone wali files same rehti hain
cp -a "$TMP"/. "$REPO"/; rm -rf "$TMP"
git config user.name >/dev/null 2>&1 || git config user.name "stark-user"
git config user.email >/dev/null 2>&1 || git config user.email "stark-user@users.noreply.github.com"
git add -A
if git diff --cached --quiet; then
  echo "कुछ नया नहीं।"
else
  git commit -m "M21a: offline fallback commands without AI"
fi
git push -u origin main
git push -f origin pre-m21a >/dev/null 2>&1 || true
echo "✅ Push हो गया।"
echo "1) GitHub > Actions: APK build हरा होने तक रुकिए (fail हो तो log भेजिए)।"
echo "2) इस बार relay बदला नहीं है (m20a ही रहेगा); सिर्फ़ APK नया है।"
echo "3) APK लगाइए; airplane mode में चैट में "5 मिनट का टाइमर" लिखकर परखिए।"
echo "4) M20a पर वापस जाना हो तो: git reset --hard pre-m21a && git push -f origin main"
