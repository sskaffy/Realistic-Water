package me.skaffy.client.vk;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class ScratchArena {
	private static final long ALIGN = 256L;
	public static boolean enabled = true;

	private final List<VkBuf> parents = new ArrayList<>();
	private final long[] used;
	private long saved;

	public ScratchArena(VkBuf... parents) {
		for (VkBuf p : parents) {
			if (p != null && p.ownsMemory()) {
				this.parents.add(p);
			}
		}
		this.used = new long[this.parents.size()];
	}

	public @Nullable VkBuf take(long bytes) {
		if (!enabled) {
			return null;
		}
		for (int i = 0; i < this.parents.size(); i++) {
			VkBuf parent = this.parents.get(i);
			long at = (this.used[i] + ALIGN - 1L) & ~(ALIGN - 1L);
			if (at + bytes > parent.size) {
				continue;
			}
			try {
				VkBuf alias = VkBuf.alias(parent, at, bytes);
				this.used[i] = at + alias.size;
				this.saved += alias.size;
				return alias;
			} catch (IllegalArgumentException e) {
			}
		}
		return null;
	}

	public VkBuf takeOrDevice(long bytes) {
		VkBuf b = this.take(bytes);
		return b != null ? b : VkBuf.device(bytes, 0);
	}

	public long[] mark() {
		long[] m = java.util.Arrays.copyOf(this.used, this.used.length + 1);
		m[this.used.length] = this.saved;
		return m;
	}

	public void reset(long[] mark) {
		System.arraycopy(mark, 0, this.used, 0, this.used.length);
		this.saved = mark[this.used.length];
	}

	public long savedBytes() {
		return this.saved;
	}
}
