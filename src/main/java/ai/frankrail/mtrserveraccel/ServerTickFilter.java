package ai.frankrail.mtrserveraccel;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.util.math.BlockPos;
import org.mtr.mapping.mapper.BlockEntityExtension;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class ServerTickFilter {

	private static final ConcurrentHashMap<BlockEntityType<?>, Boolean> CACHE = new ConcurrentHashMap<>();
	private static final AtomicInteger SKIPPED_TYPES = new AtomicInteger();
	private static final AtomicInteger KEPT_TYPES = new AtomicInteger();

	private ServerTickFilter() {
	}

	public static boolean needsServerTick(BlockEntityType<?> type, BlockState state) {
		final Boolean cached = CACHE.get(type);
		if (cached != null) {
			return cached;
		}
		final boolean result = probe(type, state);
		final Boolean prev = CACHE.putIfAbsent(type, result);
		if (prev == null) {
			if (result) {
				KEPT_TYPES.incrementAndGet();
			} else {
				SKIPPED_TYPES.incrementAndGet();
			}
		}
		return result;
	}

	private static boolean probe(BlockEntityType<?> type, BlockState state) {
		try {
			final BlockEntity be = type.instantiate(BlockPos.ORIGIN, state);
			if (be == null) {
				return true;
			}
			if (!(be instanceof BlockEntityExtension)) {
				return true;
			}
			final Class<?> cls = be.getClass();
			final Method tickMethod = cls.getMethod("blockEntityTick");
			if (tickMethod.getDeclaringClass() == BlockEntityExtension.class) {
				MtrServerAccel.LOGGER.debug("[mtr-server-accel] Skipping no-op server ticker for {}", cls.getName());
				return false;
			}
			// Verified client-only blockEntityTick: only calls updateSoundSource when world.isClient()
			if ("org.mtr.mod.block.BlockTactileMap$BlockEntity".equals(cls.getName())) {
				MtrServerAccel.LOGGER.info("[mtr-server-accel] Skipping client-only server ticker for {}", cls.getName());
				return false;
			}
			MtrServerAccel.LOGGER.info("[mtr-server-accel] Keeping active server ticker for {} (declared in {})",
					cls.getName(), tickMethod.getDeclaringClass().getName());
			return true;
		} catch (Throwable t) {
			MtrServerAccel.LOGGER.warn("[mtr-server-accel] Failed to probe BlockEntityType {}, keeping ticker: {}", type, t.toString());
			return true;
		}
	}

	public static int getSkippedTypeCount() {
		return SKIPPED_TYPES.get();
	}

	public static int getKeptTypeCount() {
		return KEPT_TYPES.get();
	}
}
