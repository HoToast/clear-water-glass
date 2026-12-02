package clearwaterglass.qa;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/** Runs only in the isolated fixture world, never in the release JAR. */
@Mod("clear_water_glass_qa")
@Mod.EventBusSubscriber(modid = "clear_water_glass_qa", value = Dist.CLIENT)
public final class VisualCapture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<String> STANDARD = List.of("01_glass", "02_panes", "02_panes_wet", "03_stained", "04_layers",
            "05_large", "06_fish", "07_open", "08_submerged", "09_window", "10_warm", "10_swamp",
            "rapid_turn", "chunk_travel", "fast_mode", "fabulous_mode", "resource_reload");
    private static final List<String> QUICK = List.of("01_glass", "02_panes", "02_panes_wet", "05_large", "07_open", "08_submerged");
    private static final List<String> EDGES = List.of("01_glass", "open_aperture", "restored_window", "moving_edges");
    private static final boolean CONTROL_CAPTURE = Boolean.getBoolean("cwg.qa.controls");
    private static final List<String> CASES = CONTROL_CAPTURE ? List.of("07_open", "08_submerged", "resource_reload") :
            Boolean.getBoolean("cwg.qa.edges") ? EDGES :
            Boolean.getBoolean("cwg.qa.smoke") ? List.of("01_glass", "07_open") :
                    Boolean.getBoolean("cwg.qa.quick") ? QUICK : STANDARD;
    private static final List<Double> FRAMES = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>(List.of(
            "scene,frames,mean_fps,p50_ms,p95_ms,p99_ms,chunks_start,chunks_end"));
    private static int warmup;
    private static int caseIndex;
    private static int age;
    private static long previousFrame;
    private static boolean sampling;
    private static String pendingScreenshot;
    private static String chunksAtStart;
    private static CompletableFuture<Void> reload;

    public VisualCapture() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !Boolean.getBoolean("cwg.qa.capture")) {
            return;
        }
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || game.level == null || game.getSingleplayerServer() == null || warmup++ < 40) {
            return;
        }
        if (caseIndex >= CASES.size()) {
            if (++age == 30) {
                writeResults(game);
                game.stop();
            }
            return;
        }

        String scene = CASES.get(caseIndex);
        if (age == 0) {
            start(game, scene);
        }
        if (reload != null && (!reload.isDone() || game.getOverlay() != null)) {
            age = 1;
            return;
        }
        if (reload != null && reload.isCompletedExceptionally()) {
            LOGGER.error("CWG QA resource reload failed");
            game.stop();
            return;
        }
        age++;
        if (age == 10 && (scene.equals("02_panes") || scene.equals("02_panes_wet"))) {
            preparePaneFixture(game, scene.equals("02_panes_wet"));
        }
        if (scene.equals("rapid_turn")) {
            float yaw = (float) (Math.sin(age * 0.32) * 75.0);
            game.player.setYRot(yaw);
            game.player.setYHeadRot(yaw);
        }
        if (scene.equals("moving_edges") && age >= 30 && age <= 63 && age % 3 == 0) {
            float yaw = (age - 46.5F) * 1.35F;
            game.player.setYRot(yaw);
            game.player.setYHeadRot(yaw);
            pendingScreenshot = "edge-" + age + ".png";
        }
        if (scene.equals("chunk_travel") && age >= 55 && age % 30 == 0) {
            move(game, age % 60 == 0 ? "10_swamp" : "05_large");
        }
        if (age == 35 && !scene.equals("rapid_turn") && !scene.equals("chunk_travel") && !scene.equals("moving_edges")) {
            pendingScreenshot = scene + ".png";
        }
        if (age == 54) {
            FRAMES.clear();
            previousFrame = 0;
            chunksAtStart = game.levelRenderer.getChunkStatistics();
            sampling = true;
        }
        int end = scene.equals("05_large") || scene.equals("rapid_turn") || scene.equals("chunk_travel") ? 194 : 82;
        if (age >= end) {
            record(game, scene);
            caseIndex++;
            age = 0;
            reload = null;
        }
    }

    private static void start(Minecraft game, String scene) {
        game.options.hideGui = true;
        String fixture = scene;
        switch (scene) {
            case "rapid_turn", "chunk_travel" -> fixture = "05_large";
            case "02_panes_wet" -> fixture = "02_panes";
            case "open_aperture", "restored_window" -> {
                fixture = "01_glass";
                String block = scene.equals("open_aperture") ? "minecraft:barrier replace minecraft:glass" :
                        "minecraft:glass replace minecraft:barrier";
                game.player.connection.sendCommand("fill -2 84 0 2 88 0 " + block);
            }
            case "moving_edges" -> fixture = "04_layers";
            case "fast_mode", "fabulous_mode", "resource_reload" -> {
                GraphicsStatus graphics = switch (scene) {
                    case "fast_mode" -> GraphicsStatus.FAST;
                    case "fabulous_mode" -> GraphicsStatus.FABULOUS;
                    default -> GraphicsStatus.FANCY;
                };
                game.options.graphicsMode().set(graphics);
                game.levelRenderer.allChanged();
                fixture = "01_glass";
                if (scene.equals("resource_reload")) {
                    reload = game.reloadResourcePacks();
                }
            }
        }
        move(game, fixture);
        LOGGER.info("CWG QA started {}", scene);
    }

    private static void move(Minecraft game, String fixture) {
        game.player.connection.sendCommand("function cwg_qa:shot/" + fixture);
    }

    private static void preparePaneFixture(Minecraft game, boolean waterlogged) {
        var connection = game.player.connection;
        // Invisible non-occluding barriers keep the original fixture's overflow out of the sightline.
        connection.sendCommand("fill 57 82 -1 71 91 -1 minecraft:barrier");
        connection.sendCommand("fill 56 82 0 56 91 0 minecraft:barrier");
        connection.sendCommand("fill 72 82 0 72 91 0 minecraft:barrier");
        connection.sendCommand("fill 57 82 1 71 90 1 " + (waterlogged ? "minecraft:water" : "minecraft:barrier"));
        connection.sendCommand("fill 57 82 0 71 91 0 minecraft:glass_pane[east=true,west=true,waterlogged=" + waterlogged + "]");
        connection.sendCommand("fill 48 70 -9 80 93 -2 minecraft:air replace minecraft:water");
        connection.sendCommand("fill 48 70 -1 56 93 0 minecraft:air replace minecraft:water");
        connection.sendCommand("fill 72 70 -1 80 93 0 minecraft:air replace minecraft:water");
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) {
        Minecraft game = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START && CONTROL_CAPTURE && age > 4 && caseIndex < CASES.size() && game.player != null) {
            float pitch = switch (CASES.get(caseIndex)) {
                case "07_open" -> 28;
                case "08_submerged" -> 0;
                default -> 3;
            };
            game.player.setYRot(0);
            game.player.setYHeadRot(0);
            game.player.setXRot(pitch);
            game.player.yRotO = 0;
            game.player.xRotO = pitch;
        }
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (pendingScreenshot != null) {
            if (CONTROL_CAPTURE && game.player != null) {
                LOGGER.info("CWG QA camera {} at {} yaw {} pitch {}", pendingScreenshot, game.player.position(),
                        game.player.getYRot(), game.player.getXRot());
            }
            Screenshot.grab(game.gameDirectory, pendingScreenshot, game.getMainRenderTarget(), message ->
                    LOGGER.info("CWG QA screenshot: {}", message.getString()));
            pendingScreenshot = null;
        }
        if (sampling) {
            long now = System.nanoTime();
            if (previousFrame != 0) {
                FRAMES.add((now - previousFrame) / 1_000_000.0);
            }
            previousFrame = now;
        }
    }

    private static void record(Minecraft game, String scene) {
        sampling = false;
        Collections.sort(FRAMES);
        double total = FRAMES.stream().mapToDouble(Double::doubleValue).sum();
        String line = String.format(Locale.ROOT, "%s,%d,%.2f,%.3f,%.3f,%.3f,\"%s\",\"%s\"", scene,
                FRAMES.size(), total > 0 ? 1000 * FRAMES.size() / total : 0,
                percentile(0.5), percentile(0.95), percentile(0.99), chunksAtStart,
                game.levelRenderer.getChunkStatistics());
        RESULTS.add(line);
        LOGGER.info("CWG QA measured {}", line);
    }

    private static double percentile(double quantile) {
        int index = (int) Math.ceil(FRAMES.size() * quantile) - 1;
        return index >= 0 ? FRAMES.get(index) : 0;
    }

    private static void writeResults(Minecraft game) {
        try {
            Files.write(game.gameDirectory.toPath().resolve("measurements.csv"), RESULTS);
            LOGGER.info("CWG QA completed {} scenarios", CASES.size());
        } catch (IOException error) {
            LOGGER.error("CWG QA results could not be written", error);
        }
    }
}
