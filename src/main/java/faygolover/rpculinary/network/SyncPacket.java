package faygolover.rpculinary.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;
import faygolover.rpculinary.client.ClientNutrition;

/**
 * Своё питание — игроку: полоска HUD, окно K, подсказки у еды (Вес 2.0).
 *
 * @param satiety   шкала сытости в долях (1 — 100 %, выше — переел)
 * @param thirstMode 0 — жажды нет, 1 — своя, 2 — LSO
 * @param bodyState состояние тела RP Core ({@code BodyNorms.BodyState.ordinal()}), уже с гистерезисом сервера
 * @param balance   стадия баланса −1 (сильный недобор) … +1 (избыток)
 * @param trend     −1 худеет, 0 вес держится, 1 набирает
 * @param muscle    доля мышечного потенциала 0–1
 * @param muscleFactor множитель действующих Силы и Телосложения от потери мышц
 * @param daySpent  расход за последние RP-сутки, ккал
 * @param dayEaten  съедено за последние RP-сутки, ккал
 * @param satMult   во сколько раз сытнее порция для этого едока (перки, плохой аппетит)
 */
public record SyncPacket(boolean hunger, int thirstMode, float satiety, float hydration, int hungerStage, int thirstStage,
                         boolean poorAppetite, float[] nutrients, int fedUpMask, float weightKg, float fatPercent, float leanKg,
                         int bodyState, float balance, int trend, float muscle, float muscleFactor, float daySpent, float dayEaten, float satMult,
                         boolean nutrientsOn, boolean weightOn) {

    public static void encode(SyncPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.hunger);
        buf.writeByte(p.thirstMode);
        buf.writeFloat(p.satiety);
        buf.writeFloat(p.hydration);
        buf.writeByte(p.hungerStage);
        buf.writeByte(p.thirstStage);
        buf.writeBoolean(p.poorAppetite);
        buf.writeByte(p.nutrients.length);
        for (float v : p.nutrients) buf.writeFloat(v);
        buf.writeVarInt(p.fedUpMask);
        buf.writeFloat(p.weightKg);
        buf.writeFloat(p.fatPercent);
        buf.writeFloat(p.leanKg);
        buf.writeByte(p.bodyState);
        buf.writeFloat(p.balance);
        buf.writeByte(p.trend);
        buf.writeFloat(p.muscle);
        buf.writeFloat(p.muscleFactor);
        buf.writeFloat(p.daySpent);
        buf.writeFloat(p.dayEaten);
        buf.writeFloat(p.satMult);
        buf.writeBoolean(p.nutrientsOn);
        buf.writeBoolean(p.weightOn);
    }

    public static SyncPacket decode(FriendlyByteBuf buf) {
        boolean hunger = buf.readBoolean();
        int thirst = buf.readByte();
        float sat = buf.readFloat(), hyd = buf.readFloat();
        int hs = buf.readByte(), ts = buf.readByte();
        boolean poor = buf.readBoolean();
        float[] nu = new float[buf.readByte()];
        for (int i = 0; i < nu.length; i++) nu[i] = buf.readFloat();
        int fed = buf.readVarInt();
        float w = buf.readFloat(), fat = buf.readFloat(), lean = buf.readFloat();
        int state = buf.readByte();
        float balance = buf.readFloat();
        int trend = buf.readByte();
        float muscle = buf.readFloat(), factor = buf.readFloat(), spent = buf.readFloat(), eaten = buf.readFloat(), satMult = buf.readFloat();
        return new SyncPacket(hunger, thirst, sat, hyd, hs, ts, poor, nu, fed, w, fat, lean, state, balance, trend, muscle, factor, spent, eaten,
                satMult, buf.readBoolean(), buf.readBoolean());
    }

    public static void handle(SyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientNutrition.set(p));
        ctx.get().setPacketHandled(true);
    }
}
