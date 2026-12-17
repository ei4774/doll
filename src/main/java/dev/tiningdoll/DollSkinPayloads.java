package dev.tiningdoll;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class DollSkinPayloads {
    private static final CustomPacketPayload.Type<SkinEdit> EDIT_TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "skin_edit"));
    private static final CustomPacketPayload.Type<SkinState> STATE_TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "skin_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SkinEdit> EDIT_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SkinEdit::containerId,
            ByteBufCodecs.stringUtf8(16), SkinEdit::name,
            ByteBufCodecs.VAR_INT, SkinEdit::sequence,
            SkinEdit::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, SkinState> STATE_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SkinState::containerId,
            ByteBufCodecs.stringUtf8(16), SkinState::name,
            SkinState::new);

    private DollSkinPayloads() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(EDIT_TYPE, EDIT_CODEC, DollSkinPayloads::handleEdit)
                .playToClient(STATE_TYPE, STATE_CODEC, DollSkinPayloads::handleState);
    }

    public static void requestSkinName(int containerId, String name, int sequence) {
        PacketDistributor.sendToServer(new SkinEdit(containerId, name, sequence));
    }

    public static void syncSkinName(ServerPlayer player, int containerId, String name) {
        PacketDistributor.sendToPlayer(player, new SkinState(containerId, name));
    }

    public static boolean applyEdit(Player player, int containerId, String name, int sequence) {
        return player instanceof ServerPlayer
                && player.containerMenu instanceof DollConfigMachineMenu menu
                && menu.containerId == containerId && menu.setSkinName(player, name, sequence);
    }

    private static void handleEdit(SkinEdit edit, IPayloadContext context) {
        if (applyEdit(context.player(), edit.containerId(), edit.name(), edit.sequence())) {
            context.player().containerMenu.broadcastChanges();
        }
    }

    private static void handleState(SkinState state, IPayloadContext context) {
        if (context.player().containerMenu instanceof DollConfigMachineMenu menu
                && menu.containerId == state.containerId()) {
            menu.receiveSkinName(state.name());
        }
    }

    public record SkinEdit(int containerId, String name, int sequence) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return EDIT_TYPE;
        }
    }

    public record SkinState(int containerId, String name) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return STATE_TYPE;
        }
    }
}
