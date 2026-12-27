package com.g2806.radiante.client.pipeline;

import com.g2806.radiante.client.pipeline.config.AttributeConfig;
import com.g2806.radiante.client.pipeline.config.ImageConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Module {

    public String name;
    public List<ImageConfig> inputImageConfigs;
    public List<ImageConfig> outputImageConfigs;
    public List<AttributeConfig> attributeConfigs;
    public List<AttributeConfig> staticAttributeConfigs;
    /** The defaults the shader pack declares for its attributes, by name; null for a module without any. */
    public java.util.Map<String, String> packDefaults;
    public Map<String, String> dynamicTranslations = new HashMap<>();
    public String dynamicAttributeStoragePath;

    // for GUI
    public double x, y;

    public static List<AttributeConfig> copyAttributeConfigs(List<AttributeConfig> source) {
        List<AttributeConfig> copy = new ArrayList<>();
        if (source == null) {
            return copy;
        }
        for (AttributeConfig attributeConfig : source) {
            if (attributeConfig == null) {
                continue;
            }
            AttributeConfig cloned = new AttributeConfig();
            cloned.type = attributeConfig.type;
            cloned.name = attributeConfig.name;
            cloned.value = attributeConfig.value;
            cloned.runtime = attributeConfig.runtime;
            copy.add(cloned);
        }
        return copy;
    }

    /** Takes over every value of another instance of the same module, with where its shader pack keeps them. */
    void takeSettingsOf(Module other) {
        this.attributeConfigs = other.attributeConfigs;
        this.staticAttributeConfigs = other.staticAttributeConfigs;
        this.packDefaults = other.packDefaults;
        this.dynamicTranslations = other.dynamicTranslations;
        this.dynamicAttributeStoragePath = other.dynamicAttributeStoragePath;
    }

    public ImageConfig getInputImageConfig(String name) {
        for (ImageConfig imageConfig : inputImageConfigs) {
            if (imageConfig.name.equals(name)) {
                return imageConfig;
            }
        }
        throw new RuntimeException("No such image config: " + name);
    }

    public ImageConfig getOutputImageConfig(String name) {
        for (ImageConfig imageConfig : outputImageConfigs) {
            if (imageConfig.name.equals(name)) {
                return imageConfig;
            }
        }
        throw new RuntimeException("No such image config: " + name);
    }
}
