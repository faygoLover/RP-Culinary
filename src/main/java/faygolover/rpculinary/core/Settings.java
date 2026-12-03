package faygolover.rpculinary.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Числа питания. Поля с комментариями — настройки сервера ({@code rpculinary-server.toml}): конфиг заполняет их
 * по имени поля (см. {@code CulinaryConfig}). Логика ядра читает только этот класс — её можно проверять без игры.
 */
public final class Settings {
    /** Поле — настройка сервера: раздел конфига и описание. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    public @interface Cfg {
        String section();

        String doc();
    }

    private static volatile Settings current = new Settings();

    public static Settings get() {
        return current;
    }

    public static void set(Settings s) {
        current = s;
    }

    // ------------------------------------------------------------------ общее
    @Cfg(section = "general", doc = "Голод в калориях вместо ванильных окорочков. false — ванильный голод, остальное (вода, нутриенты) работает.")
    public boolean hungerEnabled = true;
    @Cfg(section = "general", doc = "Своя жажда, если не стоит LSO.")
    public boolean thirstEnabled = true;
    @Cfg(section = "general", doc = "Нутриенты (белки, жиры, углеводы, витамины) и «приелось».")
    public boolean nutrientsEnabled = true;
    @Cfg(section = "general", doc = "Вес и жир меняются от калорий.")
    public boolean weightEnabled = true;
    @Cfg(section = "general", doc = "Сутки для тела — сутки RP Time (день + ночь, через RP Core). false — своя длина ниже.")
    public boolean followRpDay = true;
    @Cfg(section = "general", doc = "Сколько часов игры (в сети) — одни сутки для тела, если follow_rp_day = false или RP Core не знает сутки.")
    public double hoursPerRpDay = 6;
    @Cfg(section = "general", doc = "Скорость расхода еды и воды поверх суток: 1 — по суткам, 2 — вдвое быстрее, 0.5 — вдвое медленнее. Команда: /rpculinary speed <число>.")
    public double consumptionSpeed = 1;
    /** Сутки RP в часах от RP Core (сервер ставит каждый тик); 0 — неизвестно. Не настройка. */
    public double liveDayHours = 0;

    // ------------------------------------------------------------------ сытость S (Вес 2.0, docs/08 §3)
    @Cfg(section = "satiety", doc = "За сколько RP-часов пустеет шкала сытости на покое (24 / это = сколько раз за сутки). Это ритм еды, не баланс: калории те же. Команда: /rpculinary bar <часов>.")
    public double fullBarRpHours = 30;
    @Cfg(section = "satiety", doc = "Эталонный расход, ккал за RP-сутки: шкала и подсказки «+N % сытости» считаются от него.")
    public double krefKcal = 2000;
    @Cfg(section = "satiety", doc = "Плотность еды (ккал на грамм): сытость × (эталон / плотность)^степень, в пределах мин…макс. Суп и овощи сытнее на калорию, масло и шоколад — наоборот.")
    public double satDensityRef = 1.2;
    @Cfg(section = "satiety", doc = "Плотность еды (ккал на грамм): сытость × (эталон / плотность)^степень, в пределах мин…макс. Суп и овощи сытнее на калорию, масло и шоколад — наоборот.")
    public double satDensityExp = 0.5;
    @Cfg(section = "satiety", doc = "Плотность еды (ккал на грамм): сытость × (эталон / плотность)^степень, в пределах мин…макс. Суп и овощи сытнее на калорию, масло и шоколад — наоборот.")
    public double satMMin = 0.45;
    @Cfg(section = "satiety", doc = "Плотность еды (ккал на грамм): сытость × (эталон / плотность)^степень, в пределах мин…макс. Суп и овощи сытнее на калорию, масло и шоколад — наоборот.")
    public double satMMax = 2.0;
    @Cfg(section = "satiety", doc = "Белок сытнее: × (1 + это · (доля белка в калориях − 0,2)), не меньше 1.")
    public double satProteinBonus = 0.5;
    @Cfg(section = "satiety", doc = "Сытость нового персонажа, %.")
    public double startSatiety = 70;
    @Cfg(section = "satiety", doc = "Во сне шкала пустеет медленнее: множитель.")
    public double sleepHunger = 0.3;
    @Cfg(section = "satiety", doc = "Выше 100 % шкала пустеет во столько раз быстрее (переевший быстрее приходит в норму).")
    public double over100Drain = 1.5;
    @Cfg(section = "satiety", doc = "Аппетит при недоборе (×(1 + это·глубина)) и при избытке (×(1 − это·глубина)).")
    public double appetiteDeficit = 0.25;
    @Cfg(section = "satiety", doc = "Аппетит при недоборе (×(1 + это·глубина)) и при избытке (×(1 − это·глубина)).")
    public double appetiteSurplus = 0.15;
    @Cfg(section = "satiety", doc = "Уставка жира: аппетит × (1 − это · (жир% − уставка%)) в пределах мин…макс. Тело держит своё телосложение, если есть «по аппетиту».")
    public double appetiteFatK = 0.05;
    @Cfg(section = "satiety", doc = "Уставка жира: аппетит × (1 − это · (жир% − уставка%)) в пределах мин…макс. Тело держит своё телосложение, если есть «по аппетиту».")
    public double appetiteFatMin = 0.7;
    @Cfg(section = "satiety", doc = "Уставка жира: аппетит × (1 − это · (жир% − уставка%)) в пределах мин…макс. Тело держит своё телосложение, если есть «по аппетиту».")
    public double appetiteFatMax = 1.4;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatBurnt = 0.85;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatOvercooked = 0.6;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatCharcoal = 0.3;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatUndercooked = 0.9;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatExcellent = 1.1;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatMasterpiece = 1.2;
    @Cfg(section = "satiety", doc = "Сытость порции по качеству готовки и свежести: подгорело, пережарено, уголь, недожарено, отлично, шедевр, испорченное.")
    public double qualitySatSpoiled = 0.5;
    @Cfg(section = "satiety", doc = "Тяжесть в животе с такой сытости, %.")
    public double heavyS = 110;
    @Cfg(section = "satiety", doc = "Тошнота выше такой сытости, %; у Слабого и Железного желудка — свои.")
    public double nauseaS = 140;
    @Cfg(section = "satiety", doc = "Боль в животе выше такой сытости, %; у Слабого и Железного желудка — свои.")
    public double painS = 170;
    @Cfg(section = "satiety", doc = "Рвота с такой сытости, % (сытость → 100, желудок пустеет).")
    public double vomitS = 200;
    @Cfg(section = "satiety", doc = "Слабый желудок: тошнота и боль с такой сытости, %.")
    public double weakStomachNausea = 125;
    @Cfg(section = "satiety", doc = "Слабый желудок: тошнота и боль с такой сытости, %.")
    public double weakStomachPain = 150;
    @Cfg(section = "satiety", doc = "Железный желудок: тошнота и боль с такой сытости, %.")
    public double ironStomachNausea = 170;
    @Cfg(section = "satiety", doc = "Железный желудок: тошнота и боль с такой сытости, %.")
    public double ironStomachPain = 190;
    @Cfg(section = "satiety", doc = "Укус при сытости 100–140 % естся во столько раз дольше.")
    public double eatSlowOver100 = 2;
    @Cfg(section = "satiety", doc = "Укус при сытости выше 140 % естся во столько раз дольше.")
    public double eatSlowOver140 = 3;

    // ------------------------------------------------------------------ расход и пул калорий (docs/08 §2, §4, §5)
    @Cfg(section = "energy", doc = "Обычная активность (ходьба, работа руками) — множитель к обмену веществ в покое.")
    public double activityFactor = 1.3;
    @Cfg(section = "energy", doc = "Сон — множитель расхода.")
    public double sleepFactor = 0.9;
    @Cfg(section = "energy", doc = "Холод (LSO) — множитель расхода.")
    public double coldFactor = 1.15;
    @Cfg(section = "energy", doc = "Обмен веществ в покое: основа + за кг сухой массы + за кг жира, ккал за RP-сутки.")
    public double bmrBase = 300;
    @Cfg(section = "energy", doc = "Обмен веществ в покое: основа + за кг сухой массы + за кг жира, ккал за RP-сутки.")
    public double bmrLeanPerKg = 21.6;
    @Cfg(section = "energy", doc = "Обмен веществ в покое: основа + за кг сухой массы + за кг жира, ккал за RP-сутки.")
    public double bmrFatPerKg = 4.5;
    @Cfg(section = "energy", doc = "RP Stamina: ккал на каждые 100 ВОССТАНОВЛЕННОЙ выносливости (калории уходят на отдых после нагрузки; минута бега ≈ 960).")
    public double kcalPer100Stamina = 5;
    @Cfg(section = "energy", doc = "Без RP Stamina: ккал за минуту бега.")
    public double sprintKcalPerMinute = 50;
    @Cfg(section = "energy", doc = "Нагрузка тяжёлого стоит больше: × (вес / 70)^это.")
    public double moveWeightExp = 0.7;
    @Cfg(section = "energy", doc = "Адаптация обмена: при недоборе обмен × (1 − это·глубина), при избытке × (1 + это·глубина); инерция в RP-сутках.")
    public double adaptDeficit = 0.12;
    @Cfg(section = "energy", doc = "Адаптация обмена: при недоборе обмен × (1 − это·глубина), при избытке × (1 + это·глубина); инерция в RP-сутках.")
    public double adaptSurplus = 0.06;
    @Cfg(section = "energy", doc = "Адаптация обмена: при недоборе обмен × (1 − это·глубина), при избытке × (1 + это·глубина); инерция в RP-сутках.")
    public double adaptTauRpDays = 2;
    @Cfg(section = "energy", doc = "Желудок переваривается за столько RP-часов (калории доходят до пула с задержкой).")
    public double stomachEmptyRpHours = 4;
    @Cfg(section = "energy", doc = "Пул калорий: нижняя и верхняя граница (запасаться впрок и копить долг без дна нельзя).")
    public double poolMin = -2000;
    @Cfg(section = "energy", doc = "Пул калорий: нижняя и верхняя граница (запасаться впрок и копить долг без дна нельзя).")
    public double poolMax = 3000;
    @Cfg(section = "energy", doc = "Вес, стадии, аппетит, мышцы и истощение — от баланса последних RP-суток (съел − потратил), а не от пула калорий. false — пул, как до 03.12.")
    public boolean weightFromDayBalance = true;
    @Cfg(section = "energy", doc = "Мёртвая зона на идеальном весе: верх, низ (ккал; при балансе суток — ккал за сутки). Между ними вес стоит.")
    public double deadHigh0 = 600;
    @Cfg(section = "energy", doc = "Мёртвая зона на идеальном весе: верх, низ (ккал; при балансе суток — ккал за сутки). Между ними вес стоит.")
    public double deadLow0 = -300;
    @Cfg(section = "energy", doc = "Верх мёртвой зоны не ниже, ккал.")
    public double deadHighMin = 200;
    @Cfg(section = "energy", doc = "Мёртвая зона: верх + это за кг сверх идеального веса; низ + за кг ниже «тонкого» веса и + за кг сверх идеального.")
    public double kUp = 60;
    @Cfg(section = "energy", doc = "Мёртвая зона: верх + это за кг сверх идеального веса; низ + за кг ниже «тонкого» веса и + за кг сверх идеального.")
    public double kLowUnder = 100;
    @Cfg(section = "energy", doc = "Мёртвая зона: верх + это за кг сверх идеального веса; низ + за кг ниже «тонкого» веса и + за кг сверх идеального.")
    public double kLowOver = 30;
    @Cfg(section = "energy", doc = "Скорость ухода пула за мёртвую зону в вес, доля в RP-сутки: набор, потеря.")
    public double etaGain = 1.5;
    @Cfg(section = "energy", doc = "Скорость ухода пула за мёртвую зону в вес, доля в RP-сутки: набор, потеря.")
    public double etaLoss = 1.0;
    @Cfg(section = "energy", doc = "Истощение: пул ниже этой доли нижней границы (−2000 · 0,75 = −1500).")
    public double exhaustionPoolShare = 0.75;

    // ------------------------------------------------------------------ вес и тело (docs/08 §5, §7, §9)
    @Cfg(section = "weight", doc = "Один множитель скорости веса: набор и потеря жира и мышц. 2,5 = 3080 ккал на кг жира и 720 на кг мышц.")
    public double weightSpeed = 2.5;
    @Cfg(section = "weight", doc = "Вес пересчитывается раз в столько RP-часов (0 — непрерывно).")
    public double weightStepRpHours = 1;
    @Cfg(section = "weight", doc = "Сколько ккал в килограмме жира.")
    public double kcalPerKgFat = 7700;
    @Cfg(section = "weight", doc = "Сколько ккал в килограмме мышц.")
    public double kcalPerKgLean = 1800;
    @Cfg(section = "weight", doc = "ИМТ: идеальный, «тонкий» (граница мёртвой зоны), не ниже.")
    public double idealBmi = 22;
    @Cfg(section = "weight", doc = "ИМТ: идеальный, «тонкий» (граница мёртвой зоны), не ниже.")
    public double thinBmi = 19;
    @Cfg(section = "weight", doc = "ИМТ: идеальный, «тонкий» (граница мёртвой зоны), не ниже.")
    public double minBmi = 12.5;
    @Cfg(section = "weight", doc = "Жира не больше, %.")
    public double maxFatPercent = 60;
    @Cfg(section = "weight", doc = "Жира не меньше: такая доля нижней нормы пола и возраста (М 4,8 %, Ж 12 %).")
    public double essFatShare = 0.6;
    @Cfg(section = "weight", doc = "Потолок потери мышц, доля сухой массы за RP-сутки.")
    public double leanLossCapPerRpDay = 0.006;
    @Cfg(section = "weight", doc = "Стартовый жир, %: мужчина, женщина, пол не указан.")
    public double startFatMale = 15;
    @Cfg(section = "weight", doc = "Стартовый жир, %: мужчина, женщина, пол не указан.")
    public double startFatFemale = 27;
    @Cfg(section = "weight", doc = "Стартовый жир, %: мужчина, женщина, пол не указан.")
    public double startFatNone = 21;
    @Cfg(section = "weight", doc = "Сухая масса на квадрат роста (кг/м²) при Силе и Телосложении 3: мужчина, женщина, пол не указан.")
    public double refLmiMale = 18.5;
    @Cfg(section = "weight", doc = "Сухая масса на квадрат роста (кг/м²) при Силе и Телосложении 3: мужчина, женщина, пол не указан.")
    public double refLmiFemale = 15.5;
    @Cfg(section = "weight", doc = "Сухая масса на квадрат роста (кг/м²) при Силе и Телосложении 3: мужчина, женщина, пол не указан.")
    public double refLmiNone = 17;
    @Cfg(section = "weight", doc = "Мышцы: за уровень Силы и за уровень Телосложения сверх 3, кг на м² роста.")
    public double kLeanStrength = 0.15;
    @Cfg(section = "weight", doc = "Мышцы: за уровень Силы и за уровень Телосложения сверх 3, кг на м² роста.")
    public double kLeanFitness = 0.08;
    @Cfg(section = "weight", doc = "Мышцы растут к цели: доля разницы за RP-сутки; тренировка ускоряет в (1 + бонус) раз.")
    public double leanRegrowPerRpDay = 0.09;
    @Cfg(section = "weight", doc = "Мышцы растут к цели: доля разницы за RP-сутки; тренировка ускоряет в (1 + бонус) раз.")
    public double leanTrainBonus = 2;
    @Cfg(section = "weight", doc = "Лишние мышцы (выше цели) уходят: доля разницы за RP-сутки.")
    public double leanDecayPerRpDay = 0.10;
    @Cfg(section = "weight", doc = "Мышцы не растут при недоборе глубже этого (0–1); мельче — рост × (1 − недобор / это).")
    public double regrowMaxDeficit = 0.5;
    @Cfg(section = "weight", doc = "Мышцы растут, только если белка в запасе не меньше.")
    public double regrowMinProtein = 40;
    @Cfg(section = "weight", doc = "Потеря мышц снижает действующие Силу и Телосложение: при полной потере потенциала — на такую долю (временно, до возврата мышц).")
    public double detrainK = 0.7;
    @Cfg(section = "weight", doc = "Полная «тренировка» — нагрузка не меньше такой доли суточного расхода.")
    public double trainMinShare = 0.15;
    @Cfg(section = "weight", doc = "Дистрофик: мышцы × это; стартовый жир — такая доля нижней нормы пола.")
    public double buildDystrophic = 0.92;
    @Cfg(section = "weight", doc = "Дистрофик: мышцы × это; стартовый жир — такая доля нижней нормы пола.")
    public double dystrophicFatShare = 0.7;
    @Cfg(section = "weight", doc = "Жирный: мышцы × это.")
    public double buildObese = 1.05;
    @Cfg(section = "weight", doc = "Анорексичка: уставка жира выше стартового на столько п.п.")
    public double anorexiaSetShift = 5;
    @Cfg(section = "weight", doc = "Еда, чей состав неизвестен: ккал за единицу ванильной сытости.")
    public double kcalPerFoodPoint = 90;

    // ------------------------------------------------------------------ голод
    @Cfg(section = "hunger", doc = "Голодные обмороки: сытость на нуле или истощение дольше стольких RP-часов.")
    public double faintAfterRpHours = 16;
    @Cfg(section = "hunger", doc = "Обмороки: промежуток между ними, минут игры.")
    public double faintIntervalMinMinutes = 10;
    @Cfg(section = "hunger", doc = "Обмороки: промежуток между ними, минут игры.")
    public double faintIntervalMaxMinutes = 20;
    @Cfg(section = "hunger", doc = "Длительность обморока, секунд.")
    public double faintMinSeconds = 10;
    @Cfg(section = "hunger", doc = "Длительность обморока, секунд.")
    public double faintMaxSeconds = 30;
    @Cfg(section = "hunger", doc = "«Нет сил» (очень голоден или очень хочет пить): выносливость, скорость, удар.")
    public double weakStaminaCap = 0.8;
    @Cfg(section = "hunger", doc = "«Нет сил» (очень голоден или очень хочет пить): выносливость, скорость, удар.")
    public double weakSpeedPenalty = 0.05;
    @Cfg(section = "hunger", doc = "«Нет сил» (очень голоден или очень хочет пить): выносливость, скорость, удар.")
    public double weakAttackPenalty = 0.1;
    @Cfg(section = "hunger", doc = "Без мода тела (RP Medicine): истощение отнимает здоровье, но не ниже стольких единиц (2 = сердце).")
    public double healthFloor = 6;
    @Cfg(section = "hunger", doc = "Без мода тела: раз во столько секунд истощение отнимает единицу здоровья.")
    public double exhaustionDamageSeconds = 60;
    @Cfg(section = "hunger", doc = "Без мода тела: сытый и напоенный восстанавливает единицу здоровья раз во столько секунд (0 — никогда).")
    public double regenSecondsPerHp = 10;
    @Cfg(section = "hunger", doc = "Без мода тела: сытый и напоенный восстанавливает единицу здоровья раз во столько секунд (0 — никогда).")
    public double regenMinSatiety = 0.5;
    @Cfg(section = "hunger", doc = "Без мода тела: сытый и напоенный восстанавливает единицу здоровья раз во столько секунд (0 — никогда).")
    public double regenMinWater = 0.3;

    // ------------------------------------------------------------------ вода
    @Cfg(section = "water", doc = "Своя вода: минус столько процентов за час игры при обычной активности (при «сутках» 6 часов; иначе пересчитывается).")
    public double waterLossPerHour = 15;
    @Cfg(section = "water", doc = "С LSO: вода тратится по времени RP (пауза, сутки, скорость расхода), а не по усталости LSO.")
    public boolean lsoThirstByTime = true;
    @Cfg(section = "water", doc = "Суп, похлёбка, рагу (по названию предмета) поят на столько процентов, если их нет в датапаке drinks.")
    public double soupWater = 10;
    @Cfg(section = "water", doc = "Пьётся (анимация питья), но нет ни в базе RP Core, ни в drinks: поит на столько процентов (и строка в лог).")
    public double unknownDrinkWater = 10;
    @Cfg(section = "water", doc = "Вода нового игрока, %.")
    public double startWater = 90;
    @Cfg(section = "water", doc = "Вода ниже этой доли (0–1) — «хочется пить».")
    public double thirstyBelow = 0.3;
    @Cfg(section = "water", doc = "Ниже этой доли — сильная жажда, нет сил.")
    public double veryThirstyBelow = 0.1;
    @Cfg(section = "water", doc = "Через сколько минут без воды — обмороки.")
    public double dehydrationFaintAfterMinutes = 30;

    // ------------------------------------------------------------------ аппетит
    @Cfg(section = "appetite", doc = "Анорексия (черта rpcore:anorexic): обмен веществ во столько раз.")
    public double perkAnorexiaMetab = 1.1;
    @Cfg(section = "appetite", doc = "Быстрый обмен веществ (rpcore:fast_metabolism): расход во столько раз; верх мёртвой зоны выше на столько (набрать труднее).")
    public double perkFastMetab = 1.1;
    @Cfg(section = "appetite", doc = "Быстрый обмен веществ (rpcore:fast_metabolism): расход во столько раз; верх мёртвой зоны выше на столько (набрать труднее).")
    public double perkFastDeadHigh = 400;
    @Cfg(section = "appetite", doc = "Склонность к полноте (rpcore:slow_metabolism): расход во столько раз; верх мёртвой зоны на столько (ниже — набрать легче); набор жира во столько раз.")
    public double perkGainMetab = 0.9;
    @Cfg(section = "appetite", doc = "Склонность к полноте (rpcore:slow_metabolism): расход во столько раз; верх мёртвой зоны на столько (ниже — набрать легче); набор жира во столько раз.")
    public double perkGainDeadHigh = -300;
    @Cfg(section = "appetite", doc = "Склонность к полноте (rpcore:slow_metabolism): расход во столько раз; верх мёртвой зоны на столько (ниже — набрать легче); набор жира во столько раз.")
    public double perkGainSpeed = 1.15;
    @Cfg(section = "appetite", doc = "Сытость порции: Обжора, Малоежка, Анорексичка, плохой аппетит (после капельницы, сильно приелось).")
    public double satGlutton = 0.8;
    @Cfg(section = "appetite", doc = "Сытость порции: Обжора, Малоежка, Анорексичка, плохой аппетит (после капельницы, сильно приелось).")
    public double satSmallEater = 1.2;
    @Cfg(section = "appetite", doc = "Сытость порции: Обжора, Малоежка, Анорексичка, плохой аппетит (после капельницы, сильно приелось).")
    public double satAnorexia = 1.25;
    @Cfg(section = "appetite", doc = "Сытость порции: Обжора, Малоежка, Анорексичка, плохой аппетит (после капельницы, сильно приелось).")
    public double satPoorAppetite = 1.5;
    @Cfg(section = "appetite", doc = "Гурман (черта rpcore:gourmet): обычная еда приедается во столько раз быстрее.")
    public double gourmetMonotony = 1.5;
    @Cfg(section = "appetite", doc = "После внутривенного питания плохой аппетит столько часов игры.")
    public double ivPoorAppetiteHours = 3;

    // ------------------------------------------------------------------ нутриенты (перенесено из RP Medicine)
    @Cfg(section = "nutrients", doc = "Запас за грамм белка, жира, углеводов и за единицу витаминов.")
    public double proteinPerGram = 0.2;
    @Cfg(section = "nutrients", doc = "Запас за грамм белка, жира, углеводов и за единицу витаминов.")
    public double fatPerGram = 0.27;
    @Cfg(section = "nutrients", doc = "Запас за грамм белка, жира, углеводов и за единицу витаминов.")
    public double carbsPerGram = 0.1;
    @Cfg(section = "nutrients", doc = "Запас за грамм белка, жира, углеводов и за единицу витаминов.")
    public double vitaminsPerUnit = 0.22;
    @Cfg(section = "nutrients", doc = "Трата запаса за RP-сутки при расходе 2000 ккал (растёт с расходом, с адаптацией обмена): белок, жиры, углеводы, витамины. 03.12: от «нормального дня» (два мясных блюда, хлеб или каша, овощное), docs/11 §8.")
    public double proteinPerRpDay = 22;
    @Cfg(section = "nutrients", doc = "Трата запаса за RP-сутки при расходе 2000 ккал (растёт с расходом, с адаптацией обмена): белок, жиры, углеводы, витамины. 03.12: от «нормального дня» (два мясных блюда, хлеб или каша, овощное), docs/11 §8.")
    public double fatPerRpDay = 15;
    @Cfg(section = "nutrients", doc = "Трата запаса за RP-сутки при расходе 2000 ккал (растёт с расходом, с адаптацией обмена): белок, жиры, углеводы, витамины. 03.12: от «нормального дня» (два мясных блюда, хлеб или каша, овощное), docs/11 §8.")
    public double carbsPerRpDay = 24;
    @Cfg(section = "nutrients", doc = "Трата запаса за RP-сутки при расходе 2000 ккал (растёт с расходом, с адаптацией обмена): белок, жиры, углеводы, витамины. 03.12: от «нормального дня» (два мясных блюда, хлеб или каша, овощное), docs/11 §8.")
    public double vitaminsPerRpDay = 20;
    @Cfg(section = "nutrients", doc = "Предел запаса нутриента.")
    public double nutrientMax = 120;
    @Cfg(section = "nutrients", doc = "Запас нутриентов нового игрока.")
    public double nutrientStart = 60;
    @Cfg(section = "nutrients", doc = "Последствия избытка нутриента (выше nutrient_high): камни от белка, давление и тошнота от жира, жир от углеводов, тяжесть, сонливость, советы и строки о переборе. false — шкала просто полная (решение 03.12).")
    public boolean excessEffects = false;
    @Cfg(section = "nutrients", doc = "Нехватка (ниже), избыток (выше), баланс (все в полосе).")
    public double nutrientLow = 20;
    @Cfg(section = "cooking", doc = "Кухонный стол: каждая необязательная добавка (соль, специи, зелень) — как столько уровней «Кулинарии» к качеству.")
    public double kitchenExtraLevel = 0.5;
    @Cfg(section = "cooking", doc = "Кухонный стол: блюдо тяжелее минимума рецепта не больше чем во столько раз.")
    public double kitchenAmountMax = 2.5;
    @Cfg(section = "nutrients", doc = "Нехватка (ниже), избыток (выше), баланс (все в полосе).")
    public double nutrientHigh = 100;
    @Cfg(section = "nutrients", doc = "Нехватка (ниже), избыток (выше), баланс (все в полосе).")
    public double balancedMin = 35;
    @Cfg(section = "nutrients", doc = "Нехватка (ниже), избыток (выше), баланс (все в полосе).")
    public double balancedMax = 85;
    @Cfg(section = "nutrients", doc = "Без мода тела: нехватка углеводов — выносливость и скорость; белка — удар; избыток жира — тяжело.")
    public double carbsLowStaminaCap = 0.75;
    @Cfg(section = "nutrients", doc = "Без мода тела: нехватка углеводов — выносливость и скорость; белка — удар; избыток жира — тяжело.")
    public double carbsLowSpeedPenalty = 0.05;
    @Cfg(section = "nutrients", doc = "Без мода тела: нехватка углеводов — выносливость и скорость; белка — удар; избыток жира — тяжело.")
    public double proteinLowAttackPenalty = 0.15;
    @Cfg(section = "nutrients", doc = "Без мода тела: нехватка углеводов — выносливость и скорость; белка — удар; избыток жира — тяжело.")
    public double fatHighStaminaCap = 0.85;
    @Cfg(section = "nutrients", doc = "Без мода тела: нехватка углеводов — выносливость и скорость; белка — удар; избыток жира — тяжело.")
    public double fatHighSpeedPenalty = 0.05;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public boolean monotonyEnabled = true;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public double monotonyThreshold = 5;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public double monotonyDecayPerHour = 2;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public double monotonyVarietyRelief = 0.5;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public double monotonyUptakeStep = 0.05;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public double monotonyUptakeMin = 0.8;
    @Cfg(section = "nutrients", doc = "«Приелось»: включено; с какого числа недавних порций одного вида; тает в час; другой вид освежает на; усвоение хуже на шаг за порцию сверх порога, но не ниже; есть дольше во сколько раз.")
    public double monotonyEatSlow = 1.3;
    @Cfg(section = "nutrients", doc = "«Приелось» по способу готовки (суп, жареное, выпечка…): с какого числа недавних порций; вес порции для способа (мягче вида).")
    public double methodThreshold = 7;
    @Cfg(section = "nutrients", doc = "«Приелось» по способу готовки (суп, жареное, выпечка…): с какого числа недавних порций; вес порции для способа (мягче вида).")
    public double methodWeight = 0.7;
    @Cfg(section = "nutrients", doc = "«Приелось» по самому блюду (то же самое подряд): с какого числа недавних порций.")
    public double dishThreshold = 3;
    @Cfg(section = "nutrients", doc = "Нелюбимое надоедает во столько раз быстрее и естся во столько раз дольше; сухпайки и консервы надоедают во столько раз быстрее (но усваиваются всегда).")
    public double dislikedWeight = 2;
    @Cfg(section = "nutrients", doc = "Нелюбимое надоедает во столько раз быстрее и естся во столько раз дольше; сухпайки и консервы надоедают во столько раз быстрее (но усваиваются всегда).")
    public double dislikedEatSlow = 1.3;
    @Cfg(section = "nutrients", doc = "Нелюбимое надоедает во столько раз быстрее и естся во столько раз дольше; сухпайки и консервы надоедают во столько раз быстрее (но усваиваются всегда).")
    public double rationWeight = 1.5;
    @Cfg(section = "nutrients", doc = "«Сыт и доволен»: столько разных видов еды за RP-сутки без нехватки нутриентов; восстановление выносливости до конца суток +доля.")
    public double varietyKinds = 4;
    @Cfg(section = "nutrients", doc = "«Сыт и доволен»: столько разных видов еды за RP-сутки без нехватки нутриентов; восстановление выносливости до конца суток +доля.")
    public double contentStaminaRegen = 0.1;
    @Cfg(section = "portions", doc = "Еда по частям: большое блюдо (от двух шагов) естся укусами по столько ккал; остаток от 1 до 2 шагов — последним укусом. Это же — «порция» для счётчиков «приелось».")
    public double portionStepKcal = 400;
    @Cfg(section = "portions", doc = "Укус — такая доля шкалы сытости, % (от сытности еды «для всех»).")
    public double bitePercent = 12.5;
    @Cfg(section = "portions", doc = "Не меньше одного укуса на столько граммов (миску супа не съесть за раз).")
    public double biteMassG = 250;
    @Cfg(section = "portions", doc = "Суп, похлёбка, рагу, каша без веса в таблице весов: порция столько граммов (для сытости по плотности и укусов).")
    public double soupPortionG = 500;
    @Cfg(section = "portions", doc = "Укусов у одного предмета не больше.")
    public double bitesMax = 16;
    @Cfg(section = "portions", doc = "Еда по частям включена.")
    public boolean bitesEnabled = true;

    // ------------------------------------------------------------------ готовка (навык «Кулинария»)
    @Cfg(section = "cooking", doc = "Готовка: качество блюд и опыт навыка «Кулинария» (уровни ведёт RP Perks; без него — как 10).")
    public boolean cookingEnabled = true;
    @Cfg(section = "cooking", doc = "Разброс качества: чем больше, тем случайнее (в уровнях навыка).")
    public double qualitySpread = 1.5;
    @Cfg(section = "cooking", doc = "Неудача (недожарено или сгорело), если уровень минус половина сложности плюс случайность ниже этого.")
    public double burntBelow = -1.5;
    @Cfg(section = "cooking", doc = "Доля неудач, которые «недожарено» (остальные — сгорело), 0–1.")
    public double undercookedShare = 0.5;
    @Cfg(section = "cooking", doc = "Сгорело: провал глубже стольких уровней — уже «пережарено».")
    public double overcookedDepth = 1.5;
    @Cfg(section = "cooking", doc = "Сгорело: провал глубже стольких уровней — «уголь».")
    public double charcoalDepth = 3;
    @Cfg(section = "cooking", doc = "После клика по плите, котлу, верстаку столько секунд новые блюда в инвентаре считаются приготовленными игроком.")
    public double cookContextSeconds = 5;
    @Cfg(section = "cooking", doc = "Сырое (мясо, рыба; теги forge:raw_*, «raw» в id, правила питания), съеденное сырым: шанс пищевого отравления (тошнота; с RP Medicine — рвота).")
    public double rawMeatPoisonChance = 0.3;
    @Cfg(section = "cooking", doc = "Шанс отравления блюдом «недожарено».")
    public double poisonUndercooked = 0.15;
    @Cfg(section = "cooking", doc = "Шанс отравления блюдом «подгорело».")
    public double poisonBurnt = 0.04;
    @Cfg(section = "cooking", doc = "Шанс отравления блюдом «пережарено».")
    public double poisonOvercooked = 0.04;
    @Cfg(section = "cooking", doc = "Шанс, что от «угля» вырвет (уголь ещё и естся втрое дольше).")
    public double poisonCharcoal = 0.2;
    @Cfg(section = "cooking", doc = "«Уголь» естся во столько раз дольше.")
    public double charcoalEatSlow = 3;
    @Cfg(section = "cooking", doc = "Чистюля (черта rpcore:clean): шанс отравления в столько раз — и когда ест сам, и у блюд, которые он приготовил.")
    public double cleanPoisonFactor = 0.5;
    @Cfg(section = "cooking", doc = "Сонливость (RP Needs): готовит хуже на столько уровней.")
    public double sleepStage2CookPenalty = 1;
    @Cfg(section = "cooking", doc = "Валится с ног и дальше: готовит хуже на столько уровней.")
    public double sleepStage3CookPenalty = 2;
    @Cfg(section = "exotic", doc = "Экзотика без знания группы (журнал или записи исследований): повар готовит на столько уровней хуже, и не выше «хорошего».")
    public double exoticCookPenalty = 3;
    @Cfg(section = "exotic", doc = "Экзотика без знания: блюдо ещё и травит с таким шансом — на любой стадии, даже «хорошее».")
    public double exoticUnknownPoison = 0.35;
    @Cfg(section = "exotic", doc = "Действие групп на того, кто ест (от продукта и того, как приготовили). false — выключить всё.")
    public boolean exoticEffects = true;
    @Cfg(section = "exotic", doc = "Дичь сырая или недожаренная: паразиты проявляются примерно через столько RP-суток (±30 %).")
    public double parasiteDelayRpDays = 1.5;
    @Cfg(section = "exotic", doc = "Паразиты: лёгкая инфекция RP Medicine, % сепсиса (без Medicine — слабость).")
    public double parasiteSepsis = 10;
    @Cfg(section = "exotic", doc = "Домашние питомцы: моральный стресс (RP Psyche) за порцию, если не голодает.")
    public double petsStress = 6;
    @Cfg(section = "exotic", doc = "Корм для животных: стресс от унижения за порцию (при голоде — втрое меньше).")
    public double petFoodStress = 2;
    @Cfg(section = "exotic", doc = "Моллюски и ракообразные сырые или недожаренные: шанс сильного отравления за порцию.")
    public double seafoodPoison = 0.6;
    @Cfg(section = "exotic", doc = "Иглобрюх без знания: паралич (замедление, слабость), секунд.")
    public double fuguSeconds = 180;
    @Cfg(section = "exotic", doc = "Насекомые: после стольких порций за RP-неделю отвращения больше нет.")
    public double insectHabitPortions = 7;
    @Cfg(section = "exotic", doc = "Насекомые: стресс отвращения (RP Psyche) за порцию, пока не привык.")
    public double disgustStress = 3;
    @Cfg(section = "exotic", doc = "Кишки и желудок, не вычищенные (повар или едок без знания, или сырое): шанс кишечной инфекции.")
    public double gutInfection = 0.5;
    @Cfg(section = "exotic", doc = "Кишечная инфекция: % сепсиса RP Medicine.")
    public double gutSepsis = 8;
    @Cfg(section = "exotic", doc = "Сырая кровь: шанс отравления за порцию.")
    public double bloodPoison = 0.3;
    @Cfg(section = "exotic", doc = "Ядовитые грибы (мухомор и т. п.): удар по рассудку (RP Psyche) за порцию.")
    public double mushroomSanity = 8;
    @Cfg(section = "exotic", doc = "Блюдо с дикими грибами от повара без знания: шанс, что грибы спутаны и блюдо ядовито.")
    public double mushroomWildPoison = 0.35;
    @Cfg(section = "exotic", doc = "Поганка: тяжёлое отравление через столько RP-суток.")
    public double liverPoisonDelayRpDays = 1;
    @Cfg(section = "exotic", doc = "Поганка: % сепсиса RP Medicine (без Medicine — сильный голод и слабость).")
    public double liverPoisonSepsis = 25;
    @Cfg(section = "exotic", doc = "Нижний мир: согрев (эффект LSO «горячая еда»), секунд.")
    public double netherWarmSeconds = 120;
    @Cfg(section = "exotic", doc = "Нижний мир: сильная жажда — минус столько процентов воды за порцию.")
    public double netherThirst = 15;
    @Cfg(section = "exotic", doc = "Край: дезориентация (тошнота, звон в ушах), секунд.")
    public double endConfusionSeconds = 6;
    @Cfg(section = "exotic", doc = "Монстры и мутанты: шанс отравиться токсинами за порцию.")
    public double monstersPoison = 0.5;
    @Cfg(section = "exotic", doc = "Монстры: со знанием (повар или едок) шанс отравления во столько раз.")
    public double monstersKnownFactor = 0.4;
    @Cfg(section = "exotic", doc = "Древний страж (тег rpculinary:effect/mining_fatigue): усталость, секунд.")
    public double fatigueSeconds = 60;
    @Cfg(section = "exotic", doc = "Испорченное: шанс пищевого отравления за порцию (Железный желудок снижает).")
    public double spoiledPoison = 0.6;
    @Cfg(section = "exotic", doc = "Заражённое: сепсис RP Medicine сразу, % (дальше жар); без Medicine — отравление.")
    public double infectedSepsis = 15;
    @Cfg(section = "exotic", doc = "Заражённое: сколько часов после еды сепсис ещё растёт (как испорченная кровь Medicine).")
    public double infectedSepsisHours = 1;
    @Cfg(section = "exotic", doc = "Радиоактивное: доза облучения Mekanism за порцию, Зв; без Mekanism — отравление.")
    public double radioactiveDose = 0.3;
    @Cfg(section = "exotic", doc = "Аномальное: удар по рассудку (RP Psyche) за порцию — отсюда галлюцинации.")
    public double anomalousSanity = 6;
    @Cfg(section = "exotic", doc = "Человечина без «Каннибала»: удар по рассудку (RP Psyche) за порцию.")
    public double humanSanity = 15;
    @Cfg(section = "exotic", doc = "Человечина без «Каннибала»: шанс рвоты за порцию.")
    public double humanVomitChance = 0.7;
    @Cfg(section = "exotic", doc = "Сладости: прилив сил, потом сонливость. false — выключить.")
    public boolean candyDrowsy = true;
    @Cfg(section = "exotic", doc = "Сладости: прилив — выносливость восстанавливается быстрее столько секунд, потом 10 минут сонливости.")
    public double sugarSeconds = 120;
    @Cfg(section = "exotic", doc = "Сладости: на столько быстрее восстановление выносливости во время прилива (0.2 = +20 %).")
    public double sugarRegenBoost = 0.2;
    @Cfg(section = "exotic", doc = "Сладости: «зуб заныл» возможен после стольких порций за RP-сутки (с «Плохими зубами» — сразу).")
    public double sweetsTeethAfter = 5;
    @Cfg(section = "exotic", doc = "Сладости: шанс «зуб заныл» за порцию, когда он возможен; 0 — выключено.")
    public double candyTeethChance = 0.25;
    @Cfg(section = "cooking", doc = "Полевой повар (черта rpcore:field_cook): на костре и в коптильне — плюс столько уровней.")
    public double fieldCookBonus = 2;
    @Cfg(section = "cooking", doc = "Кухонный кошмар (черта rpcore:kitchen_nightmare): минус столько уровней при готовке.")
    public double kitchenNightmarePenalty = 3;

    // ------------------------------------------------------------------ разделка туш (блок 3 переделки, решения 28–29.10.2026)
    @Cfg(section = "butchery", doc = "Разделка туш Butchery по навыку «Кулинария»: потери в обрезки, опыт, доп. разрезы. false — как в Butchery.")
    public boolean butcherSkill = true;
    @Cfg(section = "butchery", doc = "Навык на 2+ уровня ниже порога туши: такая доля мяса и органов уходит в потери.")
    public double butcherLossFar = 0.6;
    @Cfg(section = "butchery", doc = "Навык на 1 уровень ниже порога: доля потерь.")
    public double butcherLossNear = 0.3;
    @Cfg(section = "butchery", doc = "Навык ровно на пороге: доля потерь (выше порога — без потерь).")
    public double butcherLossAt = 0.1;
    @Cfg(section = "butchery", doc = "Потерянное мясо: такая доля его веса возвращается обрезками (по 250 г), остальное — в отход.")
    public double butcherLostToScraps = 0.5;
    @Cfg(section = "butchery", doc = "Опыт «Кулинарии» за разрез: множитель (0 — без опыта).")
    public double butcherXp = 1;
    @Cfg(section = "butchery", doc = "Доска FD, навык выше порога: шанс получить с куска +1 порцию.")
    public double boardBonusChance = 0.25;
    @Cfg(section = "butchery", doc = "Туши в инвентаре: замедление растёт с весом и достигает максимума при стольких кг (корова ~125 кг).")
    public double carcassSlowKg = 160;
    @Cfg(section = "butchery", doc = "Туши в инвентаре: максимальное замедление, доля скорости (0 — без замедления).")
    public double carcassSlowMax = 0.8;

    // ------------------------------------------------------------------ стадии баланса и телосложение (docs/08 §6, §8.2)
    @Cfg(section = "body_effects", doc = "Недобор: скорость −это·глубина; восстановление выносливости × (1 − это·глубина); запас × (1 − это·глубина).")
    public double stageSpeedDeficit = 0.03;
    @Cfg(section = "body_effects", doc = "Недобор: скорость −это·глубина; восстановление выносливости × (1 − это·глубина); запас × (1 − это·глубина).")
    public double stageRegenDeficit = 0.15;
    @Cfg(section = "body_effects", doc = "Недобор: скорость −это·глубина; восстановление выносливости × (1 − это·глубина); запас × (1 − это·глубина).")
    public double stageStaminaDeficit = 0.05;
    @Cfg(section = "body_effects", doc = "Избыток: восстановление выносливости × (1 − это·глубина).")
    public double stageRegenSurplus = 0.05;
    @Cfg(section = "body_effects", doc = "Телосложение: скорость −это за полный «высокий жир», за «низкий жир», за слабые мышцы.")
    public double bodySpeedFatHigh = 0.05;
    @Cfg(section = "body_effects", doc = "Телосложение: скорость −это за полный «высокий жир», за «низкий жир», за слабые мышцы.")
    public double bodySpeedFatLow = 0.02;
    @Cfg(section = "body_effects", doc = "Телосложение: скорость −это за полный «высокий жир», за «низкий жир», за слабые мышцы.")
    public double bodySpeedMuscleLow = 0.03;
    @Cfg(section = "body_effects", doc = "Телосложение: запас выносливости × (1 + это · отклонение мышц от нормы, −1…1).")
    public double bodyStaminaMuscle = 0.10;
    @Cfg(section = "body_effects", doc = "Телосложение: восстановление выносливости × (1 − это · высокий жир) · (1 − это · низкий жир).")
    public double bodyRegenFatHigh = 0.15;
    @Cfg(section = "body_effects", doc = "Телосложение: восстановление выносливости × (1 − это · высокий жир) · (1 − это · низкий жир).")
    public double bodyRegenFatLow = 0.25;

    // ------------------------------------------------------------------ еда и питьё через силу
    @Cfg(section = "overfill", doc = "Вода больше 100 % — питьё во столько раз медленнее.")
    public double forcedDrinkSlow = 2;
    @Cfg(section = "overfill", doc = "Тошнота: шанс рвоты в минуту.")
    public double nauseaVomitPerMinute = 0.1;
    @Cfg(section = "overfill", doc = "Боль: шанс рвоты в минуту.")
    public double painVomitPerMinute = 0.3;
    @Cfg(section = "overfill", doc = "Тяжесть: минус к скорости и к восстановлению выносливости.")
    public double heavySpeedPenalty = 0.1;
    @Cfg(section = "overfill", doc = "Тяжесть: минус к восстановлению выносливости.")
    public double heavyRegenPenalty = 0.2;
    @Cfg(section = "overfill", doc = "Столько рвот от переедания за сутки тела — травма желудка.")
    public double stomachInjuryAfter = 2;
    @Cfg(section = "water", doc = "Пить через силу: вода до стольких процентов.")
    public double maxWater = 150;
    @Cfg(section = "water", doc = "Лишняя вода (выше 100 %) уходит со скоростью, % в час игры.")
    public double overWaterLossPerHour = 60;
    @Cfg(section = "water", doc = "Перепил: с такой воды (%) — водная интоксикация (тошнота, слабость, меньше выносливости).")
    public double waterIntoxicationAt = 120;
    @Cfg(section = "water", doc = "Перепил: с такой воды (%) — отёк мозга (обмороки; с RP Medicine — повреждение мозга).")
    public double brainEdemaAt = 140;

    // ------------------------------------------------------------------ долгие последствия (сутки тела)
    @Cfg(section = "conditions", doc = "Долгие последствия нехватки и избытка: включены.")
    public boolean conditionsEnabled = true;
    @Cfg(section = "conditions", doc = "Мало белка столько суток тела подряд — белковая недостаточность.")
    public double proteinDeficiencyDays = 2;
    @Cfg(section = "conditions", doc = "Много белка столько суток — камни в почках.")
    public double kidneyProteinDays = 4;
    @Cfg(section = "conditions", doc = "Мало воды (ниже 30 %) столько суток — камни в почках.")
    public double kidneyWaterDays = 3;
    @Cfg(section = "conditions", doc = "Много жиров столько суток — тошнота после жирного.")
    public double fatNauseaDays = 2;
    @Cfg(section = "conditions", doc = "Много жиров столько суток — повышенное давление.")
    public double pressureDays = 5;
    @Cfg(section = "conditions", doc = "Мало углеводов столько суток — головокружение на бегу.")
    public double carbsDizzyDays = 1;
    @Cfg(section = "conditions", doc = "Много углеводов столько суток — лишнее быстрее идёт в жир.")
    public double carbsFatDays = 1;
    @Cfg(section = "conditions", doc = "Много углеводов: лишнее идёт в жир во столько раз быстрее.")
    public double carbsFatMult = 1.5;
    @Cfg(section = "conditions", doc = "Мало витаминов столько суток — цинга (вдвое дольше — тяжёлая).")
    public double scurvyDays = 3;
    @Cfg(section = "conditions", doc = "Белковая недостаточность без RP Medicine: минус к скорости (отёки).")
    public double proteinDeficiencySpeed = 0.05;

    // ------------------------------------------------------------------ особенности (RP Perks)
    @Cfg(section = "traits", doc = "Железный желудок: шанс отравления едой во столько раз.")
    public double ironStomachPoison = 0.5;
    @Cfg(section = "traits", doc = "Слабый желудок: шанс отравления во столько раз.")
    public double weakStomachPoison = 1.5;
    @Cfg(section = "traits", doc = "Слабый желудок: любая еда — такой шанс отравиться.")
    public double weakStomachAnyFood = 0.05;
    @Cfg(section = "traits", doc = "Мало пьёт: вода тратится во столько раз.")
    public double lowThirstWater = 0.75;
    @Cfg(section = "traits", doc = "Много пьёт: вода тратится во столько раз.")
    public double highThirstWater = 1.25;
    @Cfg(section = "traits", doc = "Плохие зубы: шанс боли на укус.")
    public double badTeethChance = 0.2;

    // ------------------------------------------------------------------ производные

    /** Сколько раз за RP-сутки пустеет шкала сытости на покое (N). */
    /** Зона нутриента для текстов и шкал: без последствий избытка всё выше нормы — «норма». */
    public int nutrientZone(double v) {
        double hi = excessEffects ? nutrientHigh : Double.MAX_VALUE, bmax = excessEffects ? balancedMax : Double.MAX_VALUE;
        return NutritionState.zone(v, nutrientLow, balancedMin, bmax, hi);
    }

    public double barsPerRpDay() {
        return 24.0 / Math.max(1, fullBarRpHours);
    }

    /** Во сколько раз тело живёт быстрее реального времени. */
    public double bodyTimeScale() {
        return 24.0 / rpDayHours() * Math.max(0, consumptionSpeed);
    }

    /** Сутки для тела в реальных часах: от RP Time (через Core) или своя настройка. */
    public double rpDayHours() {
        double h = followRpDay && liveDayHours > 0 ? liveDayHours : hoursPerRpDay;
        return Math.max(0.5, h);
    }

    /** Вода и «приелось» настроены на «сутки» 6 часов: при других сутках трата пересчитывается. */
    public double nutrientTimeScale() {
        return 6.0 / rpDayHours() * Math.max(0, consumptionSpeed);
    }
}
