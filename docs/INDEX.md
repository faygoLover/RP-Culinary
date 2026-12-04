# RP Culinary — указатель кода

Создано `python _family/tools/mapgen.py`, версия мода 1.1.0-1.20.1-forge.
**Руками не править**: пересоздаётся скриптом. Смысл, потоки работы и рецепты — в `docs/MAP.md`.
Разбор по шаблонам, без компиляции: необычно оформленная регистрация может отсутствовать в списках.

Всего: 71 файлов, 12064 строк Java.

## 1. Пакеты

| Пакет | Файлов | Строк |
|---|---:|---:|
| `faygolover.rpculinary` | 1 | 162 |
| `faygolover.rpculinary.capability` | 1 | 245 |
| `faygolover.rpculinary.client` | 9 | 1342 |
| `faygolover.rpculinary.config` | 1 | 40 |
| `faygolover.rpculinary.core` | 15 | 2582 |
| `faygolover.rpculinary.data` | 2 | 142 |
| `faygolover.rpculinary.gametest` | 3 | 1119 |
| `faygolover.rpculinary.integration` | 2 | 93 |
| `faygolover.rpculinary.item` | 3 | 267 |
| `faygolover.rpculinary.mixin` | 4 | 185 |
| `faygolover.rpculinary.network` | 7 | 393 |
| `faygolover.rpculinary.pack` | 1 | 35 |
| `faygolover.rpculinary.server` | 22 | 5459 |

## 2. Классы

### `faygolover.rpculinary`
- `RpCulinary`, 162 — RP Culinary — питание для семейства RP-модов (дизайн — docs/01_design.md): сытость в калориях вместо окорочков, вода, нутриенты, вес и жир от еды.

### `faygolover.rpculinary.capability`
- `NutritionData`, 245 — Питание игрока (сохраняется) и служебное состояние сервера (не сохраняется).

### `faygolover.rpculinary.client`
- `ClientNutrition`, 133 — Что клиент знает о своём питании (от сервера).
- `ClientSetup`, 95 — Клиент: полоски в общем HUD, скрыть ванильные окорочка (и капли LSO), клавиша окна «Питание», подсказки.
- `CookbookScreen`, 226 — Поваренная книга и личная книга рецептов (D3, решения Алекса 03.11): без красивых схем — список рецептов, справа ингредиенты картинками, станция, результат и текст рецепта, как в настоящей поваренной книге (свой текст — ключ rpcul…
- `CulinaryHud`, 165 — Полоски общего HUD (RP Core, двигать — /rphud): «Сытость» — где были ванильные окорочка, «Вода» — над ней.
- `FeedPose`, 41 — Кормит другого: ведущая рука с едой вытянута вперёд.
- `FoodTooltips`, 290 — Подсказка у еды по навыку «Кулинария» (Вес 2.0, docs/08 §3.5): 0–1 — «съедобно», 2–3 — вид еды, 4–5 — словами (сытность и питательность), 6–8 — «≈ +N % сытости» и округлённо, 9–10 — точно.
- `MeatColors`, 67 — Подкраска форм мяса в цвет вида (решения Alex 29.10, галерея q:tint, q:mince): у вида нет своего фарша, обрезков, котлеты, колбасок — берём один из трёх фаршей (или общий предмет) и красим.
- `NutritionScreen`, 274 — Окно «Питание» (клавиша K, Вес 2.0 — docs/08 §3.5, §11): что человек чувствует — сытость, жажда, стадия баланса полоской и словом, тренд веса (куда ведёт съеденное), нутриенты шкалами с зонами нехватки и словами (docs/11 §1), тело…
- `PortionBars`, 51 — Шкала на иконке, как у прочности: сколько глотков осталось у начатого напитка (голубая) и укусов у надкусанного блюда (тёплая).

### `faygolover.rpculinary.config`
- `CulinaryConfig`, 40 — Настройки сервера (serverconfig/rpculinary-server.toml): по одной на каждое поле Settings с пометкой Settings.Cfg.

### `faygolover.rpculinary.core`
- `BlockPortions`, 38 — Сколько порций у съедобного блока — по его свойствам: торт и пирог (bites 0…n — n + 1 кусков), пир Farmer's Delight (servings 0…n — n порций).
- `Boredom`, 98 — «Приелось» по трём осям (решения Alex 26.10): вид еды («из чего», NutritionState#CATEGORIES), способ («как приготовлено», NutritionState#METHODS) и само блюдо (id предмета).
- `Conditions`, 83 — Долгие последствия нехватки и избытка (RP Stamina Sports docs/08 п.
- `Containers`, 135 — Мешки и ящики с продуктами (блок 6 переделки, решения Alex 29.10): таблица assets/rpculinary/containers.json (tools/containers_spec.py) — тара → какой продукт принимает и сколько кг вмещает.
- `Cookbook`, 105 — Поваренные книги (D3, вариант А, решения Алекса 03.11): таблица assets/rpculinary/cookbook.json (tools/gen_cookbook.py).
- `Cooking`, 120 — Навык «Кулинария» в деле (дизайн, §6.2; стадии — решения Alex 27.10.2026): стадия блюда и опыт за готовку.
- `Food` (record), 35 — Состав порции: ккал, белки, жиры, углеводы (г), витамины (условные единицы), вода (% полоски воды).
- `Masses`, 53 — Вес штуки еды, посчитанный по рецепту (блюда, которых нет в weights.json), и граммы мяса в блюде.
- `MeatFood`, 183 — КБЖУ по виду мяса (решение Alex 29.10): у фарша, обрезков, котлеты, колбасок своё питание — от 100 г сырого мяса вида, а не от предмета-основы.
- `Metabolism`, 585 — Обмен веществ, Вес 2.0 (спецификация docs/08_weight_v2_spec_2026-11-24.md, модель docs/08_weight_v2_sim.py).
- `Nutrients`, 41 — Нехватка, избыток, баланс нутриентов и «приелось» (перенесено из RP Medicine).
- `NutritionState`, 194 — Питание одного игрока (Вес 2.0, docs/08).
- `Settings`, 631 — Числа питания.
- `Source`, 162 — Состав мяса (решения Alex 29.10): «из кого» — по всей цепочке: туша → кусок → фарш → котлета → бургер.
- `Weights`, 119 — Вес и стак ингредиентов (блок 2 переделки, решения Alex 28–29.10): таблица assets/rpculinary/weights.json (генерирует tools/gen_weights.py) лежит в моде и читается одинаково на сервере и клиенте — без синхронизации.

### `faygolover.rpculinary.data`
- `DrinkRules`, 63 — Датапак rpculinary/drinks: сколько воды (проценты полоски) даёт напиток.
- `NutritionRules`, 79 — Датапак rpculinary/nutrition: состав базовых ингредиентов — тех, что не крафтятся, а идут в рецепты (зерно, овощи, сырое мясо, молоко).

### `faygolover.rpculinary.gametest`
- `CulinaryEdgeTests`, 186 — Края состояния питания: каждое поле в сохранении, смерть, возврат из Края, перезаход.
- `CulinaryGameTests`, 760 — Проверка в настоящем сервере: еда из руки и с блока, вода, замок ванильной сытости, API для соседей.
- `NbtCoverage`, 173 — Проверка «каждое поле состояния попадает в сохранение и читается обратно» без ручного списка полей.

### `faygolover.rpculinary.integration`
- `Lso`, 45 — Legendary Survival Overhaul (необязательный).
- `LsoBridge`, 48 — Обращения к классам LSO.

### `faygolover.rpculinary.item`
- `CookbookItems`, 91 — Поваренная книга раздела (выдаёт ГМ, раскладывают как лут) и личная книга рецептов повара (D3, решения Алекса 03.11).
- `KitchenItems`, 83 — Кухня (docs/11 §9): тара с остатком в граммах — прочность предмета, рецепт кухонного стола списывает граммы («20 г сахара из пачки»); заготовки — промежуточные ступени блюд (состав считается по их рецепту).
- `ResearchNotes`, 93 — Журнал (охотника, грибника…) или записи исследований по группе экзотики — от ГМа (решения Alex 29.10.2026; обложка по группе и описание вместо пояснений — 02.11): ПКМ — изучить группу (служебный перк RP Perks).

### `faygolover.rpculinary.mixin`
- `ButcheryGrinderMixin`, 85 — Мясорубка Butchery — только колбаски (решения Alex 29.10): фарш мелет мясорубка F&C, а колбаски делаются из фарша + кишки (+ кровь — кровяная), без обрезков и не из сырой свинины.
- `CandlelightPlateMixin`, 25 — Тарелка Let's Do Candlelight: еду с неё мод скармливает напрямую в ванильную сытость (×1,3) и не сообщает, что съедено.
- `ItemStackMixin`, 40 — Стак ингредиентов по весу (таблица Weights); крупный кусок с весом в NBT — 1.
- `PackRepositoryMixin`, 35 — Встроенный пак RP Culinary (builtin/rpculinary_food) — всегда выше всех.

### `faygolover.rpculinary.network`
- `CookbookPacket` (record), 103 — Переписать рецепт из поваренной книги в личную (клиент → сервер): begin — начал, !begin — закончил.
- `FeedPosePacket` (record), 26 — Сервер: игрок начал или закончил кормить другого (рука вытянута).
- `FoodTablePacket` (record), 70 — Состав всей известной еды, её виды и веса блюд по рецепту — для подсказок (шлётся при входе и перезагрузке датапаков).
- `Net`, 41 — Сеть мода: состояние питания игроку, таблица состава еды для подсказок, карта пациента Диетологу.
- `PatientCardPacket` (record), 50 — Карта пациента — Диетологу после осмотра (Вес 2.0, docs/08 §3.5): по ней подсказка у еды показывает «для него» (клавиша Alt).
- `PortionDonePacket` (record), 26 — Сервер: глоток или укус сделан, предмет остался в руке.
- `SyncPacket` (record), 77 — Своё питание — игроку: полоска HUD, окно K, подсказки у еды (Вес 2.0).

### `faygolover.rpculinary.pack`
- `FoodPack`, 35 — Встроенный датапак «поверх всех модов» (resourcepacks/rpculinary_food, собирается tools/gen_food_pack.py): разделка туш Butchery, теги, дроп мобов, рецепты.

### `faygolover.rpculinary.server`
- `BloodFromBagRecipe`, 114 — Кровь из пакета RP Medicine в бутылку Butchery (запрос 03.12): пакет крови + стеклянная бутылка на верстаке — бутылка крови для кровяной колбасы, пакет остаётся и пустеет на #ML мл (полный пакет 450 мл — две бутылки), пустой стано…
- `BodyEffects`, 248 — Последствия питания для тела (RP Stamina Sports docs/08): еда и питьё через силу — переедание по шкале сытости (тяжесть → тошнота → боль, рвота, травма желудка) и перепой (тяжесть → водная интоксикация → отёк мозга); долгие послед…
- `Butchering`, 312 — Разделка туш Butchery (блок 3 переделки, решения Alex 28–29.10): доп.
- `ContainerFill`, 213 — Мешки и ящики с продуктами (блок 6, решения Alex 29.10 §6), таблица — Containers.
- `CookingService`, 464 — Готовка (дизайн, §6.2).
- `CulinaryCommands`, 293 — /rpculinary (ГМ, уровень 2): посмотреть питание игрока, выставить сытость, воду, нутриенты, вес и жир.
- `CulinaryEating`, 488 — Еда и питьё: укусы и глотки по ходу использования предмета, порция, еда из блока, отравление, вкусы и «приелось», сколько воды в напитке, что предмет даёт телу.
- `CulinaryPlayerEvents`, 176 — События жизни игрока для питания: восстановление выносливости, удар, вайп персонажа, что переносится при возрождении, что отправить клиенту на входе и после возрождения, таблица еды и напитков для подсказок.
- `CulinaryProvider`, 169 — RP Culinary — мод питания для RP Core: остальные моды семейства берут голод, воду, нутриенты и вес отсюда.
- `CulinaryService`, 544 — Питание на сервере (дизайн, §3–4).
- `CulinaryStatus`, 49 — Жалобы на питание для осмотра RP Medicine: врач слышит то же, что пациент видит у себя в окне «Питание» — голод и каждый нутриент не в норме, словами.
- `Exotic`, 147 — Группы экзотики (собраны заново 29.10.2026, ответы Alex в галерее; состав — tools/groups_spec.py → tools/gen_groups.py → теги rpculinary:exotic/ ).
- `ExoticEffects`, 301 — Группы экзотики действуют на того, кто ест (решения Alex 29.10.2026, группы — Exotic): от природы продукта и от того, как его приготовили.
- `Feeding`, 233 — Покормить или напоить другого (решение Alex 10.11): ПКМ едой или водой по игроку или телу вышедшего, ровно 3 секунды — один укус или глоток.
- `FoodMethods`, 71 — Способ «как приготовлено» (NutritionState#METHODS): сначала тег rpculinary:method/ (им поправлять, где угадано неверно), потом название предмета.
- `Kitchenware`, 39 — Кухонная утварь (тег rpculinary:kitchenware: сковороды, кастрюли, чайники, мясорубки) ломается голой рукой быстро и выпадает предметом.
- `NutritionTable`, 561 — Состав любой еды (перенесено из RP Medicine; по образцу Nutritional Balance, но количественно): базовые ингредиенты — из датапака; блюдо — сумма ингредиентов рецепта, которым оно получается, делённая на число получаемых штук (жарк…
- `Processing`, 536 — Переработка мяса по одной части (решения Alex 29.10): вид мяса (Source) переходит на всё, что из него вышло.
- `Provenance`, 131 — Состав через любые станции (решения Alex 29.10): «что положил — то и в блюде».
- `Sips`, 233 — Напитки глотками (решение Alex 26.10): глоток — одна короткая анимация питья, предмет остаётся, пока не допит (шкала на иконке).
- `SkillYield`, 59 — Функция добычи rpculinary:skill_yield (блок 3 переделки): на мясе и органах в таблицах разделки туш.
- `Techniques`, 78 — Техники по умению (решения Alex 29.10.2026): без перка — «нельзя».

Классов без описания: 0 из 71.

## 3. Подписки на события

| Событие | Кто слушает |
|---|---|
| `AddPackFindersEvent` | `FoodPack.addPacks` |
| `AddReloadListenerEvent` | `RpCulinary.reloadListeners` |
| `BlockEvent.BreakEvent` | `ContainerFill.onBreak` |
| `BlockEvent.EntityPlaceEvent` | `ContainerFill.onPlace` |
| `BodyProfileChangedEvent` | `CulinaryPlayerEvents.onProfileChanged` |
| `BuildCreativeModeTabContentsEvent` | `RpCulinary.creativeTab` |
| `ClientPlayerNetworkEvent.LoggingOut` | `ClientSetup.onLogout` |
| `EntityJoinLevelEvent` | `ContainerFill.onItemJoin` |
| `FMLClientSetupEvent` | `ClientSetup.setup` |
| `FMLCommonSetupEvent` | `RpCulinary.commonSetup` |
| `ItemStackedOnOtherEvent` | `ContainerFill.onStackedOnOther`, `Sips.onStackedOnOther` |
| `ItemTooltipEvent` | `FoodTooltips.drinkLine`, `FoodTooltips.onTooltip`, `FoodTooltips.weightLine` |
| `LivingAttackEvent` | `CulinaryPlayerEvents.onAttack` |
| `LivingEntityUseItemEvent.Finish` | `CulinaryEating.onUseFinish` |
| `LivingEntityUseItemEvent.Start` | `CulinaryEating.onUseStart` |
| `LivingEntityUseItemEvent.Tick` | `CulinaryEating.onUseTick` |
| `ModConfigEvent.Loading` | `RpCulinary.onConfig` |
| `ModConfigEvent.Reloading` | `RpCulinary.onConfigReload` |
| `OnDatapackSyncEvent` | `CulinaryPlayerEvents.onDatapackSync` |
| `PatientExaminedEvent` | `CulinaryPlayerEvents.onPatientExamined` |
| `PlayerContainerEvent.Close` | `CookingService.onContainerClose` |
| `PlayerContainerEvent.Open` | `CookingService.onContainerOpen` |
| `PlayerEvent.BreakSpeed` | `Kitchenware.onBreakSpeed` |
| `PlayerEvent.HarvestCheck` | `Kitchenware.onHarvestCheck` |
| `PlayerEvent.ItemCraftedEvent` | `CookingService.onCrafted` |
| `PlayerEvent.ItemSmeltedEvent` | `CookingService.onSmelted` |
| `PlayerEvent.PlayerLoggedInEvent` | `Feeding.onLogin` |
| `PlayerEvent.PlayerLoggedOutEvent` | `CookingService.forget` |
| `PlayerInteractEvent.EntityInteract` | `Feeding.onEntityInteract` |
| `PlayerInteractEvent.RightClickBlock` | `Butchering.afterRightClick`, `Butchering.onRightClick`, `ContainerFill.onRightClickBlock`, `CookingService.onHandsCheck`, `CookingService.onRightClickBlock`, `CulinaryEating.onRightClickBlock`, `Processing.onBowlClick`, `Processing.onMincer`, `Techniques.onRightClickBlock` |
| `PlayerInteractEvent.RightClickItem` | `Sips.onRightClick` |
| `RegisterColorHandlersEvent.Item` | `MeatColors.register` |
| `RegisterCommandsEvent` | `CulinaryCommands.register` |
| `RegisterItemDecorationsEvent` | `PortionBars.register` |
| `RegisterKeyMappingsEvent` | `ClientSetup.keys` |
| `RenderGuiOverlayEvent.Pre` | `ClientSetup.onOverlay` |
| `RenderPlayerEvent.Pre` | `FeedPose.onRenderPre` |
| `RpCharacterWipeEvent` | `CulinaryPlayerEvents.onWipe` |
| `RpTimeSkipEvent` | `CulinaryCommands.onTimeSkip` |
| `ServerStoppedEvent` | `CookingService.onServerStopped` |
| `StaminaRestoredEvent` | `CulinaryPlayerEvents.onStaminaRestored` |
| `TickEvent.ClientTickEvent` | `ClientSetup.onClientTick` |
| `TickEvent.PlayerTickEvent` | `Butchering.onPlayerTick`, `CookingService.onPlayerTick`, `CulinaryService.onPlayerTick`, `ExoticEffects.onPlayerTick`, `Provenance.onPlayerTick` |
| `TickEvent.ServerTickEvent` | `Feeding.onServerTick`, `Processing.onServerTick` |

## 4. Сеть

Канал: `faygolover/rpculinary/network/Net.java`, имя `main`, версия протокола `7`.
- `SyncPacket` (направление не указано в регистрации)
- `FoodTablePacket` (направление не указано в регистрации)
- `CookbookPacket` (направление не указано в регистрации)
- `FeedPosePacket` (направление не указано в регистрации)
- `PortionDonePacket` (направление не указано в регистрации)
- `PatientCardPacket` (направление не указано в регистрации)

Классы с обработчиками пакетов (6): `CookbookPacket`, `FeedPosePacket`, `FoodTablePacket`, `PatientCardPacket`, `PortionDonePacket`, `SyncPacket`.

## 5. Команды

- `faygolover/rpculinary/server/CulinaryCommands.java`: `set` `rpculinary` `status` `bar` `speed` `audit` `notes` `reset`

## 6. Данные

- capability: `NutritionData`, ключ `rpculinary:nutrition`
- getPersistentData: `CulinaryGameTests` ×1
- getPersistentData: `ButcheryGrinderMixin` ×1
- getPersistentData: `Butchering` ×2, теги: `rpculinary:cut_stage`
- SavedData: `ContainerFill`, файл "rpculinary_containers"
- свои файлы на диске: `CulinaryCommands`
- SavedData: `Feeding`, файл "rpculinary_fed_bodies"
- getPersistentData: `Processing` ×1, теги: `rpculinary:mincer`

## 7. Конфиги

- server: `CulinaryConfig`, вызовов define 0

## 8. Что берёт из RP Core и что ему даёт

Методы `RpCoreAPI` (сколько вызовов): `MISC_TAB` 1, `asleep` 1, `body` 7, `bodyHandles` 2, `bodyState` 1, `dayLengthSeconds` 2, `debugCommands` 1, `grantKnowledge` 1, `handsFree` 4, `hasTrait` 36, `isSkillManaged` 2, `practice` 3, `profile` 4, `registerCommand` 6, `registerModule` 1, `registerNutrition` 1, `reportCompat` 4, `rpPerReal` 1, `sanityHit` 1, `skill` 2, `skillBase` 3, `skipFloor` 1, `sleepStage` 1, `stamina` 1, `staminaAttribute` 2, `stressImpulse` 1, `taste` 2, `timeRunning` 2.

Реализует розетки: NutritionProvider ← `CulinaryProvider`; Source ← `CulinaryStatus`.

События Core: `BodyProfileChangedEvent`, `FoodEatenEvent`, `PatientExaminedEvent`, `RpCharacterWipeEvent`, `RpConsumeEvent`, `RpMoodEvent`, `RpTimeSkipEvent`, `StaminaRestoredEvent`.

## 9. Связи с другими модами

Проверки `isLoaded`: `butchery` (CulinaryGameTests); `farm_and_charm` (CulinaryGameTests); `farmersdelight` (CulinaryGameTests); `kaleidoscope_cookery` (CulinaryGameTests); `legendarysurvivaloverhaul` (Lso).

Отражение (`Class.forName`):
- `CulinaryGameTests` → `net.mcreator.butchery.procedures.MeatgrinderrecipeprocedureProcedure`
- `ExoticEffects` → `mekanism.api.radiation.IRadiationManager`

Пакеты других модов семейства в коде: `rpcore` — 24 файлов.

Миксины (4):
- `ItemStackMixin` (mixins) → ItemStack.class, priority = 500
- `PackRepositoryMixin` (mixins) → PackRepository.class
- `ButcheryGrinderMixin` (mixins) → targets = "net.mcreator.butchery.procedures.MeatgrinderrecipeprocedureProcedure", remap = false
- `CandlelightPlateMixin` (mixins) → targets = "net.satisfy.candlelight.core.block.TableSetBlock", remap = false

## 10. Зарегистрированные id

- `faygolover/rpculinary/item/CookbookItems.java` (2): `cookbook` `recipe_notebook`
- `faygolover/rpculinary/item/ResearchNotes.java` (1): `research_notes`
- `faygolover/rpculinary/server/BloodFromBagRecipe.java` (1): `blood_from_bag`
- `faygolover/rpculinary/server/SkillYield.java` (1): `skill_yield`
