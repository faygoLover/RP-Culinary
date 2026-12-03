package faygolover.rpculinary.server;

import static faygolover.rpculinary.server.CulinaryEating.*;
import static faygolover.rpculinary.server.CulinaryPlayerEvents.*;
import faygolover.rpcore.api.BodyNorms;
import faygolover.rpcore.api.BodyProfile;
import faygolover.rpcore.api.BodyProvider;
import faygolover.rpcore.api.RpCoreAPI;
import faygolover.rpcore.api.RpIds;
import faygolover.rpcore.api.StaminaProvider;
import faygolover.rpculinary.capability.NutritionData;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.core.Nutrients;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.integration.Lso;
import faygolover.rpculinary.network.Net;
import faygolover.rpculinary.network.SyncPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.event.TickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Random;
import java.util.UUID;

/**
 * Питание на сервере (дизайн, §3–4).
 * <ul>
 *   <li>Раз в секунду — шаг обмена веществ: сытость, вода, нутриенты, вес, обмороки, «нет сил».</li>
 *   <li>Ванильная сытость остаётся, но служит только замком «есть ли место в желудке»: 7 — есть место, 20 — полон.
 *   Насыщение всегда 0, поэтому ванильное лечение от еды и голодный урон не работают. Ванильные окорочка скрыты.</li>
 *   <li>Съеденное считаем по составу: предмет — по событию «доел», блюдо с блока (торт, тарелка Kaleidoscope) —
 *   по приросту ванильной сытости после клика по блоку.</li>
 * </ul>
 */
public final class CulinaryService {
    private CulinaryService() {}

    /** Ванильная сытость-замок: есть место в желудке / желудок полон. */
    public static final int FOOD_ROOM = 7, FOOD_FULL = 20;

    static final UUID SPEED_ID = UUID.fromString("0f1e7a46-3c2b-4f1a-9c0e-7a6d2b5e8c11");
    static final UUID ATTACK_ID = UUID.fromString("0f1e7a46-3c2b-4f1a-9c0e-7a6d2b5e8c12");
    static final UUID STAMINA_ID = UUID.fromString("0f1e7a46-3c2b-4f1a-9c0e-7a6d2b5e8c13");
    static final UUID REGEN_ID = UUID.fromString("0f1e7a46-3c2b-4f1a-9c0e-7a6d2b5e8c14");
    /** «Сыт и доволен»: чуть быстрее восстанавливается выносливость до конца RP-суток. */
    static final UUID CONTENT_ID = UUID.fromString("0f1e7a46-3c2b-4f1a-9c0e-7a6d2b5e8c15");
    /** Еда по частям: сколько укусов осталось и сколько их у целого блюда (NBT предмета). */
    public static final String BITES = "rpculinary_bites", BITES_N = "rpculinary_bites_n";
    static final ResourceKey<DamageType> LSO_DEHYDRATION = ResourceKey.create(Registries.DAMAGE_TYPE,
            new ResourceLocation("legendarysurvivaloverhaul", "dehydration"));
    static final Random RANDOM = new Random();

    // ------------------------------------------------------------------ доступ

    /** Питание игрока (сервер), с первым знакомством. */
    @Nullable
    public static NutritionState state(Player p) {
        // Питание считает сервер; у клиента — только то, что прислали (ClientNutrition).
        if (p.level().isClientSide) return null;
        NutritionData d = NutritionData.get(p);
        if (d == null) return null;
        ensureInit(p, d);
        return d.state;
    }

    /** Первое знакомство — стартовое тело; старые данные (до Веса 2.0) — переход. Нужен игрок: рост, пол, перки. */
    static void ensureInit(Player p, NutritionData d) {
        NutritionState m = d.state;
        if (m.initialized && !m.migrate) {
            if (!m.reset1203) reset1203(m, Settings.get());
            return;
        }
        Settings s = Settings.get();
        Metabolism.Body b = body(p, s);
        if (!m.initialized) {
            m.resetFood(s);
            start(p, m, b, s);
            m.initialized = true;
            m.reset1203 = true;
        } else {
            migrate(p, m, b, s);
            reset1203(m, s);
        }
    }

    /**
     * Разовый переход упрощения 03.12 (docs/11 §10): нутриенты, накопленные по старым калориям, — не ниже стартовой
     * нормы, болезни питания сняты. Вес, мышцы, сытость не трогаются.
     */
    static void reset1203(NutritionState m, Settings s) {
        for (int i = 0; i < NutritionState.COUNT; i++) m.nutrients[i] = Math.max(m.nutrients[i], s.nutrientStart);
        java.util.Arrays.fill(m.condActive, false);
        java.util.Arrays.fill(m.condProgress, 0);
        java.util.Arrays.fill(m.condRecover, 0);
        m.reset1203 = true;
    }

    /** Тело для формул: анкета RP Core (рост, пол, возраст), перк телосложения, сырые Сила и Телосложение. */
    public static Metabolism.Body body(Player p, Settings s) {
        BodyProfile prof = RpCoreAPI.profile(p);
        double ref = refLmi(prof.sex(), s);
        double build = RpCoreAPI.hasTrait(p, RpIds.EMACIATED) ? s.buildDystrophic : RpCoreAPI.hasTrait(p, RpIds.OBESE) ? s.buildObese : 1;
        double low = BodyNorms.fatNorm(prof.sex(), prof.age()).low();
        return new Metabolism.Body(prof.heightCm() / 100.0, ref, build, low, RpCoreAPI.skillBase(p, RpIds.STRENGTH).orElse(3),
                RpCoreAPI.skillBase(p, RpIds.FITNESS).orElse(3));
    }

    /** Норма сухой массы на м² роста по полу (сервер и окно K). */
    public static double refLmi(BodyProfile.Sex sex, Settings s) {
        return switch (sex) {
            case MALE -> s.refLmiMale;
            case FEMALE -> s.refLmiFemale;
            case NONE -> s.refLmiNone;
        };
    }

    /** Перк телосложения игрока: emaciated, obese, overweight или пусто. */
    static String bodyTrait(Player p) {
        return RpCoreAPI.hasTrait(p, RpIds.EMACIATED) ? "emaciated" : RpCoreAPI.hasTrait(p, RpIds.OBESE) ? "obese"
                : RpCoreAPI.hasTrait(p, RpIds.OVERWEIGHT) ? "overweight" : "";
    }

    /** Стартовый жир и уставка по перку телосложения, полу и возрасту (§9): {жир, уставка}. */
    static double[] startFat(Player p, String trait, Settings s) {
        BodyProfile prof = RpCoreAPI.profile(p);
        BodyNorms.FatNorm n = BodyNorms.fatNorm(prof.sex(), prof.age());
        boolean anorexic = anorexic(p);
        double f = switch (trait) {
            case "emaciated" -> n.low() * s.dystrophicFatShare;
            case "obese" -> n.obese() + 10;
            case "overweight" -> (n.high() + n.obese()) / 2;
            default -> anorexic ? n.low() * s.dystrophicFatShare
                    : Metabolism.startFat(prof.sex() == BodyProfile.Sex.MALE ? 1 : prof.sex() == BodyProfile.Sex.FEMALE ? 2 : 0, s);
        };
        return new double[]{f, anorexic ? f + s.anorexiaSetShift : f};
    }

    /** Стартовое тело по росту, полу и перкам. */
    static void start(Player p, NutritionState m, Metabolism.Body b, Settings s) {
        String trait = bodyTrait(p);
        double[] f = startFat(p, trait, s);
        Metabolism.startBody(m, b, f[0], f[1], s);
        m.appliedBodyTrait = bodyPerks(p);
    }

    /** Перки тела одной строкой: телосложение и анорексия («obese+anorexic»). */
    static String bodyPerks(Player p) {
        return bodyTrait(p) + (anorexic(p) ? "+anorexic" : "");
    }

    /**
     * Перки тела взяли или сняли (на старте после анкеты или позже в игре): жир, уставка и норма мышц — как на старте с
     * новыми перками (§9). Мышцы идут вместе с нормой (Дистрофик худее), личная поправка остаётся.
     */
    public static void applyBodyPerks(Player p, NutritionState m, Metabolism.Body b, Settings s) {
        String perks = bodyPerks(p);
        if (perks.equals(m.appliedBodyTrait) || !s.weightEnabled) return;
        double base = Metabolism.leanBase(b);
        if (m.baseLean > 0) m.leanKg = Math.max(1, m.leanKg + base - m.baseLean);
        m.baseLean = base;
        double[] f = startFat(p, bodyTrait(p), s);
        double share = Math.max(Metabolism.minFat(b, s), Math.min(s.maxFatPercent, f[0])) / 100.0;
        m.fatKg = m.leanKg * share / (1 - share);
        m.fatSet = f[1];
        m.appliedBodyTrait = perks;
    }

    /**
     * Переход старых данных (§9): тело по умолчанию (без перка веса, 64–72 кг, жир 14–22 %) — заново по росту и полу;
     * остальным вес и жир сохраняются, их мышцы — новая норма (Сила и Телосложение не падают). Сытость — из старого
     * «запас + желудок».
     */
    static void migrate(Player p, NutritionState m, Metabolism.Body b, Settings s) {
        double w = m.weightKg(), f = m.fatPercent();
        boolean standard = m.appliedBodyTrait.isEmpty() && w >= 64 && w <= 72 && f >= 14 && f <= 22;
        if (standard) {
            start(p, m, b, s);
        } else {
            Metabolism.setBody(m, b, w, f, s);
            m.fatSet = Math.max(f, Metabolism.minFat(b, s) + 2);
            m.appliedBodyTrait = bodyPerks(p);  // перки уже были у старого тела: не пересчитывать
        }
        m.sat = Math.max(0, Math.min(1.5, m.legacyKcal / 2000.0)) * 100;
        m.gut = 0;
        m.pool = 0;
        m.adapt = 1;
        m.daySpent = m.dayEaten = m.dayLoad = m.trend = 0;
        m.satZeroHours = m.exhaustHours = 0;
        m.migrate = false;
        m.legacyKcal = 0;
    }

    public static boolean anorexic(Player p) {
        return RpCoreAPI.hasTrait(p, RpIds.ANOREXIC);
    }

    /** Обмен веществ, сдвиг мёртвой зоны и набор жира от перков (§2.1, §15.2). */
    static void perks(Player p, Metabolism.Input in, Settings s) {
        double k = anorexic(p) ? s.perkAnorexiaMetab : 1, shift = 0, gain = 1;
        if (RpCoreAPI.hasTrait(p, RpIds.FAST_METABOLISM)) {
            k *= s.perkFastMetab;
            shift += s.perkFastDeadHigh;
        }
        if (RpCoreAPI.hasTrait(p, RpIds.SLOW_METABOLISM)) {
            k *= s.perkGainMetab;
            shift += s.perkGainDeadHigh;
            gain *= s.perkGainSpeed;
        }
        in.metabolism = k;
        in.deadHighShift = shift;
        in.gainMult = gain;
    }

    /** Сдвиг верха мёртвой зоны от перков обмена. */
    static double deadHighShift(Player p, Settings s) {
        Metabolism.Input in = new Metabolism.Input();
        perks(p, in, s);
        return in.deadHighShift;
    }

    /** Во сколько раз сытнее порция для этого едока: Обжора, Малоежка, анорексия, плохой аппетит (§3.1). */
    public static double satMult(Player p, NutritionState m, Settings s) {
        return satMult(RpCoreAPI.hasTrait(p, RpIds.BIG_EATER), RpCoreAPI.hasTrait(p, RpIds.LIGHT_EATER), anorexic(p),
                Nutrients.poorAppetite(m, s), s);
    }

    /** То же по флагам (и для подсказок на клиенте). */
    public static double satMult(boolean glutton, boolean smallEater, boolean anorexic, boolean poorAppetite, Settings s) {
        double k = 1;
        if (glutton) k *= s.satGlutton;
        if (smallEater) k *= s.satSmallEater;
        if (anorexic) k *= s.satAnorexia;
        if (poorAppetite) k *= s.satPoorAppetite;
        return k;
    }

    /** Еда естся дольше при переедании (§3.3): сытость 100–140 % — вдвое, выше — втрое. */
    public static double eatSlow(double satPercent, Settings s) {
        return satPercent >= 140 ? s.eatSlowOver140 : satPercent >= 100 ? s.eatSlowOver100 : 1;
    }

    /** Трата воды (Мало пьёт, Много пьёт). */
    static double waterUse(Player p, Settings s) {
        double k = 1;
        if (RpCoreAPI.hasTrait(p, RpIds.LOW_THIRST)) k *= s.lowThirstWater;
        if (RpCoreAPI.hasTrait(p, RpIds.HIGH_THIRST)) k *= s.highThirstWater;
        return k;
    }

    /** Снять с воды LSO накопленный по времени долг — целыми делениями. */
    static void payLsoWater(ServerPlayer sp, NutritionState m) {
        double point = Lso.percentPerPoint();
        if (m.lsoWaterDebt < point) return;
        double whole = Math.floor(m.lsoWaterDebt / point) * point;
        m.lsoWaterDebt -= whole;
        Lso.addWater(sp, -whole);
    }

    /** 0 — жажды нет, 1 — своя, 2 — LSO. */
    public static int thirstMode(ServerPlayer sp, Settings s) {
        if (Lso.hydration(sp) >= 0) return 2;
        return s.thirstEnabled ? 1 : 0;
    }

    /** Вода 0–1 (без жажды — 1). */
    public static double hydration(ServerPlayer sp, NutritionState m, Settings s) {
        double lso = Lso.hydration(sp);
        if (lso >= 0) return lso;
        return s.thirstEnabled ? m.water / 100.0 : 1;
    }

    static boolean active(ServerPlayer sp) {
        return !sp.isCreative() && !sp.isSpectator() && sp.isAlive();
    }

    // ------------------------------------------------------------------ тик

    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer sp)) return;
        if (plateEater == sp) plateEater = null;
        NutritionData d = NutritionData.get(sp);
        if (d == null) return;
        ensureInit(sp, d);
        Settings s = Settings.get();
        long tick = sp.server.getTickCount();
        // С LSO воду тратим мы, по времени RP: его усталость жажды снимаем каждый тик, чтобы он сам не тратил.
        if (s.lsoThirstByTime && s.thirstEnabled) Lso.clearExhaustion(sp);
        FoodData fd = sp.getFoodData();
        if (s.hungerEnabled) {
            int cur = fd.getFoodLevel();
            // Прирост ванильной сытости сразу после клика по блоку — съел с блока (торт, тарелка). Без клика прирост
            // не считаем: на «Мирной» ваниль сама подкармливает игрока — это не еда.
            if (d.mirroredFood >= 0 && cur > d.mirroredFood && d.ateItemTick != tick && d.clickedTick >= tick - 1 && active(sp)) {
                if (!d.clickedFood.isEmpty()) ate(sp, d.clickedFood);
                else eatFromBlock(sp, d, d.clickedBlock, cur - d.mirroredFood);
            }
            // Сытость выше 100 % не мешает есть — через силу (медленнее, тошнота). Не лезет только на пороге рвоты.
            int lock = d.state.sat >= s.vomitS ? FOOD_FULL : FOOD_ROOM;
            fd.setFoodLevel(lock);
            fd.setSaturation(0);
            fd.setExhaustion(0);
            d.mirroredFood = lock;
        } else if (d.mirroredFood >= 0) {
            // Голод выключили на ходу — вернуть ванильную сытость полной.
            fd.setFoodLevel(20);
            d.mirroredFood = -1;
        }
        if (sp.isSprinting()) d.sprintTicks++;
        if (++d.stepTicks >= 20) {
            d.stepTicks = 0;
            step(sp, d, s);
        }
    }

    /** Шаг раз в секунду. */
    static void step(ServerPlayer sp, NutritionData d, Settings s) {
        NutritionState m = d.state;
        if (!active(sp)) {
            d.exertionStamina = 0;
            d.sprintTicks = 0;
            sync(sp, d, false);
            return;
        }
        int thirst = thirstMode(sp, s);
        s.liveDayHours = liveDayHours();
        Metabolism.Input in = new Metabolism.Input();
        in.dt = 1;
        in.lsoWater = thirst == 2 && s.lsoThirstByTime;
        // Калории за отдых: сколько выносливости восстановилось (RP Stamina); без неё — по бегу.
        if (d.exertionStamina > 0) in.exertionKcal = d.exertionStamina / 100.0 * s.kcalPer100Stamina;
        else if (RpCoreAPI.stamina() == null) in.exertionKcal = d.sprintTicks / 20.0 / 60.0 * s.sprintKcalPerMinute;
        in.extraKcal = d.extraKcal;
        d.exertionStamina = 0;
        d.extraKcal = 0;
        d.sprintTicks = 0;
        in.water = waterUse(sp, s);
        // Сон в кровати, сидя или лёжа (/sleep) — обмен и голод медленнее.
        in.sleeping = RpCoreAPI.asleep(sp);
        in.cold = Lso.cold(sp);
        in.body = body(sp, s);
        applyBodyPerks(sp, m, in.body, s);
        perks(sp, in, s);
        in.ownWater = thirst == 1;
        in.externalHydration = thirst == 2 ? Lso.hydration(sp) : -1;
        in.random = RANDOM;
        // Время RP стоит (/rptime stop) — голод, вода и вес не меняются.
        if (RpCoreAPI.timeRunning()) {
            int faint = Metabolism.tick(m, in, s);
            if (faint > 0) faint(sp, faint);
            payLsoWater(sp, m);
        }
        double hydration = hydration(sp, m, s);
        BodyEffects.Mods mods = BodyEffects.step(sp, d, s, hydration);
        applyEffects(sp, m, s, Math.min(1, hydration), mods, in.body, in.deadHighShift);
        if (!RpCoreAPI.bodyHandles(RpIds.BODY_HEALTH)) withoutBody(sp, m, s, hydration);
        stageMessages(sp, d, m, s, hydration);
        sync(sp, d, false);
    }

    /** Обморок: через мод тела (RP Medicine), иначе — темнота и слабость. */
    static void faint(ServerPlayer sp, int seconds) {
        BodyProvider body = RpCoreAPI.body();
        if (body != null && body.faint(sp, seconds)) return;
        int t = seconds * 20;
        sp.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, t + 20, 0, false, false));
        sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, t, 4, false, false));
        sp.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, t, 2, false, false));
        sp.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, t, 1, false, false));
        sp.displayClientMessage(Component.translatable("rpculinary.msg.faint").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
    }

    /**
     * «Нет сил» от голода и жажды, стадии баланса (§6) и телосложение (§8.2); без мода тела — ещё и нехватка нутриентов
     * (с Medicine их действие ведёт она).
     */
    static void applyEffects(ServerPlayer sp, NutritionState m, Settings s, double hydration, BodyEffects.Mods mods,
                             Metabolism.Body b, double shift) {
        double speed = mods.speed(), attack = 0, stamina = mods.staminaCap(), regen = mods.regen();
        boolean weak = Metabolism.hungerStage(m, s) >= 2 || Metabolism.thirstStage(hydration, s) >= 2;
        if (weak) {
            speed += s.weakSpeedPenalty;
            attack += s.weakAttackPenalty;
            stamina *= s.weakStaminaCap;
        }
        if (s.hungerEnabled && s.weightEnabled) {
            double def = Metabolism.deficit(m, b, s), sur = Metabolism.surplus(m, b, s, shift);
            speed += s.stageSpeedDeficit * def;
            stamina *= 1 - s.stageStaminaDeficit * def;
            regen *= (1 - s.stageRegenDeficit * def) * (1 - s.stageRegenSurplus * sur);
            BodyProfile prof = RpCoreAPI.profile(sp);
            BodyNorms.FatNorm n = BodyNorms.fatNorm(prof.sex(), prof.age());
            double f = m.fatPercent(), minFat = Metabolism.minFat(b, s);
            double fatHigh = Math.max(0, Math.min(1, (f - n.high()) / Math.max(1, n.obese() + 8 - n.high())));
            double fatLow = Math.max(0, Math.min(1, (n.low() - f) / Math.max(1, n.low() - minFat)));
            double muscle = Math.max(-1, Math.min(1, (m.leanKg / b.h2() / b.refLmi() - 1) / 0.3));
            speed += s.bodySpeedFatHigh * fatHigh + s.bodySpeedFatLow * fatLow + s.bodySpeedMuscleLow * Math.max(0, -muscle);
            stamina *= 1 + s.bodyStaminaMuscle * muscle;
            regen *= (1 - s.bodyRegenFatHigh * fatHigh) * (1 - s.bodyRegenFatLow * fatLow);
        }
        if (!RpCoreAPI.bodyHandles(RpIds.BODY_NUTRITION)) {
            if (Nutrients.low(m, NutritionState.CARBS, s)) {
                stamina *= s.carbsLowStaminaCap;
                speed += s.carbsLowSpeedPenalty;
            }
            if (Nutrients.low(m, NutritionState.PROTEIN, s)) attack += s.proteinLowAttackPenalty;
            if (Nutrients.high(m, NutritionState.FAT, s)) {
                stamina *= s.fatHighStaminaCap;
                speed += s.fatHighSpeedPenalty;
            }
        }
        modifier(sp, Attributes.MOVEMENT_SPEED, SPEED_ID, "rpculinary.weak_speed", -Math.min(0.5, speed));
        modifier(sp, Attributes.ATTACK_DAMAGE, ATTACK_ID, "rpculinary.weak_attack", -Math.min(0.8, attack));
        // Максимум выносливости — через розетку выносливости RP Core (без мода выносливости — пропускаем).
        Attribute max = RpCoreAPI.staminaAttribute(StaminaProvider.Stat.MAX);
        if (max != null) modifier(sp, max, STAMINA_ID, "rpculinary.weak_stamina", stamina - 1);
        // Тяжесть в животе, сонливость после сладкого — медленнее отдыхает.
        Attribute regenAttr = RpCoreAPI.staminaAttribute(StaminaProvider.Stat.REGEN);
        if (regenAttr != null) {
            modifier(sp, regenAttr, REGEN_ID, "rpculinary.regen", regen - 1);
            boolean content = m.contentGiven && m.varietyDay == rpDay(sp);
            modifier(sp, regenAttr, CONTENT_ID, "rpculinary.content", content ? s.contentStaminaRegen : 0);
        }
    }

    /** RP-сутки: время мира / 24000 (RP Time растягивает сутки — и они растягиваются). */
    static long rpDay(ServerPlayer sp) {
        return Math.floorDiv(sp.level().getDayTime(), 24000L);
    }

    static void modifier(ServerPlayer sp, Attribute attr, UUID id, String name, double amount) {
        AttributeInstance inst = sp.getAttribute(attr);
        if (inst == null) return;
        // Шаг 1 %: плавно меняющиеся множители иначе шлют UpdateAttributes каждый тик (замер трафика 26.10).
        amount = Math.round(amount * 100) / 100.0;
        AttributeModifier old = inst.getModifier(id);
        if (Math.abs(amount) < 1e-6) {
            if (old != null) inst.removeModifier(id);
            return;
        }
        if (old != null && Math.abs(old.getAmount() - amount) < 1e-6) return;
        if (old != null) inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** Без мода тела: сытый и напоенный понемногу лечится, истощённый теряет здоровье до порога (не до смерти). */
    static void withoutBody(ServerPlayer sp, NutritionState m, Settings s, double hydration) {
        if (s.hungerEnabled && s.regenSecondsPerHp > 0 && sp.isHurt() && Metabolism.satiety(m, s) >= s.regenMinSatiety
                && hydration >= s.regenMinWater && sp.level().getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION)) {
            if (++m.regenTimer >= s.regenSecondsPerHp) {
                m.regenTimer = 0;
                sp.heal(1);
            }
        } else {
            m.regenTimer = 0;
        }
        boolean exhausted = (s.hungerEnabled && (m.exhaustHours >= s.faintAfterRpHours || m.satZeroHours >= s.faintAfterRpHours))
                || m.dehydratedSeconds >= s.dehydrationFaintAfterMinutes * 60;
        if (exhausted && sp.getHealth() > s.healthFloor) {
            if (++m.exhaustionTimer >= s.exhaustionDamageSeconds) {
                m.exhaustionTimer = 0;
                sp.hurt(sp.damageSources().starve(), (float) Math.min(1, sp.getHealth() - s.healthFloor));
            }
        } else {
            m.exhaustionTimer = 0;
        }
    }

    /** Сообщения, когда становится хуже: голоден, очень голоден, голодает; хочется пить и т. д. */
    static void stageMessages(ServerPlayer sp, NutritionData d, NutritionState m, Settings s, double hydration) {
        int hs = Metabolism.hungerStage(m, s);
        int ts = thirstMode(sp, s) == 0 ? 0 : Metabolism.thirstStage(hydration, s);
        if (d.lastHungerStage >= 0 && hs > d.lastHungerStage)
            sp.displayClientMessage(Component.translatable("rpculinary.msg.hunger_" + hs).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
        else if (d.lastThirstStage >= 0 && ts > d.lastThirstStage)
            sp.displayClientMessage(Component.translatable("rpculinary.msg.thirst_" + ts).withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC), true);
        d.lastHungerStage = hs;
        d.lastThirstStage = ts;
    }

    // ------------------------------------------------------------------ клиенту

    /** Послать состояние, если заметно изменилось (или {@code force}). */
    public static void sync(ServerPlayer sp, NutritionData d, boolean force) {
        Settings s = Settings.get();
        NutritionState m = d.state;
        double hyd = hydration(sp, m, s);
        int thirst = thirstMode(sp, s);
        float[] nu = new float[NutritionState.COUNT];
        for (int i = 0; i < nu.length; i++) nu[i] = (float) m.nutrients[i];
        Metabolism.Body b = body(sp, s);
        double shift = deadHighShift(sp, s);
        boolean body = s.hungerEnabled && s.weightEnabled;
        double balance = body ? Metabolism.energyBalance(m, b, s, shift) : 0;
        double rho = body ? Metabolism.rho(m, b, s) : 1;
        SyncPacket p = new SyncPacket(s.hungerEnabled, thirst, (float) Metabolism.satiety(m, s), (float) hyd, Metabolism.hungerStage(m, s),
                thirst == 0 ? 0 : Metabolism.thirstStage(hyd, s), Nutrients.poorAppetite(m, s), nu, Nutrients.fedUpMask(m, s),
                (float) m.weightKg(), (float) m.fatPercent(), (float) m.leanKg, RpCoreAPI.bodyState(sp).ordinal(),
                (float) balance, trendWord(m), (float) rho, (float) Metabolism.muscleFactor(rho, s), (float) m.daySpent, (float) m.dayEaten,
                (float) satMult(sp, m, s), s.nutrientsEnabled, body);
        long h = 17;
        h = h * 31 + Math.round(p.satiety() * 400);
        h = h * 31 + Math.round(p.hydration() * 400);
        h = h * 31 + p.hungerStage() * 7L + p.thirstStage() + thirst * 101L + (p.hunger() ? 1 : 0);
        h = h * 31 + (p.poorAppetite() ? 1 : 0) + (p.nutrientsOn() ? 4 : 0) + (p.weightOn() ? 8 : 0);
        h = h * 31 + p.bodyState() * 13L + p.trend() + Math.round(p.balance() * 20) * 7L;
        h = h * 31 + Math.round(p.muscle() * 100) + Math.round(p.satMult() * 100) * 1000L;
        h = h * 31 + Math.round(p.daySpent() / 50) + Math.round(p.dayEaten() / 50) * 1000L;
        for (float v : nu) h = h * 31 + Math.round(v);
        h = h * 31 + p.fedUpMask();
        h = h * 31 + Math.round(p.weightKg() * 10);
        h = h * 31 + Math.round(p.fatPercent() * 10);
        if (!force && h == d.lastSyncHash) return;
        d.lastSyncHash = h;
        Net.send(sp, p);
    }

    /** Сутки тела в реальных часах: время тела RP Core (длина суток и {@code /time speed} RP Time; слои 06.11). */
    static double liveDayHours() {
        double r = RpCoreAPI.rpPerReal();
        return r > 0 ? 24.0 / r : RpCoreAPI.dayLengthSeconds() / 3600.0;
    }

    /** Слово тренда веса для окна K: −1 худеет, 0 держится, 1 набирает (по сглаженной скорости, §11). */
    static int trendWord(NutritionState m) {
        return m.trend > 0.05 ? 1 : m.trend < -0.05 ? -1 : 0;
    }
}
