package faygolover.rpculinary.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Упрощение 03.12 (docs/11): вес от баланса последних RP-суток, пересчёт раз в RP-час, тренд сразу после еды,
 * избыток нутриентов без последствий, разовый сброс. Сутки RP — 3 часа, шаг — минута.
 */
class CasualTest {
    private static Settings settings() {
        Settings s = new Settings();
        s.followRpDay = false;
        s.hoursPerRpDay = 3;
        return s;
    }

    private static final Metabolism.Body BODY = new Metabolism.Body(1.75, new Settings().refLmiMale, 1, 8, 3, 3);

    private static NutritionState start(Settings s) {
        NutritionState m = new NutritionState();
        m.resetFood(s);
        Metabolism.startBody(m, BODY, 18, 18, s);
        m.initialized = true;
        return m;
    }

    private static Metabolism.Input in() {
        Metabolism.Input in = new Metabolism.Input();
        in.dt = 60;
        in.body = BODY;
        in.ownWater = false;
        in.random = new Random(1);
        return in;
    }

    /** Как {@link Metabolism#eat}: калории в желудок и в «съедено за сутки». */
    private static void eat(NutritionState m, double kcal) {
        m.gut += kcal;
        m.dayEaten += kcal;
    }

    /** {@code minutes} минут игры; каждую минуту еда {@code mult} от обычного расхода. */
    private static void live(NutritionState m, Settings s, double mult, int minutes) {
        double dtd = 60 * s.bodyTimeScale() / 86400;
        for (int k = 0; k < minutes; k++) {
            eat(m, Metabolism.bmr(m, s) * s.activityFactor * dtd * mult);
            m.nutrients[NutritionState.PROTEIN] = 60;
            Metabolism.tick(m, in(), s);
        }
    }

    @Test
    void steadyFoodKeepsWeight() {
        Settings s = settings();
        NutritionState m = start(s);
        live(m, s, 1, 3 * 180);
        double w = m.weightKg();
        live(m, s, 1, 3 * 180);
        assertEquals(w, m.weightKg(), 0.05, "еда по расходу: вес стоит");
        assertEquals(0, m.trend, "тренд — «стоит»");
    }

    @Test
    void overeatingGainsUndereatingLoses() {
        Settings s = settings();
        NutritionState fat = start(s), thin = start(s);
        live(fat, s, 1, 180);
        live(thin, s, 1, 180);
        double w1 = fat.weightKg(), w2 = thin.weightKg();
        live(fat, s, 1.6, 4 * 180);
        live(thin, s, 0.5, 4 * 180);
        assertTrue(fat.weightKg() > w1 + 0.3, "+60 % еды 4 RP-суток — заметный набор: " + (fat.weightKg() - w1));
        assertTrue(thin.weightKg() < w2 - 0.2, "−50 % еды 4 RP-суток — заметная потеря: " + (thin.weightKg() - w2));
        assertEquals(1, fat.trend);
        assertEquals(-1, thin.trend);
    }

    @Test
    void weightChangesOncePerRpHour() {
        Settings s = settings();
        NutritionState m = start(s);
        live(m, s, 1, 180);
        eat(m, 3000);  // большой пир: баланс суток сразу выше зоны
        Metabolism.tick(m, in(), s);
        assertEquals(1, m.trend, "тренд отвечает сразу после еды");
        // RP-час = 7,5 минуты игры при сутках в 3 часа: внутри часа вес не меняется, на границе — меняется.
        double w0 = m.weightKg();
        int changes = 0;
        for (int k = 0; k < 30; k++) {
            double w = m.weightKg();
            Metabolism.tick(m, in(), s);
            if (Math.abs(m.weightKg() - w) > 1e-9) changes++;
        }
        assertTrue(m.weightKg() > w0, "после пира вес растёт");
        assertTrue(changes >= 3 && changes <= 5, "за 30 минут (4 RP-часа) — 4 пересчёта, а не каждую минуту: " + changes);
    }

    @Test
    void excessHasNoEffectsByDefault() {
        Settings s = settings();
        NutritionState m = start(s);
        for (int i = 0; i < NutritionState.COUNT; i++) m.nutrients[i] = s.nutrientMax;
        for (int k = 0; k < 6; k++) Conditions.update(m, s, 1, 86400.0 * 3 / 24);
        assertFalse(m.condActive[Conditions.HIGH_PRESSURE] || m.condActive[Conditions.CARBS_HIGH]
                || m.condActive[Conditions.FAT_NAUSEA] || m.condActive[Conditions.KIDNEY_STONES], "перебор без последствий");
        assertFalse(Nutrients.high(m, NutritionState.FAT, s));
        assertEquals(2, s.nutrientZone(s.nutrientMax), "полная шкала — «норма»");
        s.excessEffects = true;
        for (int k = 0; k < 40; k++) Conditions.update(m, s, 1, 3 * 3600);
        assertTrue(m.condActive[Conditions.HIGH_PRESSURE], "переключатель возвращает избыток");
        assertEquals(4, s.nutrientZone(s.nutrientMax));
    }

    @Test
    void sleepDoesNotStarveOnPaper() {
        Settings s = settings();
        NutritionState m = start(s);
        live(m, s, 1, 180);
        double b0 = Metabolism.balance(m, s);
        Metabolism.Input base = in();
        base.sleeping = true;
        Metabolism.advance(m, 8, base, s);
        double lo = Math.min(b0, Metabolism.lower(m, BODY, s));
        assertTrue(Metabolism.balance(m, s) >= lo - 1e-6, "сон не уводит баланс суток ниже зоны");
    }
}
