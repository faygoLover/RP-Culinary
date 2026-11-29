package faygolover.rpculinary.core;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Вес штуки еды, посчитанный по рецепту (блюда, которых нет в {@code weights.json}), и граммы мяса в блюде.
 * Сервер заполняет при разборе таблицы еды, клиент — из {@code FoodTablePacket}. Ключ мяса — {@code rpculinary_meat:<ns>/<path>}.
 */
public final class Masses {
    private Masses() {}

    public static final String MEAT_NS = "rpculinary_meat";
    private static final Map<ResourceLocation, Double> MAP = new ConcurrentHashMap<>();

    public static void put(ResourceLocation id, double grams) {
        if (id != null && grams > 0) MAP.put(id, grams);
    }

    public static void replace(Map<ResourceLocation, Double> all) {
        MAP.clear();
        MAP.putAll(all);
    }

    public static void clear() {
        MAP.clear();
    }

    public static Map<ResourceLocation, Double> snapshot() {
        return Map.copyOf(MAP);
    }

    /** Вес штуки по рецепту, г; 0 — неизвестен. */
    public static double of(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id != null ? MAP.getOrDefault(id, 0.0) : 0;
    }

    /** Граммы мяса в штуке блюда; 0 — неизвестно. */
    public static double meat(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id != null ? MAP.getOrDefault(meatKey(id), 0.0) : 0;
    }

    public static ResourceLocation meatKey(ResourceLocation id) {
        return new ResourceLocation(MEAT_NS, id.getNamespace() + "/" + id.getPath());
    }
}
