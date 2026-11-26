package faygolover.rpculinary.server;

import static faygolover.rpculinary.server.CulinaryService.*;
import faygolover.rpcore.api.event.StaminaRestoredEvent;
import faygolover.rpcore.api.RpCoreAPI;
import faygolover.rpcore.api.RpIds;
import faygolover.rpcore.api.event.PatientExaminedEvent;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.Nutrients;
import faygolover.rpculinary.network.PatientCardPacket;
import faygolover.rpculinary.capability.NutritionData;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.network.FoodTablePacket;
import faygolover.rpculinary.network.Net;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import faygolover.rpcore.api.Consumables;
import faygolover.rpcore.api.data.PlayerStore;
import faygolover.rpcore.api.event.RpCharacterWipeEvent;
import faygolover.rpcore.api.event.BodyProfileChangedEvent;
import java.util.HashMap;
import java.util.Map;

/**
 * События жизни игрока для питания: восстановление выносливости, удар, вайп персонажа, что переносится при
 * возрождении, что отправить клиенту на входе и после возрождения, таблица еды и напитков для подсказок.
 * Выделено из {@link CulinaryService}.
 */
public final class CulinaryPlayerEvents {
    private CulinaryPlayerEvents() {}

    // ------------------------------------------------------------------ прочие события

    /** Калории платятся за отдых после нагрузки: сколько выносливости восстановилось (RP Stamina 1.4+). */
    public static void onStaminaRestored(StaminaRestoredEvent e) {
        NutritionData d = NutritionData.get(e.getEntity());
        if (d != null) d.exertionStamina += e.amount();
    }

    /** Голод и жажда больше не убивают: ванильный голодный урон и обезвоживание LSO отменяются (обмороки — наши). */
    public static void onAttack(LivingAttackEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        Settings s = Settings.get();
        if (e.getSource().is(LSO_DEHYDRATION)) e.setCanceled(true);
        else if (s.hungerEnabled && e.getSource().is(DamageTypes.STARVE) && sp.getHealth() - e.getAmount() < s.healthFloor - 1e-3)
            e.setCanceled(true);
    }

    /** Вайп персонажа: питание и вес как у нового. Слушаем после мода тела: вес берём уже обнулённый. */
    public static void onWipe(RpCharacterWipeEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        NutritionData d = NutritionData.get(sp);
        if (d == null) return;
        d.state.copyFrom(new NutritionState());
        d.bodyClock = 0;
        d.parasitesAt = d.liverPoisonAt = 0;
        d.insectMeals = d.sweetPortions = 0;
        d.drowsyUntil = d.sugarUntil = -1;
        d.sentConditions.clear();
        ensureInit(sp, d);
        sync(sp, d, true);
    }

    /**
     * Игрок впервые заполнил анкету (окно создания персонажа). Питание заводится на первом тике, ещё по анкете по
     * умолчанию (175 см, пол не указан), поэтому стартовое тело ставится заново по росту, полу и возрасту (§9), и
     * персонаж снова свежий: перки выбирают после анкеты ({@code CulinaryService.fresh}). Только стандартному телу (без
     * личной нормы мышц): выставленное ГМом, медкартой или переходом остаётся. Поправка анкеты позже — мышцы те же,
     * сдвигается личная норма ({@code Metabolism.followBody}).
     */
    public static void onProfileChanged(BodyProfileChangedEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || e.before().filled() || !e.after().filled()) return;
        NutritionData d = NutritionData.get(sp);
        if (d == null) return;
        ensureInit(sp, d);
        if (Math.abs(d.state.leanOffset) > 1e-6) return;
        Settings s = Settings.get();
        start(sp, d.state, body(sp, s), s);
        d.state.freshSeconds = FRESH_SECONDS;
        sync(sp, d, true);
    }

    /**
     * Что переносится при возрождении (зовёт RP Core через {@code NutritionData.STORE}): состояние питания и отметки
     * тела — тело то же. После смерти (§9): желудок пуст, сытость не ниже 50 %, пул не ниже нижней границы мёртвой зоны
     * (смерть не худит), вода не ниже 50, счётчики голода сброшены.
     */
    public static void copyOnClone(NutritionData from, NutritionData to, boolean wasDeath) {
        to.state.copyFrom(from.state);
        to.bodyClock = from.bodyClock;
        to.parasitesAt = from.parasitesAt;
        to.liverPoisonAt = from.liverPoisonAt;
        to.insectMeals = from.insectMeals;
        to.sweetPortions = from.sweetPortions;
        if (wasDeath) {
            Settings s = Settings.get();
            NutritionState m = to.state;
            m.gut = 0;
            m.sat = Math.max(m.sat, 50);
            m.pool = Math.max(m.pool, Math.min(0, s.deadLow0));
            m.water = Math.max(m.water, 50);
            m.satZeroHours = m.exhaustHours = 0;
            m.dehydratedSeconds = 0;
            m.faintCountdown = -1;
        }
    }

    /**
     * Отправить клиенту заново (зовёт RP Core): на входе — таблица еды и полный снимок, после возрождения — снимок.
     * При смене измерения не отправляется, как и раньше.
     */
    public static void resync(ServerPlayer sp, PlayerStore.Sync why) {
        if (why == PlayerStore.Sync.DIMENSION) return;
        if (why == PlayerStore.Sync.LOGIN) {
            state(sp);
            sendFoodTable(sp);
        }
        NutritionData d = NutritionData.get(sp);
        if (d != null) sync(sp, d, true);
    }

    /**
     * Медик осмотрел игрока (RP Medicine шлёт событие RP Core): Диетологу — карта пациента для подсказок у еды «для него»
     * (§3.5). Без пула, границ и скорости.
     */
    public static void onPatientExamined(PatientExaminedEvent e) {
        ServerPlayer medic = e.examiner();
        if (!(e.patient() instanceof ServerPlayer target) || target == medic || !RpCoreAPI.hasTrait(medic, RpIds.DIETITIAN)) return;
        NutritionState m = state(target);
        if (m == null) return;
        Settings s = Settings.get();
        float[] nu = new float[NutritionState.COUNT];
        for (int i = 0; i < nu.length; i++) nu[i] = (float) m.nutrients[i];
        double balance = s.hungerEnabled && s.weightEnabled
                ? Metabolism.energyBalance(m, body(target, s), s, deadHighShift(target, s)) : 0;
        Net.send(medic, new PatientCardPacket(target.getUUID(), target.getGameProfile().getName(), (float) Metabolism.satiety(m, s), nu,
                (float) balance, (float) m.daySpent, (float) satMult(target, m, s), satReason(target, m, s)));
    }

    /** Почему порция этому едоку сытнее или слабее: ключ перевода первой причины или пусто. */
    public static String satReason(ServerPlayer p, NutritionState m, Settings s) {
        if (RpCoreAPI.hasTrait(p, RpIds.BIG_EATER)) return "rpculinary.tooltip.reason_glutton";
        if (RpCoreAPI.hasTrait(p, RpIds.LIGHT_EATER)) return "rpculinary.tooltip.reason_small_eater";
        if (anorexic(p)) return "rpculinary.tooltip.reason_anorexia";
        if (Nutrients.poorAppetite(m, s)) return "rpculinary.tooltip.reason_poor_appetite";
        return "";
    }

    public static void onDatapackSync(OnDatapackSyncEvent e) {
        if (e.getPlayer() != null) sendFoodTable(e.getPlayer());
        else for (ServerPlayer sp : e.getPlayerList().getPlayers()) sendFoodTable(sp);
    }

    static void sendFoodTable(ServerPlayer sp) {
        MinecraftServer server = sp.server;
        var foods = new HashMap<>(NutritionTable.snapshot(server));
        foods.putAll(NutritionTable.meatSnapshot());  // мясные части блюд — для подсказки по составу (ключи rpculinary_meat:<ns>/<path>)
        Net.send(sp, new FoodTablePacket(foods, NutritionTable.categories(server), drinkTable()));
    }

    /** Глотки и вода (всего, %) по общей базе RP Core — для подсказок и шкалы на клиенте. */
    static Map<ResourceLocation, int[]> drinkTable() {
        Map<ResourceLocation, int[]> out = new HashMap<>();
        Consumables.snapshot().forEach((id, e) -> {
            if (e.hasWater() || e.sips() > 1) out.put(id, new int[]{e.sips(), (int) Math.round(e.hasWater() ? e.water() : 0)});
        });
        var w = Consumables.waterPotion();
        if (w != null) out.put(FoodTablePacket.WATER_POTION, new int[]{w.sips(), (int) Math.round(w.water())});
        return out;
    }
}
