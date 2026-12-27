package net.rustr.duck;

public interface PalettedContainerCompactAccess {
    boolean rr$isStorageCompacted();

    boolean rr$compactStorage(long key);

    boolean rr$releaseCompactedStorage();
}
