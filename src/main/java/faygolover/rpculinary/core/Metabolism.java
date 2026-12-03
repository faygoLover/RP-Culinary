package faygolover.rpculinary.core;

import java.util.Random;

/**
 * Обмен веществ, Вес 2.0 (спецификация {@code docs/08_weight_v2_spec_2026-11-24.md}, модель {@code docs/08_weight_v2_sim.py}).
 * <ul>
 *   <li>Шкала сытости {@code sat} — объём: её наполняет еда (по плотности, качеству, перкам), опустошают время и
 *       расход; от неё — голод, «нет сил», тошнота. Вес она не меняет.</li>
 *   <li>Пул калорий {@code pool}: в него через желудок приходят калории еды и уходит расход. Вес меняется, только когда
 *       пул вышел из мёртвой зоны [L, U]; эти границы зависят от веса.</li>
 *   <li>Мышцы тянутся к цели от роста, пола, телосложения и сырых Силы и Телосложения; потеря мышц временно снижает
 *       действующие уровни ({@link #rho}).</li>
 * </ul>
 * Времена: {@code dt} — секунды игры в сети; тело живёт в RP-сутках ({@link Settings#bodyTimeScale}).
 */
public final class Metabolism {
    private Metabolism() {}

    /**
     * Тело для формул: рост (м), норма сухой массы на м² роста (по полу), множитель телосложения перка (Дистрофик,
     * Жирный), нижняя норма жира пола и возраста (%), сырые Сила и Телосложение.
     */
    public record Body(double heightM, double refLmi, double build, double fatLow, double strength, double fitness) {
        public double h2() {
            return heightM * heightM;
        }

        /** Мужчина 175 см без перков, Сила и Телосложение 3 (тесты, нет данных). */
        public static Body standard(Settings s) {
            return new Body(1.75, s.refLmiMale, 1, 8, 3, 3);
        }
    }

    /** Входные данные шага. */
    public static final class Input {
        /** Секунд игры с прошлого шага. */
        public double dt;
        /** Нагрузка за шаг (RP Stamina, бег), ккал: тяжёлому стоит дороже. */
        public double exertionKcal;
        /** Сверх обычного от соседей (Sports: восстановление мышц, дожигание), ккал — уже реальные, вес не умножает. */
        public double extraKcal;
        public boolean sleeping;
        public boolean cold;
        /** Множитель обмена веществ (перки). */
        public double metabolism = 1;
        /** Сдвиг верха мёртвой зоны (перки обмена), ккал. */
        public double deadHighShift;
        /** Множитель набора жира (Склонность к полноте). */
        public double gainMult = 1;
        /** Трата воды (Мало пьёт, Много пьёт). */
        public double water = 1;
        /** Вести свою воду (нет LSO, жажда включена). */
        public boolean ownWater = true;
        /** Вода из другого мода (LSO), 0–1; −1 — нет. От неё считаются обмороки от жажды. */
        public double externalHydration = -1;
        /** Воду LSO тратим мы, по времени: долг копится в {@link NutritionState#lsoWaterDebt}. */
        public boolean lsoWater;
        /** Прокрутка: еда и своя вода не опускаются ниже этой доли шкалы (и ниже, чем были). 0 — без порога. */
        public double floor;
        /** Тело (рост, пол, перки, навыки); null — {@link Body#standard}. */
        public Body body;
        public Random random = new Random();
        /** Идёт прокрутка времени: вес и мышцы не меняются, обмороков нет. */
        boolean advancing;
    }

    // ------------------------------------------------------------------ тело: цели и границы

    public static double leanBase(Body b) {
        return b.refLmi() * b.h2() * b.build();
    }

    /** Часть цели мышц от сырых Силы и Телосложения, кг (§7.1). */
    public static double skillPart(Body b, Settings s) {
        return b.h2() * (s.kLeanStrength * (b.strength() - 3) + s.kLeanFitness * (b.fitness() - 3));
    }

    /** Цель мышц T, кг. */
    public static double target(NutritionState m, Body b, Settings s) {
        return leanBase(b) + skillPart(b, s) + m.leanOffset;
    }

    /** Цель мышц при Силе и Телосложении 0 — «ноль» доли потенциала. */
    public static double leanFloor(NutritionState m, Body b, Settings s) {
        return leanBase(b) - b.h2() * (s.kLeanStrength * 3 + s.kLeanFitness * 3) + m.leanOffset;
    }

    /** Доля мышечного потенциала ρ, 0–1 (1 — мышцы на цели или выше; §7.2). */
    public static double rho(NutritionState m, Body b, Settings s) {
        double t = target(m, b, s);
        if (m.leanKg >= t) return 1;
        double fl = leanFloor(m, b, s);
        if (t - fl <= 1e-9) return 1;
        return clamp((m.leanKg - fl) / (t - fl), 0, 1);
    }

    /** Множитель действующих Силы и Телосложения от потери мышц: 1 − k·(1 − ρ) (§7.2). */
    public static double muscleFactor(double rho, Settings s) {
        return clamp(1 - s.detrainK * (1 - rho), 0, 1);
    }

    /** Минимальный жир, % (§5.4). */
    public static double minFat(Body b, Settings s) {
        return Math.max(1, s.essFatShare * b.fatLow());
    }

    public static double idealKg(Body b, Settings s) {
        return s.idealBmi * b.h2();
    }

    /** Верх мёртвой зоны U, ккал. */
    public static double upper(NutritionState m, Body b, Settings s, double shift) {
        return Math.max(s.deadHighMin, s.deadHigh0 + shift + s.kUp * (m.weightKg() - idealKg(b, s)));
    }

    /** Низ мёртвой зоны L, ккал. */
    public static double lower(NutritionState m, Body b, Settings s) {
        double w = m.weightKg();
        return Math.min(0, s.deadLow0 + s.kLowUnder * Math.min(0, w - s.thinBmi * b.h2()) + s.kLowOver * Math.max(0, w - idealKg(b, s)));
    }

    /**
     * Баланс для веса, стадий, аппетита и мышц (docs/11 §3): при {@link Settings#weightFromDayBalance} — съедено минус
     * потрачено за последние RP-сутки (плавные счётчики {@code dayEaten}, {@code daySpent}), ккал за сутки; иначе пул.
     */
    public static double balance(NutritionState m, Settings s) {
        return s.weightFromDayBalance ? m.dayEaten - m.daySpent : m.pool;
    }

    /** Глубина недобора d, 0–1 (§5.2). */
    public static double deficit(NutritionState m, Body b, Settings s) {
        return clamp((lower(m, b, s) - balance(m, s)) / 1000, 0, 1);
    }

    /** Глубина избытка s, 0–1. */
    public static double surplus(NutritionState m, Body b, Settings s, double shift) {
        return clamp((balance(m, s) - upper(m, b, s, shift)) / 1000, 0, 1);
    }

    /** Куда ведёт съеденное: 1 — вес растёт, −1 — падает, 0 — стоит (баланс в мёртвой зоне). */
    public static int heading(NutritionState m, Body b, Settings s, double shift) {
        double bal = balance(m, s);
        return bal > upper(m, b, s, shift) ? 1 : bal < lower(m, b, s) ? -1 : 0;
    }

    /** Баланс для соседей: −d … +s. */
    public static double energyBalance(NutritionState m, Body b, Settings s, double shift) {
        double sur = surplus(m, b, s, shift);
        return sur > 0 ? sur : -deficit(m, b, s);
    }

    /** Стадия баланса словом (окно K, осмотр; ключи {@code stage_*}): по балансу −1…+1. */
    public static String stageWord(double balance) {
        return balance <= -0.6 ? "deficit_strong" : balance < 0 ? "deficit" : balance == 0 ? "balance" : balance < 0.6 ? "surplus_small" : "surplus";
    }

    /** Обмен веществ в покое, ккал за RP-сутки (§2.1). */
    public static double bmr(NutritionState m, Settings s) {
        return s.bmrBase + s.bmrLeanPerKg * Math.max(10, m.leanKg) + s.bmrFatPerKg * Math.max(0, m.fatKg);
    }

    /** Уставка жира: множитель аппетита (§3.2.1). */
    public static double appetiteAnchor(NutritionState m, Settings s) {
        return clamp(1 - s.appetiteFatK * (m.fatPercent() - m.fatSet), s.appetiteFatMin, s.appetiteFatMax);
    }

    /** «Тренировка» 0–1: нагрузка за сутки против доли суточного расхода (§7.3). */
    public static double training(NutritionState m, Settings s) {
        return m.daySpent > 1 ? clamp(m.dayLoad / (s.trainMinShare * m.daySpent), 0, 1) : 0;
    }

    /** Истощение: пул ниже доли нижней границы (§5.5). */
    public static boolean exhausted(NutritionState m, Settings s) {
        return balance(m, s) <= s.exhaustionPoolShare * s.poolMin;
    }

    // ------------------------------------------------------------------ сытость

    /** Сытость: 0 — пусто, 1 — сыт, больше 1 — переел. */
    public static double satiety(NutritionState m, Settings s) {
        return s.hungerEnabled ? m.sat / 100.0 : 1;
    }

    /** 0 — сыт, 1 — голоден (&lt; 30 %), 2 — «нет сил» (&lt; 10 %), 3 — истощение (§5.5). */
    public static int hungerStage(NutritionState m, Settings s) {
        if (!s.hungerEnabled) return 0;
        if (exhausted(m, s)) return 3;
        if (m.sat < 10) return 2;
        if (m.sat < 30) return 1;
        return 0;
    }

    /** 0 — напоен, 1 — хочет пить, 2 — очень хочет, 3 — обезвожен. По воде 0–1. */
    public static int thirstStage(double hydration, Settings s) {
        if (hydration <= 0) return 3;
        if (hydration < s.veryThirstyBelow) return 2;
        if (hydration < s.thirstyBelow) return 1;
        return 0;
    }

    /** Плотность еды, ккал/г, по составу до поправки качества; NaN — масса неизвестна. */
    public static double density(Food raw, double grams) {
        return grams > 0 && raw.kcal() > 0 ? raw.kcal() / grams : Double.NaN;
    }

    /** Множитель сытости от плотности m(ρ) (§3.1); без массы — 1. */
    public static double densityMult(double density, Settings s) {
        if (!(density > 0)) return 1;
        return clamp(Math.pow(s.satDensityRef / density, s.satDensityExp), s.satMMin, s.satMMax);
    }

    /**
     * Сытость порции «для всех», % шкалы (§3.1): калории {@code food} уже с качеством готовки, {@code density} — до него,
     * {@code quality} — множитель качества и свежести. Перки и приедание сверху — у едока.
     */
    public static double satBase(Food food, double density, double quality, Settings s) {
        double kcal = food.kcal();
        if (kcal <= 0) return 0;
        double protShare = 4 * Math.max(0, food.protein()) / kcal;
        double protein = 1 + s.satProteinBonus * Math.max(0, protShare - 0.2);
        return 100 * s.barsPerRpDay() / s.krefKcal * kcal * densityMult(density, s) * Math.max(0, quality) * protein;
    }

    /** Сколько укусов у предмета (§3.4): 1/8 шкалы, но не меньше укуса на {@link Settings#biteMassG} граммов. */
    public static int bites(double satBase, double grams, Settings s) {
        int bySat = (int) Math.round(satBase / Math.max(0.1, s.bitePercent));
        int byMass = grams > 0 && s.biteMassG > 0 ? (int) Math.ceil(grams / s.biteMassG - 1e-9) : 1;
        return (int) clamp(Math.max(bySat, byMass), 1, Math.max(1, s.bitesMax));
    }

    // ------------------------------------------------------------------ старт и ГМ

    /** Стартовый жир по полу, % (§9): мужчина, женщина, без пола. */
    public static double startFat(int sex, Settings s) {
        return sex == 1 ? s.startFatMale : sex == 2 ? s.startFatFemale : s.startFatNone;
    }

    /** Выставить стартовое тело: мышцы на цели, жир {@code fatPercent}, уставка {@code fatSet} (§9). */
    public static void startBody(NutritionState m, Body b, double fatPercent, double fatSet, Settings s) {
        double lean = leanBase(b) + skillPart(b, s);
        double f = clamp(fatPercent, minFat(b, s), s.maxFatPercent) / 100.0;
        m.leanKg = lean;
        m.fatKg = lean * f / (1 - f);
        m.leanOffset = 0;
        m.fatSet = fatSet;
        m.skillPart = skillPart(b, s);
        m.baseLean = leanBase(b);
        m.pool = 0;
        m.adapt = 1;
    }

    /**
     * ГМ, медкарта: вес и жир прямо. Мышцы становятся новой нормой персонажа ({@code leanOffset}), уставка — новый жир;
     * пул ограничивается мёртвой зоной нового веса (§9).
     */
    public static void setBody(NutritionState m, Body b, double weightKg, double fatPercent, Settings s) {
        double w = Math.max(s.minBmi * b.h2(), weightKg);
        double f = clamp(fatPercent, minFat(b, s), s.maxFatPercent);
        m.fatKg = w * f / 100;
        m.leanKg = w - m.fatKg;
        m.baseLean = leanBase(b);
        m.skillPart = skillPart(b, s);
        m.leanOffset = m.leanKg - (m.baseLean + m.skillPart);
        m.fatSet = f;
        m.pool = clamp(m.pool, lower(m, b, s), upper(m, b, s, 0));
    }

    // ------------------------------------------------------------------ еда

    /**
     * Съесть: {@code satGain} — сытость, которую получает этот едок (с перками и плохим аппетитом), % шкалы. Приедание
     * снижает и усвоение, и сытость (не ниже {@code monotonyUptakeMin}). true — еда приелась.
     */
    public static boolean eat(NutritionState m, Food f, double satGain, Boredom.Meal x, Settings s) {
        boolean fed = Boredom.fedUp(m, x, s);
        double uptake = Boredom.uptake(m, x, s);
        Food g = f.scale(uptake);
        if (s.hungerEnabled) {
            m.sat += Math.max(0, satGain * uptake);
            m.gut += Math.max(0, g.kcal());
        }
        m.dayEaten += Math.max(0, g.kcal());
        if (s.nutrientsEnabled) {
            add(m, NutritionState.PROTEIN, g.protein() * s.proteinPerGram, s);
            add(m, NutritionState.FAT, g.fat() * s.fatPerGram, s);
            add(m, NutritionState.CARBS, g.carbs() * s.carbsPerGram, s);
            add(m, NutritionState.VITAMINS, g.vitamins() * s.vitaminsPerUnit, s);
        }
        // Пить можно и через силу — до maxWater (лишнее уходит быстрее и вредит).
        m.water = Math.max(0, Math.min(Math.max(100, s.maxWater), m.water + g.water()));
        Boredom.add(m, x, s);
        return fed;
    }

    private static void add(NutritionState m, int i, double v, Settings s) {
        m.nutrients[i] = Math.max(0, Math.min(s.nutrientMax, m.nutrients[i] + v));
    }

    /** Внутривенное питание: состав растекается за {@code seconds} секунд игры прямо в пул, мимо шкалы; после — плохой аппетит. */
    public static void feedIntravenous(NutritionState m, Food f, double seconds, Settings s) {
        m.ivKcal += f.kcal();
        m.ivProtein += f.protein();
        m.ivFat += f.fat();
        m.ivCarbs += f.carbs();
        m.ivVitamins += f.vitamins();
        m.ivSeconds = Math.max(m.ivSeconds, Math.max(1, seconds));
        m.poorAppetiteSeconds = Math.max(m.poorAppetiteSeconds, m.ivSeconds + s.ivPoorAppetiteHours * 3600);
    }

    /** Рвота: непереваренное пропадает, переполнение уходит. */
    public static void vomit(NutritionState m) {
        m.gut = 0;
        m.sat = Math.min(m.sat, 100);
    }

    // ------------------------------------------------------------------ шаг

    /** Шаг обмена веществ. Возвращает длительность обморока в секундах, если он случился сейчас (иначе 0). */
    public static int tick(NutritionState m, Input in, Settings s) {
        double dt = in.dt;
        if (dt <= 0) return 0;
        Body b = in.body != null ? in.body : Body.standard(s);
        double dtd = dt * s.bodyTimeScale() / 86400.0;
        boolean hunger = s.hungerEnabled;
        boolean body = s.weightEnabled && hunger && !in.advancing;
        double w0 = m.weightKg();

        followBody(m, b, s, body);
        double def = deficit(m, b, s), sur = surplus(m, b, s, in.deadHighShift);
        if (hunger) {
            double aim = 1 - s.adaptDeficit * def + s.adaptSurplus * sur;
            m.adapt += (aim - m.adapt) * (1 - Math.exp(-dtd / Math.max(0.01, s.adaptTauRpDays)));
        }

        double factor = s.activityFactor * (in.sleeping ? s.sleepFactor : 1) * (in.cold ? s.coldFactor : 1) * in.metabolism;
        double bmrDay = bmr(m, s);
        double load = Math.max(0, in.exertionKcal) * Math.pow(Math.max(1, m.weightKg()) / 70.0, s.moveWeightExp);
        double extra = Math.max(0, in.extraKcal);
        double spend0 = bmrDay * factor * dtd + load + extra;
        double spend = bmrDay * factor * m.adapt * dtd + load + extra;
        double normal = bmrDay * s.activityFactor * dtd;
        // Активность относительно обычной: от неё — трата воды.
        double activity = normal > 0 ? clamp(spend / normal, 0.5, 3) : 1;

        double ivKcal = iv(m, dt, s);

        if (hunger) {
            double a = dtd > 0 ? clamp(spend0 / (s.krefKcal * dtd), 0.3, 4) : 1;
            double appetite = (1 + s.appetiteDeficit * def - s.appetiteSurplus * sur) * appetiteAnchor(m, s);
            double drain = 100 * s.barsPerRpDay() * a * appetite * (in.sleeping ? s.sleepHunger : 1) * dtd * (m.sat > 100 ? s.over100Drain : 1);
            m.sat = Math.max(0, m.sat - drain);
            double dig = m.gut * (1 - Math.exp(-dtd * 24 / Math.max(0.1, s.stomachEmptyRpHours)));
            m.gut -= dig;
            m.pool = clamp(m.pool + dig + ivKcal - spend, s.poolMin, s.poolMax);
            // Баланс суток ведёт вес — пул держим в мёртвой зоне, чтобы при возврате к пулу не было скачка.
            if (s.weightFromDayBalance) m.pool = clamp(m.pool, lower(m, b, s), upper(m, b, s, in.deadHighShift));
        }
        m.dayEaten += ivKcal;
        if (body) {
            if (s.weightStepRpHours <= 0) {
                weightStep(m, b, in, s, dtd);
            } else {
                m.weightClock += dtd * 24;
                if (m.weightClock >= s.weightStepRpHours) {
                    weightStep(m, b, in, s, m.weightClock / 24);
                    m.weightClock = 0;
                }
            }
            muscleStep(m, b, s, dtd);
        }

        double fade = Math.exp(-dtd);
        m.daySpent = m.daySpent * fade + spend;
        m.dayEaten *= fade;
        m.dayLoad = m.dayLoad * fade + load + extra;
        if (s.weightFromDayBalance) {
            if (!in.advancing) m.trend = heading(m, b, s, in.deadHighShift);
        } else if (dtd > 0 && !in.advancing) {
            m.trend += ((m.weightKg() - w0) / dtd - m.trend) * (1 - Math.exp(-dtd / 2));
        }
        if (hunger && !in.advancing) {
            double h = dtd * 24;
            if (m.sat <= 0) m.satZeroHours += h;
            else if (m.sat >= 10) m.satZeroHours = 0;
            m.exhaustHours = exhausted(m, s) ? m.exhaustHours + h : 0;
        } else if (!hunger) {
            m.satZeroHours = m.exhaustHours = 0;
        }

        double nts = s.nutrientTimeScale();
        double hydration = -1;
        if (in.ownWater && s.thirstEnabled) {
            m.water = Math.max(0, m.water - s.waterLossPerHour * nts * activity * Math.max(0, in.water) * dt / 3600.0);
            if (m.water > 100) m.water = Math.max(100, m.water - s.overWaterLossPerHour * dt / 3600.0);
            hydration = m.water / 100;
        } else if (in.externalHydration >= 0) {
            hydration = in.externalHydration;
            if (in.lsoWater && s.thirstEnabled)
                m.lsoWaterDebt += s.waterLossPerHour * nts * activity * Math.max(0, in.water) * dt / 3600.0;
        }
        if (hydration < 0) m.dehydratedSeconds = 0;
        else if (hydration <= 0) m.dehydratedSeconds += dt;
        else if (hydration >= s.veryThirstyBelow) m.dehydratedSeconds = 0;

        if (s.nutrientsEnabled) {
            // Убыль за RP-сутки при расходе эталона; расход с адаптацией и нагрузкой (§10).
            double k = spend / Math.max(1, s.krefKcal);
            double[] perDay = {s.proteinPerRpDay, s.fatPerRpDay, s.carbsPerRpDay, s.vitaminsPerRpDay};
            for (int i = 0; i < NutritionState.COUNT; i++) m.nutrients[i] = Math.max(0, m.nutrients[i] - perDay[i] * k);
        }
        Boredom.decay(m, s.monotonyDecayPerHour * nts * dt / 3600.0);
        Conditions.update(m, s, hydration < 0 ? -1 : Math.min(1, hydration), dt);
        if (m.overfillWindowSeconds > 0) {
            m.overfillWindowSeconds = Math.max(0, m.overfillWindowSeconds - dt);
            if (m.overfillWindowSeconds <= 0) m.overfillLimitHits = 0;
        }
        m.poorAppetiteSeconds = Math.max(0, m.poorAppetiteSeconds - dt);

        return in.advancing ? 0 : faint(m, in, s, dt);
    }

    /**
     * Тело поменялось: рост и пол сдвигают личную поправку (мышцы те же); рост Силы и Телосложения (опыт, перк, ГМ) даёт
     * мышцы сразу и без цены из пула: калории тренировки уже потрачены нагрузкой.
     */
    static void followBody(NutritionState m, Body b, Settings s, boolean grow) {
        double base = leanBase(b);
        if (m.baseLean > 0 && Math.abs(base - m.baseLean) > 1e-9) m.leanOffset -= base - m.baseLean;
        m.baseLean = base;
        double part = skillPart(b, s);
        double up = part - m.skillPart;
        if (grow && up > 1e-9) m.leanKg += up;
        m.skillPart = part;
    }

    /**
     * Вес за {@code dtd} RP-суток (§5.3). Пул: что за мёртвой зоной, уходит в вес. Баланс суток (docs/11 §3): в вес
     * идёт выход баланса за зону × время — излишек сверх верха в жир, недобор ниже низа — из жира и мышц.
     */
    static void weightStep(NutritionState m, Body b, Input in, Settings s, double dtd) {
        double v = Math.max(0.01, s.weightSpeed);
        double u = upper(m, b, s, in.deadHighShift), l = lower(m, b, s);
        if (s.weightFromDayBalance) {
            double bal = balance(m, s);
            if (bal > u) gainFat(m, in, s, (bal - u) * dtd, v);
            else if (bal < l) loseWeight(m, b, s, (l - bal) * dtd, v, dtd);
            return;
        }
        if (m.pool > u) {
            double x = (m.pool - u) * (1 - Math.exp(-s.etaGain * dtd));
            m.pool -= x;
            gainFat(m, in, s, x, v);
        } else if (m.pool < l) {
            double x = (l - m.pool) * (1 - Math.exp(-s.etaLoss * dtd));
            m.pool += x;
            loseWeight(m, b, s, x, v, dtd);
        }
    }

    /** {@code x} ккал излишка — в жир (с множителями набора), не выше предела жира. */
    private static void gainFat(NutritionState m, Input in, Settings s, double x, double v) {
        double k = in.gainMult * (m.condActive[Conditions.CARBS_HIGH] ? s.carbsFatMult : 1);
        double maxFat = s.maxFatPercent >= 99 ? Double.MAX_VALUE : m.leanKg * s.maxFatPercent / (100 - s.maxFatPercent);
        m.fatKg = Math.min(maxFat, m.fatKg + x * v * k / s.kcalPerKgFat);
    }

    /** {@code x} ккал недобора — из жира и мышц (чем меньше жира, тем больше из мышц). */
    private static void loseWeight(NutritionState m, Body b, Settings s, double x, double v, double dtd) {
        if (m.weightKg() <= s.minBmi * b.h2()) return;  // дно: долг «прощается»
        double mf = minFat(b, s), fp = m.fatPercent();
        double phi = fp <= mf ? 1 : fp >= mf + 5 ? 0.10 : 1 - 0.9 * (fp - mf) / 5;
        double dl = Math.min(phi * x * v / s.kcalPerKgLean, m.leanKg * s.leanLossCapPerRpDay * dtd);
        m.leanKg -= dl;
        double minFatKg = m.leanKg * mf / (100 - mf);
        m.fatKg = Math.max(Math.min(m.fatKg, minFatKg), m.fatKg - (1 - phi) * x * v / s.kcalPerKgFat);
    }

    /** Мышцы к цели: растут, пока недобор не глубок и белка хватает; лишние уходят (§7.1). */
    static void muscleStep(NutritionState m, Body b, Settings s, double dtd) {
        double t = target(m, b, s);
        if (m.leanKg < t) {
            double d = deficit(m, b, s);
            boolean protein = !s.nutrientsEnabled || m.nutrients[NutritionState.PROTEIN] >= s.regrowMinProtein;
            if (!protein || d >= s.regrowMaxDeficit) return;
            double r = s.leanRegrowPerRpDay * (1 + s.leanTrainBonus * training(m, s)) * (1 - d / Math.max(1e-6, s.regrowMaxDeficit));
            double dl = (t - m.leanKg) * (1 - Math.exp(-r * dtd));
            m.leanKg += dl;
            double cost = dl * s.kcalPerKgLean / Math.max(0.01, s.weightSpeed);
            if (s.weightFromDayBalance) m.daySpent += cost;
            else m.pool = Math.max(s.poolMin, m.pool - cost);
        } else if (m.leanKg > t) {
            m.leanKg -= (m.leanKg - t) * (1 - Math.exp(-s.leanDecayPerRpDay * dtd));
        }
    }

    /** Капельница за шаг: нутриенты — в запас, калории — вернуть (в пул). */
    private static double iv(NutritionState m, double dt, Settings s) {
        if (m.ivSeconds <= 0) return 0;
        double share = Math.min(1, dt / m.ivSeconds);
        if (s.nutrientsEnabled) {
            add(m, NutritionState.PROTEIN, m.ivProtein * share * s.proteinPerGram, s);
            add(m, NutritionState.FAT, m.ivFat * share * s.fatPerGram, s);
            add(m, NutritionState.CARBS, m.ivCarbs * share * s.carbsPerGram, s);
            add(m, NutritionState.VITAMINS, m.ivVitamins * share * s.vitaminsPerUnit, s);
        }
        double kcal = m.ivKcal * share;
        m.ivKcal -= kcal;
        m.ivProtein -= m.ivProtein * share;
        m.ivFat -= m.ivFat * share;
        m.ivCarbs -= m.ivCarbs * share;
        m.ivVitamins -= m.ivVitamins * share;
        m.ivSeconds = Math.max(0, m.ivSeconds - dt);
        if (m.ivSeconds <= 0) m.ivKcal = m.ivProtein = m.ivFat = m.ivCarbs = m.ivVitamins = 0;
        return kcal;
    }

    /** Голодные обмороки (сытость на нуле или истощение) и от жажды: первый — сразу, дальше — через случайные промежутки. */
    private static int faint(NutritionState m, Input in, Settings s, double dt) {
        boolean risk = (s.hungerEnabled && (m.satZeroHours >= s.faintAfterRpHours || m.exhaustHours >= s.faintAfterRpHours))
                || m.dehydratedSeconds >= s.dehydrationFaintAfterMinutes * 60;
        if (!risk) {
            m.faintCountdown = -1;
            return 0;
        }
        if (m.faintCountdown < 0) m.faintCountdown = 0;
        m.faintCountdown -= dt;
        if (m.faintCountdown > 0) return 0;
        m.faintCountdown = lerp(s.faintIntervalMinMinutes, s.faintIntervalMaxMinutes, in.random.nextDouble()) * 60;
        return (int) Math.round(lerp(s.faintMinSeconds, s.faintMaxSeconds, in.random.nextDouble()));
    }

    /**
     * Прокрутка времени (сон, команда ГМа): шаги по минуте, без обмороков. Шкала и своя вода не ниже доли {@code floor}
     * (и не ниже, чем были); пул остаётся в {@code [min(P₀, L), max(P₀, U)]}, вес и мышцы стоят — прокруткой нельзя
     * ни похудеть, ни поправиться (§9).
     */
    public static void advance(NutritionState m, double hours, Input base, Settings s) {
        Body b = base.body != null ? base.body : Body.standard(s);
        double p0 = m.pool;
        double low = Math.min(p0, lower(m, b, s)), high = Math.max(p0, upper(m, b, s, base.deadHighShift));
        double b0 = m.dayEaten - m.daySpent;
        double bLow = Math.min(b0, lower(m, b, s)), bHigh = Math.max(b0, upper(m, b, s, base.deadHighShift));
        double startSat = m.sat, startWater = m.water;
        double left = hours * 3600;
        while (left > 0) {
            Input in = new Input();
            in.dt = Math.min(60, left);
            in.sleeping = base.sleeping;
            in.metabolism = base.metabolism;
            in.deadHighShift = base.deadHighShift;
            in.gainMult = base.gainMult;
            in.water = base.water;
            in.ownWater = base.ownWater;
            in.externalHydration = base.externalHydration;
            in.lsoWater = base.lsoWater;
            in.body = b;
            in.random = base.random;
            in.advancing = true;
            tick(m, in, s);
            left -= in.dt;
            m.pool = clamp(m.pool, low, high);
            if (s.weightFromDayBalance) {
                double bal = m.dayEaten - m.daySpent;
                if (bal < bLow) m.daySpent = m.dayEaten - bLow;
                else if (bal > bHigh) m.daySpent = m.dayEaten - bHigh;
            }
            if (base.floor > 0) {
                m.sat = Math.max(m.sat, Math.min(base.floor * 100, startSat));
                if (base.ownWater) m.water = Math.max(m.water, Math.min(base.floor * 100, startWater));
                m.dehydratedSeconds = 0;
            }
        }
        m.faintCountdown = -1;
    }

    static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
