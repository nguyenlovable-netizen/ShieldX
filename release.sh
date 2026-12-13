#!/usr/bin/env bash
# Dùng: ./release.sh [patch|minor|major|1.2.3] ["ghi chú"]
# Tự tăng version, commit, gắn tag, push -> GitHub Actions build + phát hành -> app tự báo cập nhật.
set -euo pipefail
cd "$(dirname "$0")"

cur=$(grep '^VERSION_NAME=' version.properties | cut -d= -f2)
code=$(grep '^VERSION_CODE=' version.properties | cut -d= -f2)
IFS=. read -r MA MI PA <<<"$cur"

case "${1:-patch}" in
  major) new="$((MA+1)).0.0" ;;
  minor) new="$MA.$((MI+1)).0" ;;
  patch) new="$MA.$MI.$((PA+1))" ;;
  [0-9]*) new="$1" ;;
  *) echo "Dùng: $0 [patch|minor|major|x.y.z] [\"ghi chú\"]"; exit 1 ;;
esac
note="${2:-Bản $new}"

printf 'VERSION_NAME=%s\nVERSION_CODE=%s\n' "$new" "$((code+1))" > version.properties
git add -A
git commit -m "release: v$new – $note"
git tag -a "v$new" -m "$note"
git push origin "$(git rev-parse --abbrev-ref HEAD)" "v$new"
echo "✔ v$new ($((code+1))) đã đẩy lên GitHub. Theo dõi: gh run watch"
