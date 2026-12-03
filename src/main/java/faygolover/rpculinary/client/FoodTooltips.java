package faygolover.rpculinary.client;

import faygolover.rpculinary.server.CulinaryEating;
import faygolover.rpcore.api.RpCoreAPI;
import faygolover.rpcore.api.RpIds;
import faygolover.rpculinary.core.Food;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.NutritionState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import faygolover.rpculinary.core.Containers;
import faygolover.rpculinary.core.Cooking;
import faygolover.rpculinary.core.MeatFood;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.core.Source;
import faygolover.rpculinary.core.Weights;
import faygolover.rpculinary.core.Masses;
import faygolover.rpculinary.network.PatientCardPacket;
import faygolover.rpculinary.network.SyncPacket;
import faygolover.rpculinary.server.CookingService;
import faygolover.rpculinary.server.CulinaryService;
import faygolover.rpculinary.server.Sips;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;

/**
 * Подсказка у еды по навыку «Кулинария» (Вес 2.0, docs/08 §3.5): 0–1 — «съедобно», 2–3 — вид еды, 4–5 — словами
 * (сытность и питательность), 6–8 — «≈ +N % сытости» и округлённо, 9–10 — точно. Диетолог (и творческий режим) —
 * всё точно и строки «про получателя»: себя или, после осмотра, пациента (клавиша Alt). Без RP Perks навык не
 * ведётся — всё видно, как на 10.
 */
public final class FoodTooltips {
    private FoodTooltips() {}

    static boolean dietitian() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && RpCoreAPI.hasTrait(mc.player, RpIds.DIETITIAN);
    }

    static int level() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return 0;
        if (mc.player.isCreative() || dietitian()) return 10;
        var lvl = RpCoreAPI.skill(mc.player, RpIds.COOKING);
        return lvl.isPresent() ? lvl.getAsInt() : 10;
    }

    public static void onTooltip(ItemTooltipEvent e) {
        var box = Containers.of(e.getItemStack().getItem());
        if (box != null) {  // мешок или ящик: что внутри и сколько вмещает
            var st = e.getItemStack();
            int n = Containers.count(st);
            if (n > 0) {
                var it = Containers.content(st);
                int g = Weights.nominal(it);
                e.getToolTip().add(tr("box_fill", it.getDescription(), n,
                        Component.literal(Weights.format((int) Math.min(Integer.MAX_VALUE, (long) n * Math.max(1, g)))),
                        Component.literal(Weights.format((int) (box.kg() * 1000)))).withStyle(ChatFormatting.GRAY));
            } else {
                e.getToolTip().add(tr("box_empty", Component.literal(Weights.format((int) (box.kg() * 1000)))).withStyle(ChatFormatting.GRAY));
            }
            e.getToolTip().add(tr("box_hint").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (e.getEntity() == null) return;
        weightLine(e);
        if (e.getItemStack().getTag() != null && e.getItemStack().getTag().getBoolean(faygolover.rpculinary.core.MeatFood.SPOILED))
            e.getToolTip().add(tr("spoiled").withStyle(ChatFormatting.DARK_RED));
        if (!ClientNutrition.known) return;
        drinkLine(e);
        ItemStack stack = e.getItemStack();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        Food f = id != null ? ClientNutrition.FOODS.get(id) : null;
        if (f != null) {
            Food meatPart = ClientNutrition.FOODS.get(new ResourceLocation("rpculinary_meat", id.getNamespace() + "/" + id.getPath()));
            f = MeatFood.adjust(stack, f.scale(Weights.nutritionFactor(stack)), meatPart, Masses.meat(stack.getItem()));
        }
        if (f == null || f.kcal() <= 0 && f.water() <= 0) return;
        Settings s = Settings.get();
        List<Component> t = e.getToolTip();
        int q = CookingService.quality(stack);
        // Сытость «для всех» — с качеством готовки; калории и состав, которые видит подсказка, — тоже.
        double sat = CulinaryEating.satBase(f, stack, q, false, s);
        Food cooked = q >= 0 ? Cooking.apply(f, q, s) : f;
        // Еда по частям: надкусанное — сколько осталось; целое — на сколько укусов (одно число для всех).
        var tag = stack.getTag();
        if (tag != null && tag.getInt(CulinaryService.BITES_N) > 1) {
            t.add(tr("bites_left", tag.getInt(CulinaryService.BITES), tag.getInt(CulinaryService.BITES_N)).withStyle(ChatFormatting.YELLOW));
        } else if (stack.getUseAnimation() == UseAnim.EAT && s.bitesEnabled) {
            int n = Metabolism.bites(sat, CulinaryEating.portionGrams(stack, s), s);
            if (n > 1) t.add(tr("bites", n).withStyle(ChatFormatting.GRAY));
        }
        if (q >= 0 && q < Cooking.QUALITY.length) {
            ChatFormatting c = switch (q) {
                case Cooking.BURNT, Cooking.OVERCOOKED -> ChatFormatting.DARK_GRAY;
                case Cooking.CHARCOAL -> ChatFormatting.DARK_RED;
                case Cooking.UNDERCOOKED -> ChatFormatting.RED;
                case Cooking.GOOD -> ChatFormatting.GREEN;
                case Cooking.EXCELLENT -> ChatFormatting.AQUA;
                case Cooking.MASTERPIECE -> ChatFormatting.GOLD;
                default -> ChatFormatting.WHITE;
            };
            t.add(tr("quality", Component.translatable("rpculinary.quality." + Cooking.QUALITY[q])).withStyle(c));
        }
        int lvl = level();
        int cat = ClientNutrition.CATEGORIES.getOrDefault(id, -1);
        if (lvl < 2) {
            t.add(tr("edible").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (cat >= 0) t.add(tr("category", Component.translatable("rpculinary.food_category." + NutritionState.CATEGORIES[cat])).withStyle(ChatFormatting.GRAY));
        if (lvl < 4) return;
        boolean hunger = ClientNutrition.hunger();
        if (lvl < 6) {
            words(t, cooked, sat, hunger);
            return;
        }
        if (lvl < 9) {
            if (hunger && sat > 0) t.add(tr("sat_about", Math.round(sat / 5) * 5).withStyle(ChatFormatting.YELLOW));
            long kcal = Math.round(cooked.kcal() / 10.0) * 10;
            t.add(tr("rounded", kcal, amount(cooked.protein() * 4, cooked.kcal()), amount(cooked.fat() * 9, cooked.kcal()),
                    amount(cooked.carbs() * 4, cooked.kcal())).withStyle(ChatFormatting.GOLD));
        } else {
            if (hunger && sat > 0) t.add(tr("sat_exact", Math.round(sat)).withStyle(ChatFormatting.YELLOW));
            t.add(tr("exact", Math.round(cooked.kcal()), Math.round(cooked.protein()), Math.round(cooked.fat()), Math.round(cooked.carbs()),
                    Math.round(cooked.vitamins())).withStyle(ChatFormatting.GOLD));
        }
        if (f.water() > 0) t.add(tr("water", Math.round(f.water())).withStyle(ChatFormatting.AQUA));
        if (dietitian() && hunger) dietitianLines(t, cooked, sat, s);
    }

    /** Получатель совета: свой снимок или карта пациента (Alt). */
    private record Eater(String name, float satiety, float[] nutrients, float balance, float daySpent, float satMult, Component reason) {}

    /**
     * Строки Диетолога (светло-фиолетовым, §3.5): сколько процентов получит именно этот едок (если отличается),
     * сколько дневной нормы Б/Ж/У/витаминов закроет порция, и один совет по приоритету.
     */
    private static void dietitianLines(List<Component> t, Food f, double sat, Settings s) {
        SyncPacket self = ClientNutrition.self;
        if (self == null) return;
        PatientCardPacket card = ClientNutrition.patient();
        boolean forPatient = card != null && Screen.hasAltDown();
        Eater eater = forPatient
                ? new Eater(card.name(), card.satiety(), card.nutrients(), card.balance(), card.daySpent(), card.satMult(),
                card.reason().isEmpty() ? null : Component.translatable(card.reason()))
                : new Eater("", self.satiety(), self.nutrients(), self.balance(), self.daySpent(), self.satMult(), selfReason(self));
        if (card != null)
            t.add(tr(forPatient ? "for_patient_hint" : "for_self_hint", card.name()).withStyle(ChatFormatting.DARK_GRAY));
        String who = forPatient ? "_patient" : "";
        double got = sat * eater.satMult();
        // 1. «Тебе: +20 % сытости (Обжора)» — только если у едока проценты другие.
        if (Math.abs(eater.satMult() - 1) > 1e-3 && eater.reason() != null)
            t.add(tr("diet_you" + who, Math.round(got), eater.reason(), eater.name()).withStyle(ChatFormatting.LIGHT_PURPLE));
        // 2. Сколько дневной нормы закроет порция (норма — убыль за день при его расходе, §10).
        double[] perDay = {s.proteinPerRpDay, s.fatPerRpDay, s.carbsPerRpDay, s.vitaminsPerRpDay};
        double[] gain = {f.protein() * s.proteinPerGram, f.fat() * s.fatPerGram, f.carbs() * s.carbsPerGram, f.vitamins() * s.vitaminsPerUnit};
        double day = dayShare(eater.daySpent(), s);
        long[] pct = new long[NutritionState.COUNT];
        for (int i = 0; i < pct.length; i++) pct[i] = Math.round(gain[i] / Math.max(1e-6, perDay[i] * day) * 100);
        t.add(tr("diet_norm" + who, pct[0], pct[1], pct[2], pct[3], eater.name()).withStyle(ChatFormatting.LIGHT_PURPLE));
        // 3. Совет — один, по приоритету.
        t.add(tr(advice(f, eater, got, pct, s) + who, list(eater, pct, s)).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
    }

    /** Дневная норма нутриентов — доля эталонной убыли по расходу едока за сутки (§10); пока расход не набран — не меньше 500 ккал. */
    static double dayShare(double daySpent, Settings s) {
        return Math.max(500, daySpent) / s.krefKcal;
    }

    /** Причина своих «других процентов»: первый перк сытости или плохой аппетит. */
    private static Component selfReason(SyncPacket self) {
        var me = Minecraft.getInstance().player;
        if (me == null) return null;
        if (RpCoreAPI.hasTrait(me, RpIds.BIG_EATER)) return tr("reason_glutton");
        if (RpCoreAPI.hasTrait(me, RpIds.LIGHT_EATER)) return tr("reason_small_eater");
        if (RpCoreAPI.hasTrait(me, RpIds.ANOREXIC)) return tr("reason_anorexia");
        if (self.poorAppetite()) return tr("reason_poor_appetite");
        return null;
    }

    /** Ключ совета (тексты утверждены 24.11): сытость, нехватка, жирное, затем по питательности и балансу. */
    private static String advice(Food f, Eater e, double got, long[] pct, Settings s) {
        if (e.satiety() >= 1 || e.satiety() * 100 + got > 140) return "advice_full";
        if (!list(e, pct, s).getString().isEmpty()) return "advice_covers";
        if (s.excessEffects && e.nutrients().length > NutritionState.FAT && e.nutrients()[NutritionState.FAT] > s.nutrientHigh && pct[NutritionState.FAT] >= 25)
            return "advice_too_fatty";
        double perPct = got > 0 ? f.kcal() / got : 0;
        String dense = perPct > 35 ? "dense" : perPct < 18 ? "light" : "normal";
        String stage = e.balance() < 0 ? "_deficit" : e.balance() > 0 ? "_surplus" : "";
        if (dense.equals("light") && stage.equals("_surplus")) stage = "";
        return "advice_" + dense + stage;
    }

    /** Чего не хватает и что порция закроет: запас ниже 35 и порция даёт не меньше 12 % дневной нормы. */
    private static MutableComponent list(Eater e, long[] pct, Settings s) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (int i = 0; i < NutritionState.COUNT && i < e.nutrients().length; i++) {
            if (e.nutrients()[i] >= s.balancedMin || pct[i] < 12) continue;
            if (!first) out.append(", ");
            out.append(tr("nutrient_" + NutritionState.NUTRIENTS[i]));
            first = false;
        }
        return out;
    }

    /** Вес куска: «Корова · 6 кг» у крупных (вес в NBT), «250 г» у остальных из таблицы весов. */
    static void weightLine(ItemTooltipEvent e) {
        var st = e.getItemStack();
        int g = Weights.grams(st);
        if (g <= 0) g = (int) Math.round(Masses.of(st.getItem()));  // блюдо — вес по рецепту
        Component src = sources(st);
        if (g <= 0) {  // блюдо: только «из кого»
            if (src != null) e.getToolTip().add(tr("meat_of", src).withStyle(ChatFormatting.GRAY));
            return;
        }
        Component w = Component.literal(Weights.format(g));
        e.getToolTip().add(src == null ? tr("weight", w).withStyle(ChatFormatting.GRAY) : tr("weight_source", src, w).withStyle(ChatFormatting.GRAY));
    }

    /** «Кенгуру» или «Корова, свинья» — из пометки происхождения; null — пометки нет. */
    static Component sources(ItemStack st) {
        if (!Source.marked(st)) return null;
        var list = Source.entries(st);
        MutableComponent out = Component.empty();
        for (int k = 0; k < list.size(); k++) {
            if (k > 0) out.append(", ");
            out.append(Component.translatable("rpculinary.source." + list.get(k).getKey()));
            if (list.size() > 1) out.append(" " + list.get(k).getValue());  // домашнее: доли
        }
        return out;
    }

    /** Напиток: сколько воды (голубым), у пьющихся глотками — сколько осталось. */
    static void drinkLine(ItemTooltipEvent e) {
        if (ClientNutrition.thirstMode() == 0) return;
        int[] d = ClientNutrition.drink(e.getItemStack());
        if (d == null) return;
        int n = Math.max(1, d[0]), water = d[1];
        if (n > 1) {
            int left = Sips.left(e.getItemStack());
            e.getToolTip().add(tr("sips", left, n, Math.round(water / (double) n)).withStyle(ChatFormatting.AQUA));
        } else if (water != 0) {
            e.getToolTip().add(tr("drink_water", water).withStyle(ChatFormatting.AQUA));
        }
    }

    /**
     * Словами (уровень 4–5): сытность по сытости «для всех» (лёгкая &lt; 10 %, средняя до 30, сытная до 60, очень сытная) и
     * питательность — калорий на 1 % сытости (низкая &lt; 18, обычная до 35, высокая); чего много, витамины.
     */
    private static void words(List<Component> t, Food f, double sat, boolean hunger) {
        MutableComponent line;
        if (hunger && sat > 0) {
            String size = sat < 10 ? "light" : sat < 30 ? "medium" : sat < 60 ? "filling" : "very_filling";
            double perPct = f.kcal() / sat;
            String dense = perPct < 18 ? "low" : perPct <= 35 ? "normal" : "high";
            line = tr("size_" + size).append(", ").append(tr("density_" + dense));
        } else {
            line = tr("size_" + (f.kcal() < 120 ? "light" : f.kcal() < 350 ? "filling" : "very_filling"));
        }
        double k = Math.max(1, f.kcal());
        if (f.protein() * 4 / k > 0.3) line.append(", ").append(tr("much_protein"));
        if (f.fat() * 9 / k > 0.45) line.append(", ").append(tr("fatty"));
        if (f.carbs() * 4 / k > 0.6) line.append(", ").append(tr("much_carbs"));
        if (f.vitamins() >= 8) line.append(", ").append(tr("vitamins"));
        else if (f.vitamins() <= 1) line.append(", ").append(tr("no_vitamins"));
        t.add(line.withStyle(ChatFormatting.GOLD));
        if (f.water() > 0) t.add(tr("water_words").withStyle(ChatFormatting.AQUA));
    }

    /** Доля калорий от нутриента: много / средне / мало. */
    private static Component amount(double part, double kcal) {
        double share = part / Math.max(1, kcal);
        return tr(share > 0.35 ? "much" : share > 0.12 ? "some" : "little");
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("rpculinary.tooltip." + key, args);
    }
}
