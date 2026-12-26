package pl.kataklizm.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Ciągły szum wiatru, którego głośność i wysokość zależą od prędkości. */
class WindSound extends AbstractTickableSoundInstance {
    WindSound() {
        super(SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
        looping = true;
        delay = 0;
        relative = true;
        volume = 0.01f;
    }

    @Override
    public void tick() {
        float speed = ClientSetup.heardWind;
        volume += (Math.min(1f, speed / 60f) - volume) * 0.1f;
        pitch = 0.6f + Math.min(1f, speed / 90f) * 0.8f;
        if (speed <= 0 && volume < 0.02f) stop();
    }
}
