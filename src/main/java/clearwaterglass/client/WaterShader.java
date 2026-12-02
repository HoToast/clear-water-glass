package clearwaterglass.client;

import clearwaterglass.ClearWaterGlass;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;

final class WaterShader {
    private static final ResourceLocation NAME = new ResourceLocation(ClearWaterGlass.MOD_ID, "window_water");
    private static final String TERRAIN_PATH = "shaders/core/rendertype_translucent";
    private static final ResourceLocation JSON = new ResourceLocation(ClearWaterGlass.MOD_ID, "shaders/core/window_water.json");
    private static final ResourceLocation VERTEX = new ResourceLocation(ClearWaterGlass.MOD_ID, "shaders/core/window_water.vsh");
    private static final ResourceLocation FRAGMENT = new ResourceLocation(ClearWaterGlass.MOD_ID, "shaders/core/window_water.fsh");
    private static final String MAIN = "void main() {";

    private static final String VERTEX_PATCH = """

            out vec3 windowWaterPosition;

            void main() {
                clearWaterGlassVanillaMain();
                windowWaterPosition = Position + ChunkOffset;
            }
            """;

    private static final String FRAGMENT_PATCH = """

            uniform sampler2D GlassDepth;
            uniform usampler2D WetPaneCell;
            uniform vec2 GlassViewportOrigin;
            uniform vec3 AnchorOffset;
            uniform vec4 WaterStillUV;
            uniform vec4 WaterFlowUV;
            uniform vec4 WaterOverlayUV;
            uniform float WindowWaterOpacity;
            in vec3 windowWaterPosition;

            bool insideWaterSprite(vec2 uv, vec4 bounds) {
                return all(greaterThanEqual(uv, bounds.xy)) && all(lessThanEqual(uv, bounds.zw));
            }

            bool belongsToWetPane(ivec2 pixel) {
                uint encodedCell = texelFetch(WetPaneCell, pixel, 0).r;
                if (encodedCell == 0u) {
                    return false;
                }
                uint cellCode = encodedCell - 1u;
                vec3 cell = vec3(cellCode & 127u, (cellCode >> 7u) & 127u, (cellCode >> 14u) & 127u) - 64.0;
                vec3 local = windowWaterPosition + AnchorOffset - cell;
                return all(greaterThanEqual(local, vec3(-0.003))) && all(lessThanEqual(local, vec3(1.003)));
            }

            void main() {
                clearWaterGlassVanillaMain();
                if (insideWaterSprite(texCoord0, WaterStillUV) ||
                    insideWaterSprite(texCoord0, WaterFlowUV) ||
                    insideWaterSprite(texCoord0, WaterOverlayUV)) {
                    ivec2 pixel = ivec2(gl_FragCoord.xy - GlassViewportOrigin);
                    float glass = texelFetch(GlassDepth, pixel, 0).r;
                    if (glass < 1.0 && (glass + 0.00000012 < gl_FragCoord.z || belongsToWetPane(pixel))) {
                        fragColor.a *= WindowWaterOpacity;
                    }
                }
            }
            """;

    private WaterShader() {}

    static Optional<ShaderInstance> create(ResourceProvider original) throws IOException {
        Resource json = original.getResourceOrThrow(new ResourceLocation(TERRAIN_PATH + ".json"));
        Resource vertex = original.getResourceOrThrow(new ResourceLocation(TERRAIN_PATH + ".vsh"));
        Resource fragment = original.getResourceOrThrow(new ResourceLocation(TERRAIN_PATH + ".fsh"));
        if (!"vanilla".equals(json.sourcePackId()) || !"vanilla".equals(vertex.sourcePackId()) ||
                !"vanilla".equals(fragment.sourcePackId())) {
            return Optional.empty();
        }

        JsonObject definition;
        try (var reader = json.openAsReader()) {
            definition = JsonParser.parseReader(reader).getAsJsonObject();
        }
        String fragmentSource = read(fragment);
        String vertexSource = read(vertex);
        if (!fragmentSource.contains(MAIN) || !fragmentSource.contains("in vec2 texCoord0;") ||
                !fragmentSource.contains("out vec4 fragColor;") || !vertexSource.contains(MAIN) ||
                !vertexSource.contains("uniform vec3 ChunkOffset;")) {
            return Optional.empty();
        }

        definition.addProperty("vertex", NAME.toString());
        definition.addProperty("fragment", NAME.toString());
        addSampler(definition, "GlassDepth");
        addSampler(definition, "WetPaneCell");
        JsonArray uniforms = definition.getAsJsonArray("uniforms");
        addUniform(uniforms, "GlassViewportOrigin", 0, 0);
        addUniform(uniforms, "AnchorOffset", 0, 0, 0);
        addUniform(uniforms, "WaterStillUV", 2, 2, -1, -1);
        addUniform(uniforms, "WaterFlowUV", 2, 2, -1, -1);
        addUniform(uniforms, "WaterOverlayUV", 2, 2, -1, -1);
        addUniform(uniforms, "WindowWaterOpacity", 1);

        Resource modifiedJson = utf8(json, definition.toString());
        Resource modifiedVertex = utf8(vertex, wrap(vertexSource, VERTEX_PATCH));
        Resource modifiedFragment = utf8(fragment, wrap(fragmentSource, FRAGMENT_PATCH));
        ResourceProvider provider = id -> {
            if (id.equals(JSON)) {
                return Optional.of(modifiedJson);
            }
            if (id.equals(VERTEX)) {
                return Optional.of(modifiedVertex);
            }
            if (id.equals(FRAGMENT)) {
                return Optional.of(modifiedFragment);
            }
            return original.getResource(id);
        };
        return Optional.of(new ShaderInstance(provider, NAME, DefaultVertexFormat.BLOCK));
    }

    private static String read(Resource resource) throws IOException {
        try (var stream = resource.open()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String wrap(String source, String addition) {
        return source.replace(MAIN, "void clearWaterGlassVanillaMain() {") + addition;
    }

    private static void addSampler(JsonObject definition, String name) {
        JsonObject sampler = new JsonObject();
        sampler.addProperty("name", name);
        definition.getAsJsonArray("samplers").add(sampler);
    }

    private static Resource utf8(Resource source, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        return new Resource(source.source(), () -> new ByteArrayInputStream(bytes));
    }

    private static void addUniform(JsonArray uniforms, String name, float... values) {
        JsonObject uniform = new JsonObject();
        uniform.addProperty("name", name);
        uniform.addProperty("type", "float");
        uniform.addProperty("count", values.length);
        JsonArray array = new JsonArray();
        for (float value : values) {
            array.add(value);
        }
        uniform.add("values", array);
        uniforms.add(uniform);
    }
}
