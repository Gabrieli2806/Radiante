package com.g2806.radiante.neoforge;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.RadianteKeys;
import com.g2806.radiante.client.command.RadianteCommands;
import com.g2806.radiante.client.gui.RadianteOptionsScreen;
import com.g2806.radiante.client.render.CameraRoll;
import com.g2806.radiante.client.render.CameraRollPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(value = "radiante", dist = Dist.CLIENT)
public final class RadianteNeoForge {

    /**
     * A suggestion provider as NeoForge's client commands take them from 26.4: Minecraft's CustomSuggestion, of the
     * kind that asks where the command lives. For a client command NeoForge then asks the client's own dispatcher,
     * which comes back here; plain is answered without the server the kind is named for.
     */
    private static <S> com.mojang.brigadier.suggestion.SuggestionProvider<S> clientSuggestion(
        com.mojang.brigadier.suggestion.SuggestionProvider<S> plain) {
        net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion custom =
            new net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion() {
                @Override
                @SuppressWarnings("unchecked")
                public java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> generate(
                    com.mojang.brigadier.context.CommandContext<? extends net.minecraft.commands.suggestions.SuggestionContext> context,
                    com.mojang.brigadier.suggestion.SuggestionsBuilder builder)
                    throws com.mojang.brigadier.exceptions.CommandSyntaxException {
                    return plain.getSuggestions((com.mojang.brigadier.context.CommandContext<S>) context, builder);
                }

                @Override
                public java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> generate(
                    net.minecraft.server.MinecraftServer server,
                    com.mojang.brigadier.context.CommandContext<? extends net.minecraft.commands.suggestions.SuggestionContext> context,
                    com.mojang.brigadier.suggestion.SuggestionsBuilder builder)
                    throws com.mojang.brigadier.exceptions.CommandSyntaxException {
                    return generate(context, builder);
                }
            };
        return custom.toBrigadier();
    }

    public RadianteNeoForge(IEventBus modBus, ModContainer container) {
        RadianteClient.init();

        modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            for (KeyMapping key : RadianteKeys.ALL) {
                event.register(key);
            }
        });
        // Optional: a server that has never heard of it is joined as before.
        modBus.addListener(RegisterPayloadHandlersEvent.class,
            event -> event.registrar("1").optional().playToClient(CameraRollPayload.TYPE, CameraRollPayload.CODEC,
                (payload, context) -> CameraRoll.receive(payload)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
            event -> RadianteClient.onEndClientTick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class,
            event -> {
                if (RadianteCommands.offered()) {
                    event.getDispatcher().register(
                        RadianteCommands.<CommandSourceStack>build(RadianteNeoForge::clientSuggestion));
                }
            });
        container.registerExtensionPoint(IConfigScreenFactory.class,
            (modContainer, parent) -> RadianteOptionsScreen.create(parent, Minecraft.getInstance().options));
    }
}
