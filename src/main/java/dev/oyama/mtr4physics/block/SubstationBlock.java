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

/** Placeable electrical substation marker; its electrical settings live in the world data store. */
public final class SubstationBlock extends Block {
    public SubstationBlock(AbstractBlock.Settings settings) {
        super(settings);
    }

    @Override
    public ActionResult onUse(BlockState state, World world, BlockPos pos,
                              PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (!world.isClient && player instanceof ServerPlayerEntity serverPlayer
                && serverPlayer.getAbilities().creativeMode
                    || !world.isClient && player instanceof ServerPlayerEntity serverPlayer
                    && serverPlayer.hasPermissionLevel(2)) {
            PacketByteBuf packet = PacketByteBufs.create();
            packet.writeString(world.getRegistryKey().getValue().toString(), 128);
            packet.writeBlockPos(pos);
            ServerPlayNetworking.send(serverPlayer, PhysicsNetworking.SUBSTATION_OPEN, packet);
        }
        return ActionResult.SUCCESS;
    }
}
