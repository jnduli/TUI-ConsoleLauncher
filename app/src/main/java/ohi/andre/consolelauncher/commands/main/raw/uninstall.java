package ohi.andre.consolelauncher.commands.main.raw;

import android.content.Intent;
import android.net.Uri;

import java.util.Collections;
import java.util.Set;

import ohi.andre.consolelauncher.R;
import ohi.andre.consolelauncher.access.Access;
import ohi.andre.consolelauncher.commands.CommandAbstraction;
import ohi.andre.consolelauncher.commands.CommandContext;
import ohi.andre.consolelauncher.managers.launchable.AppLauncher;
import ohi.andre.consolelauncher.tuils.Tuils;

public class uninstall implements CommandAbstraction {

    @Override
    public String exec(CommandContext pack) {
        CommandContext info = (CommandContext) pack;

        String packageName = ((AppLauncher)info.getLaunchable()).getPackageName();

        Uri packageURI = Uri.parse("package:" + packageName);
        Intent uninstallIntent = new Intent(Intent.ACTION_DELETE, packageURI);
        info.context.startActivity(uninstallIntent);

        return Tuils.EMPTYSTRING;
    }

    @Override
    public Set<Access> access() {
        return Collections.singleton(Access.UNINSTALL);
    }

    @Override
    public int helpRes() {
        return R.string.help_uninstall;
    }

    @Override
    public int[] argType() {
        return new int[]{CommandAbstraction.VISIBLE_PACKAGE};
    }

    @Override
    public int priority() {
        return 3;
    }

    @Override
    public String onNotArgEnough(CommandContext pack, int nArgs) {
        CommandContext info = (CommandContext) pack;
        return info.res.getString(helpRes());
    }

    @Override
    public String onArgNotFound(CommandContext pack, int index) {
        CommandContext info = (CommandContext) pack;
        return info.res.getString(R.string.output_appnotfound);
    }

}
