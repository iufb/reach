#!/usr/bin/env bash
# Скачивает debug APK из последнего успешного прогона CI для текущей ветки и ставит на устройство.
# Локально ничего не собираем (docs/adr/0001-ci-only-builds.md).
# Требуется: gh (авторизован), adb, подключённое устройство или эмулятор.
#
# Использование: [PARTS=32] scripts/install-apk.sh [--testdc | --release-testdc] [ветка]
#   --testdc  поставить сборку на тестовых серверах Telegram («Reach Test», рядом с основной)
#   --release-testdc  то же на test DC, но release со включённым R8 (ставится поверх --testdc)
#   без флага — debug-сборка «Reach Dev» (io.github.iufb.reach.debug, ADR-0014)
set -euo pipefail

artifact=reach-debug
case "${1:-}" in
  --testdc) artifact=reach-testdc; shift ;;
  --release-testdc) artifact=reach-release-testdc; shift ;;
esac

branch="${1:-$(git rev-parse --abbrev-ref HEAD)}"

command -v gh >/dev/null || { echo "Ошибка: нужен gh (https://cli.github.com)" >&2; exit 1; }
command -v adb >/dev/null || { echo "Ошибка: нужен adb (Android SDK platform-tools)" >&2; exit 1; }

devices=$(adb devices | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')
[ "$devices" -ge 1 ] || { echo "Ошибка: нет подключённого устройства (adb devices)" >&2; exit 1; }

run=$(gh run list --workflow Android --branch "$branch" --status success --limit 1 \
  --json databaseId,headSha,createdAt --jq '.[0] // empty | "\(.databaseId) \(.headSha[0:7]) \(.createdAt)"')
[ -n "$run" ] || { echo "Ошибка: нет успешного прогона CI для ветки '$branch'" >&2; exit 1; }
read -r run_id sha created <<<"$run"

head=$(git rev-parse --short=7 "origin/$branch" 2>/dev/null || true)
[ -z "$head" ] || [ "$head" = "$sha" ] || echo "Внимание: последний успешный прогон собран из $sha, а origin/$branch — $head"

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Хранилище артефактов GitHub (Azure Blob) бывает медленным на одно соединение — ~20 КБ/с, и
# `gh run download` обрывается по таймауту. Поэтому zip качаем кусками в PARTS потоков (Range),
# каждый кусок докачивается при обрыве. Не вышло — запасной путь через gh.
PARTS=${PARTS:-32}

parallel_download() {
  local id url size chunk i s e
  id=$(gh api "repos/{owner}/{repo}/actions/runs/$run_id/artifacts" \
    --jq ".artifacts[] | select(.name == \"$artifact\") | .id") || return 1
  [ -n "$id" ] || return 1
  # API отвечает редиректом на подписанную ссылку в хранилище; токен ей не нужен
  url=$(curl -fsS -o /dev/null -w '%{redirect_url}' -H "Authorization: Bearer $(gh auth token)" \
    "https://api.github.com/repos/$(gh repo view --json nameWithOwner --jq .nameWithOwner)/actions/artifacts/$id/zip") || return 1
  [ -n "$url" ] || return 1
  size=$(curl -fsSI "$url" | awk 'tolower($1) == "content-length:" { print $2 }' | tr -d '\r')
  [ -n "$size" ] && [ "$size" -gt 0 ] || return 1
  echo "Размер $((size / 1048576)) МБ, $PARTS потоков"
  chunk=$(( (size + PARTS - 1) / PARTS ))
  for i in $(seq 0 $((PARTS - 1))); do
    s=$((i * chunk)); e=$((s + chunk - 1)); [ "$e" -lt "$size" ] || e=$((size - 1))
    [ "$s" -le "$e" ] || continue
    (
      part="$tmp/part.$i"; want=$((e - s + 1)); : > "$part"
      for _ in $(seq 1 30); do
        have=$(wc -c < "$part" | tr -d ' ')
        [ "$have" -lt "$want" ] || exit 0
        # Докачка с места обрыва: дописываем недостающий хвост куска
        curl -fs --max-time 120 -r "$((s + have))-$e" "$url" >> "$part" || sleep 1
      done
      exit 1
    ) &
  done
  wait || true
  for i in $(seq 0 $((PARTS - 1))); do [ -f "$tmp/part.$i" ] && cat "$tmp/part.$i"; done > "$tmp/artifact.zip"
  rm -f "$tmp"/part.*
  [ "$(wc -c < "$tmp/artifact.zip" | tr -d ' ')" -eq "$size" ] || return 1
  unzip -q -o "$tmp/artifact.zip" -d "$tmp" && rm -f "$tmp/artifact.zip"
}

echo "Скачиваю $artifact: ветка $branch, коммит $sha ($created), run $run_id"
if ! parallel_download; then
  echo "Многопоточная загрузка не удалась — качаю через gh run download"
  rm -rf "${tmp:?}"/*
  gh run download "$run_id" --name "$artifact" --dir "$tmp"
fi

# APK собираются по архитектурам (#440): берём тот, что под процессор устройства
abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')
apk=$(find "$tmp" -name "*$abi*.apk" | head -1)
[ -n "$apk" ] || apk=$(find "$tmp" -name '*.apk' | head -1)
[ -n "$apk" ] || { echo "Ошибка: в артефакте нет APK" >&2; exit 1; }

adb install -r "$apk"
echo "Готово."
