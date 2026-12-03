# Предметы кухни (docs/11 §9): текстуры 16×16, модели, переводы, теги. Запуск: python tools/gen_kitchen_items.py (нужен Pillow)
import json, os, random
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources')
A = os.path.join(ROOT, 'assets', 'rpculinary')


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)
        f.write('\n')


def shade(c, k):
    return tuple(max(0, min(255, round(v * k))) for v in c)


def img(name, fn):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    rnd = random.Random(name)
    for y in range(16):
        for x in range(16):
            c = fn(x, y, rnd)
            if c is not None:
                px[x, y] = tuple(c) + ((255,) if len(c) == 3 else ())
    p = os.path.join(A, 'textures', 'item', name + '.png')
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p)


def pack(paper, label, dots):
    # Бумажный пакет с загнутым верхом и цветной полосой-этикеткой.
    def f(x, y, rnd):
        if not (3 <= x <= 12 and 2 <= y <= 14):
            return None
        if y <= 3:
            return shade(paper, 0.8) if (x + y) % 2 else shade(paper, 0.9)
        if x in (3, 12) or y == 14:
            return shade(paper, 0.7)
        if 7 <= y <= 10:
            c = shade(label, 0.95 + rnd.random() * 0.1)
            if y in (8, 9) and 5 <= x <= 10 and rnd.random() < 0.5:
                c = dots
            return c
        return shade(paper, 0.95 + rnd.random() * 0.08)
    return f


def heap(colors):
    # Горка в миске: миска снизу, сверху — пятна цветов.
    def f(x, y, rnd):
        dx, dy = x - 7.5, y - 9
        if 9 <= y <= 13 and abs(dx) <= 6 - (y - 9) * 0.6:
            return shade((150, 110, 70), 0.85 + rnd.random() * 0.1)
        if 4 <= y <= 9 and dx * dx / 36 + dy * dy / 25 <= 1:
            return shade(colors[rnd.randrange(len(colors))], 0.9 + rnd.random() * 0.15)
        return None
    return f


PAPER = (214, 196, 160)
img('sugar_pack', pack(PAPER, (60, 110, 190), (245, 245, 245)))
img('salt_pack', pack((200, 200, 205), (180, 50, 45), (250, 250, 250)))
img('flour_pack', pack((225, 215, 190), (200, 160, 60), (250, 245, 230)))
img('zazharka', heap([(220, 120, 40), (200, 160, 60), (240, 200, 120), (180, 90, 30)]))
img('seasoned_mince', heap([(170, 60, 60), (190, 80, 70), (140, 50, 50), (80, 120, 60)]))

IDS = ['sugar_pack', 'salt_pack', 'flour_pack', 'zazharka', 'seasoned_mince']
for i in IDS:
    write(os.path.join(A, 'models', 'item', i + '.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'rpculinary:item/{i}'}})

TEXTS = {
    'item.rpculinary.sugar_pack': ('Пачка сахара', 'Bag of Sugar'),
    'item.rpculinary.salt_pack': ('Пачка соли', 'Bag of Salt'),
    'item.rpculinary.flour_pack': ('Мешочек муки', 'Bag of Flour'),
    'item.rpculinary.zazharka': ('Зажарка', 'Sautéed Vegetables'),
    'item.rpculinary.seasoned_mince': ('Фарш со специями', 'Seasoned Mince'),
    'rpculinary.pack.left': ('Осталось %s из %s г', '%s of %s g left'),
}
for idx, name in ((0, 'ru_ru'), (1, 'en_us')):
    p = os.path.join(A, 'lang', name + '.json')
    d = json.load(open(p, encoding='utf-8'))
    for k, v in TEXTS.items():
        d[k] = v[idx]
    write(p, d)

# Книги для кухонного стола RP Crafting: раздел поваренной книги (NBT section) и личная книга (NBT recipes).
write(os.path.join(ROOT, 'data', 'rpcraft', 'tags', 'items', 'recipe_books.json'),
      {'replace': False, 'values': [{'id': 'rpculinary:cookbook', 'required': False}, {'id': 'rpculinary:recipe_notebook', 'required': False}]})
print('ok')
