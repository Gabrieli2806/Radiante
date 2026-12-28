package com.g2806.radiante.client.render;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * {@code radiante:camera_roll}, server to client: how far the camera is tilted, in radians, and optionally how far the
 * view is turned up. The channel being registered is how a server knows that this client can.
 */
public record CameraRollPayload(float roll, float lean) implements CustomPacketPayload {

    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("radiante", "camera_roll");
    public static final CustomPacketPayload.Type<CameraRollPayload> TYPE = new CustomPacketPayload.Type<>(CHANNEL);
    public static final StreamCodec<FriendlyByteBuf, CameraRollPayload> CODEC =
        CustomPacketPayload.codec(CameraRollPayload::write, CameraRollPayload::read);

    /** Takes a short or a longer message as it comes: a decoder that throws disconnects the player. */
    public static CameraRollPayload read(FriendlyByteBuf in) {
        float roll = in.readableBytes() >= 4 ? in.readFloat() : Float.NaN;
        float lean = in.readableBytes() >= 4 ? in.readFloat() : 0.0f;
        in.skipBytes(in.readableBytes());
        return new CameraRollPayload(roll, lean);
    }

    private void write(FriendlyByteBuf out) {
        out.writeFloat(this.roll);
        out.writeFloat(this.lean);
    }

    @Override
    public CustomPacketPayload.Type<CameraRollPayload> type() {
        return TYPE;
    }
}
