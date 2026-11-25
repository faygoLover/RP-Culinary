package faygolover.rpculinary.server;

import faygolover.rpcore.api.StatusLines;
import faygolover.rpculinary.core.Metabolism;
import faygolover.rpculinary.core.NutritionState;
import faygolover.rpculinary.core.Settings;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Жалобы на питание для осмотра RP Medicine: врач слышит то же, что пациент видит у себя в окне «Питание» — голод
 * и каждый нутриент не в норме, словами. С уровня медицины 3 — стадия баланса словом, с 4 — мышечный потенциал в
 * процентах (Вес 2.0, docs/08 §3.5); пула, его границ, скорости и адаптации обмена врач не видит. Что именно не так с
 * нутриентами — Диетолог (RP Medicine по запасам). Себе и ГМу строки не нужны: у них окно и команда.
 */
public final class CulinaryStatus implements StatusLines.Source {
    public static final CulinaryStatus INSTANCE = new CulinaryStatus();

    @Override
    public void lines(Player target, StatusLines.Viewer viewer, List<StatusLines.Line> out) {
        lines(target, viewer, 0, out);
    }

    @Override
    public void lines(Player target, StatusLines.Viewer viewer, int medicineLevel, List<StatusLines.Line> out) {
        if (viewer != StatusLines.Viewer.OTHER) return;
        NutritionState m = CulinaryService.state(target);
        if (m == null) return;
        Settings s = Settings.get();
        if (s.hungerEnabled) {
            int stage = Metabolism.hungerStage(m, s);
            if (stage > 0) out.add(new StatusLines.Line("rpculinary.exam.hunger_" + stage));
            if (s.weightEnabled && medicineLevel >= 3) {
                Metabolism.Body b = CulinaryService.body(target, s);
                double bal = Metabolism.energyBalance(m, b, s, CulinaryService.deadHighShift(target, s));
                String word = bal <= -0.6 ? "deficit_strong" : bal < 0 ? "deficit" : bal == 0 ? "balance" : bal < 0.6 ? "surplus_small" : "surplus";
                out.add(new StatusLines.Line("rpculinary.exam.stage_" + word));
                if (medicineLevel >= 4) out.add(new StatusLines.Line("rpculinary.exam.muscle", (int) Math.round(Metabolism.rho(m, b, s) * 100)));
            }
        }
        if (!s.nutrientsEnabled) return;
        for (int i = 0; i < NutritionState.COUNT; i++) {
            int z = NutritionState.zone(m.nutrients[i], s.nutrientLow, s.balancedMin, s.balancedMax, s.nutrientHigh);
            if (z == 2 || i == NutritionState.VITAMINS && z > 2) continue;
            out.add(new StatusLines.Line("rpculinary.exam." + NutritionState.NUTRIENTS[i] + "_" + NutritionState.ZONES[z]));
        }
    }
}
