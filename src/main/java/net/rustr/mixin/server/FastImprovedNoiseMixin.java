package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ImprovedNoise.class)
public abstract class FastImprovedNoiseMixin {
    @Shadow
    @Final
    private byte[] p;
    @Shadow
    @Final
    public double xo;
    @Shadow
    @Final
    public double yo;
    @Shadow
    @Final
    public double zo;

    @Inject(method = "noise(DDD)D", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$fastNoise3D(double x, double y, double z, CallbackInfoReturnable<Double> cir) {
        if (!CommonConfig.fastNoiseAndMath) {
            return;
        }
        double dx = x + this.xo;
        double dy = y + this.yo;
        double dz = z + this.zo;
        int ix = Mth.floor(dx);
        int iy = Mth.floor(dy);
        int iz = Mth.floor(dz);
        double fx = dx - ix;
        double fy = dy - iy;
        double fz = dz - iz;

        byte[] perm = this.p;
        int a = perm[ix & 255] & 255;
        int b = perm[(ix + 1) & 255] & 255;
        int aa = perm[(a + iy) & 255] & 255;
        int ab = perm[(a + iy + 1) & 255] & 255;
        int ba = perm[(b + iy) & 255] & 255;
        int bb = perm[(b + iy + 1) & 255] & 255;

        double g000 = rr$grad(perm[(aa + iz) & 255] & 15, fx, fy, fz);
        double g100 = rr$grad(perm[(ba + iz) & 255] & 15, fx - 1.0, fy, fz);
        double g010 = rr$grad(perm[(ab + iz) & 255] & 15, fx, fy - 1.0, fz);
        double g110 = rr$grad(perm[(bb + iz) & 255] & 15, fx - 1.0, fy - 1.0, fz);
        double g001 = rr$grad(perm[(aa + iz + 1) & 255] & 15, fx, fy, fz - 1.0);
        double g101 = rr$grad(perm[(ba + iz + 1) & 255] & 15, fx - 1.0, fy, fz - 1.0);
        double g011 = rr$grad(perm[(ab + iz + 1) & 255] & 15, fx, fy - 1.0, fz - 1.0);
        double g111 = rr$grad(perm[(bb + iz + 1) & 255] & 15, fx - 1.0, fy - 1.0, fz - 1.0);

        double u = fx * fx * fx * (fx * (fx * 6.0 - 15.0) + 10.0);
        double v = fy * fy * fy * (fy * (fy * 6.0 - 15.0) + 10.0);
        double w = fz * fz * fz * (fz * (fz * 6.0 - 15.0) + 10.0);

        double x00 = g000 + u * (g100 - g000);
        double x10 = g010 + u * (g110 - g010);
        double x01 = g001 + u * (g101 - g001);
        double x11 = g011 + u * (g111 - g011);
        double y0 = x00 + v * (x10 - x00);
        double y1 = x01 + v * (x11 - x01);
        cir.setReturnValue(y0 + w * (y1 - y0));
    }

    @Unique
    private static double rr$grad(int hash, double x, double y, double z) {
        return switch (hash) {
            case 0 -> x + y;
            case 1 -> -x + y;
            case 2 -> x - y;
            case 3 -> -x - y;
            case 4 -> x + z;
            case 5 -> -x + z;
            case 6 -> x - z;
            case 7 -> -x - z;
            case 8 -> y + z;
            case 9 -> -y + z;
            case 10 -> y - z;
            case 11 -> -y - z;
            case 12 -> y + x;
            case 13 -> -y + z;
            case 14 -> -x + y;
            default -> -y - z;
        };
    }
}
