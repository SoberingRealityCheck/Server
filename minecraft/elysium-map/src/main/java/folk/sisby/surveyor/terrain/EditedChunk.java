package folk.sisby.surveyor.terrain;

/** Whether any block of a loaded chunk has changed since it was loaded (MixinLevelChunk). */
public interface EditedChunk {
	boolean elysium$edited();
}
