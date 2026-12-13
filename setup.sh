#!/usr/bin/env bash
# Chạy 1 lần: tạo repo GitHub + khóa ký + secrets + phát hành v1.0.0
set -euo pipefail
cd "$(dirname "$0")"

command -v gh >/dev/null      || { echo "Thiếu GitHub CLI (Termux: pkg install gh | PC: https://cli.github.com)"; exit 1; }
command -v keytool >/dev/null || { echo "Thiếu JDK (Termux: pkg install openjdk-17)"; exit 1; }
command -v git >/dev/null     || { echo "Thiếu git"; exit 1; }
gh auth status >/dev/null 2>&1 || gh auth login

NAME="${1:-ShieldX}"
[ -d .git ] || git init -q -b main
git add -A
git commit -qm "ShieldX $(grep '^VERSION_NAME=' version.properties | cut -d= -f2)" || true

if ! git remote get-url origin >/dev/null 2>&1; then
  gh repo create "$NAME" --public --source=. --remote=origin --push
else
  git push -u origin HEAD
fi

mkdir -p keystore
if [ ! -f keystore/app.p12 ]; then
  PASS=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)
  keytool -genkeypair -storetype PKCS12 -keystore keystore/app.p12 -alias shieldx \
    -keyalg RSA -keysize 4096 -validity 36500 -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=ShieldX, O=Personal"
  echo "$PASS" > keystore/pass.txt
fi
PASS=$(cat keystore/pass.txt)

base64 < keystore/app.p12 | tr -d '\n' | gh secret set KEYSTORE_BASE64
gh secret set KS_PASS --body "$PASS"

echo
echo "⚠ SAO LƯU thư mục keystore/ (app.p12 + pass.txt). Mất khóa = người dùng không cập nhật được nữa."
echo

V=$(grep '^VERSION_NAME=' version.properties | cut -d= -f2)
git tag -a "v$V" -m "ShieldX v$V" 2>/dev/null || true
git push origin "v$V"
echo "✔ Đã đẩy tag v$V – xem tiến trình: gh run watch"
