package faygolover.rpculinary.network;

import faygolover.rpculinary.client.ClientNutrition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Карта пациента — Диетологу после осмотра (Вес 2.0, docs/08 §3.5): по ней подсказка у еды показывает «для него»
 * (клавиша Alt). Без пула, границ и скорости — только то, что нужно для совета.
 *
 * @param satiety   шкала сытости пациента в долях
 * @param nutrients запасы Б, Ж, У, витаминов
 * @param balance   стадия баланса −1…+1
 * @param daySpent  расход пациента за RP-сутки, ккал
 * @param satMult   во сколько раз сытнее ему порция (перки, плохой аппетит)
 * @param reason    почему сытность другая: ключ перевода причины или пусто
 */
public record PatientCardPacket(UUID patient, String name, float satiety, float[] nutrients, float balance, float daySpent, float satMult,
                                String reason) {

    public static void encode(PatientCardPacket p, FriendlyByteBuf buf) {
        buf.writeUUID(p.patient);
        buf.writeUtf(p.name, 64);
        buf.writeFloat(p.satiety);
        buf.writeByte(p.nutrients.length);
        for (float v : p.nutrients) buf.writeFloat(v);
        buf.writeFloat(p.balance);
        buf.writeFloat(p.daySpent);
        buf.writeFloat(p.satMult);
        buf.writeUtf(p.reason, 96);
    }

    public static PatientCardPacket decode(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        String name = buf.readUtf(64);
        float sat = buf.readFloat();
        float[] nu = new float[buf.readByte()];
        for (int i = 0; i < nu.length; i++) nu[i] = buf.readFloat();
        return new PatientCardPacket(id, name, sat, nu, buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readUtf(96));
    }

    public static void handle(PatientCardPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientNutrition.setPatient(p));
        ctx.get().setPacketHandled(true);
    }
}
