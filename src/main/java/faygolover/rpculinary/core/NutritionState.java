package faygolover.rpculinary.core;

import java.util.Arrays;
import java.util.LinkedHashMap;

/**
 * Питание одного игрока (Вес 2.0, docs/08). Чистые данные: сохраняет их {@code NutritionData}, считает {@link Metabolism}.
 * Сытость {@link #sat} — объём (шкала, %), пул {@link #pool} — калории; вес меняется, только когда пул вышел из
 * мёртвой зоны.
 */
public final class NutritionState {
    public static final int PROTEIN = 0, FAT = 1, CARBS = 2, VITAMINS = 3, COUNT = 4;
    public static final String[] NUTRIENTS = {"protein", "fat", "carbs", "vitamins"};
    /** Зоны запаса нутриента для слов: нехватка, на грани, норма, многовато, избыток. */
    public static final String[] ZONES = {"low", "edge_low", "ok", "edge_high", "high"};

    /** Зона 0–4 ({@link #ZONES}) по порогам нехватки, полосы баланса и избытка. */
    public static int zone(double v, double low, double balMin, double balMax, double high) {
        if (v < low) return 0;
        if (v < balMin) return 1;
        if (v <= balMax) return 2;
        if (v <= high) return 3;
        return 4;
    }
    /**
     * Виды еды для «приелось»: однообразная еда одного вида надоедает (по виду, а не по предмету). Вид блюда — вид
     * ингредиента с наибольшими калориями.
     */
    public static final String[] CATEGORIES = {"meat", "fish", "grain", "vegetables", "fruit", "sweet", "dairy", "mushrooms", "eggs"};
    /** Способы «как приготовлено» (вторая ось «приелось»; решения Alex 26.10). */
    public static final String[] METHODS = {"soup", "fried", "sandwich", "baked", "porridge", "fresh", "canned", "dessert"};
    /** Сколько последних блюд помнит счётчик «приелось» по блюду. */
    public static final int DISH_MEMORY = 24;

    public static int category(String id) {
        for (int i = 0; i < CATEGORIES.length; i++) if (CATEGORIES[i].equals(id)) return i;
        return -1;
    }

    public static int method(String id) {
        for (int i = 0; i < METHODS.length; i++) if (METHODS[i].equals(id)) return i;
        return -1;
    }

    /** Первое знакомство: тело ещё не выставлено (старт по росту, полу и перкам — на сервере). */
    public boolean initialized;

    /** Шкала сытости, %: 0 — пусто, 100 — сыт, выше — переел (§3). */
    public double sat;
    /** Пул калорий, ккал (§4): вес меняется, только когда он вне мёртвой зоны. */
    public double pool;
    /** Адаптация обмена, около 1 (§2.2). */
    public double adapt = 1;
    /** Желудок: съедено, но ещё не дошло до пула, ккал. */
    public double gut;
    /** Вода, % (0–100; выпитое через силу — до {@code maxWater}). */
    public double water = 100;
    /** Сколько процентов воды LSO уже потрачено по времени, но ещё не снято (LSO хранит воду целыми делениями). Не сохраняется. */
    public double lsoWaterDebt;
    public final double[] nutrients = {60, 60, 60, 60};
    /** Недавние порции по видам («приелось»). */
    public final double[] monotony = new double[CATEGORIES.length];
    /** То же по способам и по блюдам (id предмета → порции; старые вытесняются). */
    public final double[] methodMono = new double[METHODS.length];
    public final LinkedHashMap<String, Double> dishMono = new LinkedHashMap<>();
    /** «Сыт и доволен»: RP-сутки ({@code dayTime / 24000}), какие виды за них ели (биты), уже было ли. */
    public long varietyDay = -1;
    public int varietyMask;
    public boolean contentGiven;

    /** Тело: жир и сухая масса (мышцы, кости, вода). */
    public double fatKg;
    public double leanKg;
    /** Личный сдвиг цели мышц (ГМ, медкарта, переход со старых данных), кг (§9). */
    public double leanOffset;
    /** Уставка жира, % (§3.2.1). */
    public double fatSet;
    /** Учтённая часть цели мышц от навыков, кг: её рост сразу даёт мышцы (§7.1). */
    public double skillPart;
    /** Учтённая основа цели мышц (рост, пол, перк телосложения), кг: её смена сдвигает {@link #leanOffset}, а не мышцы. */
    public double baseLean;
    /**
     * Свежий персонаж: ещё столько секунд игры анкета и перки ставят стартовое тело заново, без цены мышц (окно
     * создания). Еда и тело от ГМа закрывают окно. {@link #startKey} — с чем тело ставили в последний раз.
     */
    public double freshSeconds;
    public String startKey = "";

    /** Скользящие суммы за RP-сутки (затухание e^−t): расход, съедено, нагрузка, ккал. */
    public double daySpent, dayEaten, dayLoad;
    /** Сглаженное изменение веса, кг за RP-сутки (слова тренда в окне K). */
    public double trend;
    /** RP-часов подряд: сытость на нуле; тело в истощении. */
    public double satZeroHours, exhaustHours;
    /** Сколько секунд игры подряд вода на нуле. */
    public double dehydratedSeconds;
    /** До следующего обморока, секунд (−1 — не назначен). */
    public double faintCountdown = -1;
    /** Плохой аппетит ещё столько секунд (капельница). */
    public double poorAppetiteSeconds;
    /** Внутривенное питание: сколько ещё влить и за сколько секунд. */
    public double ivKcal, ivProtein, ivFat, ivCarbs, ivVitamins, ivSeconds;

    /** Долгие последствия ({@link Conditions}): прогресс, выздоровление, есть ли состояние. */
    public final double[] condProgress = new double[Conditions.COUNT];
    public final double[] condRecover = new double[Conditions.COUNT];
    public final boolean[] condActive = new boolean[Conditions.COUNT];
    /** Сколько раз за сутки тела рвало от переедания и сколько секунд ещё считаются эти сутки. */
    public int overfillLimitHits;
    public double overfillWindowSeconds;
    /** Особенность веса, уже применённая к телу (emaciated, overweight, obese; пусто — нет). */
    public String appliedBodyTrait = "";

    /** Старые данные (до Веса 2.0) ждут перехода: нужен игрок (рост, пол, перки) — делает сервер. Не сохраняется. */
    public boolean migrate;
    /** Старая сытость для перехода: запас + желудок, ккал. Не сохраняется. */
    public double legacyKcal;

    /** Счётчики «раз в N секунд» без мода тела (восстановление и истощение). */
    public double regenTimer;
    public double exhaustionTimer;

    public double weightKg() {
        return fatKg + leanKg;
    }

    public double fatPercent() {
        double w = weightKg();
        return w > 0 ? fatKg / w * 100 : 0;
    }

    /** Новый игрок: сытость, вода, нутриенты из настроек; тело выставляет {@link Metabolism#startBody}. */
    public void resetFood(Settings s) {
        sat = s.startSatiety;
        pool = 0;
        adapt = 1;
        gut = 0;
        water = s.startWater;
        Arrays.fill(nutrients, s.nutrientStart);
        Arrays.fill(monotony, 0);
        Arrays.fill(methodMono, 0);
        dishMono.clear();
        daySpent = dayEaten = dayLoad = trend = 0;
        satZeroHours = exhaustHours = dehydratedSeconds = 0;
        faintCountdown = -1;
    }

    public void copyFrom(NutritionState o) {
        initialized = o.initialized;
        sat = o.sat;
        pool = o.pool;
        adapt = o.adapt;
        gut = o.gut;
        water = o.water;
        System.arraycopy(o.nutrients, 0, nutrients, 0, COUNT);
        System.arraycopy(o.monotony, 0, monotony, 0, monotony.length);
        System.arraycopy(o.methodMono, 0, methodMono, 0, methodMono.length);
        dishMono.clear();
        dishMono.putAll(o.dishMono);
        varietyDay = o.varietyDay;
        varietyMask = o.varietyMask;
        contentGiven = o.contentGiven;
        fatKg = o.fatKg;
        leanKg = o.leanKg;
        leanOffset = o.leanOffset;
        fatSet = o.fatSet;
        skillPart = o.skillPart;
        baseLean = o.baseLean;
        freshSeconds = o.freshSeconds;
        startKey = o.startKey;
        daySpent = o.daySpent;
        dayEaten = o.dayEaten;
        dayLoad = o.dayLoad;
        trend = o.trend;
        satZeroHours = o.satZeroHours;
        exhaustHours = o.exhaustHours;
        dehydratedSeconds = o.dehydratedSeconds;
        faintCountdown = o.faintCountdown;
        poorAppetiteSeconds = o.poorAppetiteSeconds;
        ivKcal = o.ivKcal;
        ivProtein = o.ivProtein;
        ivFat = o.ivFat;
        ivCarbs = o.ivCarbs;
        ivVitamins = o.ivVitamins;
        ivSeconds = o.ivSeconds;
        System.arraycopy(o.condProgress, 0, condProgress, 0, Conditions.COUNT);
        System.arraycopy(o.condRecover, 0, condRecover, 0, Conditions.COUNT);
        System.arraycopy(o.condActive, 0, condActive, 0, Conditions.COUNT);
        overfillLimitHits = o.overfillLimitHits;
        overfillWindowSeconds = o.overfillWindowSeconds;
        appliedBodyTrait = o.appliedBodyTrait;
        migrate = o.migrate;
        legacyKcal = o.legacyKcal;
    }
}
