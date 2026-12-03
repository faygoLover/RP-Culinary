# Галерея «Кулинария — рецепты» (docs/11 запрос 5): все рецепты еды сборки с составом до/после и отметками Алекса.
# Данные: сервер аудита (../../../Pack Audit/kbju_server: recipes.json, audit_trace.txt — после правок),
# docs/reference/kbju_2026-11-29.csv — как на живом сервере (1.0.0). Запуск: python build.py (нужен Pillow).
import csv, glob, io, json, os, zipfile
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, '..', '..'))
SRV = os.path.normpath(os.path.join(ROOT, '..', 'Pack Audit', 'kbju_server'))
SITE = os.path.join(HERE, 'site')
OLD_IMG = os.path.join(ROOT, 'gallery', 'site', 'img')
VAN = os.path.expandvars(r"%APPDATA%\ElyPrismLauncher\libraries\com\mojang\minecraft\1.20.1\minecraft-1.20.1-client.jar")
D = json.load(open(os.path.join(ROOT, 'gallery', 'cache', 'db.json'), encoding='utf-8'))
LANG = json.load(open(os.path.join(ROOT, 'src', 'main', 'resources', 'assets', 'rpculinary', 'lang', 'ru_ru.json'), encoding='utf-8'))
K = (0.2, 0.27, 0.1, 0.22)


def table(path):
    t = {}
    for r in csv.reader(open(path, encoding='utf-8'), delimiter=';'):
        if r and not r[0].startswith('#'):
            g = float(r[9] or 0) or float(r[8] or 0)
            t[r[0]] = dict(kcal=float(r[2]), u=[round(float(r[3 + i]) * K[i], 1) for i in range(4)], g=g, cat=r[11])
    return t


AFTER = table(os.path.join(SRV, 'audit_trace.txt'))
BEFORE = table(os.path.join(ROOT, 'docs', 'reference', 'kbju_2026-11-29.csv'))


def all_recipes():
    """Все рецепты сервера: jar модов, наш встроенный пак поверх (он же отключает чужие), датапаки мира. Условия
    forge:false и mod_loaded отсекаются."""
    import re
    mods_data, ours, other = {}, {}, {}
    present = set()
    for j in sorted(glob.glob(os.path.join(SRV, 'mods', '*.jar'))):
        try:
            z = zipfile.ZipFile(j)
        except Exception:
            continue
        for n in z.namelist():
            m = re.match(r'(?:.*resourcepacks/rpculinary_food/)?data/([^/]+)/recipes/(.+)\.json$', n)
            if n.startswith('data/'):
                present.add(n.split('/')[1])
            if not m:
                continue
            rid = m.group(1) + ':' + m.group(2)
            try:
                j2 = json.loads(z.read(n).decode('utf-8-sig'))
            except Exception:
                continue
            (ours if 'rpculinary_food/' in n else other).setdefault(rid, j2)
    for d in glob.glob(os.path.join(SRV, 'world', 'datapacks', '*')):
        if os.path.isdir(d):
            for f in glob.glob(os.path.join(d, 'data', '*', 'recipes', '**', '*.json'), recursive=True):
                rel = os.path.relpath(f, os.path.join(d, 'data')).replace(os.sep, '/')
                ns, _, path = rel.split('/', 2)
                try:
                    ours.setdefault(ns + ':' + path[:-5], json.load(open(f, encoding='utf-8-sig')))
                except Exception:
                    pass
    present |= {'minecraft', 'forge'}
    out = dict(other)
    out.update(ours)

    def ok(c):
        t = c.get('type')
        if t == 'forge:false':
            return False
        if t == 'forge:mod_loaded':
            return c.get('modid') in present
        if t == 'forge:not':
            return not ok(c.get('value', {}))
        if t == 'forge:and':
            return all(ok(x) for x in c.get('values', []))
        if t == 'forge:or':
            return any(ok(x) for x in c.get('values', []))
        return True
    return {k: v for k, v in out.items() if isinstance(v, dict) and all(ok(c) for c in v.get('conditions', []))}


R = all_recipes()

JARS = [VAN] + sorted(glob.glob(os.path.join(SRV, 'mods', '*.jar')))
_z = {}


def read(path):
    for j in JARS:
        z = _z.get(j) or _z.setdefault(j, zipfile.ZipFile(j))
        try:
            return z.read(path)
        except KeyError:
            continue
    return None


def tex_of(ref, depth=0):
    if depth > 6 or not ref:
        return None
    ns, p = ref.split(':', 1) if ':' in ref else ('minecraft', ref)
    b = read(f'assets/{ns}/models/{p}.json')
    if not b:
        return None
    try:
        m = json.loads(b.decode('utf-8-sig'))
    except Exception:
        return None
    t = m.get('textures', {})
    for k in ('layer0', 'all', 'top', 'side', 'particle'):
        if k in t and not str(t[k]).startswith('#'):
            return t[k]
    v = [x for x in t.values() if not str(x).startswith('#')]
    return v[0] if v else tex_of(m.get('parent'), depth + 1)


def sprite(i):
    f = i.replace(':', '__').replace('/', '_') + '.png'
    out = os.path.join(SITE, 'img', f)
    if os.path.exists(out):
        return 'img/' + f
    if os.path.exists(os.path.join(OLD_IMG, f)):
        open(out, 'wb').write(open(os.path.join(OLD_IMG, f), 'rb').read())
        return 'img/' + f
    ns, p = i.split(':', 1)
    t = tex_of(f'{ns}:item/{p}') or tex_of(f'{ns}:block/{p}')
    if not t:
        return ''
    tns, tp = t.split(':', 1) if ':' in t else ('minecraft', t)
    b = read(f'assets/{tns}/textures/{tp}.png')
    if not b:
        return ''
    from PIL import Image
    im = Image.open(io.BytesIO(b)).convert('RGBA')
    if im.height > im.width:
        im = im.crop((0, 0, im.width, im.width))
    im.save(out)
    return 'img/' + f


def name(i):
    ns, p = i.split(':', 1)
    for d in (LANG, D['ru'], D['en']):
        for k in (f'item.{ns}.{p.replace("/", ".")}', f'block.{ns}.{p.replace("/", ".")}'):
            if k in d:
                return d[k].replace('§c', '')
    return p


def ids(x):
    if isinstance(x, list):
        out = []
        for y in x:
            out += ids(y)
        return out
    if isinstance(x, dict):
        if 'item' in x:
            return [x['item']]
        if 'tag' in x:
            vals = D['tags'].get(x['tag'], [])
            return ['#' + x['tag']] + [v for v in vals if not v.startswith('#')][:4]
        for k in ('ingredient', 'ingredients', 'base'):
            if k in x:
                return ids(x[k])
    return []


def ing(x, text=''):
    alts = ids(x)
    shown = next((a for a in alts if not a.startswith('#')), alts[0] if alts else '?')
    label = ('#' + alts[0][1:].split(':')[-1]) if alts and alts[0].startswith('#') else name(shown) if ':' in shown else shown
    return {'id': alts[0] if alts else '?', 'name': label, 'img': sprite(shown) if ':' in shown and not shown.startswith('#') else '', 'n': text}


STATION = {'minecraft:crafting_shaped': 'Верстак', 'minecraft:crafting_shapeless': 'Верстак', 'minecraft:smelting': 'Печь',
           'minecraft:campfire_cooking': 'Костёр', 'minecraft:smoking': 'Коптильня', 'farmersdelight:cooking': 'Кастрюля FD',
           'farmersdelight:cutting': 'Доска FD', 'farm_and_charm:stove': 'Плита F&C', 'farm_and_charm:roaster': 'Жаровня F&C',
           'farm_and_charm:pot_cooking': 'Котелок F&C', 'farm_and_charm:crafting_bowl': 'Миска F&C', 'farm_and_charm:mincer': 'Мясорубка F&C',
           'rpcraft:grid': 'Кухонный стол', 'refurbished_furniture:cutting_board_combining': 'Доска Refurbished (сборка)',
           'refurbished_furniture:cutting_board_slicing': 'Доска Refurbished (нарезка)'}


def parts(j):
    t = j.get('type', '')
    out = []
    if t == 'rpcraft:grid':
        for p in j['parts']:
            n = f"{p['damage']} г" if p.get('damage') else (f"{p['min']}–{p['max']}" if p.get('max', 0) > p.get('min', 1) else f"×{p.get('min', 1)}")
            if p.get('optional'):
                n += ' по желанию'
            out.append(ing(p['ingredient'], n))
        return out
    raw = []
    if 'ingredients' in j:
        raw = j['ingredients']
    elif 'pattern' in j:
        raw = [j['key'].get(ch) for row in j['pattern'] for ch in row if ch != ' ']
    elif 'ingredient' in j:
        raw = [j['ingredient']]
    elif 'input' in j:
        raw = [j['input']]
    cnt, order = {}, []
    for x in raw:
        if x is None:
            continue
        k = json.dumps(x, sort_keys=True)
        if k not in cnt:
            order.append((k, x))
        cnt[k] = cnt.get(k, 0) + 1
    return [ing(x, f'×{cnt[k]}') for k, x in order]


def results(j):
    if 'results' in j and isinstance(j['results'], list):
        return [(r.get('item'), r.get('count', 1)) for r in j['results'] if isinstance(r, dict)]
    r = j.get('result') or j.get('output')
    if isinstance(r, str):
        return [(r, j.get('count', 1))]
    if isinstance(r, dict):
        return [(r.get('item') or r.get('id'), r.get('count', j.get('count', 1)))]
    if isinstance(r, list) and r and isinstance(r[0], dict):
        return [(x.get('item'), x.get('count', 1)) for x in r]
    return []


def nums(t, i):
    e = t.get(i)
    return None if not e else {'kcal': round(e['kcal']), 'u': e['u'], 'g': round(e['g'])}


cards = []
for rid, j in R.items():
    if not isinstance(j, dict):
        continue
    res = [(i, n) for i, n in results(j) if isinstance(i, str) and i in AFTER and AFTER[i]['cat'] not in ('-', '')]
    if not res:
        continue
    out, n = res[0]
    t = j.get('type', '')
    if t in ('minecraft:smoking', 'minecraft:campfire_cooking'):  # то же, что печь
        continue
    status = 'kitchen' if rid.startswith('rpculinary:kitchen/') else 'ours' if rid.startswith('rpculinary:') else 'mod'
    cards.append({'id': rid, 'station': STATION.get(t, t), 'status': status, 'out': {'id': out, 'name': name(out), 'img': sprite(out), 'n': n},
                  'parts': parts(j), 'book': j.get('book', ''), 'before': nums(BEFORE, out), 'after': nums(AFTER, out)})
cards.sort(key=lambda c: (c['out']['name'], c['status'] != 'kitchen', c['station']))
json.dump({'cards': cards}, open(os.path.join(SITE, 'data', 'cards.json'), 'w', encoding='utf-8'), ensure_ascii=False)
from collections import Counter
print(len(cards), Counter(c['status'] for c in cards), Counter(c['station'] for c in cards).most_common(8))
