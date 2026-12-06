# RP Culinary — карта

Версия на момент написания: 1.1.0 (03.12.2026; упрощение и кухня — docs/11). Факты по классам, событиям, пакетам — `docs/INDEX.md`.

## 1. Что делает и чего не делает

Питание: сытость в калориях вместо ванильных окорочков, вода, белки-жиры-углеводы-витамины, вес и жир тела от
съеденного, «приелось», вкусы персонажа. Еда — глотками и укусами, можно кормить другого. Готовка с навыком
«Кулинария» (стадии блюда, качество, поваренные книги), разделка туш и переработка мяса с сохранением «из кого»,
мешки и ящики с продуктами, группы экзотической еды с последствиями (паразиты, отравления, отвращение).
Для остальных модов семейства — мод питания RP Core (`NutritionProvider`).

За этим — не сюда:
- последствия для тела (сепсис, обморок, ощущения, осмотр) — мод тела через `RpCoreAPI.body()`;
- стресс и рассудок от еды — `RpCoreAPI.stressImpulse`, `sanityHit`;
- что считается водой, кофе, алкоголем — общая база `Consumables` RP Core (датапак);
- расход калорий от нагрузки приходит снаружи: соседи зовут `NutritionProvider.burnKcal` (реализация — `server/CulinaryProvider`);
- навык «Кулинария» и знания групп экзотики хранит RP Perks (сюда `RpCoreAPI.skill`, `grantKnowledge`, `hasTrait`).

## 2. Как течёт работа

**Шаг раз в секунду (Вес 2.0, `docs/08`).** `server/CulinaryService.onPlayerTick` → `step`: тело игрока для формул
(`body`: анкета Core, перк телосложения, сырые Сила и Телосложение через `skillBase`) и перки обмена (`perks`) →
ядро `core/Metabolism.tick`: шкала сытости `sat` (пустеет от расхода, аппетит со стадией и уставкой жира), желудок
`gut` → пул калорий `pool`, мёртвая зона [L, U] → вес (жир и мышцы), мышцы к цели, адаптация обмена, нутриенты за
RP-сутки, вода → `server/BodyEffects.step` (зоны переедания по шкале, последствия нехватки — `core/Conditions`) →
`applyEffects` («нет сил», стадии баланса, телосложение) или `withoutBody` → `stageMessages` → `sync` клиенту.
Первое знакомство и переход старых данных — `CulinaryService.ensureInit` (`start`, `migrate`).
Первое заполнение анкеты (событие Core `BodyProfileChangedEvent` → `CulinaryPlayerEvents.onProfileChanged`) ставит
стартовое тело заново по росту и полу: питание заводится на первом тике, ещё по анкете по умолчанию. Тело с личной
нормой мышц (ГМ, медкарта, переход) не трогается.
Перки тела (телосложение, анорексия) взяли или сняли — на шаге `CulinaryService.applyBodyPerks` (по `appliedBodyTrait`):
жир, уставка и норма мышц как на старте с новыми перками. Рост Силы и Телосложения (перк, опыт, ГМ) даёт мышцы сразу и
без цены из пула (`Metabolism.followBody`). Так перки, взятые после анкеты, достраивают стартовое тело.

**Съел.** `LivingEntityUseItemEvent` → `server/CulinaryEating.onUseStart / onUseTick / onUseFinish`: предмет едят
укусами (`bite`) и пьют глотками (`server/Sips`, `sip`) → `eatPortion(игрок, данные, предмет, доля)` →
состав порции — `server/NutritionTable` (всё от граммов, `docs/10`: базовые продукты из датапака `nutrition` на 100 г
по весу штуки + разбор рецептов с массой блюда + вид мяса `core/MeatFood`; ванильная сытость — только у нового, ещё
не посчитанного; таблица строится на старте сервера) → сытость порции «для всех» `CulinaryEating.satBase` (плотность, качество, свежесть) × перки едока
`CulinaryService.satMult` → `consume`: в шкалу и желудок, «приелось» (`core/Boredom`), вкусы → `foodPoisoning` →
`server/ExoticEffects.afterEating` (группы экзотики) → события Core `FoodEatenEvent`, `RpConsumeEvent`.
Еда с блока (торт и т. п.) — `CulinaryEating.onRightClickBlock` → `eatFromBlock`. Укусы: 1/8 шкалы, не меньше укуса
на 250 г (`Metabolism.bites`, `CulinaryEating.bitesFor`), доля укуса 1/n.

**Покормить другого.** `server/Feeding.onEntityInteract` (ПКМ едой по игроку или телу вышедшего) → таймер в
`Feeding.onServerTick` → `CulinaryEating.feedPortion`.

**Готовка.** `server/CookingService`: открыл станцию (`onContainerOpen`) → скрафтил или испёк (`onCrafted`,
`onSmelted`) → стадия блюда и опыт по навыку (`core/Cooking`) → качество в NBT предмета. Состав блюда «что
положил — то и получил»: `server/Provenance`. Техники по умению (без перка «нельзя»): `server/Techniques`.

**Кухонный стол (1.1.0, docs/11 §9).** Стол и рецепты на сетке — RP Crafting (`rpcraft:grid`); наши рецепты стола —
`tools/recipes_spec.py` (`kitchen_recipes`: тара, заготовки, копии холодных рецептов доски, миски и верстака) →
датапак `rpculinary/recipes/kitchen/`. Готовое со стола приходит в `CookingService.onCrafted` с меткой
`rpcraft_station` → `CookingService.kitchen`: масса от `rpcraft_amount` (вес в NBT), вид мяса из положенного
(`Source.mix`), качество с добавками (`rpcraft_extras` × `kitchen_extra_level`). Состав блюда — как у любого
рецепта (`NutritionTable` по `getIngredients`: обязательные части по минимуму, тара — её `as`). Книги для стола —
тег `rpcraft:recipe_books` (поваренная по NBT `section`, личная по NBT `recipes`). Тара — `item/KitchenItems.Pack`
(прочность = граммы).

**Вес от баланса суток (1.1.0, docs/11 §3).** При `weight_from_day_balance` всё, что смотрело на пул (`deficit`,
`surplus`, `exhausted`, адаптация, мышцы, вес), смотрит на `Metabolism.balance` = `dayEaten − daySpent`; вес
пересчитывается раз в `weight_step_rp_hours` (`weightClock`), тренд — `Metabolism.heading` сразу после еды. Избыток
нутриентов без последствий, пока `excess_effects` = false (`Conditions.EXCESS`, `Nutrients.high`, `Settings.nutrientZone`).
Разовый переход при входе — `CulinaryService.reset1203` (флаг `reset_1203` в данных игрока).

**Мясо.** туша Butchery → `server/Butchering` (разделка, добыча по навыку — `SkillYield`) → `server/Processing`
(мясорубка, миска, колбаски; вид мяса `core/Source` идёт по всей цепочке) → блюдо. Подкраска — `client/MeatColors`.

**Клиенту.** `network/SyncPacket` (шкала, стадия баланса, тренд, состояние тела с сервера, мышцы, расход и съеденное
за день), `FoodTablePacket` (состав всей еды для подсказок — на входе и после `/reload`), `PortionDonePacket`,
`FeedPosePacket`, `PatientCardPacket` (карта пациента Диетологу после осмотра: событие Core `PatientExaminedEvent`
→ `CulinaryPlayerEvents.onPatientExamined`) → `client/ClientNutrition` → `CulinaryHud`, `NutritionScreen`
(клавиша K), `FoodTooltips` (Alt — «для пациента»).

**Данные игрока.** `capability/NutritionData.register()` → `PlayerStore` RP Core. Правило возрождения —
`CulinaryPlayerEvents.copyOnClone`; что слать клиенту — `CulinaryPlayerEvents.resync` (вход: таблица еды и снимок;
возрождение: снимок; смена измерения: ничего).

**Настройки.** поле с пометкой `@Cfg(section, doc)` в `core/Settings` — и всё: `config/CulinaryConfig` привязывает
все помеченные поля через `SettingsBinder` RP Core.

## 3. Карта пакетов

| Пакет | За что отвечает | С чего начать читать |
|---|---|---|
| `rpculinary` | вход мода, подписки, регистрация в Core | `RpCulinary` |
| `core` | формулы и таблицы без Minecraft (модульные тесты) | `Metabolism`, `NutritionState`, `Settings`; готовка — `Cooking`; мясо — `Source`, `MeatFood`; `Boredom`, `Nutrients`, `Conditions`; таблицы — `Weights`, `Containers`, `Cookbook`; вес блюд по рецепту — `Masses`; куски и порции блока — `BlockPortions` |
| `server` | серверная механика (21 класс) | шаг — `CulinaryService`; еда — `CulinaryEating`, `Sips`, `Feeding`; состав — `NutritionTable`, `FoodMethods`; готовка — `CookingService`, `Provenance`, `Techniques`; утварь рукой (тег `rpculinary:kitchenware`) — `Kitchenware`; мясо — `Butchering`, `Processing`, `SkillYield`; экзотика — `Exotic`, `ExoticEffects`; тело — `BodyEffects`; жизнь игрока — `CulinaryPlayerEvents`; Core — `CulinaryProvider`, `CulinaryStatus`; мешки — `ContainerFill`; ГМ — `CulinaryCommands` |
| `capability` | данные игрока | `NutritionData` |
| `config` | привязка `Settings` к конфигу | `CulinaryConfig` |
| `data` | правила из датапака: состав ингредиентов, вода в напитках | `NutritionRules`, `DrinkRules` |
| `network` | пакеты | `Net` |
| `client` | HUD, окно «Питание», подсказки, книги | `ClientSetup` |
| `item` | поваренные книги, журналы и записи исследований, тара и заготовки кухни | `CookbookItems`, `ResearchNotes`, `KitchenItems` |
| `integration` | Legendary Survival Overhaul (жажда) | `Lso` (проверка), `LsoBridge` (классы LSO) |
| `mixin` | чужие станции и стак по весу | по имени миксина |
| `pack` | встроенный датапак «поверх всех модов» | `FoodPack` |
| `gametest` | игровые тесты | `CulinaryGameTests`, `CulinaryEdgeTests`, `NbtCoverage` |

## 4. Хочу добавить… — рецепты

| Что | Где | Образец | Не забыть |
|---|---|---|---|
| настройку | поле с `@Cfg(section = "…", doc = "…")` в `core/Settings` | `hungerEnabled` | больше ничего: ключ (`hunger_enabled`) и раздел появятся сами; типы — `double` и `boolean` |
| состав базового продукта | строка в `tools/nutrition_spec.py` → `python -I tools/gen_rules.py` → `python -I tools/gen_weights.py` | `R('cabbage', …)` | на 100 г (`per` 100) и вес штуки (`w`), если продукта нет в таблице весов; без `per` — на штуку (напитки, консервы); блюда считаются из рецептов сами — им состав не писать; не еда — `NOT_FOOD` (тег `rpculinary:not_food`) |
| воду в напитке | датапак `rpculinary/drinks` (`data/DrinkRules`); общие свойства напитка — `Consumables` RP Core | — | — |
| вес и размер стака ингредиента | `tools/gen_weights.py` → `assets/rpculinary/weights.json` | — | файл создаётся скриптом, руками не править |
| новую группу экзотики | имя в `server/Exotic.GROUPS` (+ навык для знания в `SKILL`), состав — `tools/groups_spec.py` → `gen_groups.py` (теги), действие — блок `if (has(mask, "имя"))` в `ExoticEffects.afterEating` | `insects` | знание группы — служебная черта `rpculinary:exotic/<имя>`, её выдаёт RP Perks; документ `docs/groups_2026-10-29.md` |
| последствие еды для тела | `server/BodyEffects` (свои), `ExoticEffects` (экзотика); настоящую болезнь — `RpCoreAPI.body().infect/condition` с простым эффектом взамен | `ExoticEffects.Medicine.infect` | без мода тела должно работать запасное |
| влияние еды на психику | `ExoticEffects.Psyche.stress / sanityHit` (через RP Core) | «pets» | классы RP Psyche не трогать |
| новый способ «как приготовлено» или вид еды | `core/NutritionState.METHODS / CATEGORIES`, определение — `server/FoodMethods`, тег `rpculinary:method/…` | — | индексы пишутся в сохранение: добавлять в конец |
| утварь, которую можно быстро снять голой рукой | id в теге `data/rpculinary/tags/blocks/kitchenware.json` (`required: false`) | `candlelight:cooking_pan` | ломается за ~8 тиков и выпадает предметом (`server/Kitchenware`) |
| станцию готовки чужого мода | `server/CookingService` (какие меню считать готовкой), состав — `Provenance` | — | миксин — только если мод кормит в обход событий (`CandlelightPlateMixin`) |
| ступень переработки мяса | `server/Processing` | мясорубка | вид мяса (`core/Source`) должен перейти на результат |
| рецепт в поваренную книгу | `tools/recipes_spec.py` → `gen_cookbook.py` → `assets/rpculinary/cookbook.json` | — | скрипт |
| новое поле состояния | `core/NutritionState` (+ `copyFrom`) или `capability/NutritionData`; запись и чтение — `NutritionData.save/load` | `bodyClock` | перенос при возрождении — `CulinaryPlayerEvents.copyOnClone`; тест `NbtCoverage` найдёт несохранённое |
| ответ другим модам о питании | метод в `NutritionProvider` (RP Core, с ответом по умолчанию) + реализация в `server/CulinaryProvider` | `hungerStage` | — |
| команду ГМа | `server/CulinaryCommands` | `/rpculinary set` | `RpCoreAPI.registerCommand` |

## 5. Данные

| Что | Где хранится | Ключ | Что при смерти | Как попадает клиенту |
|---|---|---|---|---|
| питание игрока (`NutritionState` + отметки тела), формат `v` = 2 (Вес 2.0; старое — переход в `CulinaryService.migrate`) | у игрока, `PlayerStore` RP Core | `rpculinary:nutrition` | переносится; желудок пуст, сытость не ниже 50 %, пул не ниже нижней границы, вода не ниже 50, счётчики голода сброшены | `SyncPacket` |
| качество, состав, вид мяса, укусы и глотки | NBT предмета | `rpculinary_bites`, `rpculinary_bites_n` и ключи `Source`, `Cooking` | — | с предметом |
| что лежит в мешке или ящике | блок и предмет (`ContainerFill`) | таблица `containers.json` | — | — |

Не сохраняются 8 служебных полей состояния (перечень — `docs/test_findings.md`): решения, нужны ли они после
перезахода, нет. Ключи и имена полей не менять.

## 6. Связи

- Берёт из Core (≥ 0.16): `body()` (обморок, заражение, последствия, ощущения), `stamina()`, `skill` и `practice`
  («Кулинария»), `skillBase` (сырые Сила и Телосложение — цель мышц), `hasTrait`, `grantKnowledge`, `stressImpulse`,
  `sanityHit`, `profile`, `bodyState`, `BodyNorms`, `taste`, `dayLengthSeconds`, `Consumables`, `Matcher`; события
  `StaminaRestoredEvent`, `RpTimeSkipEvent`, `RpCharacterWipeEvent`, `PatientExaminedEvent`; `PlayerStore`, `SettingsBinder`.
- Даёт в Core: `NutritionProvider` (`server/CulinaryProvider`; в том числе `energyBalance` и `muscleRealization` —
  множитель действующих Силы и Телосложения от потери мышц), строки осмотра (`CulinaryStatus`: голод, стадия
  баланса, мышечный потенциал); шлёт `FoodEatenEvent`, `RpConsumeEvent`, `RpMoodEvent`.
- Соседей по семейству не импортирует и не ищет отражением (до 0.9.3 так было с Psyche, Medicine, Perks).
- RP Medicine — только по id и NBT (03.12): конечность `rpmedicine:severed_limb` на доске FD — человеческие стейки и
  кость по отнятым частям (NBT `Part` и `To`, `Processing.planFor`), орган `rpmedicine:organ` в мясорубке — ливерный фарш (`ORGAN_GRAMS`),
  пакет крови + стеклянная бутылка — бутылка крови Butchery, пакет пустеет на 225 мл (`server/BloodFromBagRecipe`,
  рецепт `data/rpculinary/recipes/blood_from_bag.json`). Испорченное (`MeatFood.SPOILED`, у Медицины NBT `Spoiled`)
  переходит по цепочке (`MeatFood.carrySpoiled`, `Source.copy`) и при еде даёт группу «Испорченное».
- Чужие: Legendary Survival Overhaul (жажда: `integration/Lso`), Butchery, Farm & Charm, Let's Do Candlelight
  (миксины и id), Mekanism (доза облучения — отражением в его API, `ExoticEffects.Mekanism`).

## 7. Конфиги

`serverconfig/rpculinary-server.toml` — по одному ключу на поле `Settings` с пометкой `@Cfg`; раздел и описание —
из пометки. Вес 2.0 (24.11) заменил разделы `energy`, `hunger`, `weight`, `overfill` и добавил `satiety`,
`body_effects` (таблица — `docs/08` §12). Описание в файле пишется с пробелом в начале и границы чисел −1e9…1e9.
1.1.0 (03.12): новые `weight_from_day_balance`, `weight_step_rp_hours`, `excess_effects`, `kitchen_extra_level`,
`kitchen_amount_max`; новые значения `dead_high0` 600, `dead_low0` −300, расход БЖУВ 22 / 15 / 24 / 20. На живом мире
файл уже есть — значения туда приходят заплаткой сборки (docs/11 §5).
Команды `/rpculinary speed` и `bar` меняют `consumptionSpeed` и `fullBarRpHours` на ходу через `CulinaryConfig.setDouble`.

## 8. Сеть

`network/Net` (протокол 7: в `FoodTablePacket` веса блюд по рецепту и граммы мяса). Клиенту: `SyncPacket`, `FoodTablePacket`, `PortionDonePacket`, `FeedPosePacket`,
`PatientCardPacket`. На сервер:
`CookbookPacket` (переписать рецепт в личную книгу) — сервер сам проверяет книгу в руках и рецепт.

## 9. Ловушки

- **Таблицы в `assets/rpculinary/*.json`, правила `data/rpculinary/rpculinary/nutrition` и теги групп создают скрипты
  `tools/`** — править спецификацию и запускать скрипт, а не JSON руками. `scripts/gen_nutrition.py` устарел — не
  запускать. `tools/gen_food_pack.py` читает моды инстанса `DEP_S5_rev`, которого больше нет: без него он стирает
  часть пака — правки 29.11 (доска, капуста, тыква, мука F&C) внесены в спецификацию и в JSON пака одинаково.
- **Масса — одна шкала (29.11, `docs/10`).** Жарка калорий не меняет (меняется вес), дележ целого — по плотности
  целого, но не больше его доли (калорий из воздуха нет), блюдо легче ингредиентов по таблице весов — лишнее не входит,
  крупный кусок в блюде — не больше 250 г на штуку. Подгонки к ванильной сытости нет. Рецепт: сначала свой
  (`rpculinary:*`), вариант тега — с наименьшими калориями (бутылка молока, а не ведро). Мешки и ящики, металлы,
  кости и съедобное с сытостью 0 — не еда.
- **Три класса `CulinaryService`, `CulinaryEating`, `CulinaryPlayerEvents` связаны статическим импортом:** метод
  вызывается без имени класса; где он лежит — смотреть в `docs/INDEX.md`.
- **Ванильная сытость заперта** (`FOOD_ROOM`, `FOOD_FULL` в `CulinaryService`): её держат в коридоре, чтобы игрок
  мог есть и не лечился сытостью. Чужой мод, который кормит напрямую в ванильную сытость, обходит калории — нужен миксин.
- **Порядок случайных чисел в `ExoticEffects.afterEating`** общий на все группы: перестановка блоков меняет исходы.
- **Часы тела** (`NutritionData.bodyClock`) идут по RP-времени игрока, а не по времени мира: отложенные эффекты
  (паразиты, поганка) считаются от них.
- **Встроенный пак `FoodPack` всегда выше остальных** (`PackRepositoryMixin`): правки рецептов чужих модов идут туда.
- Капельница (питание через мод тела) переживает смерть — известная находка, не исправлена.
- **Масса блюда.** Плотность еды (сытость на калорию) считается по граммам из `weights.json`, у блюда без записи — по
  массе рецепта (`core/Masses`, клиенту — в `FoodTablePacket`); масса неизвестна (вода в рецепте) — у супов порция
  `soup_portion_g` (500 г), у остального плотность не учитывается.
- **Слова телосложения на клиенте** — только по состоянию из `SyncPacket` (гистерезис на сервере), не считать заново.

## 10. Тесты

`python ../_family/family.py verify --tests "RP Culinary"` — игровые тесты: `CulinaryGameTests` (еда из руки
и с блока, вода, замок сытости, укусы, API для соседей, сохранение и переход старых данных), `CulinaryEdgeTests` +
`NbtCoverage` (каждое поле в сохранении, смерть, возврат из Края, перезаход, связи через Core). Модульные
(`gradlew.bat test`): `MetabolismTest` — числа спецификации Веса 2.0 и модели `docs/08_weight_v2_sim.py` (набор,
потеря, аппетит с уставкой, мышцы и уровень, Дистрофичка, `setBody`, прокрутка, укусы, истощение), `CookingTest`.
При правке `core/` сначала модель, потом ожидания.

## 11. Документы в docs/

| Файл | Состояние |
|---|---|
| `MAP.md`, `INDEX.md`, `test_findings.md` | действуют |
| `01_design.md` | действует как общий дизайн (§6 кулинария); §3 обмен веществ и вес **заменены** Весом 2.0 (`08`) |
| `06_weight_review_2026-11-22.md`, `07_pz_nutrition_source_2026-11-22.md` | основа Веса 2.0: разбор проблем и анализ PZ |
| `08_weight_v2_spec_2026-11-24.md`, `08_weight_v2_sim.py` | **действующая спецификация обмена веществ, веса и сытости** (ред. 4, принята 24.11, сделана в 1.0.0); модель для подбора чисел |
| `09_weight_v2_plan_2026-11-24.md` | план работ Веса 2.0 по запросам (Core, Culinary, Perks, Medicine, интерфейс, проверка, игра) |
| `groups_2026-10-29.md`, `drinks_2026-10-26.md`, `ingredients_2026-10-28.md`, `butchery_carcasses_2026-10-28.md` | действуют: справочники состава и решений Алекса |
| `02_plan_rework_2026-10-29.md`, `03_audit_and_plan_2026-10-29.md` | история: план переделки, выполнен |
| `04_recipes_visibility_2026-11-02.md` | действует: поваренные книги |
| `05_open_items_2026-11-06.md` | открытые вопросы — сверять с кодом |
| `10_kbju_audit_2026-11-29.md`, `reference/kbju_*` | аудит КБЖУ и исправление «всё от граммов» (сделано 29.11); таблица до и после |
| `ideas_archive.md`, `reference/` | архив идей и справочные материалы |
