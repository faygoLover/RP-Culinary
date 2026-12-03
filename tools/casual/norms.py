import csv, sys, statistics as st
from scipy.optimize import linprog

path = sys.argv[1]
K = (0.2, 0.27, 0.1, 0.22)          # ед. шкалы на г Б, Ж, У и на ед. витаминов
OLD = (14, 17, 26, 16)
NEW = (25, 20, 100 / 3, 25)
rows = []
for r in csv.reader(open(path, encoding='utf-8'), delimiter=';'):
    if not r or r[0].startswith('#'):
        continue
    iid, src, kcal, p, f, c, v = r[0], r[1], float(r[2]), float(r[3]), float(r[4]), float(r[5]), float(r[6])
    w = float(r[9] or 0) or float(r[8] or 0)
    cat = r[11]
    if kcal <= 0 or cat == '-':
        continue
    raw = 'raw' in iid or iid.split(':')[1] in ('beef', 'porkchop', 'chicken', 'mutton', 'rabbit', 'cod', 'salmon')
    rows.append(dict(id=iid, src=src, kcal=kcal, u=(p * K[0], f * K[1], c * K[2], v * K[3]), w=w, cat=cat, raw=raw))

eat = [r for r in rows if not r['raw']]
print('съедобных (без сырого мяса/рыбы):', len(eat))

print('\nМедиана ед. на 1000 ккал по видам (Б Ж У В) и ккал за штуку:')
cats = sorted({r['cat'] for r in eat})
for cat in cats:
    g = [r for r in eat if r['cat'] == cat]
    med = [st.median(r['u'][i] / r['kcal'] * 1000 for r in g) for i in range(4)]
    print(f"  {cat:11s} n={len(g):3d}  " + '  '.join(f'{x:5.1f}' for x in med) + f"   ккал/шт {st.median(r['kcal'] for r in g):5.0f}")

def lp(need, pool, label):
    c = [r['kcal'] for r in pool]
    A = [[-r['u'][i] for r in pool] for i in range(4)]
    b = [-x for x in need]
    res = linprog(c, A_ub=A, b_ub=b, bounds=[(0, None)] * len(pool), method='highs')
    picks = sorted(((x, r) for x, r in zip(res.x, pool) if x > 1e-3), key=lambda t: -t[0] * t[1]['kcal'])
    print(f"\n{label}: минимум {res.fun:.0f} ккал в RP-сутки")
    for x, r in picks[:8]:
        print(f"   {x:5.2f} × {r['id']} ({r['kcal']:.0f} ккал)")

lp(OLD, eat, 'Старый расход (14/17/26/16), любая еда')
lp(NEW, eat, 'Новый расход (25/20/33/25), любая еда')
dishes = [r for r in eat if r['src'] == 'RECIPE']
lp(NEW, dishes, 'Новый расход, только блюда по рецептам')

# «Обычный день»: ест что-то типичное, 2000 ккал — сколько единиц набирается при медианной плотности смеси
print('\nСредняя смесь всей готовой еды на 2000 ккал (медианы):')
tot = [st.median(r['u'][i] / r['kcal'] for r in eat) * 2000 for i in range(4)]
print('  Б Ж У В =', ' '.join(f'{x:.0f}' for x in tot), ' против нового расхода', ' '.join(f'{x:.0f}' for x in NEW))

def show(ids):
    for i in ids:
        m = [r for r in rows if r['id'] == i]
        if m:
            r = m[0]
            print(f"  {i:42s} {r['kcal']:6.0f} ккал {r['w']:5.0f} г  Б {r['u'][0]:5.1f} Ж {r['u'][1]:5.1f} У {r['u'][2]:5.1f} В {r['u'][3]:5.1f}")
print('\nПримеры:')
show(['minecraft:cooked_beef', 'minecraft:cooked_porkchop', 'minecraft:cooked_chicken', 'minecraft:cooked_cod', 'minecraft:bread',
      'farmersdelight:beef_stew', 'farmersdelight:vegetable_soup', 'farmersdelight:mixed_salad', 'minecraft:baked_potato',
      'minecraft:carrot', 'minecraft:apple', 'farmersdelight:cabbage', 'farmersdelight:steak_and_potatoes', 'farmersdelight:roast_chicken',
      'farmersdelight:fried_rice', 'farmersdelight:pasta_with_meatballs', 'minecraft:mushroom_stew', 'farmersdelight:cooked_rice'])
