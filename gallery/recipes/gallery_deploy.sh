#!/usr/bin/env bash
# Галерея «Кулинария — рецепты» (docs/11 запрос 5) на хабе галерей (../../../Gallery Hub).
#   python build.py                    — собрать site/ (данные — сервер аудита Pack Audit/kbju_server)
#   bash gallery_deploy.sh push        — выгрузить site/ (отметки не трогаются)
#   bash gallery_deploy.sh pull        — забрать отметки в review.json
#   bash gallery_deploy.sh link        — ссылки с ключом
set -euo pipefail
cd "$(dirname "$0")"
HUB="../../../Gallery Hub/deploy.sh"
case "${1:-}" in
push) bash "$HUB" push culinary_recipes "$PWD/site" ;;
pull) bash "$HUB" pull culinary_recipes review "$PWD/review.json" ;;
link) bash "$HUB" link ;;
*) sed -n 2,6p "$0"; exit 1 ;;
esac
