package faygolover.rpculinary.server;

import faygolover.rpculinary.RpCulinary;
import faygolover.rpculinary.core.BlockPortions;
import faygolover.rpculinary.core.Containers;
import faygolover.rpculinary.core.Food;
import faygolover.rpculinary.core.Masses;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.data.NutritionRules;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import faygolover.rpcore.api.Consumables;
import faygolover.rpculinary.core.MeatFood;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.core.Weights;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;

/**
 * Состав любой еды (перенесено из RP Medicine; по образцу Nutritional Balance, но количественно): базовые ингредиенты — из датапака;
 * блюдо — сумма ингредиентов рецепта, которым оно получается, делённая на число получаемых штук (жарка и
 * варка состав сохраняют). Рекурсия по рецептам до {@link #MAX_DEPTH}, циклы отсекаются. Еда без рецепта и
 * без записи — оценка по сытости предмета (мясо — белок и жир, остальное — углеводы). Результаты кэшируются
 * до перезагрузки датапаков.
 */
public final class NutritionTable {
    private NutritionTable() {}

    private static final int MAX_DEPTH = 6;
    /** Доля крупного куска на штуку блюда — не больше порции, г (окорок в супе, кочан в салате). */
    private static final double PORTION_G = 250;
    private static final Map<Item, Food> CACHE = new HashMap<>();
    /** Вид еды (−1 — не считается). */
    private static final Map<Item, Integer> CATEGORY = new HashMap<>();
    /** Все ингредиенты — одно и то же (одинаковый набор предметов). */
    private static boolean sameAll(List<Ingredient> ings) {
        ItemStack[] a = ings.get(0).getItems();
        for (Ingredient i : ings) {
            ItemStack[] b = i.getItems();
            if (b.length != a.length) return false;
            for (int k = 0; k < a.length; k++) if (b[k].getItem() != a[k].getItem()) return false;
        }
        return true;
    }

    /** Откуда состав: датапак, рецепт, оценка по ванильной сытости (для {@code /rpculinary audit}). */
    public enum Source { RULE, RECIPE, ESTIMATE }

    private static final Map<Item, Source> SOURCE = new HashMap<>();
    /** Сложность блюда: сколько разных ингредиентов в рецепте (базовый продукт — 0). */
    private static final Map<Item, Integer> COMPLEXITY = new HashMap<>();
    /** Группы экзотики (битовая маска {@link Exotic#GROUPS}): свои и унаследованные от ингредиентов. */
    /** Мясные части блюд для клиента: ключ {@code rpculinary_meat:<ns>/<path>}. */
    public static synchronized Map<ResourceLocation, Food> meatSnapshot() {
        Map<ResourceLocation, Food> out = new HashMap<>();
        for (var e : MEAT.entrySet()) {
            var id = ForgeRegistries.ITEMS.getKey(e.getKey());
            if (id != null) out.put(new ResourceLocation("rpculinary_meat", id.getNamespace() + "/" + id.getPath()), e.getValue());
        }
        return out;
    }

    /** Входит ли продукт в какой-нибудь рецепт этого блюда (для состава мяса — {@link Provenance}). */
    public static synchronized boolean usesIngredient(MinecraftServer server, Item result, ItemStack ingredient) {
        get(server, result);
        if (byResult == null) return false;
        for (Recipe<?> r : byResult.getOrDefault(result, List.of()))
            for (Ingredient ing : r.getIngredients()) if (!ing.isEmpty() && ing.test(ingredient)) return true;
        return false;
    }

    /** Мясная часть блюда из рецепта (на штуку). */
    private static final Map<Item, Food> MEAT = new HashMap<>();
    /** Куски тяжелее порции: состав одной порции, им они считаются в блюде из нескольких ингредиентов (окорок в супе). */
    private static final Map<Item, Food> PORTION = new HashMap<>();
    private static final int MEAT_CAT = NutritionState.category("meat"), FISH_CAT = NutritionState.category("fish");
    private static final Map<Item, Integer> EXOTIC = new HashMap<>();
    /** Сырое ли (кэш {@link #raw}). */
    private static final Map<Item, Boolean> RAW = new HashMap<>();
    /** Вес штуки, г (таблица весов или сумма масс ингредиентов рецепта на штуку). */
    private static final Map<Item, Double> MASS = new HashMap<>();
    /** Граммы мяса (сырого) в мясной части штуки. */
    private static final Map<Item, Double> MEAT_G = new HashMap<>();
    /** Окончательные «нет» (не еда и не ингредиент): не перебирать рецепты заново. */
    private static final Set<Item> NONE = new HashSet<>();
    /** Счётчик обрывов разбора по циклу и глубине: «нет» с обрывом внутри не окончательное. */
    private static int cuts;
    /** Не еда, хоть и съедается (бензин, мыло, лампадное масло): калорий нет. */
    static final TagKey<Item> NOT_FOOD_TAG = ItemTags.create(new ResourceLocation("rpculinary", "not_food"));
    /** Откуда взят состав блюда по рецепту (для {@code /rpculinary audit}): id рецепта, штук, известно/всего, ккал до сверки. */
    private static final Map<Item, String> TRACE = new HashMap<>();
    /** Датапак: сырое сверх правил ({@code #rpculinary:raw}) и точно не сырое ({@code #rpculinary:not_raw}). */
    static final TagKey<Item> RAW_TAG = ItemTags.create(new ResourceLocation("rpculinary", "raw"));
    static final TagKey<Item> NOT_RAW_TAG = ItemTags.create(new ResourceLocation("rpculinary", "not_raw"));
    /** Слова в id, по которым продукт уже готов (копчёный окорок, вяленое мясо). */
    private static final String[] COOKED_WORDS = {"cooked", "smoked", "roast", "fried", "grilled", "baked", "dried", "jerky",
            "salted", "cured", "boiled", "steamed", "stew", "soup", "pickled", "fermented", "burnt", "charred"};
    @Nullable
    private static Map<Item, List<Recipe<?>>> byResult;
    @Nullable
    private static RegistryAccess access;

    public static synchronized void invalidate() {
        CACHE.clear();
        MEAT.clear();
        PORTION.clear();
        CATEGORY.clear();
        SOURCE.clear();
        COMPLEXITY.clear();
        RAW.clear();
        TRACE.clear();
        MASS.clear();
        MEAT_G.clear();
        NONE.clear();
        Masses.clear();
        EXOTIC.clear();
        byResult = null;
    }

    private static synchronized void index(MinecraftServer server) {
        if (byResult != null) return;
        access = server.registryAccess();
        byResult = new HashMap<>();
        for (Recipe<?> r : server.getRecipeManager().getRecipes()) {
            ItemStack out;
            try {
                out = r.getResultItem(access);
            } catch (Exception e) {
                continue;
            }
            if (out == null || out.isEmpty() || r.getIngredients().isEmpty()) continue;
            byResult.computeIfAbsent(out.getItem(), k -> new ArrayList<>()).add(r);
        }
        // Детерминированно: по id рецепта.
        for (List<Recipe<?>> l : byResult.values()) l.sort((a, b) -> a.getId().compareTo(b.getId()));
    }

    /** Состав порции предмета или null (не еда и не ингредиент). */
    @Nullable
    public static synchronized Food get(MinecraftServer server, Item item) {
        index(server);
        return resolve(item, 0, new HashSet<>());
    }

    /** Вес штуки, г: из таблицы весов, иначе по рецепту (сумма масс ингредиентов на штуку); 0 — неизвестен. */
    public static synchronized double mass(MinecraftServer server, Item item) {
        if (get(server, item) == null) return 0;
        return MASS.getOrDefault(item, 0.0);
    }

    /** Граммы мяса (сырой вес) в штуке блюда — для пересчёта мясной части по составу; 0 — неизвестно. */
    public static synchronized double meatGrams(MinecraftServer server, Item item) {
        if (get(server, item) == null) return 0;
        return MEAT_G.getOrDefault(item, 0.0);
    }

    /** Вариант ингредиента рецепта: предмет, состав и вес штуки. */
    private record Part(Item item, Food food, double grams) {}

    @Nullable
    private static Food resolve(Item item, int depth, Set<Item> path) {
        if (CACHE.containsKey(item)) return CACHE.get(item);
        if (NONE.contains(item)) return null;
        // Не еда (тег), тара с продуктами (мешок муки — упаковка, а не продукт), съедобное с сытостью 0 (таблетки).
        if (item.builtInRegistryHolder().is(NOT_FOOD_TAG) || Containers.of(item) != null
                || edibleWithoutCalories(item) && NutritionRules.entry(item) == null) {
            NONE.add(item);
            return null;
        }
        MeatFood.Form form = MeatFood.FORMS.get(String.valueOf(ForgeRegistries.ITEMS.getKey(item)));
        int nominal = Weights.nominal(item);
        NutritionRules.Entry entry = NutritionRules.entry(item);
        if (entry != null) {
            Food rule = entry.food();
            double grams = nominal;
            // Состав на граммы — по весу штуки (кочан 1 кг = 10 × 100 г); без веса — на штуку.
            if (entry.perGrams() > 0) {
                if (nominal > 0) rule = rule.scale(nominal / (double) entry.perGrams());
                else grams = entry.perGrams();
            }
            if (form != null) {
                rule = MeatFood.formFood(form, rule);  // колбаски, фарш, котлета — по виду мяса и весу формы
                if (grams <= 0) grams = form.rawGrams();
            }
            put(item, rule, grams, entry.category(), Source.RULE, 0, Exotic.directMask(item), "");
            if (entry.category() == MEAT_CAT || entry.category() == FISH_CAT || form != null)
                putMeat(item, rule, form != null ? form.rawGrams() : grams);
            return rule;
        }
        if (depth >= MAX_DEPTH || !path.add(item)) {
            cuts++;
            return null;
        }
        int cuts0 = cuts;
        List<Recipe<?>> recipes = byResult != null ? byResult.getOrDefault(item, List.of()) : List.of();
        // Пир и торт — блок на несколько порций: предел крупного куска считается на порцию, а не на блок.
        int portions = item instanceof BlockItem bi ? Math.max(1, Math.max(BlockPortions.servings(bi.getBlock()), BlockPortions.bites(bi.getBlock()))) : 1;
        Food found = null, foundMeat = Food.ZERO;
        double foundMass = 0, foundMeatG = 0;
        int foundCat = -1, foundKnown = 0, foundDistinct = 0, foundExotic = 0;
        boolean foundOurs = false, foundFromForm = false;
        String trace = "";
        // Рецепт: сначала наш (встроенный пак), потом тот, где известно больше ингредиентов (у Kaleidoscope рядом с
        // полными есть «гибкие» с минимумом); при равенстве — первый по id.
        for (Recipe<?> r : recipes) {
            boolean ours = RpCulinary.MODID.equals(r.getId().getNamespace());
            if (ours && r.getId().getPath().startsWith("alt/")) continue;  // второй способ (на заготовке): состав блюда — по основному
            List<Ingredient> ings = r.getIngredients().stream().filter(i -> !i.isEmpty()).toList();
            if (ings.isEmpty()) continue;
            int count = Math.max(1, r.getResultItem(access).getCount());
            // Пакетная готовка «N одинаковых → N» (Kaleidoscope: 9 говядины в кастрюле → 9 стейков) — та же жарка 1 → 1.
            if (ings.size() > 1 && count == ings.size() && sameAll(ings)) {
                ings = List.of(ings.get(0));
                count = 1;
            }
            boolean single = ings.size() == 1;
            Food sum = Food.ZERO, meat = Food.ZERO;
            double grams = 0, meatG = 0;
            boolean massKnown = true;
            int known = 0, exotic = 0;
            Set<Item> distinct = new HashSet<>();
            double[] byCat = new double[NutritionState.CATEGORIES.length];
            Part first = null;
            for (Ingredient ing : ings) {
                exotic |= ingredientExotic(ing);
                Part part = ingredientPart(ing, depth, path);
                if (part == null) continue;
                if (first == null) first = part;
                Food f = part.food();
                double g = part.grams();
                double k = 1;
                // Крупный кусок в блюде (окорок в супе, кочан в салате): на штуку блюда — не больше порции.
                if (!single && g > 0 && g / (count * portions) > PORTION_G) k = PORTION_G * count * portions / g;
                f = f.scale(k);
                g *= k;
                sum = sum.plus(f);
                if (g > 0) grams += g;
                else if (f.kcal() > 0) massKnown = false;
                Food m = MEAT.get(part.item());
                if (m != null) {
                    meat = meat.plus(m.scale(k));
                    meatG += MEAT_G.getOrDefault(part.item(), 0.0) * k;
                }
                known++;
                distinct.add(part.item());
                int cat = CATEGORY.getOrDefault(part.item(), -1);
                if (cat >= 0) byCat[cat] += g > 0 ? g : Math.max(1, f.kcal());
            }
            if (sum.isEmpty() || first == null) continue;
            if (found != null && (foundOurs && !ours || foundOurs == ours && known <= foundKnown)) continue;
            Food food;
            double mass;
            double share = 1.0 / count;
            if (single) {
                double parentMass = MASS.getOrDefault(first.item(), 0.0);
                if (count == 1) {
                    // Жарка, варка, переложить: калории те же, меняется только вес (жареное легче сырого).
                    food = sum;
                    mass = nominal > 0 ? nominal : parentMass;
                } else {
                    // Дележ целого на части: часть — по своему весу из плотности целого, но не больше доли целого
                    // (калорий из воздуха не бывает; отходы — кости, кожура — теряются).
                    if (nominal > 0 && parentMass > 0) share = Math.min(share, nominal / parentMass);
                    food = sum.scale(share);
                    mass = nominal > 0 ? nominal : parentMass / count;
                }
            } else {
                food = sum.scale(share);
                mass = massKnown && grams > 0 ? grams / count : 0;
                // Вес блюда задан таблицей и легче ингредиентов — плотность та же, лишнее не входит.
                if (nominal > 0 && mass > nominal) {
                    double k = nominal / mass;
                    food = food.scale(k);
                    share *= k;
                }
                if (nominal > 0) mass = nominal;
            }
            found = food;
            foundFromForm = single && MeatFood.FORMS.containsKey(String.valueOf(ForgeRegistries.ITEMS.getKey(first.item())));
            foundMass = mass;
            foundMeat = meat.scale(share);
            foundMeatG = meatG * share;
            foundKnown = known;
            foundOurs = ours;
            foundDistinct = distinct.size();
            foundExotic = exotic;
            trace = r.getId() + ";" + count + ";" + known + "/" + ings.size() + ";"
                    + String.format(java.util.Locale.ROOT, "%.0f", sum.kcal() / count);
            foundCat = dishCategory(byCat);
        }
        path.remove(item);
        if (found != null && form != null) {
            // Колбаски, фарш, котлета — по виду мяса и весу формы; углеводы — только от формы-исходника (сырая связка →
            // жареная), а не от случайного рецепта (обрезки из «чего угодно»).
            found = MeatFood.formFood(form, foundFromForm ? found : Food.ZERO);
            foundCat = MEAT_CAT;
            foundMeat = found;
            foundMeatG = form.rawGrams();
        }
        Source source = Source.RECIPE;
        if (found == null) {
            Food sv = serving(item, depth, path);
            if (sv != null) return sv;
            source = Source.ESTIMATE;
            found = estimate(item);
            FoodProperties fp = found != null ? item.getFoodProperties(new ItemStack(item), null) : null;
            foundCat = fp != null && fp.isMeat() ? MEAT_CAT : -1;
            foundMass = nominal;
        }
        if (found == null) {
            // «Нет» без обрыва по циклу внутри — окончательное: больше не перебирать (иначе перебор растёт лавиной).
            if (cuts == cuts0) NONE.add(item);
            return null;
        }
        put(item, found, foundMass, foundCat, source, source == Source.RECIPE ? Math.max(1, foundDistinct) : 0,
                Exotic.directMask(item) | (source == Source.RECIPE ? foundExotic : 0), trace);
        if (foundMeat.protein() > 0) putMeat(item, foundMeat, foundMeatG);
        return found;
    }

    private static void put(Item item, Food food, double grams, int cat, Source source, int complexity, int exotic, String trace) {
        CACHE.put(item, food);
        if (grams > 0) {
            MASS.put(item, grams);
            Masses.put(ForgeRegistries.ITEMS.getKey(item), grams);
        }
        CATEGORY.put(item, cat);
        SOURCE.put(item, source);
        COMPLEXITY.put(item, complexity);
        EXOTIC.put(item, exotic);
        if (!trace.isEmpty()) TRACE.put(item, trace);
    }

    private static void putMeat(Item item, Food meat, double grams) {
        MEAT.put(item, meat);
        MEAT_G.put(item, grams);
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id != null) Masses.put(Masses.meatKey(id), grams);
    }

    /** Вид блюда по массе ингредиентов; мясо и рыба — если их не меньше пятой части. */
    private static int dishCategory(double[] byCat) {
        double total = 0, best = 0;
        int cat = -1;
        for (int c = 0; c < byCat.length; c++) {
            total += byCat[c];
            if (byCat[c] > best) {
                best = byCat[c];
                cat = c;
            }
        }
        double meat = byCat[MEAT_CAT], fish = byCat[FISH_CAT];
        if (total > 0 && Math.max(meat, fish) >= total * 0.2) return meat >= fish ? MEAT_CAT : FISH_CAT;
        return cat;
    }

    /**
     * Порция пира с блока (Farmer's Delight: жареная курица, пастуший пирог): у предмета-порции нет рецепта, он
     * накладывается с блока {@code <id>_block} — состав блока на число порций (свойство {@code servings}).
     */
    @Nullable
    private static Food serving(Item item, int depth, Set<Item> path) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) return null;
        Item blockItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id.getNamespace(), id.getPath() + "_block"));
        if (!(blockItem instanceof BlockItem bi) || blockItem == item) return null;
        int n = BlockPortions.servings(bi.getBlock());
        if (n <= 1) return null;
        Food whole = resolve(blockItem, depth + 1, path);
        if (whole == null) return null;
        Food f = whole.scale(1.0 / n);
        double m = MASS.getOrDefault(blockItem, 0.0);
        put(item, f, m > 0 ? m / n : Weights.nominal(item), CATEGORY.getOrDefault(blockItem, -1), Source.RECIPE,
                COMPLEXITY.getOrDefault(blockItem, 1), EXOTIC.getOrDefault(blockItem, Exotic.directMask(item)),
                "serving:" + ForgeRegistries.ITEMS.getKey(blockItem) + ";" + n + ";1/1;" + Math.round(f.kcal()));
        Food meat = MEAT.get(blockItem);
        if (meat != null) putMeat(item, meat.scale(1.0 / n), MEAT_G.getOrDefault(blockItem, 0.0) / n);
        return f;
    }

    /**
     * Не еда, хоть и съедается: таблетки, шприцы, бинты (сытость 0, едят, а не пьют) — калорий нет. Напитки с
     * сытостью 0 считаются (сок, сидр — по рецепту).
     */
    private static boolean edibleWithoutCalories(Item item) {
        ItemStack st = new ItemStack(item);
        FoodProperties fp = item.getFoodProperties(st, null);
        return fp != null && fp.getNutrition() <= 0 && item.getUseAnimation(st) != UseAnim.DRINK;
    }

    /** Откуда состав блюда по рецепту: «id рецепта;штук;известно/всего;ккал на штуку по сумме» или пусто (аудит). */
    public static synchronized String trace(MinecraftServer server, Item item) {
        if (get(server, item) == null) return "";
        return TRACE.getOrDefault(item, "");
    }

    /** Мясная часть блюда (сумма мясных ингредиентов рецепта на штуку) — её пересчитывает состав мяса; null — мяса нет. */
    public static synchronized Food meatPart(MinecraftServer server, Item item) {
        if (get(server, item) == null) return null;
        return MEAT.get(item);
    }

    /**
     * Ингредиент рецепта: из вариантов с известным составом — самый лёгкий по калориям (тег «молоко» — бутылка, а не
     * ведро; «салатное» — лист, а не кочан).
     */
    @Nullable
    private static Part ingredientPart(Ingredient ing, int depth, Set<Item> path) {
        Part best = null;
        for (ItemStack st : ing.getItems()) {
            Item it = st.getItem();
            Food f = resolve(it, depth + 1, path);
            if (f == null) continue;
            if (best == null || f.kcal() < best.food().kcal()) best = new Part(it, f, MASS.getOrDefault(it, 0.0));
        }
        return best;
    }

    /**
     * Группы экзотики ингредиента: общие для всех его вариантов (тег, где есть и обычное мясо, блюдо экзотикой не
     * делает). Вариант — его группы с наследованными, если уже посчитан, иначе только свои (порошок, крошка).
     */
    private static int ingredientExotic(Ingredient ing) {
        ItemStack[] items = ing.getItems();
        if (items.length == 0) return 0;
        int mask = -1;
        for (ItemStack st : items) {
            Integer known = EXOTIC.get(st.getItem());
            mask &= known != null ? known : Exotic.directMask(st.getItem());
            if (mask == 0) return 0;
        }
        return mask;
    }

    /** Группы экзотики продукта: предмета и видов мяса, из которых он сделан ({@link faygolover.rpculinary.core.Source}). */
    public static int exoticMask(MinecraftServer server, ItemStack st) {
        return exoticMask(server, st.getItem()) | Exotic.speciesMask(faygolover.rpculinary.core.Source.list(st))
                | (faygolover.rpculinary.core.MeatFood.spoiled(st) ? Exotic.bit("spoiled") : 0);
    }

    /** Группы экзотики предмета (битовая маска {@link Exotic#GROUPS}): свои и от ингредиентов рецепта. */
    public static synchronized int exoticMask(MinecraftServer server, Item item) {
        if (get(server, item) == null) return Exotic.directMask(item);
        return EXOTIC.getOrDefault(item, 0);
    }

    /** Откуда состав предмета или null (не еда). */
    @Nullable
    public static synchronized Source source(MinecraftServer server, Item item) {
        if (get(server, item) == null) return null;
        return SOURCE.get(item);
    }

    /** Сложность блюда: разных ингредиентов в рецепте; базовый продукт и неизвестное — 0. */
    public static synchronized int complexity(MinecraftServer server, Item item) {
        if (get(server, item) == null) return 0;
        return COMPLEXITY.getOrDefault(item, 0);
    }

    /**
     * Сырое (решения Alex 27.10.2026): съеденное как есть может отравить, в блюда не помечается. Сырое — по датапаку
     * ({@code raw} в правиле питания, теги {@code rpculinary:raw}/{@code not_raw}), по тегам {@code forge:raw_*}
     * (кроме руды), по «raw» в id; правило без {@code raw} — мясо и рыба. Готовое по названию (копчёное…) — не сырое.
     * Тухлятину и паучий глаз ведёт ваниль (и группа «Монстры»).
     */
    public static synchronized boolean raw(MinecraftServer server, Item item) {
        Boolean r = RAW.get(item);
        if (r == null) {
            r = computeRaw(server, item);
            RAW.put(item, r);
        }
        return r;
    }

    private static boolean computeRaw(MinecraftServer server, Item item) {
        if (item == Items.ROTTEN_FLESH || item == Items.SPIDER_EYE) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) return false;
        var holder = item.builtInRegistryHolder();
        if (holder.is(NOT_RAW_TAG)) return false;
        if (holder.is(RAW_TAG)) return true;
        NutritionRules.Entry e = NutritionRules.entry(item);
        if (e != null && e.raw() != null) return e.raw();
        String path = id.getPath();
        if (cookedName(path)) return false;
        int cat = category(server, item);
        boolean meaty = cat == NutritionState.category("meat") || cat == NutritionState.category("fish");
        if (e != null) return meaty;
        FoodProperties fp = item.getFoodProperties(new ItemStack(item), null);
        if (fp == null) return false;
        boolean named = path.startsWith("raw") || path.contains("_raw");
        boolean tagged = holder.tags().anyMatch(t -> t.location().getNamespace().equals("forge")
                && t.location().getPath().startsWith("raw_") && !t.location().getPath().startsWith("raw_materials"));
        if (!named && !tagged) return false;
        return meaty || fp.isMeat() || cat < 0;
    }

    /** Готовое по названию: «cooked», «smoked», «fried»… */
    static boolean cookedName(String path) {
        for (String w : COOKED_WORDS) if (path.contains(w)) return true;
        return false;
    }

    /** Вид еды предмета (−1 — не считается). */
    public static synchronized int category(MinecraftServer server, Item item) {
        if (get(server, item) == null) return -1;
        return CATEGORY.getOrDefault(item, -1);
    }

    /** Еда без рецепта и записи — по сытости: {@code kcalPerFoodPoint} (~90) ккал за единицу ванильной сытости. */
    @Nullable
    private static Food estimate(Item item) {
        FoodProperties fp = item.getFoodProperties(new ItemStack(item), null);
        if (fp == null) return null;
        double kcal = fp.getNutrition() * Settings.get().kcalPerFoodPoint;
        if (fp.isMeat()) return new Food(kcal, kcal * 0.45 / 4, kcal * 0.55 / 9, 0, 1, 0);
        return new Food(kcal, kcal * 0.08 / 4, kcal * 0.12 / 9, kcal * 0.8 / 4, 4, 0);
    }

    /** Таблица для клиента (подсказки): вся еда и известные ингредиенты. */
    public static Map<ResourceLocation, Food> snapshot(MinecraftServer server) {
        Map<ResourceLocation, Food> out = new HashMap<>();
        for (Item item : ForgeRegistries.ITEMS) {
            boolean food = item.isEdible() || NutritionRules.base(item) != null;
            if (!food) continue;
            // Вода и прочее с "calories": false в базе RP Core не кормит — и в подсказке КБЖУ у неё нет (30.10).
            var c = Consumables.forItem(new ItemStack(item));
            if (c != null && !c.calories()) continue;
            Food f = get(server, item);
            if (f != null && !f.isEmpty()) out.put(ForgeRegistries.ITEMS.getKey(item), f);
        }
        return out;
    }

    /** Таблица еды заранее — на старте сервера, а не на входе первого игрока (иначе сервер встаёт на секунды). */
    public static void warm(MinecraftServer server) {
        long t = System.nanoTime();
        int n = snapshot(server).size();
        categories(server);
        RpCulinary.LOGGER.info("RP Culinary: таблица еды — {} предметов за {} мс", n, (System.nanoTime() - t) / 1_000_000);
    }

    /** Веса штук и граммы мяса блюд для клиента ({@link Masses}). */
    public static synchronized Map<ResourceLocation, Double> massSnapshot() {
        return Masses.snapshot();
    }

    /** Виды еды для клиента (только известные). */
    public static Map<ResourceLocation, Integer> categories(MinecraftServer server) {
        Map<ResourceLocation, Integer> out = new HashMap<>();
        for (Item item : ForgeRegistries.ITEMS) {
            if (!item.isEdible() && NutritionRules.base(item) == null) continue;
            int c = category(server, item);
            if (c >= 0) out.put(ForgeRegistries.ITEMS.getKey(item), c);
        }
        return out;
    }
}
