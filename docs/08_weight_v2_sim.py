# Модель Веса 2.0, редакция 4 (24.11.2026). Спецификация: 08_weight_v2_spec_2026-11-24.md.
# Запуск: python 08_weight_v2_sim.py  (вывод в UTF-8; в консоли Windows: set PYTHONIOENCODING=utf-8)
import math

D = 3.0
DT = 1 / 60 / D          # шаг: 1 реальная минута в RP-сутках
SESSION = 7 * 60         # шагов в сессии (7 ч)

C = dict(
    v=2.5, ideal=22, thin=19, Pmin=-2000, Pmax=3000,
    dh0=900, dl0=-500, kup=60, klu=100, klo=30, eg=1.5, el=1.0, stom=4.0,
    kfat=7700, klean=1800, cap=0.006,
    ess_share=0.6,                 # мин. жир = 0,6 · нижняя норма пола (М 4,8 %, Ж 12 %)
    bar_hours=30.0,                # шкала S опустошается на покое за столько RP-часов
    over100=1.5,                   # во сколько раз быстрее пустеет шкала выше 100 %
    af=1.3, ad_lo=-0.12, ad_hi=0.06, ad_tau=2.0,
    app_def=0.25, app_sur=0.15,
    app_fat_k=0.05, app_fat_min=0.7, app_fat_max=1.4,   # уставка жира
    r_up=0.09, r_up_train=2.0, r_dn=0.10, regrow_d=0.5, ks=0.15, kf=0.08, detrain=0.7,
    move_exp=0.7,
)
LOW = {'M': 8, 'F': 20, 'N': 14}       # BodyNorms.fatNorm.low (до 40 лет)
REF = {'M': 18.5, 'F': 15.5, 'N': 17.0}
START_F = {'M': 15, 'F': 27, 'N': 21}

def minfat(p): return LOW[p['sex']] * C['ess_share']
def dyst_fat(sex): return LOW[sex] * 0.7

def skill_part(h, Sk, Tl): return h * h * (C['ks'] * (Sk - 3) + C['kf'] * (Tl - 3))

def mk(sex, h, fat_pct=None, Sk=3, Tl=3, perk=None):
    """perk: None, 'dyst', 'anorexia'. Уставка жира = старт (у анорексии старт как у Дистрофика, уставка на 5 п.п. выше)."""
    build = 0.92 if perk == 'dyst' else 1.0
    base = REF[sex] * h * h * build
    lean = base + skill_part(h, Sk, Tl)
    f = START_F[sex] if fat_pct is None else fat_pct
    fset = f
    if perk == 'dyst': f = fset = dyst_fat(sex)
    if perk == 'anorexia': f = dyst_fat(sex); fset = f + 5
    W = lean / (1 - f / 100)
    return dict(sex=sex, h=h, base=base, off=0.0, lean=lean, fat=W - lean, P=0.0, S=70.0, stomach=0.0,
                ad=1.0, Sk=Sk, Tl=Tl, train=0.0, fset=fset, sat_mul=1.0, metab=1.0)

def W(p): return p['lean'] + p['fat']
def Fp(p): return p['fat'] / W(p) * 100
def bmr(p): return 300 + 21.6 * p['lean'] + 4.5 * p['fat']

def U(p):
    return max(200, C['dh0'] + C['kup'] * (W(p) - C['ideal'] * p['h'] ** 2))

def L(p):
    Wid = C['ideal'] * p['h'] ** 2; Wt = C['thin'] * p['h'] ** 2
    return min(0, C['dl0'] + C['klu'] * min(0, W(p) - Wt) + C['klo'] * max(0, W(p) - Wid))

def levels(p):
    d = max(0.0, min(1.0, (L(p) - p['P']) / 1000))
    s = max(0.0, min(1.0, (p['P'] - U(p)) / 1000))
    return d, s

def spend_day(p, exert_per_day=0.0):
    return bmr(p) * C['af'] * p['metab'] * p['ad'] + exert_per_day * (W(p) / 70) ** C['move_exp']

def target_lean(p): return p['base'] + skill_part(p['h'], p['Sk'], p['Tl']) + p['off']
def floor_lean(p): return p['base'] + skill_part(p['h'], 0, 0) + p['off']

def rho(p):
    T, fl = target_lean(p), floor_lean(p)
    if p['lean'] >= T: return 1.0
    return max(0.0, min(1.0, (p['lean'] - fl) / (T - fl)))

def eff(p, lvl): return lvl * (1 - C['detrain'] * (1 - rho(p)))

def set_skills(p, Sk, Tl):
    """Рост сырого уровня: мышцы приходят вместе с уровнем (сразу), цена — из пула по 720 ккал/кг."""
    old = skill_part(p['h'], p['Sk'], p['Tl'])
    p['Sk'], p['Tl'] = Sk, Tl
    up = skill_part(p['h'], Sk, Tl) - old
    if up > 0:
        p['lean'] += up
        p['P'] = max(C['Pmin'], p['P'] - up * C['klean'] / C['v'])

def phi(p):
    m = minfat(p); fp = Fp(p)
    if fp <= m: return 1.0
    if fp >= m + 5: return 0.10
    return 1 - 0.9 * (fp - m) / 5

def appetite(p):
    d, s = levels(p)
    anchor = max(C['app_fat_min'], min(C['app_fat_max'], 1 - C['app_fat_k'] * (Fp(p) - p['fset'])))
    return (1 + C['app_def'] * d - C['app_sur'] * s) * anchor

def step(p, kcal_in, exert_per_day=0.0, trained=False):
    """kcal_in — съедено на этом шаге. Возвращает расход за шаг."""
    d, s = levels(p)
    tgt = 1 + C['ad_lo'] * d + C['ad_hi'] * s
    p['ad'] += (tgt - p['ad']) * (1 - math.exp(-DT / C['ad_tau']))
    spend = spend_day(p, exert_per_day) * DT
    p['stomach'] += kcal_in
    dig = p['stomach'] * (1 - math.exp(-DT * 24 / C['stom']))
    p['stomach'] -= dig
    p['P'] = max(C['Pmin'], min(C['Pmax'], p['P'] + dig - spend))
    p['train'] += ((1.0 if trained else 0.0) - p['train']) * (1 - math.exp(-DT / 1.0))
    u, l = U(p), L(p)
    if p['P'] > u:
        x = (p['P'] - u) * (1 - math.exp(-C['eg'] * DT))
        p['P'] -= x
        p['fat'] += x * C['v'] / C['kfat']
    elif p['P'] < l:
        x = (l - p['P']) * (1 - math.exp(-C['el'] * DT))
        p['P'] += x
        ph = phi(p)
        dl = min(ph * x * C['v'] / C['klean'], p['lean'] * C['cap'] * DT)
        p['lean'] -= dl
        mf = p['lean'] * minfat(p) / (100 - minfat(p))
        p['fat'] = max(mf, p['fat'] - (1 - ph) * x * C['v'] / C['kfat'])
    # мышцы: растут к цели, пока недобор не глубже regrow_d (чем глубже, тем медленнее)
    d, _ = levels(p)
    T = target_lean(p)
    if p['lean'] < T and d < C['regrow_d']:
        r = C['r_up'] * (1 + C['r_up_train'] * p['train']) * (1 - d / C['regrow_d'])
        dl = (T - p['lean']) * (1 - math.exp(-r * DT))
        p['lean'] += dl
        p['P'] = max(C['Pmin'], p['P'] - dl * C['klean'] / C['v'])
    elif p['lean'] > T:
        p['lean'] -= (p['lean'] - T) * (1 - math.exp(-C['r_dn'] * DT))
    return spend

N = 24 / C['bar_hours']

def sat_pct(kcal, rho_):
    m = max(0.45, min(2.0, (1.2 / rho_) ** 0.5))
    return 100 * N / 2000 * kcal * m

def fmt(p):
    return f"W={W(p):5.1f} жир={Fp(p):4.1f}% ИМТ={W(p)/p['h']**2:4.1f} lean={p['lean']:5.1f} P={p['P']:6.0f} A={p['ad']:.2f}"

def fixed_intake(p, mult, sessions):
    """Ест mult·расход (расход без адаптации и нагрузки)."""
    out = []
    for _ in range(sessions):
        w0 = W(p)
        for _ in range(SESSION):
            step(p, bmr(p) * C['af'] * p['metab'] * DT * mult)
        out.append(W(p) - w0)
    return out

def by_appetite(p, rho_, sessions, lo=30, hi=100, bite=100):
    """Ест, когда S < lo, до hi. Возвращает (ккал/сут съедено, расход/сут, веса по сессиям)."""
    eat = sp = 0; ws = []
    for _ in range(sessions):
        for _ in range(SESSION):
            a = max(0.3, min(4, bmr(p) * C['af'] * p['metab'] / 2000))
            k = C['over100'] if p['S'] > 100 else 1.0
            p['S'] -= 100 * N * a * appetite(p) * k * DT
            ate = 0
            if p['S'] < lo:
                while p['S'] < hi:
                    p['S'] += sat_pct(bite, rho_) * p['sat_mul']; ate += bite
            eat += ate
            sp += step(p, ate)
        ws.append(W(p))
    days = sessions * SESSION * DT
    return eat / days, sp / days, ws

if __name__ == '__main__':
    print(f"N = {N:.2f} раз за RP-сутки; пустая шкала на покое за {C['bar_hours']/24*D:.1f} ч реальных")

    print("\n== 1. Фиксированная еда (доля от расхода), М 175, 15 %, кг за сессию (сессии 1,2,3,5,10,20) ==")
    for mult in (0.0, 0.55, 0.75, 0.9, 1.0, 1.15, 1.3, 1.5, 1.8):
        p = mk('M', 1.75)
        ch = fixed_intake(p, mult, 20)
        print(f"  еда {mult*100:3.0f}%: " + " ".join(f"{ch[i]:+5.2f}" for i in (0, 1, 2, 4, 9, 19)) + f"   итог {fmt(p)}")

    print("\n== 2. Еда по аппетиту (смешанная ρ=1,2), рост/пол, 12 сессий ==")
    for sex, h in (('F', 1.40), ('F', 1.50), ('F', 1.65), ('M', 1.75), ('M', 1.97), ('M', 2.20)):
        p = mk(sex, h); w0 = W(p)
        e, s_, _ = by_appetite(p, 1.2, 12)
        print(f"  {sex} {h*100:.0f}: расход {s_:5.0f}/сут, ест {e:5.0f}/сут ({(e/s_-1)*100:+.0f}%), вес {w0:.1f}→{W(p):.1f}")

    print("\n== 3. По аппетиту долго (12 / 30 / 60 сессий), М 175 ==")
    cases = [("смешанная", 1.2, 1.0, None), ("Обжора", 1.2, 0.8, None), ("Малоежка", 1.2, 1.2, None),
             ("салат/суп ρ0,25", 0.25, 1.0, None), ("овощи+крупа ρ0,6", 0.6, 1.0, None),
             ("хлеб/мясо ρ2,5", 2.5, 1.0, None), ("шоколад/масло ρ6", 6.0, 1.0, None),
             ("Анорексичка", 1.2, 1.25, 'anorexia'), ("Дистрофик", 1.2, 1.0, 'dyst')]
    for name, r_, mul, perk in cases:
        p = mk('M', 1.75, perk=perk); p['sat_mul'] = mul
        if perk == 'anorexia': p['metab'] = 1.10
        w0 = W(p)
        e, s_, ws = by_appetite(p, r_, 60)
        print(f"  {name:17s}: {w0:5.1f} → {ws[11]:5.1f} / {ws[29]:5.1f} / {ws[59]:5.1f}  ест {(e/s_-1)*100:+4.0f}%  итог жир {Fp(p):4.1f}% ИМТ {W(p)/1.75**2:4.1f}")

    print("\n== 4. Переедание нарочно: держит шкалу 100–135 %, М 175 ==")
    p = mk('M', 1.75); w0 = W(p)
    e, s_, ws = by_appetite(p, 1.2, 10, lo=100, hi=135)
    print(f"  ест {(e/s_-1)*100:+.0f}% к расходу, вес {w0:.1f} → {ws[0]:.1f} / {ws[4]:.1f} / {ws[9]:.1f} (1/5/10 сессий)")

    print("\n== 5. Рост уровня Силы 7→8, еда 100 % ==")
    p = mk('M', 1.75, Sk=7, Tl=7)
    print(f"  до: {fmt(p)} ρ={rho(p):.2f}")
    set_skills(p, 8, 7)
    print(f"  сразу: {fmt(p)} ρ={rho(p):.2f} Сила {eff(p, 8):.2f} Тл {eff(p, 7):.2f}")
    for _ in range(6 * SESSION): step(p, bmr(p) * C['af'] * DT)
    print(f"  6 сессий: {fmt(p)} ρ={rho(p):.2f} Сила {eff(p, 8):.2f} Тл {eff(p, 7):.2f}")

    print("\n== 6. Голодовка 6 сессий (М 175, Сила 8/Тл 8), затем еда: эффективная Сила ==")
    p = mk('M', 1.75, Sk=8, Tl=8)
    print(f"  старт {fmt(p)}")
    for s_ in range(1, 7):
        for _ in range(SESSION): step(p, 0)
        if s_ in (3, 6): print(f"  голод {s_}: {fmt(p)} ρ={rho(p):.2f} Сила {eff(p, 8):.1f}")
    for mult, tr, name in ((1.0, False, "100 % без упражнений"), (1.0, True, "100 % с упражнениями"),
                           (1.3, False, "130 % без упражнений"), (1.3, True, "130 % с упражнениями")):
        q = dict(p); q['train'] = 0.0
        row = []
        for s_ in range(1, 9):
            for _ in range(SESSION): step(q, bmr(q) * C['af'] * DT * mult, trained=tr)
            if s_ in (2, 4, 8): row.append(f"{s_}: Сила {eff(q, 8):.1f} W {W(q):.1f}")
        print(f"  {name:22s} " + " | ".join(row))

    print("\n== 7. Дистрофик/Дистрофичка: старт и +30 % еды до выхода из «ниже нормы» ==")
    for sex, h in (('M', 1.75), ('F', 1.50), ('M', 1.97)):
        p = mk(sex, h, perk='dyst'); st = fmt(p)
        n = 0
        while Fp(p) < LOW[sex] + 1 and n < 60:
            for _ in range(SESSION): step(p, bmr(p) * C['af'] * DT * 1.3)
            n += 1
        print(f"  {sex} {h*100:.0f}: старт {st}; до жира {LOW[sex]+1} % за {n} сессий")

    print("\n== 8. Интервал еды на покое: шкала с 100 до 30 и до 10 ==")
    for lo in (30, 10):
        print(f"  100→{lo}%: {(100 - lo) / (100 * N) * D:.1f} ч реальных")
