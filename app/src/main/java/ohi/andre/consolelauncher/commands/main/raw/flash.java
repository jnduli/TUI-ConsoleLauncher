package ohi.andre.consolelauncher.commands.main.raw;

import ohi.andre.consolelauncher.R;
import ohi.andre.consolelauncher.commands.CommandAbstraction;
import ohi.andre.consolelauncher.commands.CommandContext;
import ohi.andre.consolelauncher.managers.flashlight.TorchManager;

public class flash implements CommandAbstraction {

    @Override
    public String exec(CommandContext pack) {
        TorchManager.getInstance().toggle(pack.context);

        return null;
    }

    @Override
    public int helpRes() {
        return R.string.help_flash;
    }

    @Override
    public int[] argType() {
        return new int[0];
    }

    @Override
    public int priority() {
        return 4;
    }

    @Override
    public String onNotArgEnough(CommandContext info, int nArgs) {
        return null;
    }

    @Override
    public String onArgNotFound(CommandContext info, int index) {
        return null;
    }

}
