package icupdater;

import java.io.File;
import java.util.Map;

import net.minecraft.launchwrapper.Launch;
import net.minecraftforge.fml.icupdater.Exit;
import net.minecraftforge.fml.relauncher.FMLLaunchHandler;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import net.minecraftforge.fml.relauncher.Side;

/**
 * The hook into the game start. Forge creates this object while it walks the mods folder for coremods, which is before
 * any mod jar is loaded, so the jars can still be replaced. The jar is named {@code !!icupdater} to be walked first;
 * a jar walked earlier is in use already and is left to the helper process ({@link Apply}).
 *
 * <p>Client only. It changes no class and registers no mod, so servers and other players never see it.
 */
@IFMLLoadingPlugin.Name("icupdater")
public final class UpdaterPlugin implements IFMLLoadingPlugin {
    public UpdaterPlugin() {
        Updater.Result result = Updater.Result.CONTINUE;
        try {
            if (FMLLaunchHandler.side() == Side.CLIENT && !Boolean.getBoolean("icupdater.skip")) {
                File home = Launch.minecraftHome != null ? Launch.minecraftHome : new File(".");
                result = new Updater(home, Apply.ui("Skip update")).run();
            }
        } catch (Throwable t) {
            System.out.println("[icupdater] not run: " + t);
        }
        if (result == Updater.Result.RESTART) {
            Exit.now();
        }
    }

    @Override
    public String[] getASMTransformerClass() {
        return new String[0];
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {
    }

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
