package folk.sisby.surveyor.util.uints;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

public record UShort(short value) implements SingleUInts {
	public static final byte TYPE = 2;

	public static UInts ofInt(int value) {
		return new UShort((short)value);
	}

	public static UInts fromNbt(Tag nbt) {
		return new UShort(((ShortTag)nbt).shortValue());
	}

	public static UInts fromBuf(FriendlyByteBuf buf) {
		return new UShort(buf.readShort());
	}

	@Override
	public int get() {
		return this.value & 65535;
	}

	@Override
	public void writeNbt(CompoundTag nbt, String key) {
		nbt.putShort(key, this.value);
	}

	@Override
	public void writeBuf(FriendlyByteBuf buf) {
		buf.writeShort(this.value);
	}

	@Override
	public int getType() {
		return 2;
	}
}
