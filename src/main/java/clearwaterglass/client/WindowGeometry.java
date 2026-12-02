package clearwaterglass.client;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

final class WindowGeometry {
    static final int SECTION_RADIUS = 2;
    static final int FLOATS_PER_VERTEX = 4;
    private static final int MAX_FLOATS = 288_000 * FLOATS_PER_VERTEX;
    private static final int[] BOX_TRIANGLES = {
        0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6,
        0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3,
        0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5
    };

    private WindowGeometry() {}

    static boolean isWindow(BlockState state) {
        return state.is(Blocks.GLASS) || state.is(Blocks.GLASS_PANE) ||
                state.getBlock() instanceof StainedGlassBlock || state.getBlock() instanceof StainedGlassPaneBlock;
    }

    static float[] collect(ClientLevel level, int centerX, int centerY, int centerZ) {
        FloatArrayList vertices = new FloatArrayList();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int firstY = Math.max(level.getMinSection(), centerY - SECTION_RADIUS);
        int lastY = Math.min(level.getMaxSection() - 1, centerY + SECTION_RADIUS);

        for (int sectionZ = centerZ - SECTION_RADIUS; sectionZ <= centerZ + SECTION_RADIUS; sectionZ++) {
            for (int sectionX = centerX - SECTION_RADIUS; sectionX <= centerX + SECTION_RADIUS; sectionX++) {
                LevelChunk chunk = level.getChunkSource().getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                for (int sectionY = firstY; sectionY <= lastY; sectionY++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
                    if (!section.maybeHas(WindowGeometry::isWindow)) {
                        continue;
                    }
                    addSection(vertices, level, section, pos, sectionX, sectionY, sectionZ, centerX, centerY, centerZ);
                    if (vertices.size() > MAX_FLOATS) {
                        return new float[0];
                    }
                }
            }
        }
        return vertices.toFloatArray();
    }

    private static void addSection(FloatArrayList vertices, ClientLevel level, LevelChunkSection section,
            BlockPos.MutableBlockPos pos, int sectionX, int sectionY, int sectionZ, int centerX, int centerY, int centerZ) {
        int worldX = SectionPos.sectionToBlockCoord(sectionX);
        int worldY = SectionPos.sectionToBlockCoord(sectionY);
        int worldZ = SectionPos.sectionToBlockCoord(sectionZ);
        int offsetX = SectionPos.sectionToBlockCoord(sectionX - centerX);
        int offsetY = SectionPos.sectionToBlockCoord(sectionY - centerY);
        int offsetZ = SectionPos.sectionToBlockCoord(sectionZ - centerZ);

        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (!isWindow(state)) {
                        continue;
                    }
                    pos.set(worldX + x, worldY + y, worldZ + z);
                    int blockX = offsetX + x;
                    int blockY = offsetY + y;
                    int blockZ = offsetZ + z;
                    // Section-relative coordinates fit in seven bits per axis. Zero identifies dry glass.
                    int wetCell = state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
                            ? 1 + ((blockX + 64) | (blockY + 64) << 7 | (blockZ + 64) << 14) : 0;
                    state.getShape(level, pos).forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> addBox(vertices,
                            (float) minX + blockX, (float) minY + blockY, (float) minZ + blockZ,
                            (float) maxX + blockX, (float) maxY + blockY, (float) maxZ + blockZ, wetCell));
                    if (vertices.size() > MAX_FLOATS) {
                        return;
                    }
                }
            }
        }
    }

    private static void addBox(FloatArrayList vertices, float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ, int wetCell) {
        for (int corner : BOX_TRIANGLES) {
            vertices.add((corner & 1) == 0 ? minX : maxX);
            vertices.add((corner & 2) == 0 ? minY : maxY);
            vertices.add((corner & 4) == 0 ? minZ : maxZ);
            vertices.add(wetCell);
        }
    }
}
