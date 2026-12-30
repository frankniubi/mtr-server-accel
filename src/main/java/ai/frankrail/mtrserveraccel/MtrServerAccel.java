package ai.frankrail.mtrserveraccel;

import net.fabricmc.api.DedicatedServerModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MtrServerAccel implements DedicatedServerModInitializer {

	public static final Logger LOGGER = LoggerFactory.getLogger("mtrserveraccel");

	public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("mtrserveraccel.enabled", "true"));
	public static final boolean SKIP_NOOP_BE_TICKERS = ENABLED && !"false".equalsIgnoreCase(System.getProperty("mtrserveraccel.skipNoopBlockEntities", "true"));

	@Override
	public void onInitializeServer() {
		LOGGER.info("[mtr-server-accel] Initialized (enabled={}, skipNoopBlockEntities={})", ENABLED, SKIP_NOOP_BE_TICKERS);
	}
}
