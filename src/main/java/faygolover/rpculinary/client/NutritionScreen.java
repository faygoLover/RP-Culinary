package faygolover.rpculinary.client;

import faygolover.rpcore.api.BodyNorms;
import faygolover.rpcore.api.BodyProfile;
import faygolover.rpcore.api.RpCoreAPI;
import faygolover.rpcore.api.RpIds;
import faygolover.rpculinary.RpCulinary;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.network.SyncPacket;
import faygolover.rpculinary.server.CulinaryService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Окно «Питание» (клавиша K, Вес 2.0 — docs/08 §3.5, §11): что человек чувствует — сытость, жажда, стадия баланса
 * полоской и словом, тренд веса (куда ведёт съеденное), нутриенты шкалами с зонами нехватки и словами (docs/11 §1),
 * телосложение, «Сила снижена на …». Числа нутриентов — с 6-го уровня «Кулинарии»; Диетолог видит
 * сытость в процентах, запас и дневную норму нутриентов, расход и съеденное за день, мышечный потенциал. Границ пула,
 * скорости и адаптации обмена не видит никто. Высота по содержимому, строки переносятся по ширине окна.
 */
public class NutritionScreen extends Screen {
    private static final int MAX_W = 330;
    private static final int PAD = 10;
    private static final int ICON = 22;
    private static final int BAR_W = 60;
    private static final String[] ICONS = {"protein", "fats_and_oil", "dietary_fiber", "vitamin"};
    private static final ChatFormatting[] ZONE_COLOR = {ChatFormatting.RED, ChatFormatting.GOLD, ChatFormatting.GREEN,
            ChatFormatting.GOLD, ChatFormatting.RED};
    /** Класс мышц по LMI / норме: слабые, норма, сильные, атлет (§8.1). */
    private static final String[] MUSCLE = {"weak", "normal", "strong", "athlete"};

    private static final int NUT_W = 96;

    /**
     * Строка окна: значок (или null), текст, отступ после, полоска стадии −1…1 и шкала нутриента 0…предел
     * (NaN — без них).
     */
    private record Row(String icon, Component text, int gapAfter, float bar, float nut) {
        Row(String icon, Component text, int gapAfter) {
            this(icon, text, gapAfter, Float.NaN, Float.NaN);
        }

        Row(String icon, Component text, int gapAfter, float bar) {
            this(icon, text, gapAfter, bar, Float.NaN);
        }

        Row gap(int g) {
            return new Row(icon, text, g, bar, nut);
        }

        int sideW() {
            return !Float.isNaN(nut) ? NUT_W + 6 : !Float.isNaN(bar) ? BAR_W + 6 : 0;
        }
    }

    public NutritionScreen() {
        super(Component.translatable("rpculinary.screen.title"));
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("rpculinary.screen." + key, args);
    }

    private static void lastGap(List<Row> out, int g) {
        if (!out.isEmpty()) out.set(out.size() - 1, out.get(out.size() - 1).gap(g));
    }

    private List<Row> rows(SyncPacket p) {
        List<Row> out = new ArrayList<>();
        if (p == null) {
            out.add(new Row(null, tr("unknown").withStyle(ChatFormatting.GRAY), 0));
            return out;
        }
        boolean dietitian = FoodTooltips.dietitian();
        if (p.hunger()) {
            float sat = p.satiety();
            String key = sat > 1.4f ? "overfed" : sat >= 1f ? "full" : sat >= 0.9f ? "almost_full" : "hunger_" + p.hungerStage();
            ChatFormatting c = sat > 1.4f || p.hungerStage() >= 2 ? ChatFormatting.RED
                    : key.equals("almost_full") || key.equals("full") ? ChatFormatting.GOLD : ChatFormatting.WHITE;
            MutableComponent line = tr(key).withStyle(c);
            if (dietitian) line.append(Component.literal(" (" + Math.round(sat * 100) + "%)").withStyle(ChatFormatting.LIGHT_PURPLE));
            out.add(new Row(null, line, 3));
        }
        if (p.thirstMode() != 0)
            out.add(new Row(null, tr("thirst_" + p.thirstStage()).withStyle(p.thirstStage() >= 2 ? ChatFormatting.RED : ChatFormatting.AQUA), 3));
        if (p.poorAppetite()) out.add(new Row(null, tr("poor_appetite").withStyle(ChatFormatting.GOLD), 3));
        if (p.hunger() && p.weightOn()) {
            float b = p.balance();
            String stage = Metabolism.stageWord(b);
            ChatFormatting c = b <= -0.6f ? ChatFormatting.RED : b != 0 ? ChatFormatting.GOLD : ChatFormatting.GREEN;
            out.add(new Row(null, tr("stage", tr("stage_" + stage).withStyle(c),
                    tr("trend_" + (p.trend() > 0 ? "up" : p.trend() < 0 ? "down" : "flat"))).withStyle(ChatFormatting.GRAY), 3, b));
        }
        lastGap(out, 8);
        if (p.nutrientsOn() && p.nutrients().length >= NutritionState.COUNT) {
            Settings s = Settings.get();
            float[] n = p.nutrients();
            boolean bal = true;
            double[] perDay = {s.proteinPerRpDay, s.fatPerRpDay, s.carbsPerRpDay, s.vitaminsPerRpDay};
            double[] perGram = {s.proteinPerGram, s.fatPerGram, s.carbsPerGram, s.vitaminsPerUnit};
            int lvl = FoodTooltips.level();
            for (int i = 0; i < NutritionState.COUNT; i++) {
                int z = s.nutrientZone(n[i]);
                if (z != 2) bal = false;
                String id = NutritionState.NUTRIENTS[i];
                // Шкала с зонами нехватки (docs/11 §1); число — с 6-го уровня «Кулинарии» примерно, с 9-го и Диетологу точно.
                MutableComponent label = tr("label_" + id).withStyle(ChatFormatting.GRAY);
                if (lvl >= 9) label.append(Component.literal("  " + Math.round(n[i])).withStyle(ChatFormatting.LIGHT_PURPLE));
                else if (lvl >= 6) label.append(Component.literal("  ≈" + Math.round(n[i] / 5) * 5).withStyle(ChatFormatting.GOLD));
                out.add(new Row(ICONS[i], label, 0, Float.NaN, n[i]));
                out.add(new Row(null, tr("n_" + id + "_" + NutritionState.ZONES[z]).withStyle(ZONE_COLOR[z]), dietitian ? 1 : 5));
                if (dietitian) {
                    long need = Math.round(perDay[i] * FoodTooltips.dayShare(p.daySpent(), s) / perGram[i]);
                    out.add(new Row(null, tr("dietitian_norm_" + (i == NutritionState.VITAMINS ? "units" : "grams"), Math.round(n[i]),
                            Math.round(s.balancedMin), Math.round(s.balancedMax), need).withStyle(ChatFormatting.LIGHT_PURPLE), 5));
                }
            }
            if (bal) out.add(new Row(null, tr("balanced").withStyle(ChatFormatting.GREEN), 5));
            lastGap(out, 8);
        }
        if (p.fedUpMask() != 0) {
            MutableComponent list = Component.empty();
            boolean first = true;
            for (int i = 0; i < NutritionState.CATEGORIES.length; i++) {
                if ((p.fedUpMask() & (1 << i)) == 0) continue;
                if (!first) list.append(", ");
                list.append(Component.translatable("rpculinary.food_category." + NutritionState.CATEGORIES[i]));
                first = false;
            }
            out.add(new Row(null, tr("fed_up", list).withStyle(ChatFormatting.GOLD), 3));
        }
        out.add(new Row(null, build(p).copy().withStyle(ChatFormatting.GRAY), 3));
        muscleRows(out, p, dietitian);
        if (dietitian && p.hunger())
            out.add(new Row(null, tr("dietitian_day", Math.round(p.daySpent() / 10) * 10, Math.round(p.dayEaten() / 10) * 10)
                    .withStyle(ChatFormatting.LIGHT_PURPLE), 3));
        lastGap(out, 0);
        return out;
    }

    /** «Сила снижена на 3,6 из-за потери мышц» (всем, §7.2); мышечный потенциал в процентах — Диетологу. */
    private static void muscleRows(List<Row> out, SyncPacket p, boolean dietitian) {
        if (!p.weightOn()) return;
        var me = Minecraft.getInstance().player;
        float loss = 1 - p.muscleFactor();
        if (me != null && loss > 0) {
            for (ResourceLocation id : new ResourceLocation[]{RpIds.STRENGTH, RpIds.FITNESS}) {
                var base = RpCoreAPI.skillBase(me, id);
                if (base.isEmpty()) continue;
                double drop = base.getAsInt() * loss;
                if (drop < 0.05) continue;
                out.add(new Row(null, tr("muscle_loss_" + id.getPath(), decimal(drop))
                        .withStyle(ChatFormatting.GOLD), 3));
            }
        }
        if (dietitian) out.add(new Row(null, tr("dietitian_muscle", Math.round(p.muscle() * 100)).withStyle(ChatFormatting.LIGHT_PURPLE), 3));
    }

    /** Одна цифра после запятой; разделитель — по языку игры (3,6 по-русски, 3.6 по-английски). */
    private static String decimal(double v) {
        String out = String.format(Locale.ROOT, "%.1f", v);
        return Minecraft.getInstance().options.languageCode.startsWith("ru") ? out.replace('.', ',') : out;
    }

    /** Телосложение словами: класс жира (состояние тела с сервера) × класс мышц (§8.1); вес — примерно. */
    private static Component build(SyncPacket p) {
        BodyNorms.BodyState[] states = BodyNorms.BodyState.values();
        BodyNorms.BodyState st = p.bodyState() >= 0 && p.bodyState() < states.length ? states[p.bodyState()] : BodyNorms.BodyState.NORMAL;
        String word;
        if (st == BodyNorms.BodyState.EXHAUSTED) {
            word = "exhausted";
        } else {
            var me = Minecraft.getInstance().player;
            BodyProfile prof = me != null ? RpCoreAPI.profile(me) : BodyProfile.DEFAULT;
            double ref = CulinaryService.refLmi(prof.sex(), Settings.get());
            double h = prof.heightCm() / 100.0;
            double lmi = p.leanKg() / (h * h) / ref;
            int muscle = lmi >= 1.2 ? 3 : lmi >= 1.1 ? 2 : lmi < 0.9 ? 0 : 1;
            word = st.name().toLowerCase(Locale.ROOT) + "_" + MUSCLE[muscle];
        }
        return tr("build", tr("body_" + word), Math.round(p.weightKg()));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        int w = Math.min(MAX_W, width - 2 * PAD);
        int textW = w - PAD - ICON - PAD;
        List<Row> rows = rows(ClientNutrition.self);
        // Сначала высота: строки переносятся по ширине (у строки с полоской — уже на ширину полоски).
        int contentH = 0;
        List<List<FormattedCharSequence>> split = new ArrayList<>();
        for (Row r : rows) {
            var lines = font.split(r.text(), textW - r.sideW());
            split.add(lines);
            contentH += Math.max(r.icon() != null ? 16 : 0, lines.size() * 10) + r.gapAfter();
        }
        int h = Math.min(height - 2 * PAD, 26 + contentH + PAD);
        int l = (width - w) / 2;
        int t = Math.max(PAD, (height - h) / 2);
        g.fill(l, t, l + w, t + h, 0xF0201C18);
        g.renderOutline(l, t, w, h, 0xFF7A6A50);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.GOLD), width / 2, t + 8, 0xFFFFFF);
        int y = t + 24;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            var lines = split.get(i);
            int rowH = Math.max(r.icon() != null ? 16 : 0, lines.size() * 10);
            if (y + rowH > t + h) break;
            if (r.icon() != null)
                g.blit(new ResourceLocation(RpCulinary.MODID, "textures/gui/nutrition/" + r.icon() + ".png"), l + PAD, y, 0, 0, 16, 16, 16, 16);
            int ty = y + (r.icon() != null && lines.size() == 1 ? 4 : 0);
            for (var line : lines) {
                g.drawString(font, line, l + PAD + ICON, ty, 0xFFFFFF, false);
                ty += 10;
            }
            if (!Float.isNaN(r.bar())) stageBar(g, l + w - PAD - BAR_W, y + 1, r.bar());
            if (!Float.isNaN(r.nut())) nutrientBar(g, l + w - PAD - NUT_W, y + 5, r.nut());
            y += rowH + r.gapAfter();
        }
        super.render(g, mx, my, pt);
    }

    /** Полоска стадии баланса: середина — баланс, влево — недобор, вправо — избыток. Без чисел. */
    private static void stageBar(GuiGraphics g, int x, int y, float v) {
        g.fill(x, y, x + BAR_W, y + 6, 0xA0000000);
        int mid = x + BAR_W / 2;
        int len = Math.round(Math.max(-1, Math.min(1, v)) * (BAR_W / 2 - 1));
        int color = v <= -0.6f ? 0xFFB03020 : v < 0 ? 0xFFC07028 : v > 0 ? 0xFFC0A030 : 0xFF50A050;
        if (len < 0) g.fill(mid + len, y + 1, mid, y + 5, color);
        else if (len > 0) g.fill(mid, y + 1, mid + len, y + 5, color);
        g.fill(mid, y, mid + 1, y + 6, 0xFFE0E0E0);
        g.renderOutline(x, y, BAR_W, 6, 0xC0303030);
    }

    /**
     * Шкала нутриента 0…предел: красная зона — нехватка, жёлтая — скоро нехватка, черты на их границах. Заполнение —
     * цветом зоны. Без чисел (числа — в подписи, по уровню).
     */
    private static void nutrientBar(GuiGraphics g, int x, int y, float v) {
        Settings s = Settings.get();
        double max = Math.max(1, s.nutrientMax);
        int low = x + (int) Math.round(NUT_W * Math.min(1, s.nutrientLow / max));
        int edge = x + (int) Math.round(NUT_W * Math.min(1, s.balancedMin / max));
        g.fill(x, y, x + NUT_W, y + 6, 0xA0000000);
        g.fill(x, y, low, y + 6, 0x60B03020);
        g.fill(low, y, edge, y + 6, 0x50C0A030);
        int len = (int) Math.round((NUT_W - 2) * Math.max(0, Math.min(1, v / max)));
        int z = s.nutrientZone(v);
        int color = z == 0 || z == 4 ? 0xFFC03828 : z == 1 || z == 3 ? 0xFFD0A030 : 0xFF58A858;
        if (len > 0) g.fill(x + 1, y + 1, x + 1 + len, y + 5, color);
        g.fill(low, y - 1, low + 1, y + 7, 0xFFE07060);
        g.fill(edge, y - 1, edge + 1, y + 7, 0xFFE0C060);
        g.renderOutline(x, y, NUT_W, 6, 0xC0303030);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
