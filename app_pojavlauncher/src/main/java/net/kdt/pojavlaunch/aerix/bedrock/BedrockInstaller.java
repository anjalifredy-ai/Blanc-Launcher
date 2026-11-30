package net.kdt.pojavlaunch.aerix.bedrock;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Switches the installed Minecraft to one of the player's saved builds through Android's own installer.
 * Android shows its normal confirmation, and refuses a build that is not signed by the same key.
 * An older build cannot be installed over a newer one, so the player removes the current one first.
 */
public final class BedrockInstaller {
    private BedrockInstaller() {}

    private static final String ACTION = "net.kdt.pojavlaunch.aerix.BEDROCK_INSTALL_RESULT";

    /** Opens Android's uninstall screen for Minecraft. */
    public static void uninstall(Context context) {
        Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + BedrockDetector.PACKAGE));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    /** Installs every .apk in the saved version's folder (base plus splits) as one install. */
    public static void install(Context app, BedrockVersions.Version v) throws IOException {
        final Context context = app.getApplicationContext();
        File[] apks = v.dir.listFiles((d, n) -> n.endsWith(".apk"));
        if (apks == null || apks.length == 0) throw new IOException("This saved version has no files");
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(BedrockDetector.PACKAGE);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            for (File apk : apks) {
                try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite(apk.getName(), 0, apk.length())) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                    session.fsync(out);
                }
            }
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(confirm); }
                        return;
                    }
                    try { context.unregisterReceiver(this); } catch (RuntimeException ignored) {}
                    String msg = status == PackageInstaller.STATUS_SUCCESS ? "Minecraft " + v.versionName + " installed"
                            : "Install failed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                              + (status == PackageInstaller.STATUS_FAILURE_CONFLICT ? " (remove the newer Minecraft first)" : "");
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show();
                }
            };
            IntentFilter filter = new IntentFilter(ACTION);
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else context.registerReceiver(receiver, filter);
            Intent cb = new Intent(ACTION).setPackage(context.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(context, id, cb, flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage());
        }
    }
}
