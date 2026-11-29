# Датапак состава базовых продуктов: src/main/resources/data/rpculinary/rpculinary/nutrition/*.json и тег
# rpculinary:not_food — из tools/nutrition_spec.py (весь каталог пересоздаётся). Веса продуктов из спецификации берёт
# tools/gen_weights.py — запускать его следом. Запуск: python -I tools/gen_rules.py
import json, os, sys, glob
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import nutrition_spec as S

DATA = os.path.join(ROOT, 'src', 'main', 'resources', 'data', 'rpculinary')
OUT = os.path.join(DATA, 'rpculinary', 'nutrition')


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)
        f.write('\n')


for old in glob.glob(os.path.join(OUT, '*.json')):
    os.remove(old)
seen = {}
for r in S.RULES:
    for i in r['items']:
        assert i not in seen, f'{i}: и в {seen[i]}, и в {r["name"]}'
        seen[i] = r['name']
    o = {'items': r['items'], 'protein': r['p'], 'fat': r['f'], 'carbs': r['c'], 'vitamins': r['v']}
    if r.get('exempt'):
        o['exempt'] = True
    elif r['cat']:
        o['category'] = r['cat']
    if r.get('kcal') is not None:
        o['kcal'] = r['kcal']
    if r.get('raw') is not None:
        o['raw'] = r['raw']
    if r['per']:
        o['per_grams'] = r['per']
    write(os.path.join(OUT, r['name'] + '.json'), o)
write(os.path.join(DATA, 'tags', 'items', 'not_food.json'),
      {'replace': False, 'values': [{'id': i, 'required': False} for i in S.NOT_FOOD]})
print(len(S.RULES), 'rules,', len(seen), 'items,', len(S.NOT_FOOD), 'not food')
