package com.g2806.radiante.fabric;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.RadianteKeys;
import com.g2806.radiante.client.command.RadianteCommands;
import com.g2806.radiante.client.render.CameraRoll;
import com.g2806.radiante.client.render.CameraRollPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.KeyMapping;

public final class RadianteFabric implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        RadianteClient.init();
        FabricLevelRenderEvents.init();
        for (KeyMapping key : RadianteKeys.ALL) {
            KeyMappingHelper.registerKeyMapping(key);
        }
        ClientTickEvents.END_CLIENT_TICK.register(RadianteClient::onEndClientTick);
        PayloadTypeRegistry.clientboundPlay().register(CameraRollPayload.TYPE, CameraRollPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CameraRollPayload.TYPE,
            (payload, context) -> CameraRoll.receive(payload));
        ClientCommandRegistrationCallback.EVENT.register(
            (dispatcher, registryAccess) -> {
                if (RadianteCommands.offered()) {
                    dispatcher.register(RadianteCommands.<FabricClientCommandSource>build());
                }
            });
    }
}
