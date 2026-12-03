import csv, sys
K = (0.2, 0.27, 0.1, 0.22)
NEW = (25, 20, 100 / 3, 25)
OLD = (14, 17, 26, 16)
rows = {}
for r in csv.reader(open(sys.argv[1], encoding='utf-8'), delimiter=';'):
    if not r or r[0].startswith('#'):
        continue
    kcal = float(r[2]); g = [float(x) for x in r[3:7]]
    w = float(r[9] or 0) or float(r[8] or 0)
    rows[r[0]] = dict(kcal=kcal, g=g, u=[g[i] * K[i] for i in range(4)], w=w, cat=r[11], src=r[1], raw=r)

print('Странности: ккал на 100 г > 900, или < 5 ккал при составе, или ккал не сходятся с БЖУ (> ±35 %):')
for i, r in rows.items():
    p, f, c, v = r['g']
    calc = p * 4 + f * 9 + c * 4
    d = r['kcal'] / r['w'] * 100 if r['w'] > 0 else 0
    bad = []
    if d > 900: bad.append(f'{d:.0f} ккал/100 г')
    if r['kcal'] < 5 and (p + f + c) > 1: bad.append('почти 0 ккал при составе')
    if calc > 20 and abs(r['kcal'] - calc) / calc > 0.35 and r['cat'] != '-': bad.append(f'ккал {r["kcal"]:.0f} vs по БЖУ {calc:.0f}')
    if bad: print(f'  {i:45s} {r["src"]:6s} ' + '; '.join(bad))

MENUS = {
    'Сытный день (2 мясных + хлеб + суп + яблоко)': ['farmersdelight:steak_and_potatoes', 'farmersdelight:beef_stew', 'minecraft:bread',
                                                    'farmersdelight:vegetable_soup', 'minecraft:apple'],
    'Обычный (2 мясных + хлеб)': ['farmersdelight:steak_and_potatoes', 'farmersdelight:beef_stew', 'minecraft:bread'],
    'Ленивый (3 жареных стейка)': ['minecraft:cooked_beef'] * 3,
    'Хлеб и картошка (4 хлеба + 4 картошки)': ['minecraft:bread'] * 4 + ['minecraft:baked_potato'] * 4,
    'Паста + рис + салат + суп': ['farmersdelight:pasta_with_meatballs', 'farmersdelight:fried_rice', 'farmersdelight:mixed_salad',
                                  'farmersdelight:vegetable_soup', 'minecraft:bread'],
}
print('\nМеню за RP-сутки: ккал | Б Ж У В (новый расход 25 20 33 25, старый 14 17 26 16)')
for name, items in MENUS.items():
    kc = sum(rows[i]['kcal'] for i in items)
    u = [sum(rows[i]['u'][k] for i in items) for k in range(4)]
    mark = lambda k: '' if u[k] >= NEW[k] else ('*' if u[k] >= OLD[k] else '!')
    print(f'  {name:45s} {kc:5.0f} | ' + ' '.join(f'{u[k]:5.1f}{mark(k):1s}' for k in range(4)))
print('  (* — хватает только на старый расход, ! — не хватает даже на старый)')
