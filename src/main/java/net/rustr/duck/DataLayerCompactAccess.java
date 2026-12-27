package net.rustr.duck;

public interface DataLayerCompactAccess {
    boolean rr$isLightCompacted();

    boolean rr$compactLightLayer(long key);

    boolean rr$releaseLightLayer();
}
