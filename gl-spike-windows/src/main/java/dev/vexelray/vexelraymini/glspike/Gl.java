package dev.vexelray.vexelraymini.glspike;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;

/**
 * Just enough OpenGL 3.3 core, through FFM, for the spike: a context on a window's HWND and the calls that draw one
 * canvas batch. Names and numbers are the GL spec's. Not a binding to keep: what a GL backend needs is decided by the
 * spike, then generated or written properly.
 */
final class Gl {

    static final int VENDOR = 0x1F00, RENDERER = 0x1F01, VERSION = 0x1F02;
    static final int TEXTURE_2D = 0x0DE1, TEXTURE_BUFFER = 0x8C2A, TEXTURE0 = 0x84C0;
    static final int R8 = 0x8229, R32F = 0x822E, RGBA8 = 0x8058, RED = 0x1903, RGBA = 0x1908;
    static final int UNSIGNED_BYTE = 0x1401, FLOAT = 0x1406;
    static final int TEXTURE_MIN_FILTER = 0x2801, TEXTURE_MAG_FILTER = 0x2800, LINEAR = 0x2601;
    static final int TEXTURE_WRAP_S = 0x2802, TEXTURE_WRAP_T = 0x2803, CLAMP_TO_EDGE = 0x812F;
    static final int UNPACK_ALIGNMENT = 0x0CF5, PACK_ALIGNMENT = 0x0D05;
    static final int ARRAY_BUFFER = 0x8892, STATIC_DRAW = 0x88E4;
    static final int VERTEX_SHADER = 0x8B31, FRAGMENT_SHADER = 0x8B30;
    static final int COMPILE_STATUS = 0x8B81, LINK_STATUS = 0x8B82, INFO_LOG_LENGTH = 0x8B84;
    static final int FRAMEBUFFER = 0x8D40, READ_FRAMEBUFFER = 0x8CA8, DRAW_FRAMEBUFFER = 0x8CA9;
    static final int COLOR_ATTACHMENT0 = 0x8CE0, FRAMEBUFFER_COMPLETE = 0x8CD5;
    static final int COLOR_BUFFER_BIT = 0x4000, BLEND = 0x0BE2, SRC_ALPHA = 0x0302, ONE_MINUS_SRC_ALPHA = 0x0303;
    static final int TRIANGLES = 0x0004, NEAREST = 0x2600;

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena LIBS = Arena.global();
    private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32", LIBS);
    private static final SymbolLookup GDI32 = SymbolLookup.libraryLookup("gdi32", LIBS);
    private static final SymbolLookup OPENGL32 = SymbolLookup.libraryLookup("opengl32", LIBS);

    private static final MethodHandle GET_PROC = export(OPENGL32, "wglGetProcAddress",
            FunctionDescriptor.of(ADDRESS, ADDRESS));

    final MemorySegment dc;
    private final Arena arena = Arena.ofConfined();
    private final MethodHandle swapBuffers = export(GDI32, "SwapBuffers", FunctionDescriptor.of(JAVA_INT, ADDRESS));

    private Gl(MemorySegment dc) {
        this.dc = dc;
    }

    /**
     * A 3.3 core context on {@code hwnd}, current on this thread. The window's pixel format is set here, which a
     * window allows once: this window draws with GL from now on. The context is made before the instance, whose
     * fields take their entry points from it.
     */
    static Gl on(long hwnd) throws Throwable {
        Arena arena = Arena.global();
        MemorySegment window = MemorySegment.ofAddress(hwnd);
        MemorySegment dc = (MemorySegment) export(USER32, "GetDC", FunctionDescriptor.of(ADDRESS, ADDRESS))
                .invokeExact(window);
        MemorySegment pfd = arena.allocate(40);
        pfd.set(JAVA_SHORT, 0, (short) 40);
        pfd.set(JAVA_SHORT, 2, (short) 1);
        pfd.set(JAVA_INT, 4, 0x4 | 0x20 | 0x1);   // DRAW_TO_WINDOW | SUPPORT_OPENGL | DOUBLEBUFFER
        pfd.set(JAVA_BYTE, 9, (byte) 32);
        int format = (int) export(GDI32, "ChoosePixelFormat", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS))
                .invokeExact(dc, pfd);
        check((int) export(GDI32, "SetPixelFormat", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS))
                .invokeExact(dc, format, pfd) != 0, "SetPixelFormat");
        MethodHandle makeCurrent = export(OPENGL32, "wglMakeCurrent", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
        // A legacy context first, only to be current while asking for wglCreateContextAttribsARB.
        MemorySegment legacy = (MemorySegment) export(OPENGL32, "wglCreateContext",
                FunctionDescriptor.of(ADDRESS, ADDRESS)).invokeExact(dc);
        check((int) makeCurrent.invokeExact(dc, legacy) != 0, "wglMakeCurrent (legacy)");
        MemorySegment attribs = arena.allocateFrom(JAVA_INT, 0x2091, 3, 0x2092, 3, 0x9126, 0x1, 0);
        MemorySegment context = (MemorySegment) proc("wglCreateContextAttribsARB",
                FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, ADDRESS)).invokeExact(dc, MemorySegment.NULL, attribs);
        check(context.address() != 0, "a 3.3 core context");
        check((int) makeCurrent.invokeExact(dc, context) != 0, "wglMakeCurrent (3.3 core)");
        int deleted = (int) export(OPENGL32, "wglDeleteContext", FunctionDescriptor.of(JAVA_INT, ADDRESS))
                .invokeExact(legacy);
        return new Gl(dc);
    }

    // --- GL 1.1, exported by opengl32 ---

    private static final MethodHandle GET_STRING = export(OPENGL32, "glGetString", FunctionDescriptor.of(ADDRESS, JAVA_INT));
    private static final MethodHandle VIEWPORT = export(OPENGL32, "glViewport",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT));
    private static final MethodHandle CLEAR_COLOR = export(OPENGL32, "glClearColor",
            FunctionDescriptor.ofVoid(JAVA_FLOAT, JAVA_FLOAT, JAVA_FLOAT, JAVA_FLOAT));
    private static final MethodHandle CLEAR = export(OPENGL32, "glClear", FunctionDescriptor.ofVoid(JAVA_INT));
    private static final MethodHandle ENABLE = export(OPENGL32, "glEnable", FunctionDescriptor.ofVoid(JAVA_INT));
    private static final MethodHandle BLEND_FUNC = export(OPENGL32, "glBlendFunc",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private static final MethodHandle DRAW_ARRAYS = export(OPENGL32, "glDrawArrays",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT));
    private static final MethodHandle READ_PIXELS = export(OPENGL32, "glReadPixels",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS));
    private static final MethodHandle PIXEL_STORE = export(OPENGL32, "glPixelStorei",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private static final MethodHandle GEN_TEXTURES = export(OPENGL32, "glGenTextures",
            FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS));
    private static final MethodHandle BIND_TEXTURE = export(OPENGL32, "glBindTexture",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private static final MethodHandle TEX_IMAGE_2D = export(OPENGL32, "glTexImage2D", FunctionDescriptor.ofVoid(
            JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS));
    private static final MethodHandle TEX_PARAMETER = export(OPENGL32, "glTexParameteri",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT));
    private static final MethodHandle FINISH = export(OPENGL32, "glFinish", FunctionDescriptor.ofVoid());
    private static final MethodHandle GET_ERROR = export(OPENGL32, "glGetError", FunctionDescriptor.of(JAVA_INT));

    String string(int name) throws Throwable {
        return ((MemorySegment) GET_STRING.invokeExact(name)).reinterpret(512).getString(0);
    }

    void viewport(int w, int h) throws Throwable {
        VIEWPORT.invokeExact(0, 0, w, h);
    }

    void clear(float r, float g, float b) throws Throwable {
        CLEAR_COLOR.invokeExact(r, g, b, 1f);
        CLEAR.invokeExact(COLOR_BUFFER_BIT);
    }

    void blend() throws Throwable {
        ENABLE.invokeExact(BLEND);
        BLEND_FUNC.invokeExact(SRC_ALPHA, ONE_MINUS_SRC_ALPHA);
    }

    void drawTriangles(int first, int count) throws Throwable {
        DRAW_ARRAYS.invokeExact(TRIANGLES, first, count);
    }

    /** The bound read framebuffer's RGBA, bottom row first, as GL keeps it. */
    byte[] readPixels(int w, int h) throws Throwable {
        PIXEL_STORE.invokeExact(PACK_ALIGNMENT, 1);
        try (Arena a = Arena.ofConfined()) {
            MemorySegment out = a.allocate((long) w * h * 4);
            READ_PIXELS.invokeExact(0, 0, w, h, RGBA, UNSIGNED_BYTE, out);
            return out.toArray(JAVA_BYTE);
        }
    }

    void finish() throws Throwable {
        FINISH.invokeExact();
    }

    int error() throws Throwable {
        return (int) GET_ERROR.invokeExact();
    }

    /** A 2D texture of {@code channels} (1 or 4) bytes per texel, linear and clamped, as the canvas samples. */
    int texture(int w, int h, int channels, byte[] texels) throws Throwable {
        int t = gen(GEN_TEXTURES);
        BIND_TEXTURE.invokeExact(TEXTURE_2D, t);
        PIXEL_STORE.invokeExact(UNPACK_ALIGNMENT, 1);
        try (Arena a = Arena.ofConfined()) {
            MemorySegment data = texels == null ? MemorySegment.NULL : a.allocateFrom(JAVA_BYTE, texels);
            TEX_IMAGE_2D.invokeExact(TEXTURE_2D, 0, channels == 1 ? R8 : RGBA8, w, h, 0, channels == 1 ? RED : RGBA,
                    UNSIGNED_BYTE, data);
        }
        TEX_PARAMETER.invokeExact(TEXTURE_2D, TEXTURE_MIN_FILTER, LINEAR);
        TEX_PARAMETER.invokeExact(TEXTURE_2D, TEXTURE_MAG_FILTER, LINEAR);
        TEX_PARAMETER.invokeExact(TEXTURE_2D, TEXTURE_WRAP_S, CLAMP_TO_EDGE);
        TEX_PARAMETER.invokeExact(TEXTURE_2D, TEXTURE_WRAP_T, CLAMP_TO_EDGE);
        return t;
    }

    void bindTexture(int unit, int target, int texture) throws Throwable {
        ACTIVE_TEXTURE.invokeExact(TEXTURE0 + unit);
        BIND_TEXTURE.invokeExact(target, texture);
    }

    // --- GL 1.3 and later, from the context ---

    private final MethodHandle ACTIVE_TEXTURE = proc("glActiveTexture", FunctionDescriptor.ofVoid(JAVA_INT));
    private final MethodHandle GEN_BUFFERS = proc("glGenBuffers", FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS));
    private final MethodHandle BIND_BUFFER = proc("glBindBuffer", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private final MethodHandle BUFFER_DATA = proc("glBufferData",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_LONG, ADDRESS, JAVA_INT));
    private final MethodHandle TEX_BUFFER = proc("glTexBuffer", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT));
    private final MethodHandle GEN_VERTEX_ARRAYS = proc("glGenVertexArrays", FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS));
    private final MethodHandle BIND_VERTEX_ARRAY = proc("glBindVertexArray", FunctionDescriptor.ofVoid(JAVA_INT));
    private final MethodHandle ENABLE_ATTRIB = proc("glEnableVertexAttribArray", FunctionDescriptor.ofVoid(JAVA_INT));
    private final MethodHandle ATTRIB_POINTER = proc("glVertexAttribPointer", FunctionDescriptor.ofVoid(
            JAVA_INT, JAVA_INT, JAVA_INT, JAVA_BYTE, JAVA_INT, JAVA_LONG));
    private final MethodHandle CREATE_SHADER = proc("glCreateShader", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private final MethodHandle SHADER_SOURCE = proc("glShaderSource",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS, ADDRESS));
    private final MethodHandle COMPILE = proc("glCompileShader", FunctionDescriptor.ofVoid(JAVA_INT));
    private final MethodHandle SHADER_IV = proc("glGetShaderiv", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS));
    private final MethodHandle SHADER_LOG = proc("glGetShaderInfoLog",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS, ADDRESS));
    private final MethodHandle CREATE_PROGRAM = proc("glCreateProgram", FunctionDescriptor.of(JAVA_INT));
    private final MethodHandle ATTACH = proc("glAttachShader", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private final MethodHandle LINK = proc("glLinkProgram", FunctionDescriptor.ofVoid(JAVA_INT));
    private final MethodHandle PROGRAM_IV = proc("glGetProgramiv", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS));
    private final MethodHandle PROGRAM_LOG = proc("glGetProgramInfoLog",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS, ADDRESS));
    private final MethodHandle USE_PROGRAM = proc("glUseProgram", FunctionDescriptor.ofVoid(JAVA_INT));
    private final MethodHandle UNIFORM_AT = proc("glGetUniformLocation", FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS));
    private final MethodHandle UNIFORM_1I = proc("glUniform1i", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private final MethodHandle GEN_FRAMEBUFFERS = proc("glGenFramebuffers", FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS));
    private final MethodHandle BIND_FRAMEBUFFER = proc("glBindFramebuffer", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT));
    private final MethodHandle FRAMEBUFFER_TEXTURE = proc("glFramebufferTexture2D",
            FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT));
    private final MethodHandle CHECK_FRAMEBUFFER = proc("glCheckFramebufferStatus", FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private final MethodHandle BLIT = proc("glBlitFramebuffer", FunctionDescriptor.ofVoid(
            JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT));

    /** A buffer texture of R32F over {@code floats}: what the shader reads its shadelet tables from. */
    int floatBufferTexture(float[] floats) throws Throwable {
        int buffer = gen(GEN_BUFFERS);
        BIND_BUFFER.invokeExact(TEXTURE_BUFFER, buffer);
        try (Arena a = Arena.ofConfined()) {
            BUFFER_DATA.invokeExact(TEXTURE_BUFFER, (long) floats.length * Float.BYTES, a.allocateFrom(JAVA_FLOAT, floats),
                    STATIC_DRAW);
        }
        int t = gen(GEN_TEXTURES);
        BIND_TEXTURE.invokeExact(TEXTURE_BUFFER, t);
        TEX_BUFFER.invokeExact(TEXTURE_BUFFER, R32F, buffer);
        return t;
    }

    /** A vertex array over {@code vertices}, each attribute {@code (location, components, offset)} of floats. */
    int vertexArray(float[] vertices, int stride, int[][] attributes) throws Throwable {
        int vao = gen(GEN_VERTEX_ARRAYS);
        BIND_VERTEX_ARRAY.invokeExact(vao);
        int vbo = gen(GEN_BUFFERS);
        BIND_BUFFER.invokeExact(ARRAY_BUFFER, vbo);
        try (Arena a = Arena.ofConfined()) {
            BUFFER_DATA.invokeExact(ARRAY_BUFFER, (long) vertices.length * Float.BYTES,
                    a.allocateFrom(JAVA_FLOAT, vertices), STATIC_DRAW);
        }
        for (int[] attr : attributes) {
            ENABLE_ATTRIB.invokeExact(attr[0]);
            ATTRIB_POINTER.invokeExact(attr[0], attr[1], FLOAT, (byte) 0, stride, (long) attr[2]);
        }
        return vao;
    }

    /** A linked program, or an exception carrying the driver's log. */
    int program(String vertex, String fragment) throws Throwable {
        int program = (int) CREATE_PROGRAM.invokeExact();
        ATTACH.invokeExact(program, shader(VERTEX_SHADER, vertex));
        ATTACH.invokeExact(program, shader(FRAGMENT_SHADER, fragment));
        LINK.invokeExact(program);
        if (iv(PROGRAM_IV, program, LINK_STATUS) == 0) {
            throw new IllegalStateException("link failed: " + log(PROGRAM_IV, PROGRAM_LOG, program));
        }
        return program;
    }

    void use(int program) throws Throwable {
        USE_PROGRAM.invokeExact(program);
    }

    /** Points the sampler uniform {@code name} at texture unit {@code unit}; false if the program has no such uniform. */
    boolean sampler(int program, String name, int unit) throws Throwable {
        int at = (int) UNIFORM_AT.invokeExact(program, arena.allocateFrom(name));
        if (at >= 0) {
            UNIFORM_1I.invokeExact(at, unit);
        }
        return at >= 0;
    }

    /** A framebuffer over a new RGBA8 texture of {@code w x h}, bound for drawing and reading. */
    int framebuffer(int w, int h) throws Throwable {
        int colour = texture(w, h, 4, null);
        int fbo = gen(GEN_FRAMEBUFFERS);
        BIND_FRAMEBUFFER.invokeExact(FRAMEBUFFER, fbo);
        FRAMEBUFFER_TEXTURE.invokeExact(FRAMEBUFFER, COLOR_ATTACHMENT0, TEXTURE_2D, colour, 0);
        check((int) CHECK_FRAMEBUFFER.invokeExact(FRAMEBUFFER) == FRAMEBUFFER_COMPLETE, "a complete framebuffer");
        return fbo;
    }

    /** Copies framebuffer {@code fbo} to the window's back buffer and presents it. */
    void present(int fbo, int w, int h) throws Throwable {
        BIND_FRAMEBUFFER.invokeExact(READ_FRAMEBUFFER, fbo);
        BIND_FRAMEBUFFER.invokeExact(DRAW_FRAMEBUFFER, 0);
        BLIT.invokeExact(0, 0, w, h, 0, 0, w, h, COLOR_BUFFER_BIT, NEAREST);
        int ok = (int) swapBuffers.invokeExact(dc);
        BIND_FRAMEBUFFER.invokeExact(FRAMEBUFFER, fbo);
    }

    private int shader(int type, String source) throws Throwable {
        int shader = (int) CREATE_SHADER.invokeExact(type);
        try (Arena a = Arena.ofConfined()) {
            SHADER_SOURCE.invokeExact(shader, 1, a.allocateFrom(ADDRESS, a.allocateFrom(source)), MemorySegment.NULL);
        }
        COMPILE.invokeExact(shader);
        if (iv(SHADER_IV, shader, COMPILE_STATUS) == 0) {
            throw new IllegalStateException((type == VERTEX_SHADER ? "vertex" : "fragment") + " compile failed: "
                    + log(SHADER_IV, SHADER_LOG, shader));
        }
        return shader;
    }

    private int iv(MethodHandle get, int object, int name) throws Throwable {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment v = a.allocate(JAVA_INT);
            get.invokeExact(object, name, v);
            return v.get(JAVA_INT, 0);
        }
    }

    private String log(MethodHandle iv, MethodHandle get, int object) throws Throwable {
        int length = iv(iv, object, INFO_LOG_LENGTH);
        try (Arena a = Arena.ofConfined()) {
            MemorySegment text = a.allocate(Math.max(length, 1));
            get.invokeExact(object, length, MemorySegment.NULL, text);
            return text.getString(0).strip();
        }
    }

    private int gen(MethodHandle generate) throws Throwable {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment id = a.allocate(JAVA_INT);
            generate.invokeExact(1, id);
            return id.get(JAVA_INT, 0);
        }
    }

    private static MethodHandle export(SymbolLookup lib, String name, FunctionDescriptor d) {
        return LINKER.downcallHandle(lib.find(name).orElseThrow(() -> new IllegalStateException("no " + name)), d);
    }

    /** An entry point of the current context, as wglGetProcAddress gives it. */
    private static MethodHandle proc(String name, FunctionDescriptor d) {
        try (Arena a = Arena.ofConfined()) {
            MemorySegment p = (MemorySegment) GET_PROC.invokeExact(a.allocateFrom(name));
            long address = p.address();
            if (address >= -1 && address <= 3) {
                throw new IllegalStateException("the context has no " + name);
            }
            return LINKER.downcallHandle(p, d);
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new IllegalStateException(what + " failed");
        }
    }
}
