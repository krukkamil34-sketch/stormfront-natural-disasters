package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.world.WorldWeather;

/** Gaśnica: przytrzymany przycisk pryska przed siebie, gasi ogień i płonące istoty. */
public class ExtinguisherItem extends Item {
    public ExtinguisherItem(Properties p) { super(p); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity e) { return 72000; }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }

    @Override
    public void onUseTick(Level level, LivingEntity e, ItemStack stack, int left) {
        Vec3 from = e.getEyePosition(), look = e.getLookAngle();
        if (level.isClientSide) {
            for (int i = 0; i < 5; i++) {
                Vec3 v = look.scale(0.55 + level.random.nextDouble() * 0.2).add((level.random.nextDouble() - 0.5) * 0.13, (level.random.nextDouble() - 0.5) * 0.13, (level.random.nextDouble() - 0.5) * 0.13);
                level.addParticle(ParticleTypes.CLOUD, from.x + look.x * 0.7, from.y - 0.25 + look.y * 0.7, from.z + look.z * 0.7, v.x, v.y, v.z);
            }
            return;
        }
        if (left % 4 != 0) return;
        ServerLevel server = (ServerLevel) level;
        spray(server, from, look, 7);
        if (left % 8 == 0) level.playSound(null, e.getX(), e.getY(), e.getZ(), ModSounds.SPRAY.get(), SoundSource.PLAYERS, 0.7f, 1);
        if (left % 20 == 0) stack.hurtAndBreak(1, e, LivingEntity.getSlotForHand(e.getUsedItemHand()));
    }

    /** Strumień z punktu from w kierunku look: wspólny dla gaśnicy, strażaków i wozu strażackiego. */
    public static int spray(ServerLevel server, Vec3 from, Vec3 look, double range) {
        int out = 0;
        for (double d = 1; d < range; d += 1.4) {
            Vec3 p = from.add(look.scale(d));
            double r = 0.9 + d * 0.16;
            if (WorldWeather.supports(server)) out += WorldWeather.get(server).fire.extinguish(p.x, p.y, p.z, r);
            for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(p.add(-r, -r, -r)), BlockPos.containing(p.add(r, r, r)))) {
                if (server.getBlockState(q).is(BlockTags.FIRE)) {
                    server.removeBlock(q, false);
                    out++;
                }
            }
            for (LivingEntity l : server.getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(r))) l.clearFire();
        }
        return out;
    }
}
