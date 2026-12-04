# Полная проверка еды и рецептов (04.12, docs/12): вес, укусы, сытость, калории рецепта против таблицы, группы.
# Данные: сервер аудита (Pack Audit/kbju_server: audit_trace.txt, mods), галерея (gallery/recipes/build.py: all_recipes).
# Запуск: python review.py > ../../docs/reference/review_2026-12-04.txt
import csv, json, math, os, sys, collections
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, '..', '..'))
sys.path.insert(0, os.path.join(ROOT, 'gallery', 'recipes'))
import importlib.util
spec = importlib.util.spec_from_file_location('gb', os.path.join(ROOT, 'gallery', 'recipes', 'build_lib.py'))
gb = importlib.util.module_from_spec(spec); spec.loader.exec_module(gb)

A = {}
for r in csv.reader(open(os.path.join(gb.SRV, 'audit_trace.txt'), encoding='utf-8'), delimiter=';'):
    if not r or r[0].startswith('#'):
        continue
    g = float(r[9] or 0) or float(r[8] or 0)
    A[r[0]] = dict(id=r[0], src=r[1], kcal=float(r[2]), P=float(r[3]), F=float(r[4]), C=float(r[5]), V=float(r[6]), g=g,
                   gt=float(r[8] or 0), van=int(r[10]), cat=r[11], rid=r[14] if len(r) > 14 else '')
FOOD = {k: v for k, v in A.items() if v['cat'] not in ('-', '')}

def sat(e):
    k = e['kcal']
    if k <= 0:
        return 0
    d = k / e['g'] if e['g'] > 0 else float('nan')
    m = 1 if not (d > 0) else min(2.0, max(0.45, (1.2 / d) ** 0.5))
    prot = 1 + 0.5 * max(0, 4 * e['P'] / k - 0.2)
    return 100 * 0.8 / 2000 * k * m * prot

def bites(e):
    s = sat(e)
    by_sat = round(s / 12.5)
    by_mass = math.ceil(e['g'] / 250 - 1e-9) if e['g'] > 0 else 1
    return max(1, min(16, max(by_sat, by_mass)))

name = gb.name
out = []
P = out.append

# ---- 1. вес
now = [e for e in FOOD.values() if e['g'] <= 0]
P(f'## 1. Еда без веса: {len(now)} из {len(FOOD)} (укусы — только по сытости, стак не по весу, подсказка без веса)')
for e in sorted(now, key=lambda e: -e['kcal'])[:80]:
    P(f"  {e['id']:48s} {name(e['id'])[:30]:30s} {e['src']:6s} {e['kcal']:6.0f} ккал  {e['cat']}")

# ---- 2. укусы и сытость
P('\n## 2. Укусы и сытость: подозрительное')
for e in sorted(FOOD.values(), key=lambda e: e['id']):
    b, s = bites(e), sat(e)
    why = []
    if b == 1 and e['kcal'] >= 350: why.append('1 укус на сытное')
    if b >= 12: why.append(f'{b} укусов')
    if s >= 80: why.append(f'сытость {s:.0f} %')
    if e['g'] > 0 and e['kcal'] / e['g'] * 100 > 600: why.append(f"{e['kcal']/e['g']*100:.0f} ккал/100 г")
    if why:
        P(f"  {e['id']:48s} {name(e['id'])[:28]:28s} {e['kcal']:6.0f} ккал {e['g']:5.0f} г  укусов {b:2d}  +{s:3.0f} %  — {', '.join(why)}")

# ---- 3. калории рецепта против таблицы
R = gb.all_recipes()
def ing_kcal(x):
    ids = gb.ids(x)
    vals = [A[i]['kcal'] for i in ids if not i.startswith('#') and i in A]
    return (sorted(vals)[len(vals) // 2] if vals else None), ids[:1]
P('\n## 3. Рецепт даёт по составу заметно не то, что пишет таблица (|разница| > 35 %; таблица считает по одному рецепту блюда)')
rows = []
for rid, j in R.items():
    res = gb.results(j)
    res = [(i, n) for i, n in res if isinstance(i, str) and i in FOOD]
    if not res:
        continue
    out_id, n = res[0]
    t = j.get('type', '')
    if t in ('minecraft:smoking', 'minecraft:campfire_cooking', 'minecraft:smelting'):
        continue
    raw = []
    if t == 'rpcraft:grid':
        for p in j['parts']:
            if p.get('optional') or p.get('damage'):
                continue
            raw += [p['ingredient']] * p.get('min', 1)
    elif 'ingredients' in j:
        raw = j['ingredients']
    elif 'pattern' in j:
        raw = [j['key'].get(ch) for row in j['pattern'] for ch in row if ch != ' ']
    if not raw:
        continue
    tot, unk = 0, 0
    for x in raw:
        if x is None:
            continue
        k, _ = ing_kcal(x)
        if k is None: unk += 1
        else: tot += k
    if unk or tot <= 0:
        continue
    per = tot / max(1, n)
    tab = FOOD[out_id]['kcal']
    if tab > 0 and abs(per / tab - 1) > 0.35:
        rows.append((abs(per / tab - 1), out_id, rid, per, tab, FOOD[out_id]['rid']))
for d, o, rid, per, tab, chosen in sorted(rows, reverse=True)[:120]:
    P(f"  {name(o)[:26]:26s} {rid:55s} по рецепту {per:6.0f}  в таблице {tab:6.0f}  (таблица по {chosen})")

# ---- 4. группы еды
WORDS = [('soup', 'суп', None), ('stew', 'рагу', None), ('salad', 'салат', 'vegetables'), ('pie', 'пирог', None),
         ('cake', 'торт', 'sweet'), ('cookie', 'печенье', 'sweet'), ('bread', 'хлеб', 'grain'), ('burger', 'бургер', 'meat'),
         ('sandwich', 'сэндвич', None), ('steak', 'стейк', 'meat'), ('porridge', 'каша', 'grain'), ('rice', 'рис', 'grain'),
         ('pasta', 'паста', 'grain'), ('pizza', 'пицца', None), ('cheese', 'сыр', 'dairy'), ('milk', 'молок', 'dairy'),
         ('fish', 'рыб', 'fish'), ('chicken', 'кур', 'meat'), ('sausage', 'колбас', 'meat'), ('jam', 'варень', 'sweet'),
         ('candy', 'конфет', 'sweet'), ('chocolate', 'шоколад', 'sweet')]
P('\n## 4. Группы еды: по названию ждём одно, в таблице другое (проверить глазами)')
for e in sorted(FOOD.values(), key=lambda e: e['id']):
    n = (e['id'] + ' ' + name(e['id'])).lower()
    for en, ru, want in WORDS:
        if want and (en in n or ru in n) and e['cat'] != want:
            P(f"  {e['id']:48s} {name(e['id'])[:28]:28s} группа {e['cat']:10s} ждём {want} (по «{ru}»)")
            break
cnt = collections.Counter(e['cat'] for e in FOOD.values())
P('\n## 4б. Сколько еды в каждой группе: ' + ', '.join(f'{k} {v}' for k, v in cnt.most_common()))
for c in ['dairy', 'eggs', 'mushrooms']:
    P(f'  {c}: ' + ', '.join(name(e['id'])[:22] for e in FOOD.values() if e['cat'] == c))
print('\n'.join(out))
