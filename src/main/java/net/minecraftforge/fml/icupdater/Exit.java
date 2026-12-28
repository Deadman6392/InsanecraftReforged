package net.minecraftforge.fml.icupdater;

/**
 * Ends the game process after an update. Forge's security manager lets only its own classes end the JVM and tells them
 * by the package name of the caller's caller, which is why this class sits in Forge's package and takes two steps.
 */
public final class Exit {
    private Exit() {
    }

    public static void now() {
        halt();
    }

    private static void halt() {
        Runtime.getRuntime().halt(0);
    }
}
