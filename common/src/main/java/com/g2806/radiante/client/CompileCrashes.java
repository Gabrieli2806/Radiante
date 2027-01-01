package com.g2806.radiante.client;

import com.g2806.radiante.client.option.SettingsFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Phones whose graphics driver ends the game over one of Radiante's shaders. No error comes back from that, the process
 * is gone, and the game closed at every start with nothing said. The renderer leaves the name of the shader in a file while the
 * driver compiles it (BuildNote in gpu/diagnostics.cpp); still there at the next start, the game ended over it. Twice in a
 * row, as once may be the player closing the game, and ray tracing stays off and the game says why, until the driver or
 * Radiante is another, or the player asks for it again.
 */
public final class CompileCrashes {

    static final int ENOUGH = 2;

    private final Path mark;
    private final Path record;
    private final String key;

    private String shader = "";
    private int count;

    /** What stays the same while nothing could have changed: the driver and the build of Radiante. */
    public CompileCrashes(Path folder, String key) {
        this.mark = folder.resolve("compiling.txt");
        this.record = folder.resolve("compile_crashes.txt");
        this.key = key;
    }

    /** At the start, before anything is compiled: whether ray tracing is left off this time. */
    public boolean leaveOff() throws IOException {
        read();
        if (Files.exists(this.mark)) {
            String name = Files.readString(this.mark).strip();
            Files.delete(this.mark);
            this.count++;
            this.shader = name.isEmpty() ? "?" : name;
            write();
        } else if (this.count > 0 && this.count < ENOUGH) {
            // The start after it got through.
            forget();
        }
        return this.count >= ENOUGH;
    }

    /** The shader it last ended over, with its size. */
    public String shader() {
        return this.shader;
    }

    /** The player wants to try again at the next start, or the last one went well. */
    public void forget() throws IOException {
        this.count = 0;
        this.shader = "";
        Files.deleteIfExists(this.record);
    }

    private void read() throws IOException {
        this.count = 0;
        this.shader = "";
        if (!Files.exists(this.record)) {
            return;
        }
        List<String> lines = Files.readAllLines(this.record);
        if (lines.size() < 3 || !lines.get(0).equals(this.key)) {
            return;
        }
        try {
            this.count = Integer.parseInt(lines.get(1));
            this.shader = lines.get(2);
        } catch (NumberFormatException e) {
            this.count = 0;
        }
    }

    private void write() throws IOException {
        SettingsFile.write(this.record, this.key + "\n" + this.count + "\n" + this.shader + "\n");
    }
}
