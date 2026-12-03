package faygolover.rpculinary.gametest;

import faygolover.rpculinary.server.CulinaryEating;
import com.mojang.authlib.GameProfile;
import faygolover.rpcore.api.BodyProfile;
import faygolover.rpcore.api.RpCoreAPI;
import faygolover.rpcore.api.RpIds;
import faygolover.rpcore.api.event.FoodEatenEvent;
import faygolover.rpculinary.RpCulinary;
import faygolover.rpculinary.capability.NutritionData;
import faygolover.rpculinary.core.Food;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.server.CulinaryService;
import faygolover.rpculinary.server.NutritionTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import faygolover.rpculinary.core.Containers;
import faygolover.rpculinary.core.Cookbook;
import faygolover.rpculinary.core.Cooking;
import faygolover.rpculinary.core.Source;
import faygolover.rpculinary.core.Weights;
import faygolover.rpculinary.item.CookbookItems;
import faygolover.rpculinary.item.ResearchNotes;
import faygolover.rpculinary.server.Butchering;
import faygolover.rpculinary.server.ContainerFill;
import faygolover.rpculinary.server.CookingService;
import faygolover.rpculinary.server.Exotic;
import faygolover.rpculinary.server.ExoticEffects;
import faygolover.rpculinary.server.Sips;
import faygolover.rpculinary.server.Techniques;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.registries.ForgeRegistries;

/** Проверка в настоящем сервере: еда из руки и с блока, вода, замок ванильной сытости, API для соседей. */
@GameTestHolder(RpCulinary.MODID)
@PrefixGameTestTemplate(false)
public final class CulinaryGameTests {
    private CulinaryGameTests() {}

    static final String T = "platform";
    private static int counter;

    static ServerPlayer player(GameTestHelper h) {
        var server = h.getLevel().getServer();
        ServerPlayer p = new ServerPlayer(server, h.getLevel(), new GameProfile(UUID.randomUUID(), "rpc-test-" + (counter++)));
        Connection conn = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(conn);
        server.getPlayerList().placeNewPlayer(conn, p);
        p.setGameMode(GameType.SURVIVAL);
        Vec3 pos = h.absoluteVec(new Vec3(2.5, 1, 2.5));
        p.moveTo(pos.x, pos.y, pos.z, 0, 0);
        return p;
    }

    static void remove(GameTestHelper h, ServerPlayer p) {
        if (!p.isRemoved()) h.getLevel().getServer().getPlayerList().remove(p);
    }

    /** Тик игрока: у фальшивого игрока сервер его не вызывает (нет сетевого соединения) — зовём сами. */
    static void tick(ServerPlayer p, int n) {
        for (int i = 0; i < n; i++) MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
    }

    static NutritionState state(ServerPlayer p) {
        return CulinaryService.state(p);
    }

    static void finish(ServerPlayer p, ItemStack stack) {
        MinecraftForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(p, stack, 0, stack.copy()));
    }

    /** Мод питания зарегистрирован в Core и ведёт голод, воду, вес. */
    @GameTest(template = T)
    public static void providerRegistered(GameTestHelper h) {
        var n = RpCoreAPI.nutrition();
        h.assertTrue(n != null, "питание зарегистрировано в RP Core");
        h.assertTrue(RpCoreAPI.nutritionHandles(RpIds.FOOD_HUNGER) && RpCoreAPI.nutritionHandles(RpIds.FOOD_WEIGHT), "голод и вес — Кулинарии");
        ServerPlayer p = player(h);
        Settings s = Settings.get();
        h.assertTrue(Math.abs(n.satiety(p) - s.startSatiety / 100) < 1e-6, "новый игрок сыт на " + n.satiety(p));
        // Старт по анкете (пол не указан, 175 см): сухая масса 17 · 1,75², жир 21 % (Вес 2.0, §9).
        double lean = s.refLmiNone * 1.75 * 1.75;
        h.assertTrue(Math.abs(n.weightKg(p) - lean / (1 - s.startFatNone / 100)) < 0.05 && Math.abs(n.bodyFatPercent(p) - s.startFatNone) < 0.05,
                "старт по росту: " + n.weightKg(p) + " кг, " + n.bodyFatPercent(p) + " %");
        h.assertTrue(Math.abs(RpCoreAPI.muscleRealization(p) - 1) < 1e-9 && RpCoreAPI.energyBalance(p) == 0, "на старте мышцы целы, баланс");
        n.setBody(p, 90, 30);
        h.assertTrue(Math.abs(n.weightKg(p) - 90) < 1e-6 && Math.abs(n.bodyFatPercent(p) - 30) < 1e-6, "ГМ выставил 90 кг, 30 %");
        h.assertTrue(Math.abs(RpCoreAPI.muscleRealization(p) - 1) < 1e-9, "выставленные мышцы — новая норма");
        remove(h, p);
        h.succeed();
    }

    /** Анкета заполнена после входа: стартовое тело — заново по росту и полу; выставленное ГМом не трогается (§9). */
    @GameTest(template = T)
    public static void profileFillStartsBody(GameTestHelper h) {
        Settings s = Settings.get();
        var n = RpCoreAPI.nutrition();
        ServerPlayer p = player(h);
        state(p);
        RpCoreAPI.setProfile(p, new BodyProfile(BodyProfile.Sex.FEMALE, 25, 160, true));
        double lean = s.refLmiFemale * 1.6 * 1.6;
        h.assertTrue(Math.abs(n.weightKg(p) - lean / (1 - s.startFatFemale / 100)) < 0.05, "женщина 160 см: " + n.weightKg(p) + " кг");
        ServerPlayer q = player(h);
        n.setBody(q, 90, 30);
        RpCoreAPI.setProfile(q, new BodyProfile(BodyProfile.Sex.MALE, 25, 190, true));
        h.assertTrue(Math.abs(n.weightKg(q) - 90) < 1e-6, "выставленное ГМом тело осталось: " + n.weightKg(q));
        remove(h, p);
        remove(h, q);
        h.succeed();
    }

    /** Перк тела сняли (или взяли) в игре: жир, уставка и норма мышц — как на старте с новыми перками, личная поправка та же. */
    @GameTest(template = T)
    public static void bodyPerksRecalculate(GameTestHelper h) {
        Settings s = Settings.get();
        ServerPlayer p = player(h);
        NutritionState m = state(p);
        Metabolism.Body b = CulinaryService.body(p, s);
        double fat = m.fatPercent(), lean = m.leanKg, offset = m.leanOffset;
        m.appliedBodyTrait = "obese+anorexic";
        m.fatKg *= 3;
        m.fatSet = 40;
        m.baseLean = Metabolism.leanBase(b) * s.buildObese;
        m.leanKg = lean * s.buildObese;
        CulinaryService.applyBodyPerks(p, m, b, s);
        h.assertTrue(Math.abs(m.fatPercent() - fat) < 1e-6 && Math.abs(m.fatSet - fat) < 1e-6, "жир и уставка как на старте: " + m.fatPercent());
        h.assertTrue(Math.abs(m.leanKg - lean) < 1e-6 && m.leanOffset == offset && m.appliedBodyTrait.isEmpty(), "мышцы с нормой, поправка та же");
        remove(h, p);
        h.succeed();
    }

    /** Состав блюд — по рецептам: хлеб из пшеницы, стейк как сырое мясо. */
    @GameTest(template = T)
    public static void foodTableFromRecipes(GameTestHelper h) {
        var server = h.getLevel().getServer();
        Food wheat = NutritionTable.get(server, Items.WHEAT);
        Food bread = NutritionTable.get(server, Items.BREAD);
        Food beef = NutritionTable.get(server, Items.BEEF);
        Food steak = NutritionTable.get(server, Items.COOKED_BEEF);
        h.assertTrue(wheat != null && bread != null, "пшеница из датапака, хлеб из рецепта");
        // Хлеб — по составу рецепта, без подгонки к ванильной сытости (решение Alex 29.11): ваниль — три пшеницы.
        // Со сборкой (FD) хлеб — из теста в печи (рецепт верстака убран датапаком), доли другие
        if (!ModList.get().isLoaded("farmersdelight"))
            h.assertTrue(Math.abs(bread.carbs() / bread.kcal() - wheat.carbs() / wheat.kcal()) < 1e-6, "доли — как у пшеницы");
        h.assertTrue(ModList.get().isLoaded("farmersdelight") ? bread.kcal() >= wheat.kcal() - 1e-6 : Math.abs(bread.kcal() - 3 * wheat.kcal()) < 1e-6,
                "хлеб " + bread.kcal() + " ккал, пшеница " + wheat.kcal());
        h.assertTrue(beef != null && steak != null && Math.abs(steak.kcal() - beef.kcal()) < 1e-6, "жарка состав сохраняет");
        h.assertTrue(NutritionTable.get(server, Items.STONE) == null, "камень — не еда");
        h.assertTrue(NutritionTable.category(server, Items.BREAD) == NutritionState.category("grain"), "хлеб — зерно");
        h.succeed();
    }

    /** Съел хлеб: калории в желудок, сытость в шкалу, событие соседям; на пороге рвоты — ванильная сытость-замок 20. */
    @GameTest(template = T)
    public static void eatingFillsStomachAndLocks(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionState m = state(p);
        Food bread = NutritionTable.get(h.getLevel().getServer(), Items.BREAD);
        AtomicReference<Double> heard = new AtomicReference<>(0.0);
        Consumer<FoodEatenEvent> listener = e -> {
            if (e.getEntity() == p) heard.set(heard.get() + e.kcal());
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, FoodEatenEvent.class, listener);
        double before = m.gut, satBefore = m.sat;
        finish(p, new ItemStack(Items.BREAD));
        MinecraftForge.EVENT_BUS.unregister(listener);
        h.assertTrue(Math.abs(m.gut - before - bread.kcal()) < 1e-6, "хлеб в желудке: " + m.gut);
        h.assertTrue(m.sat > satBefore, "шкала сытости выросла: " + satBefore + " → " + m.sat);
        h.assertTrue(Math.abs(heard.get() - bread.kcal()) < 1e-6, "Medicine и другие услышали «съел»: " + heard.get());
        tick(p, 1);
        h.assertTrue(p.getFoodData().getFoodLevel() == CulinaryService.FOOD_ROOM, "есть место — замок " + CulinaryService.FOOD_ROOM);
        h.assertTrue(p.getFoodData().getSaturationLevel() == 0, "насыщения нет");
        // Сытость выше 100 % не мешает есть (через силу); не лезет только на пороге рвоты.
        m.sat = Settings.get().vomitS;
        tick(p, 1);
        h.assertTrue(p.getFoodData().getFoodLevel() == CulinaryService.FOOD_FULL, "на пороге рвоты — ванильная еда не лезет");
        h.assertFalse(p.canEat(false), "есть нельзя");
        h.assertTrue(p.canEat(true), "золотое яблоко — можно");
        remove(h, p);
        h.succeed();
    }

    /** Торт — еда с блока: кусок после клика — седьмая часть состава торта (по рецепту), ваниль не считается. */
    @GameTest(template = T)
    public static void eatingFromBlockCounts(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionState m = state(p);
        BlockPos rel = new BlockPos(2, 1, 3);
        h.setBlock(rel, Blocks.CAKE);
        BlockPos pos = h.absolutePos(rel);
        tick(p, 1);
        double before = m.gut;
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit));
        h.getLevel().getBlockState(pos).use(h.getLevel(), p, InteractionHand.MAIN_HAND, hit);
        tick(p, 1);
        double got = m.gut - before;
        Food cake = NutritionTable.get(h.getLevel().getServer(), Items.CAKE);
        h.assertTrue(cake != null && Math.abs(got - cake.kcal() / 7) < 1e-6, "кусок торта = 1/7 торта, было " + got);
        h.assertTrue(p.getFoodData().getFoodLevel() == CulinaryService.FOOD_ROOM, "замок вернулся");
        // Без клика прирост ванильной сытости (подкормка на «Мирной») — не еда.
        double s2 = m.gut;
        p.getFoodData().setFoodLevel(CulinaryService.FOOD_ROOM + 3);
        NutritionData.get(p).clickedTick = -100;
        tick(p, 1);
        h.assertTrue(m.gut == s2, "подкормка «Мирной» не считается едой");
        remove(h, p);
        h.succeed();
    }

    /** Бутылка воды поит; зелье скорости — нет. */
    @GameTest(template = T)
    public static void drinkingWater(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionState m = state(p);
        if (CulinaryService.thirstMode(p, Settings.get()) != 1) {
            // С LSO вода — его; своя не тратится и не пополняется.
            finish(p, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
            h.assertTrue(RpCoreAPI.nutrition().hydration(p) >= 0, "вода LSO видна через Core");
            remove(h, p);
            h.succeed();
            return;
        }
        m.water = 50;
        finish(p, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS));
        h.assertTrue(m.water == 50, "зелье скорости — не вода");
        // Бутылка воды — 2 глотка по 20 % (база RP Core): «допил» — последний глоток.
        finish(p, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
        h.assertTrue(Math.abs(m.water - 70) < 1e-6, "последний глоток +20, было " + m.water);
        // Глоток из полной бутылки в руке: бутылка остаётся, глотков 1 из 2.
        ItemStack bottle = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
        p.setItemInHand(InteractionHand.MAIN_HAND, bottle);
        p.startUsingItem(InteractionHand.MAIN_HAND);
        h.assertTrue(CulinaryEating.sip(p), "глоток");
        h.assertTrue(Sips.left(p.getMainHandItem()) == 1, "остался 1 глоток из 2");
        h.assertTrue(Math.abs(m.water - 90) < 1e-6, "глоток +20, было " + m.water);
        p.stopUsingItem();
        remove(h, p);
        h.succeed();
    }

    /** Еда по частям (§3.4): укус — 1/8 шкалы, но не меньше укуса на 250 г; предмет остаётся с пометкой. */
    @GameTest(template = T)
    public static void bigDishIsEatenInBites(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionState m = state(p);
        Settings s = Settings.get();
        ItemStack stew = new ItemStack(Items.RABBIT_STEW);
        h.assertTrue(Metabolism.bites(1, 100, s) == 1 && Metabolism.bites(40, 0, s) == 3 && Metabolism.bites(18, 600, s) == 3
                && Metabolism.bites(100, 0, s) == 8 && Metabolism.bites(500, 0, s) == 16, "укусы по сытости и массе (таблица §3.4)");
        int n = CulinaryEating.bitesFor(p, stew, s);
        h.assertTrue(n >= 2, "кролик укусами: " + n);
        double kcal = CulinaryEating.itemFood(p, stew).kcal();
        double before = m.gut;
        p.setItemInHand(InteractionHand.MAIN_HAND, stew);
        p.startUsingItem(InteractionHand.MAIN_HAND);
        h.assertTrue(CulinaryEating.bite(p), "первый укус");
        ItemStack held = p.getMainHandItem();
        h.assertTrue(!held.isEmpty() && held.getTag() != null && held.getTag().getInt(CulinaryService.BITES) == n - 1,
                "блюдо осталось, укусов " + (n - 1));
        h.assertTrue(Math.abs(m.gut - before - kcal / n) < 1, "в желудке укус 1/" + n + ": " + (m.gut - before));
        p.stopUsingItem();
        remove(h, p);
        h.succeed();
    }

    /** Голод не убивает: истощённый с ванильной сытостью-замком не получает голодного урона, сил нет. */
    @GameTest(template = T)
    public static void starvationDoesNotKill(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionState m = state(p);
        m.sat = 0;
        m.gut = 0;
        m.pool = Settings.get().poolMin;
        m.dayEaten = 0;  // баланс суток (docs/11 §3): сутки ничего не ел при обычном расходе
        m.daySpent = Settings.get().krefKcal;
        tick(p, 400);
        h.assertTrue(Metabolism.hungerStage(m, Settings.get()) == 3, "истощение");
        h.assertTrue(p.getFoodData().getFoodLevel() >= CulinaryService.FOOD_ROOM, "ванильная сытость не ниже замка");
        h.assertTrue(p.getHealth() == p.getMaxHealth(), "голодного урона нет");
        h.assertTrue(p.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(
                UUID.fromString("0f1e7a46-3c2b-4f1a-9c0e-7a6d2b5e8c11")) != null, "нет сил — медленнее");
        remove(h, p);
        h.succeed();
    }

    /** Смерть: тело то же, желудок пуст, но не на грани. */
    @GameTest(template = T)
    public static void persistsAcrossSave(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionData d = NutritionData.get(p);
        NutritionState m = d.state;
        Metabolism.setBody(m, CulinaryService.body(p, Settings.get()), 85, 28, Settings.get());
        m.nutrients[NutritionState.VITAMINS] = 7;
        m.water = 33;
        m.sat = 64;
        m.pool = -321;
        m.adapt = 0.93;
        m.gut = 150;
        NutritionData copy = new NutritionData();
        copy.load(d.save());
        NutritionState c = copy.state;
        h.assertTrue(Math.abs(c.weightKg() - 85) < 1e-6 && Math.abs(c.fatPercent() - 28) < 1e-6, "вес и жир сохраняются");
        h.assertTrue(c.nutrients[NutritionState.VITAMINS] == 7 && c.water == 33, "нутриенты и вода сохраняются");
        h.assertTrue(c.sat == 64 && c.pool == -321 && c.adapt == 0.93 && c.gut == 150 && c.leanOffset == m.leanOffset && c.fatSet == 28
                && c.baseLean == m.baseLean && c.skillPart == m.skillPart && !c.migrate, "шкала, пул, адаптация, желудок, нормы тела сохраняются");
        // Старое сохранение (до Веса 2.0): без версии — помечается к переходу, сытость из «запас + желудок».
        CompoundTag old = d.save();
        old.remove("v");
        old.putDouble("energy", 1000);
        old.putDouble("stomach", 500);
        NutritionData legacy = new NutritionData();
        legacy.load(old);
        h.assertTrue(legacy.state.migrate && legacy.state.legacyKcal == 1500, "старое сохранение ждёт перехода");
        remove(h, p);
        h.succeed();
    }

    /** Готовка: стейк из печи помечается качеством; пустой опыт без RP Perks (уровень 10 — жарка без опыта). */
    @GameTest(template = T)
    public static void cookingMarksQuality(GameTestHelper h) {
        ServerPlayer p = player(h);
        p.getInventory().add(new ItemStack(Items.COOKED_BEEF, 3));
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.ItemSmeltedEvent(p, new ItemStack(Items.COOKED_BEEF, 3)));
        p.tickCount = 10;
        tick(p, 1);
        int marked = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.is(Items.COOKED_BEEF) && CookingService.quality(st) >= 0) marked += st.getCount();
        }
        h.assertTrue(marked == 3, "три стейка с качеством, было " + marked);
        // Качество при еде: хорошее — витамины сохраннее, подгоревшее — меньше калорий.
        ItemStack burnt = new ItemStack(Items.COOKED_BEEF);
        CompoundTag q = new CompoundTag();
        q.putInt(CookingService.Q, Cooking.BURNT);
        burnt.getOrCreateTag().put(CookingService.TAG, q);
        NutritionState m = state(p);
        double before = m.gut;
        finish(p, burnt);
        double kcal = NutritionTable.get(h.getLevel().getServer(), Items.COOKED_BEEF).kcal();
        h.assertTrue(Math.abs(m.gut - before - kcal * 0.85) < 1e-6, "подгорело — 85 % калорий, было " + (m.gut - before));
        // Удачное блюдо не травит, даже если раньше считалось «сырым».
        ItemStack good = new ItemStack(Items.COOKED_BEEF);
        CookingService.put(good, Cooking.GOOD, 0);
        p.removeAllEffects();
        for (int i = 0; i < 20; i++) CulinaryEating.foodPoisoning(p, good, Cooking.GOOD, 1, Settings.get());
        h.assertTrue(!p.hasEffect(MobEffects.POISON), "хорошее блюдо не травит");
        remove(h, p);
        h.succeed();
    }

    /** Группы экзотики (29.10): по тегу; знание — журналом с полки, не тратится, нужен навык; отложенные паразиты; сладкое. */
    @GameTest(template = T)
    public static void exoticGroups(GameTestHelper h) {
        var server = h.getLevel().getServer();
        h.assertTrue((NutritionTable.exoticMask(server, Items.CHORUS_FRUIT) & Exotic.bit("other_worlds")) != 0, "хорус — иные миры");
        h.assertTrue((NutritionTable.exoticMask(server, Items.ROTTEN_FLESH) & Exotic.bit("spoiled")) != 0, "гнилая плоть — испорченное");
        h.assertTrue((NutritionTable.exoticMask(server, Items.RED_MUSHROOM) & Exotic.bit("mushrooms")) != 0, "мухомор — дикие грибы");
        h.assertTrue(NutritionTable.exoticMask(server, Items.BREAD) == 0 && NutritionTable.exoticMask(server, Items.COOKED_BEEF) == 0
                && NutritionTable.exoticMask(server, Items.BROWN_MUSHROOM) == 0, "хлеб, стейк, шампиньон — не экзотика");
        h.assertTrue(new ItemStack(ResearchNotes.NOTES.get()).is(ItemTags.BOOKSHELF_BOOKS), "журнал ставится на полку");
        ServerPlayer p = player(h);
        int g = Exotic.index("other_worlds");
        if (RpCoreAPI.isSkillManaged(RpIds.COOKING)) {
            h.assertTrue(!Exotic.knows(p, g), "с Perks без записей — не знает");
            ItemStack book = ResearchNotes.of(g);
            p.setItemInHand(InteractionHand.MAIN_HAND, book);
            book.use(h.getLevel(), p, InteractionHand.MAIN_HAND);
            boolean able = CookingService.level(p) >= Exotic.minSkill(g);
            h.assertTrue(Exotic.knows(p, g) == able, "изучил только при нужном навыке");
            h.assertTrue(!p.getMainHandItem().isEmpty(), "записи не тратятся");
        } else {
            h.assertTrue(Exotic.knows(p, g), "без Perks знает всё");
        }
        NutritionData d = NutritionData.get(p);
        d.parasitesAt = Math.max(1, d.bodyClock);
        p.tickCount = 3;
        tick(p, 1);
        h.assertTrue(d.parasitesAt == 0 && p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "паразиты проявились");
        // домашний фарш: (свинина+говядина)+(свинина+курица) = 2 свинина + говядина + курица; кратные доли сокращаются
        ItemStack m1 = new ItemStack(Items.PORKCHOP), m2 = new ItemStack(Items.PORKCHOP), m3 = new ItemStack(Items.BEEF);
        Source.setParts(m1, Map.of("pig", 1, "cow", 1), "pig");
        Source.setParts(m2, Map.of("pig", 1, "chicken", 1), "pig");
        var mix = Source.mix(List.of(m1, m2));
        h.assertTrue(mix.get("pig") == 2 && mix.get("cow") == 1 && mix.get("chicken") == 1, "смесь фаршей: " + mix);
        Source.setParts(m3, Map.of("cow", 2, "pig", 2), "cow");
        h.assertTrue(Source.parts(m3).get("cow") == 1 && Source.home(m3), "2+2 → 1+1, домашний");
        // поваренные книги: база есть, разделы есть, запись в личную книгу — один раз
        h.assertTrue(!Cookbook.base().isEmpty() && Cookbook.book("soups") != null, "книги прочитаны");
        ItemStack nb = new ItemStack(CookbookItems.NOTEBOOK.get());
        h.assertTrue(Cookbook.write(nb, "x:y") && !Cookbook.write(nb, "x:y")
                && Cookbook.learned(nb).contains("x:y"), "рецепт переписан один раз");
        NutritionData copy = new NutritionData();
        d.insectMeals = 2;
        copy.load(d.save());
        h.assertTrue(copy.insectMeals == 2, "привычка к насекомым сохраняется");
        for (int i = 0; i < 6; i++) ExoticEffects.sweets(p, d, 1, Settings.get());
        h.assertTrue(d.sweetPortions >= 5 && d.sugarUntil > server.getTickCount(), "сладкое: прилив и счёт порций");
        remove(h, p);
        h.succeed();
    }

    /** Человечина без «Каннибала» — без падения; гнилая плоть — экзотика «монстры». */
    @GameTest(template = T)
    public static void humanMeat(GameTestHelper h) {
        ServerPlayer p = player(h);
        NutritionData d = NutritionData.get(p);
        for (int i = 0; i < 3; i++) ExoticEffects.human(p, d, 1, Settings.get());
        finish(p, new ItemStack(Items.ROTTEN_FLESH));
        remove(h, p);
        h.succeed();
    }

    /** Качество — только у финальных блюд: печь и костёр греют, верстак — нет; полуфабрикаты (тег no_quality) — не блюдо. */
    @GameTest(template = T)
    public static void finalDishesOnly(GameTestHelper h) {
        h.assertTrue(CookingService.heat(Blocks.FURNACE) && CookingService.heat(Blocks.CAMPFIRE)
                && !CookingService.heat(Blocks.CRAFTING_TABLE), "печь и костёр греют, верстак — нет");
        ServerPlayer p = player(h);
        h.assertTrue(CookingService.dish(p, new ItemStack(Items.BREAD)), "хлеб — блюдо");
        if (ModList.get().isLoaded("farmersdelight")) {
            for (String path : List.of("wheat_dough", "minced_beef", "raw_pasta", "cabbage_leaf")) {
                var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("farmersdelight", path));
                h.assertTrue(!CookingService.dish(p, new ItemStack(item)), "farmersdelight:" + path + " — полуфабрикат");
            }
        }
        remove(h, p);
        h.succeed();
    }

    /** Сырое: сырое мясо и рыба — да, жареное, тухлятина, хлеб — нет; со сборкой — бекон и фарш FD да, копчёный окорок нет. */
    @GameTest(template = T)
    public static void rawDetection(GameTestHelper h) {
        var server = h.getLevel().getServer();
        h.assertTrue(NutritionTable.raw(server, Items.BEEF) && NutritionTable.raw(server, Items.CHICKEN) && NutritionTable.raw(server, Items.COD),
                "сырые говядина, курица, треска");
        h.assertTrue(!NutritionTable.raw(server, Items.COOKED_BEEF) && !NutritionTable.raw(server, Items.BREAD)
                && !NutritionTable.raw(server, Items.ROTTEN_FLESH) && !NutritionTable.raw(server, Items.APPLE), "готовое и не мясо — не сырое");
        if (ModList.get().isLoaded("farmersdelight")) {
            Function<String, Item> fd = path ->
                    ForgeRegistries.ITEMS.getValue(new ResourceLocation("farmersdelight", path));
            h.assertTrue(!NutritionTable.raw(server, fd.apply("smoked_ham")), "копчёный окорок — не сырой");
            for (String path : List.of("ham", "bacon", "minced_beef", "chicken_cuts", "cod_slice"))
                h.assertTrue(NutritionTable.raw(server, fd.apply(path)), "farmersdelight:" + path + " — сырое");
        }
        h.succeed();
    }

    /**
     * Моды готовки сборки (запуск с -Pwith_pack=true): состав блюд Kaleidoscope и Farmer's Delight считается по их
     * рецептам. В лог — сколько блюд каждого мода известно по датапаку, по рецептам и только по оценке.
     */
    @GameTest(template = T)
    public static void packDishesFromRecipes(GameTestHelper h) {
        var server = h.getLevel().getServer();
        for (String ns : List.of("minecraft", "kaleidoscope_cookery", "kaleidoscope_tavern", "farmersdelight", "farm_and_charm",
                "brewery", "vinery", "candlelight", "herbalbrews")) {
            if (!ns.equals("minecraft") && !ModList.get().isLoaded(ns)) continue;
            EnumMap<NutritionTable.Source, Integer> counts = new EnumMap<>(NutritionTable.Source.class);
            List<String> estimated = new ArrayList<>();
            for (var item : ForgeRegistries.ITEMS) {
                var id = ForgeRegistries.ITEMS.getKey(item);
                if (id == null || !id.getNamespace().equals(ns)) continue;
                var src = NutritionTable.source(server, item);
                if (src == null) continue;
                counts.merge(src, 1, Integer::sum);
                if (src == NutritionTable.Source.ESTIMATE) estimated.add(id.getPath());
            }
            RpCulinary.LOGGER.info("RP Culinary audit {}: {} ; estimated: {}", ns, counts, estimated);
        }
        dish(h, "kaleidoscope_cookery", "borscht");
        kaleidoscopeQualityShift(h);
        dish(h, "farmersdelight", "beef_stew");
        h.succeed();
    }

    /** Kaleidoscope: мастер (без RP Perks — уровень 10) поднимает их качество на ступень: обычное → отличное. */
    private static void kaleidoscopeQualityShift(GameTestHelper h) {
        if (!ModList.get().isLoaded("kaleidoscope_cookery") || RpCoreAPI.isSkillManaged(RpIds.COOKING)) return;
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("kaleidoscope_cookery", "borscht"));
        ServerPlayer p = player(h);
        ItemStack bowl = new ItemStack(item, 2);
        bowl.getOrCreateTag().putInt("kaleidoscope_cookery:quality", 2);
        p.getInventory().add(bowl);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.ItemCraftedEvent(p, new ItemStack(item, 2), p.getInventory()));
        p.tickCount = 10;
        tick(p, 1);
        int better = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.is(item) && st.getTag() != null && st.getTag().getInt("kaleidoscope_cookery:quality") == 1) better += st.getCount();
        }
        h.assertTrue(better == 2, "борщ мастера — отличный, было " + better);
        remove(h, p);
    }

    /** Разделка (блок 3): потери и опыт по порогу, замедление от веса туш; с Butchery — доп. разрез коровы перед «родным». */
    @GameTest(template = T)
    public static void butchery(GameTestHelper h) {
        Settings s = Settings.get();
        h.assertTrue(Butchering.loss(5, 2, s) == s.butcherLossFar
                && Butchering.loss(5, 4, s) == s.butcherLossNear
                && Butchering.loss(5, 5, s) == s.butcherLossAt
                && Butchering.loss(5, 6, s) == 0, "потери по порогу");
        h.assertTrue(Butchering.xp(5, 10, 12) == 0 && Butchering.xp(5, 5, 12) > 0
                && Butchering.xp(10, 5, 12) > Butchering.xp(1, 1, 12), "опыт за разрез");
        double cow = Butchering.slow(125, s), chicken = Butchering.slow(2, s);
        h.assertTrue(cow > 0.5 && cow <= s.carcassSlowMax && chicken <= 0.02 && Butchering.slow(0, s) == 0,
                "замедление: корова " + cow + ", курица " + chicken);
        h.assertTrue(Butchering.mincerLoss(0) == 0.15 && Butchering.mincerLoss(10) == 0.05,
                "мясорубка: 15 % у новичка, 5 % у мастера");
        if (!ModList.get().isLoaded("butchery")) {
            h.succeed();
            return;
        }
        var server = h.getLevel().getServer();
        for (String t : new String[]{"butchery:blocks/cow_cut_2_drop", "rpculinary:carcass/cow_forequarter", "minecraft:cow_cut_1_drop"})
            h.assertTrue(server.getLootData().getLootTable(new ResourceLocation(t))
                    != LootTable.EMPTY, "таблица " + t + " загружена");
        var block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("butchery", "drained_cow_carcass"));
        BlockPos rel = new BlockPos(1, 2, 1), pos = h.absolutePos(rel);
        var prop = (IntegerProperty) block.getStateDefinition().getProperty("blockstate");
        h.getLevel().setBlock(pos, block.defaultBlockState().setValue(prop, 8), 3);
        var be = h.getLevel().getBlockEntity(pos);
        h.assertTrue(be != null, "у туши есть блок-сущность");
        be.getPersistentData().putBoolean("isDrained", true);
        ServerPlayer p = player(h);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ForgeRegistries.ITEMS.getValue(
                new ResourceLocation("butchery", "iron_cleaver"))));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        // Без Perks навык — 10 (порог коровы 5): без потерь, всё ровно. С Perks у тестового игрока 0: часть — в обрезки.
        boolean exact = Butchering.loss(5, CookingService.level(p), s) == 0;
        MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit));
        h.assertTrue(h.getLevel().getBlockState(pos).getValue(prop) == 8, "доп. разрез стадию не двигает");
        int chuck = dropped(h, pos, "butchery:raw_chuck_steak");
        h.assertTrue(exact ? chuck == 2 : chuck <= 2, "доп. разрез: передняя четверть — лопатка ×2, было " + chuck);
        MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit));
        h.assertTrue(h.getLevel().getBlockState(pos).getValue(prop) == 9, "родной разрез двигает стадию");
        int ribeye = dropped(h, pos, "butchery:raw_ribeye_steak"), sirloin = dropped(h, pos, "butchery:raw_sirloin_steak");
        h.assertTrue(exact ? ribeye == 4 && sirloin == 4 : ribeye <= 4 && sirloin <= 4, "родной разрез 2: рибай и вырезка ×4");
        boolean lost = chuck < 2 || ribeye < 4 || sirloin < 4;
        h.assertTrue(lost == (dropped(h, pos, "butchery:meat_scraps") > 0), "потерянное — обрезками");
        h.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        remove(h, p);
        h.succeed();
    }

    /** Доска FD (блок 4): крупный кусок с весом в NBT режется ножом на порции по весу, доска пустеет. */
    @GameTest(template = T)
    public static void boardByWeight(GameTestHelper h) {
        if (!ModList.get().isLoaded("farmersdelight") || !ModList.get().isLoaded("butchery")) {
            h.succeed();
            return;
        }
        var board = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("farmersdelight", "cutting_board"));
        BlockPos pos = h.absolutePos(new BlockPos(1, 2, 1));
        h.getLevel().setBlock(pos, board.defaultBlockState(), 3);
        var handler = h.getLevel().getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(IllegalStateException::new);
        ItemStack chuck = new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("butchery", "raw_chuck_steak")));
        chuck.getOrCreateTag().putInt(Weights.TAG_WEIGHT, 6000);
        chuck.getOrCreateTag().putString(Weights.TAG_SOURCE, "cow");
        handler.insertItem(0, chuck, false);
        ServerPlayer p = player(h);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ForgeRegistries.ITEMS.getValue(
                new ResourceLocation("farmersdelight", "iron_knife"))));
        boolean exact = Butchering.loss(4, CookingService.level(p), Settings.get()) == 0;
        MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
        // один удар — одна порция (или обрезки), кусок худеет на 250 г и остаётся на доске; вид — «корова»
        ItemStack left = handler.getStackInSlot(0);
        h.assertTrue(left.is(chuck.getItem()) && Weights.nbtGrams(left) == 5750, "на доске осталось 5,75 кг, было " + Weights.nbtGrams(left));
        int beef = dropped(h, pos, "minecraft:beef"), scraps = dropped(h, pos, "butchery:meat_scraps");
        h.assertTrue(exact ? beef == 1 : beef + scraps == 1, "одна часть за удар: говядина " + beef + ", обрезки " + scraps);
        for (var ie : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)))
            h.assertTrue(Source.list(ie.getItem()).contains("cow"), "часть помнит вид: корова");
        if (ModList.get().isLoaded("farm_and_charm")) {
            var mix = h.getLevel().getRecipeManager().byKey(new ResourceLocation("rpculinary", "bowl/home_mince"));
            h.assertTrue(mix.isPresent(), "смешанный фарш: рецепт есть (состав — из происхождения)");
        }
        h.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        remove(h, p);
        h.succeed();
    }

    /** Техники по умению (29.10): без «Винокура» станция пивоварни не открывается; заготовка без «Заготовщика» не выходит. */
    @GameTest(template = T)
    public static void techniques(GameTestHelper h) {
        ServerPlayer p = player(h);
        boolean managed = RpCoreAPI.isSkillManaged(RpIds.COOKING);
        h.assertTrue(Techniques.allowed(p, Techniques.VINTNER) == !managed,
                "без Perks можно всем, с Perks без умения — нельзя");
        var ham = ForgeRegistries.ITEMS.getValue(new ResourceLocation("farmersdelight", "smoked_ham"));
        if (ham != null && ham != Items.AIR) {
            p.getInventory().add(new ItemStack(ham, 2));
            boolean spoiled = Techniques.spoilPreserves(p, ham, 2);
            h.assertTrue(spoiled == managed, "копчёный окорок без «Заготовщика» не вышел");
            h.assertTrue(p.getInventory().countItem(ham) == (managed ? 0 : 2), "испорченное убрано, у умеющего — осталось");
        }
        var station = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("brewery", "wooden_brewingstation"));
        if (station != null && station != Blocks.AIR) {
            BlockPos pos = h.absolutePos(new BlockPos(1, 2, 1));
            h.getLevel().setBlock(pos, station.defaultBlockState(), 3);
            var ev = new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
            MinecraftForge.EVENT_BUS.post(ev);
            h.assertTrue(ev.isCanceled() == managed, "станция пивоварни без умения не открывается");
            h.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
        remove(h, p);
        h.succeed();
    }

    /** Мешки и ящики (блок 6): наполнить из стака, достать, стак 1; поставленная — хранит содержимое и отдаёт его. */
    @GameTest(template = T)
    public static void containers(GameTestHelper h) {
        var crate = ForgeRegistries.ITEMS.getValue(new ResourceLocation("farmersdelight", "potato_crate"));
        if (crate == null || crate == Items.AIR) {
            h.succeed();
            return;
        }
        ItemStack box = new ItemStack(crate);
        h.assertTrue(box.getMaxStackSize() == 1, "тара не стакается");
        ItemStack potatoes = new ItemStack(Items.POTATO, 64);
        int moved = Containers.fill(box, potatoes);
        h.assertTrue(moved > 0 && Containers.count(box) == moved && potatoes.getCount() == 64 - moved, "картофель положен");
        h.assertTrue(Containers.fill(box, new ItemStack(Items.CARROT, 4)) == 0, "морковь в ящик картофеля — нет");
        ItemStack out = Containers.take(box);
        h.assertTrue(out.is(Items.POTATO) && out.getCount() > 0, "достал стак");
        int left = Containers.count(box);
        // поставленный ящик: ПКМ картофелем — положить, пустой рукой — достать
        BlockPos pos = h.absolutePos(new BlockPos(1, 2, 1));
        h.getLevel().setBlock(pos, ((BlockItem) crate).getBlock().defaultBlockState(), 3);
        ServerPlayer p = player(h);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POTATO, 10));
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit));
        h.assertTrue(ContainerFill.storedCount(h.getLevel(), pos) == 10 && p.getMainHandItem().isEmpty(), "в поставленный ящик положено 10");
        MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(p, InteractionHand.MAIN_HAND, pos, hit));
        h.assertTrue(p.getMainHandItem().is(Items.POTATO) && p.getMainHandItem().getCount() == 10
                && ContainerFill.storedCount(h.getLevel(), pos) == 0, "достал обратно");
        h.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        h.assertTrue(left >= 0, "остаток считается");
        remove(h, p);
        h.succeed();
    }

    /** Мясорубка Butchery без насадки для колбас не мелет говядину в фарш (решение 29.10); сладкое — мало калорий. */
    @GameTest(template = T)
    public static void butcheryGrinderNoMince(GameTestHelper h) throws Exception {
        if (!ModList.get().isLoaded("butchery")) {
            h.succeed();
            return;
        }
        var grinder = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("butchery", "meat_grinder"));
        BlockPos pos = h.absolutePos(new BlockPos(1, 2, 1));
        h.getLevel().setBlock(pos, grinder.defaultBlockState(), 3);
        var handler = (IItemHandlerModifiable) h.getLevel().getBlockEntity(pos)
                .getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(IllegalStateException::new);
        handler.setStackInSlot(0, new ItemStack(Items.BEEF, 4));
        var exec = Class.forName("net.mcreator.butchery.procedures.MeatgrinderrecipeprocedureProcedure")
                .getMethod("execute", LevelAccessor.class, double.class, double.class, double.class);
        for (int i = 0; i < 300; i++) exec.invoke(null, h.getLevel(), (double) pos.getX(), (double) pos.getY(), (double) pos.getZ());
        h.assertTrue(handler.getStackInSlot(0).is(Items.BEEF) && handler.getStackInSlot(0).getCount() == 4, "говядина не перемолота");
        for (int i = 0; i < handler.getSlots(); i++)
            h.assertTrue(!String.valueOf(ForgeRegistries.ITEMS.getKey(handler.getStackInSlot(i).getItem())).endsWith("_mince"), "фарша нет");
        h.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        h.succeed();
    }

    private static int dropped(GameTestHelper h, BlockPos pos, String id) {
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
        int n = 0;
        for (var ie : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)))
            if (ie.getItem().is(item)) n += ie.getItem().getCount();
        return n;
    }

    private static void dish(GameTestHelper h, String ns, String path) {
        if (!ModList.get().isLoaded(ns)) return;
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(ns, path));
        h.assertTrue(item != null && item != Items.AIR, ns + ":" + path + " есть");
        var server = h.getLevel().getServer();
        Food f = NutritionTable.get(server, item);
        h.assertTrue(f != null && f.kcal() > 0 && NutritionTable.source(server, item) == NutritionTable.Source.RECIPE,
                ns + ":" + path + " — по рецепту: " + f + " / " + NutritionTable.source(server, item));
        RpCulinary.LOGGER.info("RP Culinary dish {}:{} = {} ({})", ns, path, f, NutritionState.CATEGORIES[Math.max(0,
                NutritionTable.category(server, item))]);
    }


    /** Кормление: через 3 секунды порция у того, кого кормят, а блюдо или тара — у кормящего. */
    @GameTest(template = T, timeoutTicks = 120)
    public static void feedingGivesPortionToOther(GameTestHelper h) {
        ServerPlayer feeder = player(h), eater = player(h);
        NutritionState m = state(eater);
        double feederBefore = state(feeder).gut, before = m.gut;
        feeder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RABBIT_STEW));
        var click = new PlayerInteractEvent.EntityInteract(feeder, InteractionHand.MAIN_HAND, eater);
        MinecraftForge.EVENT_BUS.post(click);
        h.assertTrue(click.isCanceled(), "ПКМ едой по человеку — кормление, а не своя еда");
        h.runAfterDelay(20, () -> h.assertTrue(m.gut == before, "за секунду ещё не съел"));
        h.runAfterDelay(70, () -> {
            h.assertTrue(m.gut > before, "порция в желудке того, кого кормили: " + (m.gut - before));
            h.assertTrue(state(feeder).gut <= feederBefore, "сам кормящий не ел");
            h.assertTrue(!feeder.getMainHandItem().is(Items.AIR), "в руке надкусанное блюдо или миска");
            remove(h, feeder);
            remove(h, eater);
            h.succeed();
        });
    }
}
