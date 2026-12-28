package pl.kataklizm.content;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Znak drogowy albo szyld: ten sam kształt, osiem obrazków. Kliknięcie w trybie budowania zmienia obrazek. */
public class VariantBlock extends ShapeBlock {
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 7);

    public VariantBlock(Properties p, double[]... boxes) {
        super(p, boxes);
        registerDefaultState(defaultBlockState().setValue(VARIANT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(VARIANT);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getAbilities().mayBuild || !player.isShiftKeyDown() && !player.isCreative()) return InteractionResult.PASS;
        if (!level.isClientSide) level.setBlock(pos, s.cycle(VARIANT), Block.UPDATE_ALL);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
