package uk.co.traynor.nova.fixture.sms;

import android.app.Activity;
import android.app.Instrumentation;
import android.provider.Telephony;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;

/** Required SMS role surfaces. Deliberately never read, store or send carrier SMS. */
public final class FixtureRoleComponents {
    /** Actual framework SMS role identity before enrolment and after handback.
     * This standalone helper does not request or bypass role qualification. */
    public static final class RoleProbe extends Instrumentation {
        @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
        @Override public void onStart() {
            Bundle result = new Bundle();
            String holder = Telephony.Sms.getDefaultSmsPackage(getTargetContext());
            result.putString("nova_role_holder", holder == null ? "__none__" : holder);
            finish(Activity.RESULT_OK, result);
        }
    }
    public static final class SendTo extends Activity {
        @Override public void onCreate(Bundle state) { super.onCreate(state); finish(); }
    }
    public static final class SmsReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {}
    }
    public static final class MmsReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {}
    }
    public static final class Respond extends Service {
        @Override public IBinder onBind(Intent intent) { return null; }
        @Override public int onStartCommand(Intent intent, int flags, int id) {
            stopSelf(id);
            return START_NOT_STICKY;
        }
    }
}
