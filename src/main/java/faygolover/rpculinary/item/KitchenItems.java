package faygolover.rpculinary.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Кухня (docs/11 §9): тара с остатком в граммах — прочность предмета, рецепт кухонного стола списывает граммы
 * («20 г сахара из пачки»); заготовки — промежуточные ступени блюд (состав считается по их рецепту).
 */
public final class KitchenItems {
    private KitchenItems() {}

    /** Пачка (мешочек, бутылка): прочность = граммы; пустая исчезает. Не чинится и не зачаровывается. */
    public static class Pack extends Item {
        public Pack(Properties p) {
            super(p);
        }

        public static int gramsLeft(ItemStack st) {
            return st.getMaxDamage() - st.getDamageValue();
        }

        @Override
        public void appendHoverText(ItemStack st, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
            tip.add(Component.translatable("rpculinary.pack.left", gramsLeft(st), st.getMaxDamage()).withStyle(ChatFormatting.GRAY));
        }

        @Override
        public boolean isEnchantable(ItemStack st) {
            return false;
        }

        @Override
        public boolean canApplyAtEnchantingTable(ItemStack st, Enchantment e) {
            return false;
        }

        @Override
        public boolean isValidRepairItem(ItemStack st, ItemStack repair) {
            return false;
        }

        @Override
        public boolean isBarVisible(ItemStack st) {
            return st.getDamageValue() > 0;
        }
    }

    private static RegistryObject<Item> pack(String id, int grams) {
        return ResearchNotes.ITEMS.register(id, () -> new Pack(new Item.Properties().durability(grams)));
    }

    public static final RegistryObject<Item> SUGAR_PACK = pack("sugar_pack", 1000);
    public static final RegistryObject<Item> SALT_PACK = pack("salt_pack", 1000);
    public static final RegistryObject<Item> FLOUR_PACK = pack("flour_pack", 2000);

    private static RegistryObject<Item> food(String id) {
        return ResearchNotes.ITEMS.register(id, () -> new Item(new Item.Properties().food(new FoodProperties.Builder().nutrition(3).saturationMod(0.4f).build())));
    }

    /** Зажарка: лук и морковь на жиру — основа супов и тушёного. */
    public static final RegistryObject<Item> ZAZHARKA = food("zazharka");
    /** Фарш со специями: фарш, лук, соль — для котлет, колбасок, пельменей. */
    public static final RegistryObject<Item> SEASONED_MINCE = food("seasoned_mince");

    public static void init() {
    }

    public static List<RegistryObject<Item>> all() {
        return List.of(SUGAR_PACK, SALT_PACK, FLOUR_PACK, ZAZHARKA, SEASONED_MINCE);
    }
}
