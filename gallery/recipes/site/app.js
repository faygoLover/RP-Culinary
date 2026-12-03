// Галерея рецептов RP Culinary. Отметки — в сторе хаба 'review' заплатками {patch: {id: {mark, comment} | null}}.
let cards = [], review = { items: {} }, filter = 'all';
const dirty = new Set();
let timer = null;
const $ = (s) => document.querySelector(s);

function esc(s) { return String(s ?? '').replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c])); }

async function load() {
  cards = (await (await fetch('data/cards.json', { cache: 'no-store' })).json()).cards;
  try { const r = await (await fetch('api/review', { cache: 'no-store' })).json(); review = r && r.items ? r : { items: {} }; } catch (e) { }
  const st = [...new Set(cards.map((c) => c.station))].sort();
  $('#st').innerHTML += st.map((s) => `<option>${esc(s)}</option>`).join('');
  const tabs = [['all', 'Все'], ['kitchen', 'Кухонный стол'], ['ours', 'Наши рецепты'], ['mod', 'Рецепты модов'], ['marked', 'Отмечено'], ['open', 'Не отмечено']];
  $('#tabs').innerHTML = tabs.map(([k, t]) => `<button class="tab${k === filter ? ' on' : ''}" data-k="${k}">${t}</button>`).join(' ');
  $('#tabs').onclick = (e) => { const k = e.target.dataset.k; if (!k) return; filter = k; document.querySelectorAll('.tab').forEach((b) => b.classList.toggle('on', b.dataset.k === k)); draw(); };
  $('#q').oninput = draw;
  $('#st').onchange = draw;
  draw();
}

function nums(c) {
  const a = c.after, b = c.before;
  if (!a) return '';
  const before = b ? `${b.kcal} → ` : '';
  const u = ['Б', 'Ж', 'У', 'В'].map((k, i) => `<span class="u">${k} ${a.u[i]}</span>`).join('');
  return `<div class="num">ккал: ${before}<b>${a.kcal}</b>${a.g ? ` · ${a.g} г` : ''}<br>${u}</div>`;
}

function draw() {
  const q = $('#q').value.trim().toLowerCase(), st = $('#st').value;
  const list = cards.filter((c) => {
    const r = review.items[c.id];
    if (filter === 'marked' && !r) return false;
    if (filter === 'open' && r) return false;
    if (['kitchen', 'ours', 'mod'].includes(filter) && c.status !== filter) return false;
    if (st && c.station !== st) return false;
    if (q && !(c.out.name.toLowerCase().includes(q) || c.parts.some((p) => p.name.toLowerCase().includes(q)) || c.id.includes(q))) return false;
    return true;
  });
  $('#list').innerHTML = list.slice(0, 600).map((c) => {
    const r = review.items[c.id] || {};
    const badge = c.status === 'kitchen' ? '<span class="badge kitchen">стол</span>' : c.status === 'ours' ? '<span class="badge ours">наш</span>' : '';
    const parts = c.parts.map((p) => `<span class="chip">${p.img ? `<img src="${p.img}" alt="">` : ''}${esc(p.name)} <span class="n">${esc(p.n)}</span></span>`).join('');
    return `<div class="card ${r.mark || ''}" data-id="${esc(c.id)}">
      <div class="top">${c.out.img ? `<img src="${c.out.img}" alt="">` : ''}<div><div class="title">${esc(c.out.name)}${c.out.n > 1 ? ' ×' + c.out.n : ''}${badge}</div>
      <div class="meta">${esc(c.station)}${c.book ? ' · книга: ' + esc(c.book) : ''} · ${esc(c.id)}</div></div></div>
      <div class="chips">${parts}</div>${nums(c)}
      <div class="act"><button class="ok${r.mark === 'ok' ? ' on' : ''}">ок</button><button class="fix${r.mark === 'fix' ? ' on' : ''}">поправить</button></div>
      <textarea placeholder="Комментарий">${esc(r.comment || '')}</textarea></div>`;
  }).join('') || '<p>Ничего не найдено</p>';
}

document.addEventListener('click', (e) => {
  const card = e.target.closest('.card');
  if (!card || e.target.tagName !== 'BUTTON') return;
  const id = card.dataset.id, mark = e.target.classList.contains('ok') ? 'ok' : 'fix';
  const r = review.items[id] || {};
  r.mark = r.mark === mark ? '' : mark;
  set(id, r);
  card.classList.toggle('ok', r.mark === 'ok');
  card.classList.toggle('fix', r.mark === 'fix');
  card.querySelector('.ok').classList.toggle('on', r.mark === 'ok');
  card.querySelector('.fix').classList.toggle('on', r.mark === 'fix');
});
document.addEventListener('input', (e) => {
  const card = e.target.closest('.card');
  if (!card || e.target.tagName !== 'TEXTAREA') return;
  const id = card.dataset.id, r = review.items[id] || {};
  r.comment = e.target.value;
  set(id, r);
});

function set(id, r) {
  review.items[id] = r.mark || r.comment ? r : null;
  if (!review.items[id]) delete review.items[id];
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
