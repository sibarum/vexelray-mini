package dev.vexelray.vexelraymini.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * A stand-in for {@code --benchmark=true}, run as a child process by {@link BenchmarkRunnerTest}: each mode is one
 * way a real benchmark could end. {@code main(mode, [pidFile])}.
 */
public final class StubBenchmark {

    static final String OFF = "benchmark: frames=40 fps=31.2 median=32.0ms p95=48.1ms dropped=45 verdict=motion-off";
    static final String ON = "benchmark: frames=165 fps=59.8 median=16.7ms p95=17.9ms dropped=0 verdict=motion-on";

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "off" -> {
                System.out.println("automation: localhost:1");    // another line a real run may print first
                System.out.println(OFF);
            }
            case "on" -> System.out.println(ON);
            case "unmeasured" -> System.out.println(
                    "benchmark: frames=2 fps=0.0 median=0.0ms p95=0.0ms dropped=0 verdict=unmeasured");
            case "crash" -> {
                System.err.println("Vulkan: no device");
                throw new IllegalStateException("stub crash");    // the JVM exits 1, a stack trace on stderr
            }
            case "abort" -> {
                System.out.println(OFF);
                System.out.flush();
                Runtime.getRuntime().halt(134);                    // a native crash after the line
            }
            case "silent" -> { }
            case "garbage" -> {
                System.out.println("hello");
                System.out.println("benchmark: ÿ\u0000 fps=fast verdict=maybe");
            }
            case "hang" -> {
                start("sleep", args[1]);                           // a grandchild that holds the same stdout
                Thread.sleep(600_000);
            }
            case "hang-after-line" -> {
                System.out.println(OFF);
                System.out.flush();
                Thread.sleep(600_000);
            }
            case "sleep" -> {
                Files.writeString(Path.of(args[1]), Long.toString(ProcessHandle.current().pid()));
                Thread.sleep(600_000);
            }
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    /** {@code java StubBenchmark mode args...}, on this JVM and class path. */
    static List<String> command(String... modeAndArgs) {
        List<String> cmd = new java.util.ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), StubBenchmark.class.getName()));
        cmd.addAll(List.of(modeAndArgs));
        return cmd;
    }

    private static void start(String mode, String arg) throws IOException {
        new ProcessBuilder(command(mode, arg)).inheritIO().start();
    }
}
