package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/** Får svar fra PackageInstaller, når brugeren har bekræftet eller afvist en opdatering. */
public class InstallReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Integer.MIN_VALUE);
        if (status == PackageInstaller.STATUS_SUCCESS) {
            Notify.showStatus(context, "Fyrtimer er opdateret", "Appen kører nu den nyeste version.");
        } else if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Systemet spørger selv, om installationen må fortsætte.
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirm);
                } catch (Exception ignored) {
                    // Vinduet kan ikke åbnes her - brugeren må prøve igen.
                }
            }
        } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Notify.show(context, "Opdateringen blev ikke gennemført",
                    message == null || message.isEmpty() ? "Prøv igen senere." : message);
        }
    }
}
