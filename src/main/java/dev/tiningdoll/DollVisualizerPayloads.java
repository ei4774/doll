package dev.tiningdoll;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class DollVisualizerPayloads {
    public static final StreamCodec<RegistryFriendlyByteBuf, TrackFinished> FINISHED_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TrackFinished::pos,
            ByteBufCodecs.VAR_LONG, TrackFinished::startedAt,
            TrackFinished::new);
    private static final CustomPacketPayload.Type<TrackFinished> FINISHED_TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "visualizer_track_finished"));

    private DollVisualizerPayloads() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(FINISHED_TYPE, FINISHED_CODEC, DollVisualizerPayloads::handleFinished);
    }

    public static void requestNext(BlockPos pos, long startedAt) {
        PacketDistributor.sendToServer(new TrackFinished(pos, startedAt));
    }

    public static boolean finishTrack(ServerPlayer player, BlockPos pos, long startedAt) {
        if (player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 64.0D * 64.0D
                || !player.serverLevel().hasChunkAt(pos)) return false;
        return player.serverLevel().getBlockEntity(pos) instanceof DollVisualizerBlockEntity visualizer
                && visualizer.advanceTrack(startedAt);
    }

    private static void handleFinished(TrackFinished finished, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            finishTrack(player, finished.pos(), finished.startedAt());
        }
    }

    public record TrackFinished(BlockPos pos, long startedAt) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return FINISHED_TYPE;
        }
    }
}
