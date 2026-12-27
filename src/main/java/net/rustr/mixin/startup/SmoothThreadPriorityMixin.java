package net.rustr.mixin.startup;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;
import net.rustr.CommonConfig;
import net.minecraft.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Util.class)
public abstract class SmoothThreadPriorityMixin {
    @Inject(method = "lambda$makeExecutor$3", at = @At("RETURN"), require = 0)
    private static void rr$lowerWorkerPriority(
        String name, AtomicInteger counter, ForkJoinPool pool, CallbackInfoReturnable<ForkJoinWorkerThread> cir
    ) {
        if (!CommonConfig.smoothThreadPriority) {
            return;
        }
        ForkJoinWorkerThread thread = cir.getReturnValue();
        if (thread != null) {
            int drop = Runtime.getRuntime().availableProcessors() <= 4 ? 2 : 1;
            int target = Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - drop);
            if (thread.getPriority() > target) {
                try {
                    thread.setPriority(target);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    @Inject(method = "lambda$makeIoExecutor$4", at = @At("RETURN"), require = 0)
    private static void rr$lowerIoPriority(
        String name, AtomicInteger counter, boolean daemon, Runnable task, CallbackInfoReturnable<Thread> cir
    ) {
        if (!CommonConfig.smoothThreadPriority) {
            return;
        }
        Thread thread = cir.getReturnValue();
        if (thread != null) {
            int target = Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 2);
            if (thread.getPriority() > target) {
                try {
                    thread.setPriority(target);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
