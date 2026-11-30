package com.rgbeans.bullshit.schematichelper;

import fi.dy.masa.litematica.util.RayTraceUtils;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.HitResult;

import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;

public final class SchematicHelper implements ClientModInitializer {
    private static final String NAMESPACE = "bullshitadditions";
    private static final double REACH = 4.5;

    @Override
    public void onInitializeClient() {
        ClientLifecycleEvents.CLIENT_STARTED.register(HelperUpdater::start);
        PayloadTypeRegistry.clientboundPlay().register(HelperUpdates.TYPE, StreamCodec.unit(new HelperUpdates()));
        ClientPlayNetworking.registerGlobalReceiver(HelperUpdates.TYPE, (payload, context) -> {});
        PayloadTypeRegistry.clientboundPlay().register(ExpansionVisuals.TYPE, StreamCodec.unit(new ExpansionVisuals()));
        ClientPlayNetworking.registerGlobalReceiver(ExpansionVisuals.TYPE, (payload, context) -> {});
        PayloadTypeRegistry.clientboundPlay().register(Query.TYPE, Query.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Target.TYPE, Target.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Query.TYPE, (query, context) -> {
            var player = context.player();
            var world = SchematicWorldHandler.getSchematicWorld();
            if (world == null || !ClientPlayNetworking.canSend(Target.TYPE)) return;

            var hit = RayTraceUtils.traceToSchematicWorld(player, REACH, true, false);
            if (hit == null || hit.getType() != HitResult.Type.BLOCK) return;

            BlockPos pos = hit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || context.client().level == null
                    || context.client().level.getBlockState(pos).equals(state)) return;

            context.responseSender().sendPacket(new Target(query.id(), pos, describe(state)));
        });
    }

    private record HelperUpdates() implements CustomPacketPayload {
        private static final Type<HelperUpdates> TYPE = new Type<>(Identifier.fromNamespaceAndPath(NAMESPACE, "helper_updates"));

        @Override
        public Type<HelperUpdates> type() {
            return TYPE;
        }
    }

    // Registering the channel lets Paper show project models only to clients that include them.
    private record ExpansionVisuals() implements CustomPacketPayload {
        private static final Type<ExpansionVisuals> TYPE = new Type<>(Identifier.fromNamespaceAndPath(NAMESPACE, "expansion_visuals"));

        @Override
        public Type<ExpansionVisuals> type() {
            return TYPE;
        }
    }

    private static String describe(BlockState state) {
        String block = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (state.getProperties().isEmpty()) return block;
        StringJoiner properties = new StringJoiner(",", block + "[", "]");
        for (var property : state.getProperties()) properties.add(describeProperty(state, property));
        return properties.toString();
    }

    private static <T extends Comparable<T>> String describeProperty(BlockState state, Property<T> property) {
        return property.getName() + "=" + property.getName(state.getValue(property));
    }

    private record Query(int id) implements CustomPacketPayload {
        private static final Type<Query> TYPE = new Type<>(Identifier.fromNamespaceAndPath(NAMESPACE, "wand_query"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Query> CODEC =
                StreamCodec.of((buf, query) -> buf.writeInt(query.id()), buf -> new Query(buf.readInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private record Target(int id, BlockPos pos, String state) implements CustomPacketPayload {
        private static final Type<Target> TYPE = new Type<>(Identifier.fromNamespaceAndPath(NAMESPACE, "wand_target"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Target> CODEC = StreamCodec.of(
                (buf, target) -> {
                    buf.writeInt(target.id());
                    buf.writeInt(target.pos().getX());
                    buf.writeInt(target.pos().getY());
                    buf.writeInt(target.pos().getZ());
                    buf.writeBytes(target.state().getBytes(StandardCharsets.UTF_8));
                },
                buf -> {
                    int id = buf.readInt();
                    BlockPos pos = new BlockPos(buf.readInt(), buf.readInt(), buf.readInt());
                    String state = buf.readCharSequence(buf.readableBytes(), StandardCharsets.UTF_8).toString();
                    return new Target(id, pos, state);
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
