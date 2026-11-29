package faygolover.rpculinary.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import faygolover.rpcore.api.RpCoreAPI;
import faygolover.rpcore.api.event.RpTimeSkipEvent;
import faygolover.rpculinary.capability.NutritionData;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.core.Weights;
import faygolover.rpculinary.core.Nutrients;
import faygolover.rpculinary.core.Settings;
import faygolover.rpculinary.integration.Lso;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.util.Collection;
import java.util.Locale;
import com.mojang.brigadier.builder.ArgumentBuilder;
import faygolover.rpculinary.RpCulinary;
import faygolover.rpculinary.config.CulinaryConfig;
import faygolover.rpculinary.item.ResearchNotes;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * {@code /rpculinary} (ГМ, уровень 2): посмотреть питание игрока, выставить сытость, воду, нутриенты, вес и жир.
 * Прокрутка голода — {@code /rptime sleep|skip} (RP Core, {@link #onTimeSkip}); {@code audit} — отладочная.
 */
public final class CulinaryCommands {
    private CulinaryCommands() {}

    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        LiteralArgumentBuilder<CommandSourceStack> set = Commands.literal("set");
        set.then(Commands.argument("targets", EntityArgument.players())
                .then(value("satiety", 0, 200, (sp, m, v) -> {
                    m.sat = v;
                    m.satZeroHours = 0;
                }))
                .then(value("pool", -2000, 3000, (sp, m, v) -> {
                    Settings s = Settings.get();
                    m.pool = Math.max(s.poolMin, Math.min(s.poolMax, v));
                    m.exhaustHours = 0;
                }))
                .then(value("water", 0, 100, (sp, m, v) -> m.water = v))
                .then(value("protein", 0, 120, (sp, m, v) -> m.nutrients[NutritionState.PROTEIN] = v))
                .then(value("fat", 0, 120, (sp, m, v) -> m.nutrients[NutritionState.FAT] = v))
                .then(value("carbs", 0, 120, (sp, m, v) -> m.nutrients[NutritionState.CARBS] = v))
                .then(value("vitamins", 0, 120, (sp, m, v) -> m.nutrients[NutritionState.VITAMINS] = v))
                .then(value("weight", 30, 250, (sp, m, v) -> Metabolism.setBody(m, CulinaryService.body(sp, Settings.get()), v,
                        m.fatPercent(), Settings.get())))
                .then(value("bodyfat", 2, 60, (sp, m, v) -> Metabolism.setBody(m, CulinaryService.body(sp, Settings.get()),
                        m.weightKg(), v, Settings.get()))));
        d.register(Commands.literal("rpculinary").requires(src -> src.hasPermission(2))
                .then(Commands.literal("status")
                        .executes(c -> status(c.getSource(), c.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> status(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(set)
                .then(Commands.literal("bar")
                        .executes(c -> bar(c.getSource(), -1))
                        .then(Commands.argument("hours", DoubleArgumentType.doubleArg(1, 240))
                                .executes(c -> bar(c.getSource(), DoubleArgumentType.getDouble(c, "hours")))))
                .then(Commands.literal("speed")
                        .executes(c -> speed(c.getSource(), -1))
                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(0, 20))
                                .executes(c -> speed(c.getSource(), DoubleArgumentType.getDouble(c, "value")))))
                .then(Commands.literal("audit").requires(src -> RpCoreAPI.debugCommands())
                        .executes(c -> audit(c.getSource(), ""))
                        .then(Commands.argument("namespace", StringArgumentType.word()).executes(c -> audit(c.getSource(),
                                StringArgumentType.getString(c, "namespace")))))
                .then(Commands.literal("notes").then(Commands.argument("group", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                Exotic.GROUPS.stream().filter(g -> Exotic.learnable(Exotic.index(g))), b))
                        .executes(c -> notes(c.getSource(), StringArgumentType.getString(c, "group"),
                                List.of(c.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players()).executes(c -> notes(c.getSource(),
                                StringArgumentType.getString(c, "group"), EntityArgument.getPlayers(c, "targets"))))))
                .then(Commands.literal("reset").then(Commands.argument("targets", EntityArgument.players()).executes(c -> {
                    Collection<ServerPlayer> ps = EntityArgument.getPlayers(c, "targets");
                    // Сброс питания (сытость, вода, нутриенты, приедание); тело и его норма остаются.
                    for (ServerPlayer sp : ps) {
                        NutritionState m = CulinaryService.state(sp);
                        if (m == null) continue;
                        m.resetFood(Settings.get());
                        changed(sp);
                    }
                    c.getSource().sendSuccess(() -> Component.translatable("rpculinary.cmd.reset", ps.size()), true);
                    return ps.size();
                }))));
    }

    /** Выдать книгу «Записи исследований» группы. */
    private static int notes(CommandSourceStack src, String group, Collection<ServerPlayer> targets) {
        int g = Exotic.index(group);
        if (!Exotic.learnable(g)) {
            src.sendFailure(Component.translatable("rpculinary.cmd.notes_unknown", group));
            return 0;
        }
        for (ServerPlayer sp : targets) {
            var st = ResearchNotes.of(g);
            if (!sp.getInventory().add(st)) sp.drop(st, false);
        }
        src.sendSuccess(() -> Component.translatable("rpculinary.cmd.notes", ResearchNotes.groupName(g), targets.size()), true);
        return targets.size();
    }

    /** Что выставить игроку: игрок, его питание, значение. */
    @FunctionalInterface
    private interface Apply {
        void apply(ServerPlayer sp, NutritionState m, double v);
    }

    private static ArgumentBuilder<CommandSourceStack, ?> value(String name, double min, double max, Apply apply) {
        return Commands.literal(name).then(Commands.argument("value", DoubleArgumentType.doubleArg(min, max)).executes(c -> {
            double v = DoubleArgumentType.getDouble(c, "value");
            Collection<ServerPlayer> ps = EntityArgument.getPlayers(c, "targets");
            for (ServerPlayer sp : ps) {
                NutritionState m = CulinaryService.state(sp);
                if (m == null) continue;
                if (name.equals("water") && Lso.hydration(sp) >= 0) Lso.addWater(sp, v - Lso.hydration(sp) * 100);
                else apply.apply(sp, m, v);
                changed(sp);
            }
            c.getSource().sendSuccess(() -> Component.translatable("rpculinary.cmd.set", name, fmt(v), ps.size()), true);
            return ps.size();
        }));
    }

    /**
     * Аудит состава еды: сколько блюд посчитано по датапаку, по рецептам и только оценено по ванильной сытости.
     * Оценённые — кандидаты в датапак {@code rpculinary/nutrition}. Полный список — в {@code rpculinary-audit.txt}.
     */
    private static int audit(CommandSourceStack src, String namespace) {
        var server = src.getServer();
        EnumMap<NutritionTable.Source, Integer> counts = new EnumMap<>(NutritionTable.Source.class);
        List<String> estimated = new ArrayList<>();
        StringBuilder file = new StringBuilder("# RP Culinary: состав еды (id, источник, ккал, Б, Ж, У, вит., вода, вес в таблице, вес по рецепту, ваниль, вид, мясо ккал, мясо г, рецепт, штук, известно, ккал по сумме)").append(System.lineSeparator());
        for (Item item : ForgeRegistries.ITEMS) {
            var id = ForgeRegistries.ITEMS.getKey(item);
            if (id == null || (!namespace.isEmpty() && !id.getNamespace().equals(namespace))) continue;
            // Только еда и базовые ингредиенты, как в таблице для клиента: по прочим предметам перебор рецептов долгий.
            if (!item.isEdible() && faygolover.rpculinary.data.NutritionRules.base(item) == null) continue;
            NutritionTable.Source src0 = NutritionTable.source(server, item);
            if (src0 == null) continue;
            counts.merge(src0, 1, Integer::sum);
            var f = NutritionTable.get(server, item);
            var fp = item.getFoodProperties();
            var meat = NutritionTable.meatPart(server, item);
            int cat = NutritionTable.category(server, item);
            file.append(String.format(Locale.ROOT, "%s;%s;%.0f;%.1f;%.1f;%.1f;%.1f;%.0f;%d;%.0f;%d;%s;%.0f;%.0f;%s%n", id, src0, f.kcal(), f.protein(),
                    f.fat(), f.carbs(), f.vitamins(), f.water(), Weights.nominal(item), NutritionTable.mass(server, item),
                    fp != null ? fp.getNutrition() : -1, cat >= 0 ? NutritionState.CATEGORIES[cat] : "-", meat != null ? meat.kcal() : 0,
                    NutritionTable.meatGrams(server, item), NutritionTable.trace(server, item)));
            if (src0 == NutritionTable.Source.ESTIMATE) estimated.add(id.toString());
        }
        try {
            Files.writeString(server.getServerDirectory().toPath().resolve("rpculinary-audit.txt"), file.toString());
        } catch (IOException ex) {
            src.sendFailure(Component.literal(ex.toString()));
        }
        src.sendSuccess(() -> Component.translatable("rpculinary.cmd.audit", counts.getOrDefault(NutritionTable.Source.RULE, 0),
                counts.getOrDefault(NutritionTable.Source.RECIPE, 0), counts.getOrDefault(NutritionTable.Source.ESTIMATE, 0))
                .withStyle(ChatFormatting.GOLD), false);
        if (!estimated.isEmpty()) {
            String list = String.join(", ", estimated.subList(0, Math.min(30, estimated.size()))) + (estimated.size() > 30 ? "…" : "");
            src.sendSuccess(() -> Component.translatable("rpculinary.cmd.audit_estimated", list).withStyle(ChatFormatting.GRAY), false);
        }
        return estimated.size();
    }

    /** Команды для общего списка {@code /rpcore commands}. */
    public static void describe() {
        String m = RpCulinary.MODID;
        RpCoreAPI.registerCommand(m, "/rpculinary status [игрок]", "rpculinary.help.status", 2, false);
        RpCoreAPI.registerCommand(m, "/rpculinary set <игроки> satiety|pool|water|protein|fat|carbs|vitamins|weight|bodyfat <число>",
                "rpculinary.help.set", 2, false);
        RpCoreAPI.registerCommand(m, "/rpculinary bar [часов]", "rpculinary.help.bar", 2, false);
        RpCoreAPI.registerCommand(m, "/rpculinary reset <игроки>", "rpculinary.help.reset", 2, false);
        RpCoreAPI.registerCommand(m, "/rpculinary notes <группа> [игроки]", "rpculinary.help.notes", 2, false);
        RpCoreAPI.registerCommand(m, "/rpculinary audit [мод]", "rpculinary.help.audit", 2, true);
    }

    /** Время RP: {@code /rptime sleep|skip} — прокрутить голод, воду и вес (кроме «только раны»). */
    public static void onTimeSkip(RpTimeSkipEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        if (e.wounds()) ExoticEffects.advance(sp, e.seconds());
        if (e.food()) advance(sp, e.hours(), e.sleeping());
    }

    /** Прокрутка голода и жажды на {@code hours} часов (без обмороков); во сне обмен веществ медленнее. */
    public static void advance(ServerPlayer sp, double hours, boolean sleeping) {
        NutritionState m = CulinaryService.state(sp);
        if (m == null || hours <= 0) return;
        Settings s = Settings.get();
        int mode = CulinaryService.thirstMode(sp, s);
        Metabolism.Input base = new Metabolism.Input();
        base.sleeping = sleeping;
        base.ownWater = mode == 1;
        base.body = CulinaryService.body(sp, s);
        CulinaryService.perks(sp, base, s);
        // Те же сутки тела, что у шага раз в секунду (с /time speed RP Time).
        s.liveDayHours = CulinaryService.liveDayHours();
        // Прокрутка мягкая: еда и вода не ниже доли шкалы из RP Core (по умолчанию 1/5) и не ниже, чем были.
        base.floor = RpCoreAPI.skipFloor();
        if (mode == 2) {
            double h = Lso.hydration(sp) * 100, floor = Math.min(base.floor * 100, h);
            double target = Math.max(floor, h - s.waterLossPerHour * s.nutrientTimeScale() * hours);
            if (target < h) Lso.addWater(sp, target - h);
        }
        Metabolism.advance(m, hours, base, s);
        changed(sp);
    }

    /** За сколько RP-часов пустеет шкала сытости на покое: показать или поставить (в конфиг). Ритм еды, не баланс. */
    private static int bar(CommandSourceStack src, double hours) {
        if (hours >= 0 && !CulinaryConfig.setDouble("fullBarRpHours", hours)) return 0;
        Settings s = Settings.get();
        double real = s.fullBarRpHours / 24.0 * s.rpDayHours();
        src.sendSuccess(() -> Component.translatable("rpculinary.cmd.bar", String.format(Locale.ROOT, "%.1f", s.fullBarRpHours),
                String.format(Locale.ROOT, "%.1f", real)).withStyle(ChatFormatting.GOLD), hours >= 0);
        return 1;
    }

    /** Скорость расхода еды и воды поверх суток RP: показать или поставить (в конфиг). */
    private static int speed(CommandSourceStack src, double value) {
        if (value >= 0 && !CulinaryConfig.setDouble("consumptionSpeed", value)) return 0;
        Settings s = Settings.get();
        s.liveDayHours = CulinaryService.liveDayHours();
        src.sendSuccess(() -> Component.translatable("rpculinary.cmd.speed", String.format(Locale.ROOT, "%.2f", s.consumptionSpeed),
                String.format(Locale.ROOT, "%.1f", s.rpDayHours())).withStyle(ChatFormatting.GOLD), value >= 0);
        return 1;
    }

    private static int status(CommandSourceStack src, ServerPlayer sp) throws CommandSyntaxException {
        NutritionState m = CulinaryService.state(sp);
        if (m == null) return 0;
        Settings s = Settings.get();
        double hyd = CulinaryService.hydration(sp, m, s);
        Metabolism.Body b = CulinaryService.body(sp, s);
        double shift = CulinaryService.deadHighShift(sp, s);
        src.sendSuccess(() -> Component.translatable("rpculinary.cmd.status_title", sp.getDisplayName()).withStyle(ChatFormatting.GOLD), false);
        line(src, "rpculinary.cmd.status_food", Math.round(m.sat) + "%", Math.round(m.gut), Metabolism.hungerStage(m, s),
                Math.round(m.daySpent), Math.round(m.dayEaten));
        line(src, "rpculinary.cmd.status_pool", Math.round(m.pool), Math.round(Metabolism.lower(m, b, s)),
                Math.round(Metabolism.upper(m, b, s, shift)), fmt(Metabolism.energyBalance(m, b, s, shift)), fmt(m.adapt));
        line(src, "rpculinary.cmd.status_water", pct(hyd), CulinaryService.thirstMode(sp, s) == 2 ? "LSO" : "",
                Metabolism.thirstStage(hyd, s));
        line(src, "rpculinary.cmd.status_nutrients", Math.round(m.nutrients[0]), Math.round(m.nutrients[1]), Math.round(m.nutrients[2]),
                Math.round(m.nutrients[3]), Nutrients.fedUpMask(m, s), Nutrients.poorAppetite(m, s) ? "+" : "-");
        line(src, "rpculinary.cmd.status_body", fmt(m.weightKg()), fmt(m.fatPercent()), fmt(m.leanKg), fmt(m.fatSet),
                String.format(Locale.ROOT, "%+.2f", m.trend));
        line(src, "rpculinary.cmd.status_muscle", fmt(Metabolism.target(m, b, s)), Math.round(Metabolism.rho(m, b, s) * 100) + "%",
                fmt(m.leanOffset), Math.round(Metabolism.training(m, s) * 100) + "%");
        if (m.satZeroHours > 0 || m.exhaustHours > 0 || m.dehydratedSeconds > 0)
            line(src, "rpculinary.cmd.status_starving", fmt(m.satZeroHours), fmt(m.exhaustHours), Math.round(m.dehydratedSeconds / 60));
        if (m.ivSeconds > 0) line(src, "rpculinary.cmd.status_iv", Math.round(m.ivKcal), Math.round(m.ivSeconds / 60));
        return 1;
    }

    private static void line(CommandSourceStack src, String key, Object... args) {
        src.sendSuccess(() -> Component.translatable(key, args).withStyle(ChatFormatting.GRAY), false);
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static void changed(ServerPlayer sp) {
        NutritionData d = NutritionData.get(sp);
        if (d != null) CulinaryService.sync(sp, d, true);
    }
}
