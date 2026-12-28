package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pl.kataklizm.city.PowerGrid;

/** Szczyt słupa energetycznego: łączy się przewodami z najbliższymi słupami. Zerwany słup odcina prąd. */
public class PowerPoleBlock extends ShapeBlock implements EntityBlock {
    public PowerPoleBlock(Properties p, double[]... boxes) { super(p, boxes); }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) { return new PowerPoleEntity(pos, s); }

    @Override
    protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level instanceof ServerLevel server) {
            PowerGrid.broken(server, pos);
            server.playSound(null, pos, ModSounds.SPARK.get(), SoundSource.BLOCKS, 2, 0.9f + server.random.nextFloat() * 0.2f);
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 40, 0.6, 0.4, 0.6, 0.25);
        }
        super.onRemove(s, level, pos, now, moved);
    }

    /** Oś poprzeczki; przewody biegną prostopadle do niej. */
    public static Direction.Axis bar(BlockState s) { return s.getValue(FACING).getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X; }
}
