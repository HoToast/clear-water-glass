package clearwaterglass;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(ClearWaterGlass.MOD_ID)
public final class ClearWaterGlass {
    public static final String MOD_ID = "clear_water_glass";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.DoubleValue WATER_OPACITY;

    private static final ForgeConfigSpec CLIENT_SPEC;

    static {
        ForgeConfigSpec.Builder config = new ForgeConfigSpec.Builder();
        ENABLED = config.comment("Clear water viewed through nearby glass.")
                .define("enabled", true);
        WATER_OPACITY = config.comment("Water opacity relative to vanilla when viewed through glass. 1.0 is vanilla.")
                .defineInRange("waterOpacity", 0.4, 0.0, 1.0);
        CLIENT_SPEC = config.build();
    }

    public ClearWaterGlass() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC);
    }
}
