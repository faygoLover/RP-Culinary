package faygolover.rpculinary.server;

import faygolover.rpculinary.RpCulinary;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerEvent;

/**
 * Кухонная утварь (тег {@code rpculinary:kitchenware}: сковороды, кастрюли, чайники, мясорубки) ломается голой рукой
 * быстро и выпадает предметом. Часть чужой утвари скопирована с железного блока и без кирки ломается 25 секунд
 * и ничего не роняет — повару её не переставить. Работает на обеих сторонах: клиент сам рисует трещины.
 */
public final class Kitchenware {
    public static final TagKey<Block> TAG = BlockTags.create(new ResourceLocation(RpCulinary.MODID, "kitchenware"));
    /** За сколько тиков ломается голой рукой на земле (с выпадением делитель 30, см. {@code BlockBehaviour.getDestroyProgress}). */
    static final float HAND_TICKS = 8f;

    private Kitchenware() {}

    public static void onHarvestCheck(PlayerEvent.HarvestCheck event) {
        if (event.getTargetBlock().is(TAG)) event.setCanHarvest(true);
    }

    /** Множитель, а не замена: сломанная рука, усталость, вода и мешающий бег остаются в силе. */
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        BlockState state = event.getState();
        if (!state.is(TAG)) return;
        BlockPos pos = event.getPosition().orElse(BlockPos.ZERO);
        float hardness = state.getDestroySpeed(event.getEntity().level(), pos);
        if (hardness <= 0f) return;
        float factor = hardness * 30f / HAND_TICKS;
        if (factor > 1f) event.setNewSpeed(event.getNewSpeed() * factor);
    }
}
