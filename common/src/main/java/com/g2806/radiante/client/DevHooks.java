package com.g2806.radiante.client;

import net.minecraft.client.Minecraft;

/**
 * Where the scripted test runs ({@code DevAutomation}) hang on the game. That class is part of a development run and of
 * a build with {@code -PdevTools}, and of no released jar (packNatives in the root build.gradle leaves it out): there
 * is nothing here then, and every call returns at once.
 */
public final class DevHooks {

    /** What {@code DevAutomation} does at each of these moments. */
    interface Script {
        void register();

        void tick(Minecraft minecraft);

        void frame();

        void frameDrawn();

        boolean isScripted();
    }

    private static final Script SCRIPT = find();

    private DevHooks() {
    }

    private static Script find() {
        try {
            return (Script) Class.forName("com.g2806.radiante.client.DevAutomation$Hooks").getDeclaredConstructor()
                .newInstance();
        } catch (ReflectiveOperationException released) {
            return null;
        }
    }

    static void register() {
        if (SCRIPT != null) {
            SCRIPT.register();
        }
    }

    static void tick(Minecraft minecraft) {
        if (SCRIPT != null) {
            SCRIPT.tick(minecraft);
        }
    }

    /** Before a frame of the level is drawn. */
    public static void frame() {
        if (SCRIPT != null) {
            SCRIPT.frame();
        }
    }

    /** After a traced frame. */
    public static void frameDrawn() {
        if (SCRIPT != null) {
            SCRIPT.frameDrawn();
        }
    }

    /** Whether a development script is driving the game, which must run as fast unfocused as focused. */
    public static boolean isScripted() {
        return SCRIPT != null && SCRIPT.isScripted();
    }
}
