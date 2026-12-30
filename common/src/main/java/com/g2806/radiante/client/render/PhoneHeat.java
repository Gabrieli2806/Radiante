package com.g2806.radiante.client.render;

import com.g2806.radiante.client.DevAutomation;
import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.pipeline.Pipeline;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;

/**
 * How many frames a second a phone is asked for, and how large a picture, so that it stays cool enough to go on and holds
 * 30 when it does not.
 *
 * <p>With no limit its GPU runs at its highest clock, and the phone is hot within minutes. It then holds that clock down,
 * further and further: a Galaxy Z Fold 7 from 1200 MHz to 525, on its charger to 222, where the same frame takes five
 * times as long. Asked for no more than it can give without getting hotter, it does not come to that. So the frames
 * follow the clock the phone allows, which an Adreno tells, and what a frame takes of it. Where even the fewest frames no
 * longer fit, the world is drawn smaller and stretched to the screen ({@link OutputResolution#now}). The player's own
 * limits, when they are lower, stay.
 */
public final class PhoneHeat {

    /** Frames a second, and the most pixels the world is drawn with, as a share of {@link OutputResolution#PHONE_PIXELS}. */
    record Step(int fps, double pixels) {
    }

    private static final double ANY = Double.MAX_VALUE;

    /**
     * What a phone is asked for, the most first. Frames go before the picture: a smaller one is softer, and seen. Nothing
     * between 60 and 30: a screen that shows 60 can only show 40 unevenly, and 30 leave a warm phone a quarter less to do.
     */
    static final Step[] STEPS =
        {new Step(60, ANY), new Step(30, ANY), new Step(30, 1.0), new Step(30, 0.7), new Step(30, 0.45)};
    /** The last step at the size the player's setting asks for. */
    static final int LAST_WHOLE = 1;
    /** Where a phone starts that does not tell its clock: with room to spare, as its heat is not seen coming. */
    static final int UNTOLD_FIRST = 1;

    /** The share of the allowed clock that frames may take. The rest is what keeps the phone from getting hotter. */
    static final double SHARE = 0.8;
    /** The same where only the picture's size is left to give: there it is enough that the frames fit. */
    static final double LAST_SHARE = 0.9;
    /** What a frame takes whatever its size, as a share of what it takes with a phone's usual pixels. */
    static final double FIXED = 0.4;

    /** How often the phone must have allowed more, one look after the other, before it is asked for more. */
    static final int LOOKS_BEFORE_MORE = 30;
    static final int MOST_LOOKS_BEFORE_MORE = 240;
    /** How often it must have allowed less than the fewest frames take before the picture gets smaller: a rebuild. */
    static final int LOOKS_BEFORE_SMALLER = 5;
    /** A look every two seconds, by this many readings of the clock. */
    private static final int READINGS = 10;
    private static final long BETWEEN_READINGS = 200_000_000L;

    /** Where an Adreno tells its clock; a development run can name a folder of its own and play a phone that heats up. */
    private static final Path GPU = Path.of(System.getenv().getOrDefault("RADIANTE_PHONE_GPU", "/sys/class/kgsl/kgsl-3d0"));
    private static final Pattern GPU_MS = Pattern.compile("([0-9]+(?:\\.[0-9]+)?) ?ms");
    /** For the development scripts, which measure with no limit unless they ask for this one. */
    private static final boolean ALSO_SCRIPTED = System.getenv("RADIANTE_PHONE_HEAT") != null;

    private static final Pace PACE = new Pace();
    private static final int[] CLOCKS = new int[READINGS];
    private static int allowedSum;
    private static int readings;
    private static long nextReading;
    /** What a frame with a phone's usual pixels takes of the GPU, in millions of cycles, over the last looks. */
    private static double megacycles;
    /** Null before the first look. */
    private static Step held;
    private static final PhoneMemory.Watch MEMORY = new PhoneMemory.Watch();

    private PhoneHeat() {
    }

    /** The limit for the next frame, where Minecraft's would be {@code asked}. Called once a frame, on the render thread. */
    public static int hold(int asked) {
        if (!applies()) {
            return asked;
        }
        long now = System.nanoTime();
        if (held == null || now - nextReading >= 0) {
            nextReading = now + BETWEEN_READINGS;
            CLOCKS[readings++] = megahertz("clock_mhz");
            allowedSum += megahertz("max_clock_mhz");
            if (held == null || readings == READINGS) {
                look(busyClock(CLOCKS, readings), allowedSum / readings);
                readings = 0;
                allowedSum = 0;
            }
        }
        return Math.min(asked, held.fps());
    }

    /** The most pixels the world is to be drawn with now: fewer for the heat, and once memory runs out. */
    static double mostPixels() {
        if (held == null || !applies()) {
            return ANY;
        }
        return Math.min(held.pixels(), MEMORY.pixels()) * OutputResolution.PHONE_PIXELS;
    }

    private static boolean applies() {
        return RadianteRenderer.isPhone() && Options.phoneStaysCool
            && RadianteRenderer.isRayTracingEnabled() && (!DevAutomation.isScripted() || ALSO_SCRIPTED);
    }

    /**
     * The clock frames ran at, out of these readings. A GPU goes down between two frames, and a reading there would make
     * them look cheaper than they are: the lower half is left out.
     */
    static int busyClock(int[] readings, int count) {
        int[] sorted = Arrays.copyOf(readings, count);
        Arrays.sort(sorted);
        int from = count / 2;
        long sum = 0;
        for (int i = from; i < count; i++) {
            sum += sorted[i];
        }
        return count == 0 ? 0 : (int) (sum / (count - from));
    }

    private static void look(int running, int allowed) {
        int[] size = RadianteRenderer.lastOutputSize();
        double drawn = size[2] > 0 ? share(size[0], size[1]) : 1.0;
        int[] wanted = OutputResolution.chosen(size[2], size[3]);
        double chosen = size[2] > 0 ? share(wanted[0], wanted[1]) : 1.0;
        // As if the frame had a phone's usual pixels, so that a smaller one is not taken for a cooler phone.
        double ms = frameMs(Pipeline.gpuStats()) / cost(drawn);
        FramePace.frameTakes(ms * cost(drawn));
        if (MEMORY.look(PhoneMemory.level(), PhoneMemory.left())) {
            RadianteClient.LOGGER.warn(MEMORY.isShort() ? "[Phone] almost out of memory: the world is drawn with {} % of the usual pixels"
                : "[Phone] memory to spare again: the world is drawn at its size", Math.round(100.0 * MEMORY.pixels()));
        }
        Step before = held;
        int fps = Minecraft.getInstance().getFps();
        if (before != null && slowedByOthers(fps, before.fps(), ms * cost(drawn))) {
            return;
        }
        if (allowed > 0) {
            if (ms > 0.0 && running > 0) {
                double now = ms * running / 1000.0;
                megacycles = megacycles == 0.0 ? now : megacycles + (now - megacycles) * 0.2;
            }
            held = PACE.next(megacycles, allowed, chosen);
        } else {
            held = PACE.nextUntold(ms, fps, chosen);
        }
        if (!held.equals(before)) {
            RadianteClient.LOGGER.info("[Phone] {} frames a second with {} % of the usual pixels: {}", held.fps(),
                Math.round(100.0 * Math.min(held.pixels(), chosen)),
                allowed > 0 ? "it allows its GPU " + allowed + " MHz, and a usual frame takes "
                    + Math.round(megacycles * 10.0) / 10.0 + " million cycles"
                    : "a usual frame takes " + Math.round(ms) + " ms, and it does not tell its GPU's clock");
        }
    }

    /**
     * Whether something else holds the frames back: far fewer than asked for, with a GPU that has little to do. It then runs
     * at whatever clock, and its times say nothing of what a frame costs: at ten frames a second one passed for twice as
     * dear, and the picture was made smaller for it.
     */
    static boolean slowedByOthers(int fps, int asked, double ms) {
        return fps > 0 && fps < 0.6 * asked && ms * fps < 600.0;
    }

    private static int megahertz(String name) {
        try {
            return Integer.parseInt(Files.readString(GPU.resolve(name)).trim());
        } catch (IOException | NumberFormatException | SecurityException untold) {
            return 0;
        }
    }

    static double frameMs(String summary) {
        Matcher found = summary == null ? null : GPU_MS.matcher(summary);
        return found != null && found.find() ? Double.parseDouble(found.group(1)) : 0.0;
    }

    /** What a frame with this share of a phone's usual pixels takes, against one with all of them. */
    static double cost(double pixels) {
        return FIXED + (1.0 - FIXED) * pixels;
    }

    private static double share(int width, int height) {
        return (double) width * height / OutputResolution.PHONE_PIXELS;
    }

    /** Less at once when the phone allows less; more only once it has allowed it for a while. */
    static final class Pace {
        private int step;
        private int looks;
        private int shortLooks;
        private int wait = LOOKS_BEFORE_MORE;
        /** The last change was to more, so that one to less says it was too much. */
        private boolean raised;

        /**
         * What to ask for, when a frame with a phone's usual pixels takes this many million cycles on a GPU allowed this many
         * MHz, and the player's own setting draws with the {@code chosen} share of them.
         */
        Step next(double megacycles, int allowedMhz, double chosen) {
            return towards(firstThatFits(megacycles, allowedMhz, chosen));
        }

        /**
         * The same for a phone that does not tell its clock, by its GPU's time for a frame with the usual pixels and the
         * frames it makes. Only one that makes fewer than it was asked for runs as fast as it can, and its time says what
         * fits. One that keeps up may take longer over a frame than it has to: it is tried with more after a while.
         */
        Step nextUntold(double ms, int fps, double chosen) {
            this.step = Math.max(this.step, UNTOLD_FIRST);
            Step now = STEPS[this.step];
            boolean flatOut = fps > 0 && fps < 0.9 * now.fps() && ms * cost(Math.min(now.pixels(), chosen)) * fps > 800.0;
            return towards(flatOut ? Math.max(firstThatFits(ms, 1000, chosen), Math.min(this.step + 1, STEPS.length - 1))
                : Math.max(this.step - 1, UNTOLD_FIRST));
        }

        private static int firstThatFits(double megacycles, int allowedMhz, double chosen) {
            int fits = 0;
            while (fits < STEPS.length - 1) {
                double takes = megacycles * cost(Math.min(STEPS[fits].pixels(), chosen)) * STEPS[fits].fps();
                if (takes <= (fits < LAST_WHOLE ? SHARE : LAST_SHARE) * allowedMhz) {
                    break;
                }
                fits++;
            }
            return fits;
        }

        private Step towards(int wanted) {
            if (wanted < this.step) {
                this.shortLooks = 0;
                if (++this.looks >= this.wait) {
                    // The picture grows back in one go, as each change of its size is a rebuild; frames one step at a time.
                    this.step = this.step > LAST_WHOLE ? Math.max(wanted, LAST_WHOLE) : this.step - 1;
                    this.looks = 0;
                    this.raised = true;
                }
                return STEPS[this.step];
            }
            this.looks = 0;
            int now = Math.min(wanted, Math.max(this.step, LAST_WHOLE));
            if (wanted > now) {
                if (++this.shortLooks >= LOOKS_BEFORE_SMALLER) {
                    now = wanted;
                }
            }
            if (wanted <= now) {
                this.shortLooks = 0;
            }
            if (now > this.step) {
                // It got hot from what it was asked for: it is asked for that again only after twice as long.
                if (this.raised) {
                    this.wait = Math.min(2 * this.wait, MOST_LOOKS_BEFORE_MORE);
                    this.raised = false;
                }
                this.step = now;
            }
            return STEPS[this.step];
        }
    }
}
