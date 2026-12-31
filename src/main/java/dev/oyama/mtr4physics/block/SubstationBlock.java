package dev.oyama.mtr4physics.block;

import dev.oyama.mtr4physics.network.PhysicsNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import dev.oyama.mtr4physics.physics.WorldPhysicsSettingsManager;
import dev.oyama.mtr4physics.MTR4Physics;
import java.io.IOException;

/** Placeable electrical substation marker; its electrical settings live in the world data store. */
public final class SubstationBlock extends Block {
    public SubstationBlock(AbstractBlock.Settings settings) {
        super(settings);
    }

    public static String sectionId(String dimension, BlockPos pos) {
        return "substation_" + dimension.replace(':', '_').replace('/', '_')
                + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
    }

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos,
                                BlockState newState, boolean moved) {
        if (!world.isClient && !state.isOf(newState.getBlock())) {
            try {
                WorldPhysicsSettingsManager.removeSubstation(
                        sectionId(world.getRegistryKey().getValue().toString(), pos));
            } catch (IOException | RuntimeException exception) {
                MTR4Physics.LOGGER.error("Could not remove substation settings at " + pos, exception);
            }
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos,
                              PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!world.isClient && player instanceof ServerPlayerEntity serverPlayer
                && serverPlayer.hasPermissionLevel(2)) {
            PacketByteBuf packet = PacketByteBufs.create();
            packet.writeString(world.getRegistryKey().getValue().toString(), 128);
            packet.writeBlockPos(pos);
            ServerPlayNetworking.send(serverPlayer, PhysicsNetworking.SUBSTATION_OPEN, packet);
        }
        return ActionResult.SUCCESS;
    }
}
