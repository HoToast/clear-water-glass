package clearwaterglass.client;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

final class GlassDepthMask implements AutoCloseable {
    private static final String VERTEX_SHADER = """
            #version 150
            in vec3 Position;
            in float WetCell;
            uniform mat4 Transform;
            flat out uint cell;
            void main() {
                gl_Position = Transform * vec4(Position, 1.0);
                cell = uint(WetCell);
            }
            """;
    private static final String FRAGMENT_SHADER = """
            #version 150
            flat in uint cell;
            out uint wetCell;
            void main() {
                wetCell = cell;
            }
            """;

    private final Matrix4f lastTransform = new Matrix4f();
    private final Matrix4f transform = new Matrix4f();
    private int program;
    private int transformUniform;
    private int vao;
    private int vertices;
    private int vertexCount;
    private int framebuffer;
    private int depth;
    private int wetPane;
    private int width;
    private int height;
    private int originX;
    private int originY;
    private boolean valid;

    void upload(float[] positions) {
        vertexCount = positions.length / WindowGeometry.FLOATS_PER_VERTEX;
        valid = false;
        if (vertexCount == 0) {
            return;
        }
        if (program == 0) {
            program = createProgram();
            transformUniform = glGetUniformLocation(program, "Transform");
            vao = glGenVertexArrays();
            vertices = glGenBuffers();
        }

        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        try {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vertices);
            glBufferData(GL_ARRAY_BUFFER, positions, GL_DYNAMIC_DRAW);
            int stride = WindowGeometry.FLOATS_PER_VERTEX * Float.BYTES;
            glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L);
            glVertexAttribPointer(1, 1, GL_FLOAT, false, stride, 3L * Float.BYTES);
            glEnableVertexAttribArray(0);
            glEnableVertexAttribArray(1);
        } finally {
            glBindVertexArray(oldVao);
            glBindBuffer(GL_ARRAY_BUFFER, oldBuffer);
        }
    }

    boolean render(Matrix4f modelView, Matrix4f projection, float x, float y, float z) {
        if (vertexCount == 0) {
            return false;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            originX = viewport.get(0);
            originY = viewport.get(1);
            int viewportWidth = viewport.get(2);
            int viewportHeight = viewport.get(3);
            if (viewportWidth < 1 || viewportHeight < 1) {
                return false;
            }
            if (width != viewportWidth || height != viewportHeight) {
                resize(viewportWidth, viewportHeight);
            }

            projection.mul(modelView, transform).translate(x, y, z);
            if (!valid || !lastTransform.equals(transform)) {
                draw(stack, viewport);
                lastTransform.set(transform);
                valid = true;
            }
        }
        return true;
    }

    private void resize(int newWidth, int newHeight) {
        if (framebuffer == 0) {
            framebuffer = glGenFramebuffers();
            depth = glGenTextures();
            wetPane = glGenTextures();
        }
        int oldDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int oldRead = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int oldUnpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        try {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            allocateTexture(depth, GL_DEPTH_COMPONENT24, GL_DEPTH_COMPONENT, newWidth, newHeight);
            allocateTexture(wetPane, GL_R32UI, GL_RED_INTEGER, newWidth, newHeight);

            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, wetPane, 0);
            glDrawBuffer(GL_COLOR_ATTACHMENT0);
            glReadBuffer(GL_NONE);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Unable to create a glass depth framebuffer");
            }
            width = newWidth;
            height = newHeight;
            valid = false;
        } finally {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, oldDraw);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, oldRead);
            glBindTexture(GL_TEXTURE_2D, oldTexture);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, oldUnpack);
        }
    }

    private static void allocateTexture(int texture, int internalFormat, int format, int width, int height) {
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, internalFormat, width, height, 0, format, GL_UNSIGNED_INT, 0L);
    }

    private void draw(MemoryStack stack, IntBuffer viewport) {
        int oldDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldDepthFunction = glGetInteger(GL_DEPTH_FUNC);
        boolean oldDepthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        boolean oldDepthTest = glIsEnabled(GL_DEPTH_TEST);
        boolean oldCull = glIsEnabled(GL_CULL_FACE);
        boolean oldScissor = glIsEnabled(GL_SCISSOR_TEST);
        boolean oldOffset = glIsEnabled(GL_POLYGON_OFFSET_FILL);
        boolean oldBlend = glIsEnabled(GL_BLEND);
        ByteBuffer colorMask = stack.malloc(4);
        glGetBooleanv(GL_COLOR_WRITEMASK, colorMask);
        try {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glViewport(0, 0, width, height);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_CULL_FACE);
            glDisable(GL_POLYGON_OFFSET_FILL);
            glDisable(GL_BLEND);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LESS);
            glDepthMask(true);
            glColorMask(true, true, true, true);
            glClearBufferfv(GL_DEPTH, 0, stack.floats(1.0F, 0.0F, 0.0F, 0.0F));
            glClearBufferuiv(GL_COLOR, 0, stack.ints(0, 0, 0, 0));
            glUseProgram(program);
            glUniformMatrix4fv(transformUniform, false, transform.get(stack.mallocFloat(16)));
            glBindVertexArray(vao);
            glDrawArrays(GL_TRIANGLES, 0, vertexCount);
        } finally {
            glBindVertexArray(oldVao);
            glUseProgram(oldProgram);
            glDepthMask(oldDepthWrite);
            glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
            glDepthFunc(oldDepthFunction);
            restore(GL_DEPTH_TEST, oldDepthTest);
            restore(GL_CULL_FACE, oldCull);
            restore(GL_SCISSOR_TEST, oldScissor);
            restore(GL_POLYGON_OFFSET_FILL, oldOffset);
            restore(GL_BLEND, oldBlend);
            glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, oldDraw);
        }
    }

    private static void restore(int state, boolean enabled) {
        if (enabled) {
            glEnable(state);
        } else {
            glDisable(state);
        }
    }

    private static int createProgram() {
        int vertex = compile(GL_VERTEX_SHADER, VERTEX_SHADER);
        try {
            int fragment = compile(GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
            try {
                int result = glCreateProgram();
                glAttachShader(result, vertex);
                glAttachShader(result, fragment);
                glBindAttribLocation(result, 0, "Position");
                glBindAttribLocation(result, 1, "WetCell");
                glLinkProgram(result);
                if (glGetProgrami(result, GL_LINK_STATUS) == GL_FALSE) {
                    String error = glGetProgramInfoLog(result);
                    glDeleteProgram(result);
                    throw new IllegalStateException(error);
                }
                return result;
            } finally {
                glDeleteShader(fragment);
            }
        } finally {
            glDeleteShader(vertex);
        }
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(error);
        }
        return shader;
    }

    int depthTexture() { return depth; }
    int wetPaneTexture() { return wetPane; }
    int originX() { return originX; }
    int originY() { return originY; }

    @Override
    public void close() {
        glDeleteFramebuffers(framebuffer);
        glDeleteTextures(depth);
        glDeleteTextures(wetPane);
        glDeleteBuffers(vertices);
        glDeleteVertexArrays(vao);
        glDeleteProgram(program);
        framebuffer = depth = wetPane = vertices = vao = program = 0;
        width = height = vertexCount = 0;
        valid = false;
    }
}
