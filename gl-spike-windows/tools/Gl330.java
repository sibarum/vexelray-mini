import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes spirv-cross's {@code --version 330} output into GLSL a GL 3.3 core driver accepts, for the GL spike.
 *
 * <ul>
 *   <li>The shadelet tables, a std430 storage buffer (GL 4.3), become {@code uniform samplerBuffer uTables} read with
 *       {@code texelFetch} (GL 3.1).</li>
 *   <li>The 420pack {@code binding} qualifiers (GL 4.2) go; the host binds samplers through their uniform locations,
 *       so they are named for their sets: {@code uAtlas} and {@code uImage}.</li>
 *   <li>A vertex stage flips y: the canvas writes Vulkan's clip space, whose y points down.</li>
 * </ul>
 *
 * <pre>java Gl330.java vert IN OUT
 * java Gl330.java frag IN OUT REFLECT.json</pre>
 */
public class Gl330 {

    private static String access;

    public static void main(String[] a) throws Exception {
        String s = Files.readString(Path.of(a[1]));
        s = s.replaceAll("#ifdef GL_ARB_shading_language_420pack\\s*#extension GL_ARB_shading_language_420pack"
                + " : require\\s*#endif\\s*", "");
        s = s.replaceAll("layout\\(binding = \\d+\\) uniform", "uniform");
        if (a[0].equals("frag")) {
            Matcher block = Pattern.compile("layout\\([^)]*std430\\) readonly buffer (\\w+)\\s*\\{\\s*float (\\w+)"
                    + "\\[\\];\\s*\\} (\\w+);").matcher(s);
            if (!block.find()) {
                throw new IllegalStateException("no std430 table block in " + a[1]);
            }
            access = block.group(3) + "." + block.group(2) + "[";
            s = rewrite(block.replaceFirst("uniform samplerBuffer uTables;"));
            // The samplers by their descriptor set, from spirv-cross --reflect: set 0 is the font atlas, set 1 the
            // image slot (CanvasShader.ATLAS_SET, IMAGE_SET).
            Matcher tex = Pattern.compile("\"name\" : \"(\\w+)\",\\s*\"set\" : (\\d+)").matcher(Files.readString(Path.of(a[3])));
            while (tex.find()) {
                String name = switch (tex.group(2)) {
                    case "0" -> "uAtlas";
                    case "1" -> "uImage";
                    default -> throw new IllegalStateException("a sampler at set " + tex.group(2));
                };
                s = s.replaceAll("\\b" + tex.group(1) + "\\b", name);
            }
        } else {
            int end = s.lastIndexOf('}');
            s = s.substring(0, end) + "    gl_Position.y = -gl_Position.y;\n" + s.substring(end);
        }
        Files.writeString(Path.of(a[2]), s);
    }

    /** Every {@code access[index]} in {@code s} as a texelFetch, its index rewritten first. */
    private static String rewrite(String s) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (true) {
            int k = s.indexOf(access, i);
            if (k < 0) {
                return out.append(s.substring(i)).toString();
            }
            out.append(s, i, k);
            int depth = 1;
            int j = k + access.length();
            while (depth > 0) {
                char c = s.charAt(j++);
                if (c == '[') {
                    depth++;
                } else if (c == ']') {
                    depth--;
                }
            }
            out.append("texelFetch(uTables, ").append(rewrite(s.substring(k + access.length(), j - 1))).append(").x");
            i = j;
        }
    }
}
