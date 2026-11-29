package faygolover.rpculinary.core;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Сколько порций у съедобного блока — по его свойствам: торт и пирог ({@code bites} 0…n — n + 1 кусков), пир
 * Farmer's Delight ({@code servings} 0…n — n порций). 0 — блок не делится.
 */
public final class BlockPortions {
    private BlockPortions() {}

    /** Порций пира ({@code servings}); 0 — нет такого свойства. */
    public static int servings(Block block) {
        IntegerProperty p = prop(block, "servings");
        return p != null ? max(p) : 0;
    }

    /** Кусков торта или пирога ({@code bites} от 0 до n — n + 1); 0 — нет такого свойства. */
    public static int bites(Block block) {
        IntegerProperty p = prop(block, "bites");
        return p != null ? max(p) + 1 : 0;
    }

    private static IntegerProperty prop(Block block, String name) {
        for (Property<?> p : block.getStateDefinition().getProperties())
            if (p instanceof IntegerProperty ip && p.getName().equals(name)) return ip;
        return null;
    }

    private static int max(IntegerProperty p) {
        int m = 0;
        for (int v : p.getPossibleValues()) m = Math.max(m, v);
        return m;
    }
}
