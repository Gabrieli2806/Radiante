package com.g2806.radiante.client;

import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.pipeline.PipelineSettings;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;

/**
 * What a phone starts with. Minecraft gives it a computer's settings, sixteen chunks among them, which no phone traces;
 * they are brought down once, and are the player's from then on.
 */
public final class PhoneStart {

    static final int CHUNKS = 6;
    static final int SIMULATED_CHUNKS = 5;
    static final int FRAMES = 60;

    private static boolean looked;

    private PhoneStart() {
    }

    /** Every client tick; does its work on the first. */
    static void tick(Minecraft minecraft) {
        if (looked) {
            return;
        }
        looked = true;
        if (!AndroidSupport.isAndroid()) {
            return;
        }
        // Stored by an earlier version or brought from a computer: a level a phone does not have.
        String stored = PipelineSettings.getModuleValue(PipelineSettings.FSR_MODULE_NAME, PipelineSettings.FSR_MODE_ATTRIBUTE);
        String shown = PipelineSettings.shownFsrMode(stored);
        if (shown != null) {
            PipelineSettings.setModuleValue(PipelineSettings.FSR_MODULE_NAME, PipelineSettings.FSR_MODE_ATTRIBUTE, shown);
        }
        if (Options.phoneStarted) {
            return;
        }
        // The preset sets the chunks again each time the game starts.
        minecraft.options.graphicsPreset().set(GraphicsPreset.CUSTOM);
        atMost(minecraft.options.renderDistance(), CHUNKS);
        atMost(minecraft.options.simulationDistance(), SIMULATED_CHUNKS);
        atMost(minecraft.options.framerateLimit(), FRAMES);
        minecraft.options.enableVsync().set(true);
        minecraft.options.save();
        Options.phoneStarted = true;
        Options.overwriteConfig();
        RadianteClient.LOGGER.info("[Phone] first start: {} chunks, {} simulated, {} frames a second at most",
            minecraft.options.renderDistance().get(), minecraft.options.simulationDistance().get(),
            minecraft.options.framerateLimit().get());
    }

    private static void atMost(OptionInstance<Integer> option, int most) {
        if (option.get() > most) {
            option.set(most);
        }
    }
}
