package com.cactuslauncher.game;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MinecraftLaunchRegressionTest {
    private static final long MIB = 1024L * 1024;
    @TempDir Path temp;

    @Test
    void fabricReplacesAsmVersionsWhilePreservingDifferentClassifiers() throws Exception {
        var parent = temp.resolve("versions/base/base.json");
        Files.createDirectories(parent.getParent());
        Files.writeString(parent, """
                {"libraries":[
                  {"name":"org.ow2.asm:asm:9.6"},
                  {"name":"org.ow2.asm:asm-tree:9.6"},
                  {"name":"org.ow2.asm:asm-all:5.2"},
                  {"name":"example:native:1.0:linux"},
                  {"name":"example:native:1.0:windows"},
                  {"name":"example:optional:1.0"}
                ]}
                """);
        var child = JsonParser.parseString("""
                {"inheritsFrom":"base","libraries":[
                  {"name":"net.fabricmc:fabric-loader:0.16.14"},
                  {"name":"org.ow2.asm:asm:9.8"},
                  {"name":"org.ow2.asm:asm-analysis:9.8"},
                  {"name":"org.ow2.asm:asm-commons:9.8"},
                  {"name":"org.ow2.asm:asm-tree:9.8"},
                  {"name":"org.ow2.asm:asm-util:9.8"},
                  {"name":"example:native:2.0:linux"},
                  {"name":"example:optional:2.0","rules":[{"action":"disallow"}]}
                ]}
                """).getAsJsonObject();
        var result = MinecraftLauncher.effectiveProfile(temp, child);
        var names = result.getAsJsonArray("libraries").asList().stream()
                .map(item -> item.getAsJsonObject().get("name").getAsString()).toList();
        assertEquals(List.of("org.ow2.asm:asm:9.8", "org.ow2.asm:asm-analysis:9.8", "org.ow2.asm:asm-commons:9.8",
                        "org.ow2.asm:asm-tree:9.8", "org.ow2.asm:asm-util:9.8"),
                names.stream().filter(name -> name.startsWith("org.ow2.asm:")).toList());
        assertTrue(names.containsAll(List.of("example:native:1.0:windows", "example:native:2.0:linux", "example:optional:1.0")));
        assertFalse(names.contains("example:native:1.0:linux"));
        assertTrue(result.getAsJsonArray("libraries").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(VersionInstaller::allowed).noneMatch(library -> library.get("name").getAsString().equals("example:optional:2.0")));
    }

    @Test
    void lowRamHeapAndMinimumInitialHeapAreAcceptedByARealJvm() throws Exception {
        var low = new JavaOptimizer.Machine(1024 * MIB, 1024 * MIB, 2, "CPU", "GPU", "21");
        var plan = JavaOptimizer.plan(low, 21, 16, true, false, 16 * 1024, 200, 0);
        assertEquals(1024, plan.heapMiB());
        assertEquals(1024, JavaOptimizer.recommendedHeapMiB(low));
        assertEquals(1, JavaOptimizer.maxSafeHeapGb(low));
        assertEquals("-Xms512m", plan.initialHeapArgument());
        var regular = new JavaOptimizer.Machine(4096 * MIB, 4096 * MIB, 2, "CPU", "GPU", "21");
        var manual = JavaOptimizer.plan(regular, 21, 1, false, true, 16 * 1024, 0, 0);
        assertEquals(1024, manual.heapMiB());
        assertEquals("-Xms512m", manual.initialHeapArgument());
        assertEquals(2048, JavaOptimizer.plan(regular, 21, 2, false, true, 0, 0, 0).heapMiB());
        assertEquals(1024, JavaOptimizer.plan(low, 21, 0, false, true, 0, 0, 0).heapMiB());
        for (var heap : List.of(plan, manual)) {
            var command = javaCommand();
            command.addAll(List.of(heap.maximumHeapArgument(), heap.initialHeapArgument(), "-version"));
            var process = new ProcessBuilder(command).redirectErrorStream(true).start();
            assertTrue(process.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, process.exitValue(), new String(process.getInputStream().readAllBytes()));
        }
    }

    @Test
    void linuxUsesReclaimableMemoryUnlessTheJvmHasALowerLimit() {
        long total = 1973 * MIB;
        long free = 100 * MIB;
        long available = 1444 * MIB;
        assertEquals(available, JavaOptimizer.linuxAvailableMemory(total, free, total, available));
        assertEquals(available, JavaOptimizer.linuxAvailableMemory(0, 0, total, available));
        assertEquals(free, JavaOptimizer.linuxAvailableMemory(1024 * MIB, free, total, available));
        assertEquals(free, JavaOptimizer.linuxAvailableMemory(total, free, 0, 0));

        var machine = new JavaOptimizer.Machine(total, available, 2, "CPU", "GPU", "21");
        assertEquals(1024, JavaOptimizer.recommendedHeapMiB(machine));
    }

    @Test
    void gameOutputKeepsWarningsAndDrainsEvenWhenLogCannotBeOpened() throws Exception {
        var fixture = temp.resolve("Output.java");
        Files.writeString(fixture, """
                class Output {
                    public static void main(String[] args) {
                        System.out.println("Multiplayer is disabled. See your account settings.");
                        System.err.println("Dependency error details");
                        for (int i = 0; i < 2048; i++) System.out.println("x".repeat(80));
                        System.out.println("last line");
                    }
                }
                """);
        var command = javaCommand();
        command.add(fixture.toString());
        var log = temp.resolve("game.log");
        for (Path destination : List.of(log, temp.resolve("missing/game.log"))) {
            var process = new ProcessBuilder(command).redirectErrorStream(true).start();
            try {
                Thread writer = Thread.ofVirtual().start(() -> LogTail.capture(process, destination));
                assertTrue(process.waitFor(15, TimeUnit.SECONDS));
                writer.join(5000);
                assertFalse(writer.isAlive());
                assertEquals(0, process.exitValue());
            } finally {
                process.destroyForcibly();
            }
        }
        var lines = Files.readAllLines(log);
        int warning = lines.indexOf("Multiplayer is disabled. See your account settings.");
        assertTrue(warning >= 0);
        assertEquals("Dependency error details", lines.get(warning + 1));
        assertEquals("last line", lines.getLast());
    }

    private static ArrayList<String> javaCommand() {
        return new ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow()));
    }
}
