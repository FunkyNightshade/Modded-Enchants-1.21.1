package net.funky_nightshade.funkysenchants;

import io.netty.buffer.ByteBuf;
import net.funky_nightshade.funkysenchants.block.InfuserBaseBlock;
import net.funky_nightshade.funkysenchants.block.entity.ModInfuserEntity;
import net.funky_nightshade.funkysenchants.block.entity.InfuserBaseEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;


/**
 * Right-clicking an allay infuser's allay. The allay floats above its block, outside the block's own space, where a
 * block's hit box can't reach; so the client checks the use key against the allay itself, and when the allay is what
 * the player's aiming at (nearer than whatever else they are), tells the server (see AllayClickClient) to treat it as a click on the infuser.
 */
public final class AllayClick {
    private static final double MAX_SERVER_DISTANCE = 8.0;

    private AllayClick() {}

    /** A use (right-click) with either hand, or an attack (left-click: only a caught vex can be hit). */
    public record Payload(BlockPos pos, boolean offHand, boolean attack) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "allay_click"));
        public static final StreamCodec<ByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Payload::pos, ByteBufCodecs.BOOL, Payload::offHand,
                ByteBufCodecs.BOOL, Payload::attack, Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }

        public static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToServer(TYPE, STREAM_CODEC, Payload::handle);
        }

        private static void handle(Payload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) return;
                if (player.distanceToSqr(Vec3.atCenterOf(payload.pos())) > MAX_SERVER_DISTANCE * MAX_SERVER_DISTANCE) return;
                if (!(player.level().getBlockEntity(payload.pos()) instanceof ModInfuserEntity infuser)
                        || !infuser.hasCreature()) return;
                if (payload.attack()) {
                    // No further than a player can reach a mob, give or take the vex's size
                    double reach = player.entityInteractionRange() + 1.5;
                    if (player.distanceToSqr(infuser.vexPosition()) > reach * reach) return;
                    infuser.attackVex(player);
                    // (the attacker's own client has already swung)
                    player.swing(InteractionHand.MAIN_HAND);
                    return;
                }
                InteractionHand hand = payload.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                ItemStack held = player.getItemInHand(hand);
                if (infuser.nameTagUses(held)) infuser.applyNameTag(player, held);
                else if (infuser.vexUses(held)) infuser.useOnVex(player, hand, held);
                else if (InfuserBaseEntity.accepts(held)) InfuserBaseBlock.useMod(infuser, player, hand, held);
                else InfuserBaseBlock.useEmpty(infuser, player);
                player.swing(hand, true);
            });
        }
    }
}
