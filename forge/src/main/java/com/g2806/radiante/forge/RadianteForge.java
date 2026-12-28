package com.g2806.radiante.forge;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.RadianteKeys;
import com.g2806.radiante.client.command.RadianteCommands;
import com.g2806.radiante.client.gui.RadianteOptionsScreen;
import com.g2806.radiante.client.render.CameraRoll;
import com.g2806.radiante.client.render.CameraRollPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.ChannelListManager;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Client only (clientSideOnly in mods.toml). */
@Mod("radiante")
public final class RadianteForge {

    public RadianteForge(FMLJavaModLoadingContext context) {
        RadianteClient.init();

        RegisterKeyMappingsEvent.BUS.addListener(event -> {
            for (KeyMapping key : RadianteKeys.ALL) {
                event.register(key);
            }
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(
            event -> RadianteClient.onEndClientTick(net.minecraft.client.Minecraft.getInstance()));
        // Optional: a server that has never heard of it is joined as before.
        ChannelBuilder.named(CameraRollPayload.CHANNEL).optional().eventNetworkChannel().addListener(event -> {
            if (event.getPayload() != null) {
                CameraRoll.receive(CameraRollPayload.read(event.getPayload()));
                event.getSource().setPacketHandled(true);
            }
        });
        // Forge tells only a Forge server which channels it has; any other sends nothing on one it was not told of.
        ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(
            event -> ChannelListManager.addChannels(event.getConnection(), CameraRollPayload.CHANNEL));
        RegisterClientCommandsEvent.BUS.addListener(
            event -> {
                if (RadianteCommands.offered()) {
                    event.getDispatcher().register(RadianteCommands.<CommandSourceStack>build());
                }
            });
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
            () -> new ConfigScreenHandler.ConfigScreenFactory(
                (minecraft, parent) -> RadianteOptionsScreen.create(parent, minecraft.options)));
    }
}
