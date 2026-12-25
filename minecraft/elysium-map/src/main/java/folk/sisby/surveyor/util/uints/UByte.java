package folk.sisby.surveyor.util.uints;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

public record UByte(byte value) implements SingleUInts {
	public static final byte TYPE = 1;

	public static UInts ofInt(int value) {
		return new UByte((byte)value);
	}

	public static UInts fromNbt(Tag nbt) {
		return new UByte(((ByteTag)nbt).byteValue());
	}

	public static UInts fromBuf(FriendlyByteBuf buf) {
		return new UByte(buf.readByte());
	}

	@Override
	public int get() {
		return this.value & 0xFF;
	}

	@Override
	public void writeNbt(CompoundTag nbt, String key) {
		nbt.putByte(key, this.value);
	}

	@Override
	public void writeBuf(FriendlyByteBuf buf) {
		buf.writeByte(this.value);
	}

	@Override
	public int getType() {
		return 1;
	}
}
