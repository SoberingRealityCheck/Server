package folk.sisby.surveyor.packet;

import com.google.common.collect.Table;
import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.util.RegionPos;
import java.util.BitSet;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Sent just before the known terrain: chunks the client only has FarSurvey guesses of. */
public record C2SKnownGuessesPacket(Table<ResourceKey<Level>, RegionPos, BitSet> chunks) implements C2SPacket {
	public static final Type<C2SKnownGuessesPacket> ID = new Type(Surveyor.id("known_guesses"));
	public static final StreamCodec<RegistryFriendlyByteBuf, C2SKnownGuessesPacket> CODEC = SurveyorPacketCodecs.TERRAIN_KEYS
		.map(C2SKnownGuessesPacket::new, C2SKnownGuessesPacket::chunks);

	public Type<C2SKnownGuessesPacket> type() {
		return ID;
	}
}
