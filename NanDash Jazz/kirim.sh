#!/bin/bash
# Kirim commit terakhir ke GitHub (nanexbrx/NanDash). Semua isi repo ini masuk ke folder "NanDash Jazz";
# isi akar-repo/ (README dan GitHub Actions) menjadi akar repo di sana. Berkas di laptop tidak dipindah.
# Pakai: git commit dulu, lalu ./kirim.sh
set -euo pipefail
cd "$(dirname "$0")"
REMOTE=${REMOTE:-nandash}
[ -z "$(git status --porcelain)" ] || { echo "Masih ada perubahan yang belum di-commit." >&2; exit 1; }
if git ls-files | grep -qE '(^|/)(goldendash\.keystore|\.keystore-pass)$|\.keystore$|\.jks$'; then
    echo "Kunci tanda tangan ikut di Git; batal." >&2; exit 1
fi
git fetch -q "$REMOTE"
export GIT_INDEX_FILE=$(git rev-parse --git-dir)/index-kirim
rm -f "$GIT_INDEX_FILE"
git read-tree HEAD:akar-repo
git read-tree --prefix="NanDash Jazz/" HEAD
git rm -rq --cached "NanDash Jazz/akar-repo"
tree=$(git write-tree)
rm -f "$GIT_INDEX_FILE"
unset GIT_INDEX_FILE
parent=$(git rev-parse -q --verify "refs/remotes/$REMOTE/main" || true)
if [ -n "$parent" ] && [ "$(git rev-parse "$parent^{tree}")" = "$tree" ]; then echo "GitHub sudah sama."; exit 0; fi
commit=$(git log -1 --format=%B | git commit-tree "$tree" ${parent:+-p "$parent"})
git push "$REMOTE" "$commit:refs/heads/main"
