package pl.kataklizm.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.physics.HurricaneProfile;
import pl.kataklizm.physics.Kind;

/** Huragan: kategorie Saffira-Simpsona, profil Hollanda, oko, fala sztormowa, słabnięcie nad lądem. */
public class Hurricane extends Disaster {
    public Hurricane() { super(Kind.HURRICANE); }

    @Override
    public boolean init(ServerLevel level, Vec3 target) {
        HurricaneProfile profile = HurricaneProfile.of(strength);
        vmax = profile.wind();
        radius = profile.rmax();
        duration = 20 * 600;
        double a = level.random.nextDouble() * Math.PI * 2;
        x = target.x + Math.cos(a) * 240;
        z = target.z + Math.sin(a) * 240;
        y = level.getSeaLevel();
        mx = -Math.cos(a) * 0.05;
        mz = -Math.sin(a) * 0.05;
        level.setWeatherParameters(0, duration, true, true);
        return true;
    }

    @Override
    public void tick(ServerLevel level, DisasterData data) {
        // Powolne skręcanie toru w prawo (rekurwatura na półkuli północnej).
        double turn = 0.00012;
        double nmx = mx * Math.cos(turn) - mz * Math.sin(turn);
        mz = mx * Math.sin(turn) + mz * Math.cos(turn);
        mx = nmx;
        x += mx;
        z += mz;
        BlockPos eye = BlockPos.containing(x, y, z);
        if (level.hasChunkAt(eye) && !level.getBiome(eye).is(BiomeTags.IS_OCEAN)) vmax = Math.max(20, vmax * 0.99996);

        var snap = snapshot();
        for (var player : level.players()) {
            double r = Math.hypot(player.getX() - x, player.getZ() - z);
            if (r > radius * 7) continue;
            damageNear(level, data, snap, player.position());
            if (r > radius * 0.5 && level.random.nextInt(120) == 0) lightning(level, player.blockPosition());
            surge(level, data, player.blockPosition());
        }
        WindEffects.entities(level, snap, radius * 4);
    }

    private void damageNear(ServerLevel level, DisasterData data, pl.kataklizm.physics.Snapshot s, Vec3 p) {
        // Huragan jest ogromny, więc zniszczenia liczymy wokół graczy.
        for (int i = 0; i < 6; i++) {
            double ox = p.x + (level.random.nextDouble() - 0.5) * 96, oz = p.z + (level.random.nextDouble() - 0.5) * 96;
            double[] w = s.wind(ox, p.y, oz, level.getGameTime());
            if (Math.hypot(w[0], w[2]) < 30) continue;
            WindEffects.blocksAt(level, data, s, ox, oz, 4, 3);
            // Od ok. 43 m/s huragan przewraca drzewa; im silniejszy, tym częściej.
            if (Math.hypot(w[0], w[2]) > 43 && level.random.nextInt(14) < strength) {
                TreeFall.tryFell(level, data, (int) Math.floor(ox), (int) Math.floor(oz), w[0], w[2]);
            }
        }
    }

    private void lightning(ServerLevel level, BlockPos near) {
        int bx = near.getX() + level.random.nextInt(129) - 64, bz = near.getZ() + level.random.nextInt(129) - 64;
        if (!level.hasChunkAt(new BlockPos(bx, 64, bz))) return;
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz), bz)));
        level.addFreshEntity(bolt);
    }

    /** Fala sztormowa: woda wlewa się tylko tam, gdzie styka się z inną wodą (wały ją zatrzymują). */
    private void surge(ServerLevel level, DisasterData data, BlockPos near) {
        int height = (int) Math.round(HurricaneProfile.of(strength).surge() * envelope());
        int sea = level.getSeaLevel() - 1;
        for (int i = 0; i < 80; i++) {
            int bx = near.getX() + level.random.nextInt(97) - 48, bz = near.getZ() + level.random.nextInt(97) - 48;
            if (!level.hasChunkAt(new BlockPos(bx, 64, bz))) continue;
            for (int h = 1; h <= height; h++) {
                BlockPos pos = new BlockPos(bx, sea + h, bz);
                if (!Flood.canFill(level, pos)) continue;
                for (Direction d : Direction.values()) {
                    if (d != Direction.UP && !level.getFluidState(pos.relative(d)).isEmpty()) {
                        data.flood.place(level, pos, level.getGameTime() + 600 + (height - h) * 60);
                        break;
                    }
                }
            }
        }
    }
}
