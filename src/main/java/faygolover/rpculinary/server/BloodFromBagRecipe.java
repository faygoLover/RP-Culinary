package faygolover.rpculinary.server;

import faygolover.rpculinary.RpCulinary;
import faygolover.rpculinary.core.MeatFood;
import faygolover.rpculinary.core.Source;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

/**
 * Кровь из пакета RP Medicine в бутылку Butchery (запрос 03.12): пакет крови + стеклянная бутылка на верстаке — бутылка
 * крови для кровяной колбасы, пакет остаётся и пустеет на {@link #ML} мл (полный пакет 450 мл — две бутылки), пустой
 * становится пустым пакетом. Бутылка — человечина; из испорченного пакета — испорченная. С Медициной связь только по id и
 * NBT пакета ({@code Ml} — сколько осталось, без него полный; {@code Spoiled}).
 */
public class BloodFromBagRecipe extends CustomRecipe {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, RpCulinary.MODID);
    public static final RegistryObject<RecipeSerializer<BloodFromBagRecipe>> SERIALIZER =
            SERIALIZERS.register("blood_from_bag", () -> new SimpleCraftingRecipeSerializer<>(BloodFromBagRecipe::new));

    /** Сколько крови уходит в бутылку, мл. */
    public static final float ML = 225f;
    /** Полный пакет, мл (как bloodBagVolume Медицины по умолчанию). */
    public static final float FULL = 450f;
    private static final ResourceLocation BAG = new ResourceLocation("rpmedicine", "blood_bag"),
            EMPTY_BAG = new ResourceLocation("rpmedicine", "empty_blood_bag"),
            BOTTLE = new ResourceLocation("butchery", "bottle_of_blood");

    public BloodFromBagRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    private static boolean isBag(ItemStack st) {
        return !st.isEmpty() && BAG.equals(ForgeRegistries.ITEMS.getKey(st.getItem())) && st.getTag() != null
                && st.getTag().contains("Collected");
    }

    static float ml(ItemStack bag) {
        CompoundTag t = bag.getTag();
        return t != null && t.contains("Ml") ? t.getFloat("Ml") : FULL;
    }

    /** Слот пакета или -1, если в сетке не ровно пакет с кровью и стеклянная бутылка. */
    private static int bagSlot(CraftingContainer c) {
        int bag = -1, bottles = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack st = c.getItem(i);
            if (st.isEmpty()) continue;
            if (isBag(st) && bag < 0) bag = i;
            else if (st.is(Items.GLASS_BOTTLE)) bottles++;
            else return -1;
        }
        return bottles == 1 && bag >= 0 && ml(c.getItem(bag)) >= ML - 0.5f ? bag : -1;
    }

    @Override
    public boolean matches(CraftingContainer c, Level level) {
        return ForgeRegistries.ITEMS.containsKey(BOTTLE) && bagSlot(c) >= 0;
    }

    @Override
    public ItemStack assemble(CraftingContainer c, RegistryAccess access) {
        int slot = bagSlot(c);
        Item bottle = ForgeRegistries.ITEMS.getValue(BOTTLE);
        if (slot < 0 || bottle == null) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(bottle);
        Source.set(out, "human");
        MeatFood.carrySpoiled(List.of(c.getItem(slot)), out);
        return out;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingContainer c) {
        NonNullList<ItemStack> rest = super.getRemainingItems(c);
        int slot = bagSlot(c);
        if (slot < 0) return rest;
        float left = ml(c.getItem(slot)) - ML;
        if (left < 1) {
            Item empty = ForgeRegistries.ITEMS.getValue(EMPTY_BAG);
            rest.set(slot, empty == null ? ItemStack.EMPTY : new ItemStack(empty));
        } else {
            ItemStack bag = c.getItem(slot).copyWithCount(1);
            bag.getOrCreateTag().putFloat("Ml", left);
            rest.set(slot, bag);
        }
        return rest;
    }

    @Override
    public boolean canCraftInDimensions(int w, int h) {
        return w * h >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }
}
