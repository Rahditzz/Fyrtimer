package dk.fyrtimer.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Modtager knapperne i alarmens besked: afvis alarmen, eller snooze den
 * 15, 30 eller 60 minutter. Der hentes ingen data her, saa det kan goeres
 * med det samme, ogsaa naar appen er lukket.
 */
public class AlarmActionReceiver extends BroadcastReceiver {

    static final String ACTION_SNOOZE = "dk.fyrtimer.app.SNOOZE";
    static final String ACTION_DISMISS = "dk.fyrtimer.app.DISMISS";
    static final String EXTRA_MINUTES = "minutes";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        String action = intent.getAction();
        if (ACTION_SNOOZE.equals(action)) {
            TempAlarm.snooze(appContext, intent.getIntExtra(EXTRA_MINUTES, 15));
        } else if (ACTION_DISMISS.equals(action)) {
            TempAlarm.dismiss(appContext);
        }
    }
}
