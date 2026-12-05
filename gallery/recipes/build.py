# Галерея «Кулинария — еда» (docs/13): все 718 видов еды сборки, карточка на блюдо, флаги проблем docs/12–13,
# рецепты блюда внутри карточки, вопросы docs/13 §7. Отметки Алекса — на блюдо (id предмета).
# Данные: сервер аудита (../../../Pack Audit/kbju_server: audit_trace.txt, mods — Culinary 1.1.0, состав как в 1.2.1),
# docs/reference/kbju_2026-11-29.csv — как было на живом сервере до 1.0.1. Запуск: python build.py (нужен Pillow).
import collections, csv, glob, importlib.util, json, math, os, re, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
_s = importlib.util.spec_from_file_location('gb', os.path.join(HERE, 'build_lib.py'))
gb = importlib.util.module_from_spec(_s)
_s.loader.exec_module(gb)
SITE = gb.SITE

# ---- названия: наш ru_ru, ru_ru всех jar сервера, кэш, en_us jar; блюда-блоки Let's Do — по ключу *_block
RU, EN = {}, {}
for j in sorted(glob.glob(os.path.join(gb.SRV, 'mods', '*.jar'))):
    try:
        z = zipfile.ZipFile(j)
    except Exception:
        continue
    for n in z.namelist():
        if re.match(r'assets/[^/]+/lang/(ru_ru|en_us)\.json$', n):
            try:
                (RU if 'ru_ru' in n else EN).update(json.loads(z.read(n).decode('utf-8-sig')))
            except Exception:
                pass
RU.update(gb.D['ru'])
RU.update(gb.LANG)

# ---- теги предметов сервера (кэш галереи старше и не знает части тегов): плоские списки предметов
RAW_TAGS = collections.defaultdict(list)
TAG_JARS = sorted(glob.glob(os.path.join(gb.SRV, 'mods', '*.jar'))) +     glob.glob(os.path.join(gb.SRV, 'libraries', 'net', 'minecraftforge', 'forge', '*', '*-universal.jar')) +     glob.glob(os.path.join(gb.SRV, 'libraries', 'net', 'minecraft', 'server', '*', '*-extra.jar'))
for j in TAG_JARS:
    try:
        z = zipfile.ZipFile(j)
    except Exception:
        continue
    for n in z.namelist():
        m = re.match(r'(?:.*resourcepacks/[^/]+/)?data/([^/]+)/tags/items/(.+)\.json$', n)
        if m:
            try:
                vals = json.loads(z.read(n).decode('utf-8-sig')).get('values', [])
            except Exception:
                continue
            RAW_TAGS[m.group(1) + ':' + m.group(2)] += [v if isinstance(v, str) else v.get('id', '') for v in vals]


def flat(t, seen=()):
    out = []
    for v in RAW_TAGS.get(t, []) or gb.D['tags'].get(t, []):
        if v.startswith('#'):
            if v[1:] not in seen:
                out += flat(v[1:], seen + (t,))
        elif v not in out:
            out.append(v)
    return out


gb.D['tags'] = {t: flat(t) for t in set(RAW_TAGS) | set(gb.D['tags'])}


def name(i):
    """(название, есть ли перевод у самого предмета)."""
    if ':' not in i:
        return i, True
    ns, p = i.split(':', 1)
    p = p.replace('/', '.')
    keys = [f'item.{ns}.{p}', f'block.{ns}.{p}']
    for d in (RU, EN, gb.D['en']):
        for k in keys:
            if k in d:
                return d[k].replace('§c', ''), d is RU
    for d in (RU, EN):
        if f'block.{ns}.{p}_block' in d:
            return d[f'block.{ns}.{p}_block'], False
    return p, False


def nm(i):
    return name(i)[0]


# ---- таблицы состава
K = gb.K


def trace(path, cols):
    t = {}
    for r in csv.reader(open(path, encoding='utf-8'), delimiter=';'):
        if r and not r[0].startswith('#'):
            t[r[0]] = {c: r[i] if i < len(r) else '' for c, i in cols.items()}
    return t


A = trace(os.path.join(gb.SRV, 'audit_trace.txt'),
          dict(src=1, kcal=2, P=3, F=4, C=5, V=6, gt=8, gr=9, cat=11, rid=14, cnt=15))
OLD = trace(os.path.join(gb.ROOT, 'docs', 'reference', 'kbju_2026-11-29.csv'), dict(kcal=2))
FOOD = {k: v for k, v in A.items() if v['cat'] not in ('-', '')}


def f(x):
    try:
        return float(x or 0)
    except ValueError:
        return 0.0


# ---- сытость и укусы (как в tools/casual/review.py и docs/12 §1)
def sat(kcal, g, P):
    if kcal <= 0:
        return 0
    d = kcal / g if g > 0 else float('nan')
    m = 1 if not (d > 0) else min(2.0, max(0.45, (1.2 / d) ** 0.5))
    return 100 * 0.8 / 2000 * kcal * m * (1 + 0.5 * max(0, 4 * P / kcal - 0.2))


def bites(kcal, g, P, per):
    by_mass = math.ceil(g / per - 1e-9) if g > 0 else 1
    return max(1, min(16, max(round(sat(kcal, g, P) / 12.5), by_mass)))


# ---- группы: по названию ждём одно (docs/12 §4)
# Первое совпадение выигрывает: сладкое, потом вид блюда, потом продукт. en — по частям id, ru — по началу слова.
WORDS = [('sweet', r'cake|cheesecake|cookie|mousse|candy|chocolate|jam|gingerbread|wafer|sweetish|fudge|toffee',
          r'торт|чизкейк|печенье|мусс|конфет|шоколад|варень|прян|вафел|леденц|карамел'),
         ('fruit', r'fruit', r'фрукт'),
         ('meat', r'burger|steak|sausage', r'бургер|чизбургер|стейк|колбас'),
         ('grain', r'pasta|noodles?|rice|porridge|bread|grits', r'паст[аыу]\b|лапш|рис\b|каш[аи]\b|хлеб'),
         ('vegetables', r'salad', r'салат'),
         ('dairy', r'cheese|milk', r'сыр(?:н|\b)|молок|молоч'),
         ('fish', r'fish', r'рыб(?!к)'),
         ('meat', r'chicken', r'кур(?:иц|ин)')]


def want_group(i, title):
    en = re.split(r'[:_/]', i.lower())
    ru = title.lower()
    for want, e, r in WORDS:
        if any(re.fullmatch(e, w) for w in en) or re.search(r'(?:^|[\s-])(?:' + r + ')', ru):
            return want, ru
    return None


# ---- рецепты
R = gb.all_recipes()


def tag_ing(x, text=''):
    """Части рецепта: тег показываем первым предметом тега по-русски и «или др.»."""
    alts = gb.ids(x)
    items = [a for a in alts if not a.startswith('#')]
    tag = alts[0][1:] if alts and alts[0].startswith('#') else ''
    if tag and not items:   # пустой для нас тег вида forge:crops/carrot — угадываем minecraft:carrot
        guess = 'minecraft:' + tag.split('/')[-1].split(':')[-1]
        if guess in A or f"item.minecraft.{guess.split(':')[1]}" in RU:
            items = [guess]
    shown = items[0] if items else (alts[0] if alts else '?')
    label = nm(shown) if ':' in shown and not shown.startswith('#') else (tag.split(':')[-1] if tag else shown)
    if tag:
        label += ' или др.'
    img = gb.sprite(shown) if ':' in shown and not shown.startswith('#') else ''
    return {'name': label, 'img': img, 'n': text, 'tag': tag}


def parts(j):
    if j.get('type') == 'rpcraft:grid':
        out = []
        for p in j['parts']:
            n = f"{p['damage']} г" if p.get('damage') else (f"{p['min']}–{p['max']}" if p.get('max', 0) > p.get('min', 1) else f"×{p.get('min', 1)}")
            if p.get('optional'):
                n += ' по желанию'
            out.append(tag_ing(p['ingredient'], n))
        return out
    raw = raw_parts(j)
    cnt, order = {}, []
    for x in raw:
        k = json.dumps(x, sort_keys=True)
        if k not in cnt:
            order.append((k, x))
        cnt[k] = cnt.get(k, 0) + 1
    return [tag_ing(x, f'×{cnt[k]}') for k, x in order]


def raw_parts(j):
    if j.get('type') == 'rpcraft:grid':
        raw = []
        for p in j['parts']:
            if not p.get('optional') and not p.get('damage'):
                raw += [p['ingredient']] * p.get('min', 1)
        return raw
    if 'ingredients' in j:
        raw = j['ingredients']
    elif 'pattern' in j:
        raw = [j['key'].get(ch) for row in j['pattern'] for ch in row if ch != ' ']
    elif 'ingredient' in j:
        raw = [j['ingredient']]
    elif 'input' in j:
        raw = [j['input']]
    else:
        raw = []
    return [x for x in (raw if isinstance(raw, list) else [raw]) if x is not None]


def by_parts(j, n):
    """Ккал на штуку по сумме частей (медиана по вариантам тега). None — если часть неизвестна."""
    tot = 0
    for x in raw_parts(j):
        vals = sorted(f(A[i]['kcal']) for i in gb.ids(x) if not i.startswith('#') and i in A)
        if not vals:
            return None
        tot += vals[len(vals) // 2]
    return round(tot / max(1, n)) if tot > 0 else None


HOT = ('minecraft:smoking', 'minecraft:campfire_cooking')   # то же, что печь
rec = collections.defaultdict(list)
for rid, j in R.items():
    res = [(i, n) for i, n in gb.results(j) if isinstance(i, str) and i in FOOD]
    if not res or j.get('type', '') in HOT:
        continue
    out, n = res[0]
    status = 'kitchen' if rid.startswith('rpculinary:kitchen/') else 'ours' if rid.startswith('rpculinary:') else 'mod'
    rec[out].append({'id': rid, 'station': gb.STATION.get(j.get('type', ''), j.get('type', '')), 'status': status,
                     'n': n, 'parts': parts(j), 'kcal': by_parts(j, n)})

# ---- блюда
dishes = []
for i, e in FOOD.items():
    title, tr = name(i)
    kcal, P = f(e['kcal']), f(e['P'])
    g = f(e['gr']) or f(e['gt'])
    rs = sorted(rec.get(i, []), key=lambda r: (r['status'] == 'kitchen', r['station']))
    main = e['rid'] or ''
    for r in rs:
        r['main'] = r['id'] == main
    flags = []
    if g <= 0:
        flags.append('noweight')
    b250, b100 = bites(kcal, g, P, 250), bites(kcal, g, P, 100)
    if b250 == 1 and g >= 150:
        flags.append('onebite')
    wg = want_group(i, title)
    if wg and e['cat'] in ('meat', 'fish') and wg[0] in ('grain', 'vegetables', 'dairy'):
        wg = None   # мясо и рыба от 20 % — так задумано (docs/12 §4)
    if wg and e['cat'] != wg[0]:
        flags.append('group')
    live = [r for r in rs if r['status'] != 'kitchen' and r['kcal']]
    if kcal > 0 and any(abs(r['kcal'] / kcal - 1) > 0.35 for r in live):
        flags.append('recipes')
    if g > 0 and kcal / g * 100 > 600:
        flags.append('dense')
    if not tr:
        flags.append('noname')
    if g >= 1000 and e['cat'] in ('meat', 'fish') and kcal >= 1000:
        flags.append('carcass')
    dishes.append({'id': i, 'name': title, 'img': gb.sprite(i), 'mod': i.split(':')[0], 'src': e['src'], 'cat': e['cat'],
                   'want': wg[0] if wg and e['cat'] != wg[0] else '', 'kcal': round(kcal),
                   'old': round(f(OLD[i]['kcal'])) if i in OLD else None, 'g': round(g),
                   'u': [round(f(e[k]) * K[x], 1) for x, k in enumerate('PFCV')], 'b250': b250, 'b100': b100,
                   'sat': round(sat(kcal, g, P)), 'cnt': int(f(e['cnt']) or 1), 'main': main, 'flags': flags, 'recipes': rs})

# двойники: одно и то же название у разных предметов (томатный суп трёх модов)
twins = collections.defaultdict(list)
for d in dishes:
    twins[re.sub(r'\s+', ' ', d['name'].lower().strip())].append(d)
for k, ds in twins.items():
    if len(ds) > 1:
        vals = [x['kcal'] for x in ds]
        for d in ds:
            d['twins'] = [x['id'] for x in ds if x is not d]
            if max(vals) > 1.35 * max(1, min(vals)):
                d['flags'].append('twins')

dishes.sort(key=lambda d: (d['name'].lower(), d['id']))
json.dump({'dishes': dishes}, open(os.path.join(SITE, 'data', 'dishes.json'), 'w', encoding='utf-8'), ensure_ascii=False)
old = os.path.join(SITE, 'data', 'cards.json')
if os.path.exists(old):
    os.remove(old)
c = collections.Counter(x for d in dishes for x in d['flags'])
print(len(dishes), 'блюд,', sum(len(d['recipes']) for d in dishes), 'рецептов;', dict(c))
