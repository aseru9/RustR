package net.rustr.mixin.startup;

import java.io.InputStream;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.rustr.CommonConfig;
import net.rustr.engine.ModpackBootCache;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FilePackResources.class)
public abstract class ZipPackIndexMixin {
    @Unique
    private static final int RR$MAX_MISS_CACHE = 4096;
    @Unique
    private final Set<String> rr$missingPaths = ConcurrentHashMap.newKeySet(64);

    @Inject(method = "getResource(Ljava/lang/String;)Lnet/minecraft/server/packs/resources/IoSupplier;", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipKnownMissingEntry(String path, CallbackInfoReturnable<IoSupplier<InputStream>> cir) {
        if (!CommonConfig.zipPackIndexCache || path == null) {
            return;
        }
        if (this.rr$missingPaths.contains(path)) {
            cir.setReturnValue(null);
            return;
        }
        String packId = ((FilePackResources)(Object)this).packId();
        if (rr$isPersistentModPack(packId) && ModpackBootCache.isKnownPackMiss(packId + "|" + path)) {
            this.rr$missingPaths.add(path);
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "getResource(Ljava/lang/String;)Lnet/minecraft/server/packs/resources/IoSupplier;", at = @At("RETURN"), require = 0)
    private void rr$recordMissingEntry(String path, CallbackInfoReturnable<IoSupplier<InputStream>> cir) {
        if (CommonConfig.zipPackIndexCache && path != null && cir.getReturnValue() == null && this.rr$missingPaths.size() < RR$MAX_MISS_CACHE) {
            this.rr$missingPaths.add(path);
            String packId = ((FilePackResources)(Object)this).packId();
            if (rr$isPersistentModPack(packId)) {
                ModpackBootCache.recordPackMiss(packId + "|" + path);
            }
        }
    }

    @Unique
    private static boolean rr$isPersistentModPack(String packId) {
        return packId != null && (packId.endsWith(".jar") || packId.startsWith("mod/"));
    }
}
