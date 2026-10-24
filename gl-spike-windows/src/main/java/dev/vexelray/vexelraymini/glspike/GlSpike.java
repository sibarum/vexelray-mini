package dev.vexelray.vexelraymini.glspike;

import dev.vexelray.canvas.Canvas;
import dev.vexelray.canvas.CanvasShader;
import dev.vexelray.canvas.CanvasVertex;
import dev.vexelray.canvas.Color;
import dev.vexelray.canvas.shadelet.Composition;
import dev.vexelray.canvas.shadelet.CoreLooks;
import dev.vexelray.canvas.shadelet.LookTable;
import dev.vexelray.os.NativePlatform;
import dev.vexelray.os.NativeWindow;
import dev.vexelray.os.WindowConfig;
import dev.vexelray.text.AtlasPixels;
import dev.vexelray.text.FieldType;
import dev.vexelray.text.FontSet;
import dev.vexelray.text.TextLayout;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * The GL spike: one canvas batch drawn with OpenGL 3.3 core on a window vexelray-os-windows made, by the canvas
 * shader SupirVast compiled for Vulkan, translated to GLSL 330 at build time (tools/glsl/make-glsl.sh). The shadelet
 * tables, a storage buffer under Vulkan, are a buffer texture here.
 *
 * <p>Drawn into a framebuffer and read back to a PNG, since a window an agent opens is cloaked and its own pixels are
 * not to be trusted; then shown in the window for {@code seconds}.
 *
 * <pre>GlSpike OUT.png [seconds]</pre>
 */
public final class GlSpike {

    private static final String GLSL = "/dev/vexelray/vexelraymini/glspike/";
    private static final String FONTS = "/dev/vexelray/vexelraymini/fonts/fonts.json";

    public static void main(String[] args) throws Throwable {
        Path out = Path.of(args.length > 0 ? args[0] : "target/gl-spike.png");
        long seconds = args.length > 1 ? Long.parseLong(args[1]) : 3;

        FontSet fonts = FontSet.fromClassPath(FONTS).withFallback("sans", "mono");
        if (!fonts.types().equals(Set.of(FieldType.SDF))) {
            throw new IllegalStateException("the spike draws SDF fonts; these are " + fonts.types());
        }
        CanvasShader.Composed shader = CanvasShader.core(FieldType.SDF);
        LookTable looks = CoreLooks.table(shader.composition());

        NativeWindow window = NativePlatform.current().createWindow(WindowConfig.of("VexelRay GL spike", 1200, 720));
        window.show();
        int w = window.width();
        int h = window.height();

        long t0 = System.nanoTime();
        Gl gl = Gl.on(window.osHandle());
        long contextMs = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("context  " + gl.string(Gl.VERSION) + " | " + gl.string(Gl.RENDERER) + " | "
                + gl.string(Gl.VENDOR) + " (" + contextMs + " ms)");

        t0 = System.nanoTime();
        int program = gl.program(resource("canvas.vert.glsl"), resource(shader.name() + ".glsl"));
        System.out.println("program  " + shader.name() + " linked in " + (System.nanoTime() - t0) / 1_000_000 + " ms");

        // One texture per face, at the face's own channel count, as FontAtlases uploads them under Vulkan.
        List<FontSet.Face> faces = fonts.faces();
        int[] atlases = new int[faces.size()];
        for (FontSet.Face f : faces) {
            AtlasPixels p = fonts.pixels(f);
            atlases[f.id()] = gl.texture(p.width(), p.height(), p.channels(), p.texels());
        }
        int white = gl.texture(1, 1, 4, new byte[] {-1, -1, -1, -1});

        Canvas canvas = new Canvas(w, h).begin().looks(looks);
        scene(canvas, fonts, w, h);

        // The tables as the shader indexes them: the looks from 0, the frame's element records from RECORDS_BASE.
        float[] lookFloats = looks.floats();
        float[] tables = new float[Composition.RECORDS_BASE + canvas.recordCount()];
        System.arraycopy(lookFloats, 0, tables, 0, lookFloats.length);
        System.arraycopy(canvas.records(), 0, tables, Composition.RECORDS_BASE, canvas.recordCount());
        int tableTexture = gl.floatBufferTexture(tables);

        int[][] attributes = CanvasVertex.ATTRIBUTES.stream()
                .map(a -> new int[] {a.location(), a.components(), a.offset()}).toArray(int[][]::new);
        gl.vertexArray(canvas.toVertexArray(), CanvasVertex.STRIDE_BYTES, attributes);

        int fbo = gl.framebuffer(w, h);
        gl.viewport(w, h);
        gl.use(program);
        report("uAtlas", gl.sampler(program, "uAtlas", 0));
        report("uImage", gl.sampler(program, "uImage", 1));
        report("uTables", gl.sampler(program, "uTables", 2));
        gl.bindTexture(1, Gl.TEXTURE_2D, white);
        gl.bindTexture(2, Gl.TEXTURE_BUFFER, tableTexture);

        t0 = System.nanoTime();
        draw(gl, canvas, atlases);
        gl.finish();
        System.out.println("frame    " + canvas.vertexCount() + " vertices in " + canvas.runs().size() + " runs, "
                + tables.length + " table floats, first draw " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        t0 = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            draw(gl, canvas, atlases);
        }
        gl.finish();
        System.out.println("frames   100 more in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        int error = gl.error();
        System.out.println("glError  " + (error == 0 ? "none" : "0x" + Integer.toHexString(error)));

        png(gl.readPixels(w, h), w, h, out);
        System.out.println("wrote    " + out.toAbsolutePath());

        long until = System.nanoTime() + seconds * 1_000_000_000L;
        while (System.nanoTime() < until && window.pumpEvents()) {
            gl.present(fbo, w, h);
            Thread.sleep(16);
        }
        window.close();
    }

    /** A page, the canvas's own primitives, and text at UI and display sizes. */
    private static void scene(Canvas c, FontSet fonts, int w, int h) {
        Color page = Color.rgb(0.10f, 0.11f, 0.15f);
        Color panel = Color.rgb(0.16f, 0.18f, 0.24f);
        Color accent = Color.rgb(0.35f, 0.55f, 0.95f);
        Color ink = Color.rgb(0.93f, 0.93f, 0.95f);
        c.fillRect(0, 0, w, h, page);
        c.fillRoundRect(24, 24, w - 48, 120, 16, panel);
        c.fillCircle(84, 84, 36, accent);
        c.strokeLine(140, 120, w - 60, 120, 3, accent);

        TextLayout sans = new TextLayout(fonts.layout(fonts.face("sans")));
        TextLayout mono = new TextLayout(fonts.layout(fonts.face("mono")));
        c.text(sans, "VexelRay on OpenGL 3.3 core", 140, 44, TextLayout.TextStyle.of(32), ink);
        c.text(sans, "AVWMK kwxz 0123 &@ sans", 40, 170, TextLayout.TextStyle.of(16), ink);
        c.text(mono, "AVWMK kwxz 0123 &@ mono", 40, 196, TextLayout.TextStyle.of(16), ink);
        c.text(sans, "AVWMK kwxz 0123 &@ sans", 40, 230, TextLayout.TextStyle.of(40), ink);
        c.text(sans, "AVWMK kwxz", 40, 300, TextLayout.TextStyle.of(256), accent);
    }

    /** Every run, each with its face's atlas on unit 0, as the Vulkan host binds set 0 per run. */
    private static void draw(Gl gl, Canvas canvas, int[] atlases) throws Throwable {
        gl.clear(0f, 0f, 0f);
        gl.blend();
        for (Canvas.Run run : canvas.runs()) {
            gl.bindTexture(0, Gl.TEXTURE_2D, atlases[run.face()]);
            gl.drawTriangles(run.firstVertex(), run.vertexCount());
        }
    }

    private static void report(String uniform, boolean found) {
        if (!found) {
            System.out.println("note     the program has no uniform " + uniform + " (unused, so optimised out)");
        }
    }

    private static String resource(String name) {
        try (InputStream in = GlSpike.class.getResourceAsStream(GLSL + name)) {
            if (in == null) {
                throw new IllegalStateException("no " + GLSL + name + ": run tools/glsl/make-glsl.sh");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** GL's rows run bottom to top; a PNG's top to bottom. */
    private static void png(byte[] rgba, int w, int h, Path out) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            int row = (h - 1 - y) * w * 4;
            for (int x = 0; x < w; x++) {
                int i = row + x * 4;
                img.setRGB(x, y, (rgba[i] & 0xFF) << 16 | (rgba[i + 1] & 0xFF) << 8 | (rgba[i + 2] & 0xFF));
            }
        }
        ImageIO.write(img, "png", out.toFile());
    }

    private GlSpike() {
    }
}
