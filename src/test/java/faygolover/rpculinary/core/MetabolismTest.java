package faygolover.rpculinary.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Вес 2.0: числа спецификации {@code docs/08_weight_v2_spec_2026-11-24.md} (§13 и др.), посчитанные моделью
 * {@code docs/08_weight_v2_sim.py}. Сутки RP — 3 часа, сессия — 7 часов игры, шаг — минута.
 */
class MetabolismTest {
    private static final int SESSION_MIN = 7 * 60;

    private static Settings settings() {
        Settings s = new Settings();
        s.followRpDay = false;
        s.hoursPerRpDay = 3;
        // Числа спецификации 08 — модель с пулом, как до упрощения 03.12 (docs/11); новая модель — CasualTest.
        s.weightFromDayBalance = false;
        s.weightStepRpHours = 0;
        s.deadHigh0 = 900;
        s.deadLow0 = -500;
        s.proteinPerRpDay = 14;
        s.fatPerRpDay = 17;
        s.carbsPerRpDay = 26;
        s.vitaminsPerRpDay = 16;
        return s;
    }

    private static Metabolism.Body male(Settings s, double strength, double fitness) {
        return new Metabolism.Body(1.75, s.refLmiMale, 1, 8, strength, fitness);
    }

    private static NutritionState start(Settings s, Metabolism.Body b, double fat) {
        NutritionState m = new NutritionState();
        m.resetFood(s);
        Metabolism.startBody(m, b, fat, fat, s);
        m.initialized = true;
        return m;
    }

    private static Metabolism.Input in(Metabolism.Body b) {
        Metabolism.Input in = new Metabolism.Input();
        in.dt = 60;
        in.body = b;
        in.ownWater = false;
        in.random = new Random(1);
        return in;
    }

    /** Минута: еда {@code mult} от расхода (без адаптации) прямо в желудок. */
    private static void minute(NutritionState m, Metabolism.Body b, Settings s, double mult, double exertion) {
        double dtd = 60 * s.bodyTimeScale() / 86400;
        m.gut += Metabolism.bmr(m, s) * s.activityFactor * dtd * mult;
        m.nutrients[NutritionState.PROTEIN] = 60;
        Metabolism.Input i = in(b);
        i.exertionKcal = exertion;
        Metabolism.tick(m, i, s);
    }

    private static double session(NutritionState m, Metabolism.Body b, Settings s, double mult) {
        double w0 = m.weightKg();
        for (int k = 0; k < SESSION_MIN; k++) minute(m, b, s, mult, 0);
        return m.weightKg() - w0;
    }

    @Test
    void startAndSpendMatchSpec() {
        Settings s = settings();
        NutritionState m = start(s, male(s, 3, 3), 15);
        assertEquals(66.7, m.weightKg(), 0.05, "мужчина 175 см, 15 %");
        assertEquals(1569, Metabolism.bmr(m, s), 1, "BMR эталона");
        assertEquals(2040, Metabolism.bmr(m, s) * s.activityFactor, 2, "расход эталона в RP-сутки");
        assertEquals(1, Metabolism.rho(m, male(s, 3, 3), s), 1e-9);
    }

    @Test
    void fixedIntakeMatchesTable() {
        Settings s = settings();
        Metabolism.Body b = male(s, 3, 3);
        double[] gain130 = new double[3], loss0 = new double[2], keep100 = new double[3];
        NutritionState a = start(s, b, 15), c = start(s, b, 15), z = start(s, b, 15);
        for (int i = 0; i < 3; i++) {
            gain130[i] = session(a, b, s, 1.3);
            keep100[i] = session(c, b, s, 1.0);
        }
        for (int i = 0; i < 2; i++) loss0[i] = session(z, b, s, 0);
        assertEquals(0.43, gain130[2], 0.04, "+30 % еды: +0,43 кг за сессию");
        assertEquals(0.01, gain130[0], 0.03, "первая сессия почти без изменений (мёртвая зона, желудок)");
        assertEquals(-1.50, loss0[1], 0.08, "без еды: −1,5 кг за сессию");
        for (double d : keep100) assertEquals(0, d, 0.02, "100 % — вес стоит");
    }

    /** По аппетиту: ест, когда сытость ниже 30 %, до 100 %; смешанная еда, сытость порции × {@code satMult}. */
    private static double byAppetite(NutritionState m, Metabolism.Body b, Settings s, double satMult, int sessions) {
        Food bite = new Food(100, 5, 3.3, 15, 1, 0);
        double satPerBite = Metabolism.satBase(bite, 1.2, 1, s) * satMult;
        for (int k = 0; k < sessions * SESSION_MIN; k++) {
            if (m.sat < 30) while (m.sat < 100) Metabolism.eat(m, bite, satPerBite, new Boredom.Meal(-1, -1, "", 0, false, false), s);
            m.nutrients[NutritionState.PROTEIN] = 60;
            Metabolism.tick(m, in(b), s);
        }
        return m.weightKg();
    }

    @Test
    void setPointHoldsWeightByAppetite() {
        Settings s = settings();
        s.monotonyEnabled = false;
        Metabolism.Body b = male(s, 3, 3);
        assertEquals(66.7, byAppetite(start(s, b, 15), b, s, 1, 12), 0.4, "смешанная еда по аппетиту — вес держится");
        double glutton = byAppetite(start(s, b, 15), b, s, s.satGlutton, 30);
        double small = byAppetite(start(s, b, 15), b, s, s.satSmallEater, 30);
        assertEquals(69.7, glutton, 0.8, "Обжора по аппетиту держится около 70 кг");
        assertEquals(64.3, small, 0.8, "Малоежка по аппетиту держится около 64 кг");
    }

    @Test
    void levelUpBringsMusclesAtOnce() {
        Settings s = settings();
        NutritionState m = start(s, male(s, 7, 7), 15);
        double lean = m.leanKg;
        Metabolism.Body up = male(s, 8, 7);
        NutritionState same = start(s, male(s, 7, 7), 15);
        minute(m, up, s, 1, 0);
        minute(same, male(s, 7, 7), s, 1, 0);
        assertEquals(lean + 1.75 * 1.75 * s.kLeanStrength, m.leanKg, 0.01, "мышцы пришли вместе с уровнем");
        assertEquals(same.pool, m.pool, 1, "без долга в пуле: калории тренировки уже потрачены нагрузкой");
        assertEquals(1, Metabolism.rho(m, up, s), 1e-6, "уровень не просел");
    }

    @Test
    void musclesReturnOnNormalFood() {
        Settings s = settings();
        Metabolism.Body b = male(s, 8, 8);
        NutritionState m = start(s, b, 15);
        for (int i = 0; i < 6; i++) session(m, b, s, 0);
        double starved = Metabolism.rho(m, b, s);
        assertTrue(starved < 0.5, "голодовка снизила потенциал: " + starved);
        assertEquals(4.8, 8 * Metabolism.muscleFactor(starved, s), 0.2, "Сила 8 → 4,8 после 6 сессий голода");
        for (int i = 0; i < 8; i++) session(m, b, s, 1.0);
        assertEquals(6.3, 8 * Metabolism.muscleFactor(Metabolism.rho(m, b, s), s), 0.3, "еда 100 % без упражнений: Сила → 6,3 за 8 сессий");
    }

    @Test
    void femaleDystrophicIsUnderNotExhausted() {
        Settings s = settings();
        Metabolism.Body b = new Metabolism.Body(1.5, s.refLmiFemale, s.buildDystrophic, 20, 3, 3);
        NutritionState m = start(s, b, 20 * s.dystrophicFatShare);
        assertEquals(14, m.fatPercent(), 0.01, "жир 0,7 нижней нормы");
        assertEquals(37.3, m.weightKg(), 0.1);
        assertTrue(m.fatPercent() >= 10 && m.weightKg() / 2.25 >= 16, "не «истощение» (жир ≥ половины нормы, ИМТ ≥ 16)");
    }

    @Test
    void setBodyMakesNewNorm() {
        Settings s = settings();
        Metabolism.Body b = male(s, 3, 3);
        NutritionState m = start(s, b, 15);
        Metabolism.setBody(m, b, 58, 12, s);
        assertEquals(58, m.weightKg(), 1e-9);
        assertEquals(1, Metabolism.rho(m, b, s), 1e-9, "выставленные мышцы — новая норма");
        assertEquals(12, m.fatSet, 1e-9, "уставка — новый жир");
        double w = m.weightKg();
        for (int i = 0; i < 2; i++) session(m, b, s, 1.0);
        assertEquals(w, m.weightKg(), 0.05, "мышцы не тают к формуле");
    }

    @Test
    void advanceDoesNotChangeWeight() {
        Settings s = settings();
        Metabolism.Body b = male(s, 3, 3);
        NutritionState m = start(s, b, 15);
        m.gut = 3000;
        m.sat = 120;
        double w = m.weightKg();
        Metabolism.Input base = in(b);
        base.floor = 0.2;
        Metabolism.advance(m, 12, base, s);
        assertEquals(w, m.weightKg(), 1e-9, "прокруткой не поправиться");
        m.pool = -400;
        m.sat = 50;
        Metabolism.advance(m, 12, base, s);
        assertEquals(w, m.weightKg(), 1e-9, "и не похудеть");
        assertTrue(m.sat >= 20 - 1e-9, "шкала не ниже порога прокрутки");
    }

    @Test
    void satietyAndBitesFollowTable() {
        Settings s = settings();
        Food mixed = new Food(1000, 50, 33, 150, 5, 0);
        assertEquals(40, Metabolism.satBase(mixed, 1.2, 1, s), 0.01, "1000 ккал смешанной еды — 40 % шкалы");
        assertEquals(3, Metabolism.bites(40, 0, s));
        assertEquals(1, Metabolism.bites(18, 250, s), "буханка 250 г — один укус");
        assertEquals(3, Metabolism.bites(18, 600, s), "суп 600 г — три укуса по массе");
        assertEquals(8, Metabolism.bites(100, 0, s), "полная шкала — 8 укусов");
        assertEquals(2.0, Metabolism.densityMult(0.25, s), 1e-9, "суп сытнее, не больше ×2");
        assertEquals(0.45, Metabolism.densityMult(9, s), 1e-9, "масло — не меньше ×0,45");
        assertEquals(0.6, Cooking.satQuality(Cooking.OVERCOOKED, false, s), 1e-9);
        assertEquals(0.5 * 0.85, Cooking.satQuality(Cooking.BURNT, true, s), 1e-9, "подгорело и испорчено");
    }

    @Test
    void exhaustionIsOnlyDeepDeficit() {
        Settings s = settings();
        NutritionState m = start(s, male(s, 3, 3), 15);
        m.sat = 0;
        m.pool = -600;
        assertEquals(2, Metabolism.hungerStage(m, s), "пропущенный обед — «нет сил», а не истощение");
        m.pool = -1600;
        assertEquals(3, Metabolism.hungerStage(m, s), "истощение — только при пуле ниже −1500");
        m.sat = 80;
        assertEquals(3, Metabolism.hungerStage(m, s), "на одних огурцах: сыт, но истощён");
    }
}
