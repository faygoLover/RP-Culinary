// Галерея еды RP Culinary (docs/13). Отметки — в сторе хаба 'review' заплатками {patch: {id: {mark, comment} | null}}.
// Ключ отметки — id предмета; ответы на вопросы docs/13 §7 — ключи q1…q7. Старые отметки по id рецепта переносятся на блюдо.
let dishes = [], review = { items: {} }, filter = 'all', shown = 0;
const PAGE = 120;
const dirty = new Set();
let timer = null, list = [];
const $ = (s) => document.querySelector(s);
const esc = (s) => String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

const GROUP = { meat: 'Мясо', fish: 'Рыба', grain: 'Зерно', vegetables: 'Овощи', fruit: 'Фрукты', dairy: 'Молочное',
  eggs: 'Яйца', mushrooms: 'Грибы', sweet: 'Сладкое' };
const FLAG = {
  noweight: ['нет веса', 'У предмета нет массы: укусы только по сытости, в подсказке нет веса (docs/13 §4.2)'],
  onebite: ['1 укус', 'Порция от 150 г съедается за один укус при укусе 250 г (§4.1)'],
  group: ['группа?', 'По названию ждём другую группу (§4.4)'],
  recipes: ['рецепты расходятся', 'Хотя бы один рецепт по сумме частей даёт на 35 % больше или меньше, чем таблица (§4.3)'],
  twins: ['двойники', 'Блюдо с тем же названием в другом моде, калории отличаются больше чем на 35 % (§4.3)'],
  carcass: ['1 кг и больше', 'Крупный кусок, едится целиком (§4.6)'],
  dense: ['> 600 ккал/100 г', 'Подозрительно калорийно на 100 г'],
  noname: ['нет перевода', 'У предмета нет своего названия, в игре может показываться ключ'],
};
const QUESTIONS = [
  'Оставлять автоматический вывод состава из рецептов или перейти на ручные карточки блюд (ккал/100 г, масса, группа)?',
  'Нужен ли кухонный стол вообще? Если да — какие рецепты только на нём, без копий?',
  'Состав и калории блюда — от рецепта (один на предмет) или от фактически положенного (NBT)?',
  'Сколько укусов должна давать обычная еда?',
  'Группы еды: правило по калориям или ручная таблица?',
  'Соль: «посолить» отдельным действием, по желанию в рецептах или оба?',
  'Сначала проверить в игре то, что уже выложено (1.2.1), и только потом менять?',
];

async function load() {
  dishes = (await (await fetch('data/dishes.json', { cache: 'no-store' })).json()).dishes;
  try { const r = await (await fetch('api/review', { cache: 'no-store' })).json(); review = r && r.items ? r : { items: {} }; } catch (e) { }
  migrate();
  const cnt = (k) => dishes.filter((d) => d.flags.includes(k)).length;
  $('#problems').innerHTML = '<p class="dim">Что нашла проверка 04.12 — нажми, чтобы показать эти блюда:</p><ul>' +
    Object.entries(FLAG).map(([k, [t, why]]) => `<li><a href="#" data-k="${k}"><b>${t}</b> — ${cnt(k)}</a> <span class="dim">${esc(why)}</span></li>`).join('') + '</ul>';
  $('#problems').onclick = (e) => { const k = e.target.closest('a')?.dataset.k; if (k) { e.preventDefault(); setFilter(k); $('#about').open = false; } };
  $('#questions').innerHTML = '<p class="dim">Вопросы для решения — ответ пиши прямо здесь:</p>' + QUESTIONS.map((q, i) =>
    `<div class="qa" data-id="q${i + 1}"><div><b>${i + 1}.</b> ${esc(q)}</div><textarea placeholder="Ответ">${esc(review.items['q' + (i + 1)]?.comment || '')}</textarea></div>`).join('');
  const groups = [...new Set(dishes.map((d) => d.cat))].sort((a, b) => (GROUP[a] || a).localeCompare(GROUP[b] || b));
  $('#grp').innerHTML += groups.map((g) => `<option value="${g}">${esc(GROUP[g] || g)}</option>`).join('');
  const mods = [...new Set(dishes.map((d) => d.mod))].sort();
  $('#mod').innerHTML += mods.map((m) => `<option>${esc(m)}</option>`).join('');
  drawTabs();
  $('#tabs').onclick = (e) => { const k = e.target.dataset.k; if (k) setFilter(k); };
  for (const el of ['#q', '#grp', '#mod', '#kitchen']) $(el).addEventListener(el === '#q' ? 'input' : 'change', draw);
  $('#more').onclick = (e) => { if (e.target.tagName === 'BUTTON') page(); };
  draw();
}

function migrate() {
  // отметки галереи рецептов 03.12 были по id рецепта
  const byRecipe = {};
  for (const d of dishes) for (const r of d.recipes) byRecipe[r.id] = d.id;
  for (const [k, v] of Object.entries(review.items)) {
    const did = byRecipe[k];
    if (!did || !v) continue;
    if (!review.items[did]) { review.items[did] = { ...v, comment: v.comment ? `${v.comment} (рецепт ${k})` : '' }; dirty.add(did); }
    delete review.items[k];
    dirty.add(k);
  }
  if (dirty.size) save();
}

function drawTabs() {
  const n = (k) => dishes.filter((d) => d.flags.includes(k)).length;
  const marked = dishes.filter((d) => review.items[d.id]).length;
  const tabs = [['all', 'Все', dishes.length], ['problems', 'С проблемами', dishes.filter((d) => d.flags.length).length],
    ...Object.entries(FLAG).map(([k, [t]]) => [k, t, n(k)]), ['norecipe', 'Без рецепта', dishes.filter((d) => !d.recipes.length).length],
    ['marked', 'Отмечено', marked], ['open', 'Не отмечено', dishes.length - marked]];
  $('#tabs').innerHTML = tabs.map(([k, t, c]) => `<button class="tab${k === filter ? ' on' : ''}" data-k="${k}">${esc(t)} <span class="dim">${c}</span></button>`).join('');
}

function setFilter(k) { filter = k; drawTabs(); draw(); window.scrollTo(0, 0); }

function match(d, q) {
  if (!q) return true;
  if (d.name.toLowerCase().includes(q) || d.id.includes(q)) return true;
  return d.recipes.some((r) => r.parts.some((p) => p.name.toLowerCase().includes(q)));
}

function draw() {
  const q = $('#q').value.trim().toLowerCase(), g = $('#grp').value, m = $('#mod').value;
  list = dishes.filter((d) => {
    const r = review.items[d.id];
    if (filter === 'marked' && !r) return false;
    if (filter === 'open' && r) return false;
    if (filter === 'problems' && !d.flags.length) return false;
    if (filter === 'norecipe' && d.recipes.length) return false;
    if (FLAG[filter] && !d.flags.includes(filter)) return false;
    if (g && d.cat !== g) return false;
    if (m && d.mod !== m) return false;
    return match(d, q);
  });
  if (filter === 'twins') list.sort((a, b) => a.name.localeCompare(b.name) || a.kcal - b.kcal);
  $('#list').innerHTML = list.length ? '' : '<p class="dim">Ничего не найдено</p>';
  shown = 0;
  page();
}

function page() {
  const kitchen = $('#kitchen').checked;
  $('#list').insertAdjacentHTML('beforeend', list.slice(shown, shown + PAGE).map((d) => card(d, kitchen)).join(''));
  shown = Math.min(list.length, shown + PAGE);
  $('#more').innerHTML = shown < list.length ? `<button>Показать ещё (${list.length - shown})</button>` : `<span class="dim">Показано ${list.length}</span>`;
}

function card(d, kitchen) {
  const r = review.items[d.id] || {};
  const per100 = d.g ? Math.round(d.kcal / d.g * 100) : null;
  const old = d.old != null && d.old !== d.kcal ? `<s>${d.old}</s> → ` : '';
  const u = ['Б', 'Ж', 'У', 'В'].map((k, i) => `<span class="u">${k} ${d.u[i]}</span>`).join('');
  const bites = d.b250 === d.b100 ? `${d.b250}` : `${d.b250} → ${d.b100}`;
  const flags = d.flags.map((k) => `<span class="flag" title="${esc(FLAG[k][1])}">${esc(FLAG[k][0])}</span>`).join('');
  const grp = `<span class="grp">${esc(GROUP[d.cat] || d.cat)}</span>${d.want ? ` <span class="want">ждём: ${esc(GROUP[d.want] || d.want)}</span>` : ''}`;
  const twins = d.twins ? `<div class="meta">То же название: ${d.twins.map((t) => { const x = dishes.find((y) => y.id === t); return x ? `${esc(x.mod)} ${x.kcal} ккал${x.g ? ' / ' + x.g + ' г' : ''}` : esc(t); }).join(' · ')}</div>` : '';
  const recs = d.recipes.filter((x) => kitchen || x.status !== 'kitchen');
  const hidden = d.recipes.length - recs.length;
  const recipes = recs.length ? `<details><summary>Рецепты: ${recs.length}${hidden ? ` <span class="dim">(+${hidden} стола)</span>` : ''}</summary>${recs.map(recipe).join('')}</details>`
    : d.recipes.length ? `<div class="meta">Только рецепты стола (${hidden}), стол выключен</div>` : '<div class="meta">Без рецепта: сырой продукт, добыча или правило «на штуку»</div>';
  return `<div class="card ${r.mark || ''}" data-id="${esc(d.id)}">
    <div class="top">${d.img ? `<img src="${d.img}" alt="" loading="lazy">` : '<span class="noimg"></span>'}<div>
      <div class="title">${esc(d.name)}${d.cnt > 1 ? ` <span class="dim">выход ×${d.cnt}</span>` : ''}</div>
      <div class="meta">${esc(d.id)}</div></div></div>
    <div class="row">${grp}${flags}</div>
    <div class="num">ккал: ${old}<b>${d.kcal}</b> · ${d.g ? `${d.g} г · ${per100} на 100 г` : '<span class="bad">вес не задан</span>'}<br>
      ${u} <span class="u">укусов ${bites}</span> <span class="u">сытость +${d.sat} %</span></div>
    ${twins}${recipes}
    <div class="act"><button class="ok${r.mark === 'ok' ? ' on' : ''}">ок</button><button class="fix${r.mark === 'fix' ? ' on' : ''}">поправить</button></div>
    <textarea placeholder="Комментарий">${esc(r.comment || '')}</textarea></div>`;
}

function recipe(x) {
  const badge = x.status === 'kitchen' ? '<span class="badge kitchen">стол, выключен</span>' : x.status === 'ours' ? '<span class="badge ours">наш</span>' : '';
  const main = x.main ? '<span class="badge main" title="Состав блюда в таблице посчитан по этому рецепту">по нему состав</span>' : '';
  const parts = x.parts.map((p) => `<span class="chip"${p.tag ? ` title="#${esc(p.tag)}"` : ''}>${p.img ? `<img src="${p.img}" alt="" loading="lazy">` : ''}${esc(p.name)} <span class="n">${esc(p.n)}</span></span>`).join('');
  const k = x.kcal ? ` · по сумме частей ~${x.kcal} ккал за штуку` : '';
  return `<div class="rec"><div class="meta">${esc(x.station)}${x.n > 1 ? ` · выход ×${x.n}` : ''}${k} ${badge}${main}</div><div class="chips">${parts}</div></div>`;
}

document.addEventListener('click', (e) => {
  const card = e.target.closest('.card');
  if (!card || e.target.tagName !== 'BUTTON') return;
  const id = card.dataset.id, mark = e.target.classList.contains('ok') ? 'ok' : 'fix';
  const r = { ...(review.items[id] || {}) };
  r.mark = r.mark === mark ? '' : mark;
  set(id, r);
  for (const k of ['ok', 'fix']) { card.classList.toggle(k, r.mark === k); card.querySelector('.' + k).classList.toggle('on', r.mark === k); }
});
document.addEventListener('input', (e) => {
  if (e.target.tagName !== 'TEXTAREA') return;
  const box = e.target.closest('.card, .qa');
  if (!box) return;
  const id = box.dataset.id, r = { ...(review.items[id] || {}) };
  r.comment = e.target.value;
  set(id, r);
});

function set(id, r) {
  if (r.mark || r.comment) review.items[id] = r; else delete review.items[id];
  dirty.add(id);
  $('#saved').textContent = 'сохраняю…';
  clearTimeout(timer);
  timer = setTimeout(save, 800);
}

async function save() {
  const patch = {};
  for (const id of dirty) patch[id] = review.items[id] || null;
  dirty.clear();
  try {
    const r = await fetch('api/review', { method: 'POST', body: JSON.stringify({ patch }) });
    if (!r.ok) throw new Error(r.status);
    $('#saved').textContent = 'сохранено';
  } catch (e) {
    for (const id of Object.keys(patch)) dirty.add(id);
    $('#saved').textContent = 'не сохранилось, повторю';
    timer = setTimeout(save, 3000);
  }
}

load();
