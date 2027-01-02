package uk.co.traynor.nova.fixture.sms;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.provider.Telephony;
import java.util.List;

/** Emits only two hard-coded fictional conversations under this own package/UID.
 * No SMS database, carrier transport, networking or caller-controlled body text. */
public final class FixturePostReceiver extends BroadcastReceiver {
    private static final String CHANNEL = "synthetic-sms";
    @Override public void onReceive(Context context, Intent intent) {
        if (!"uk.co.traynor.nova.fixture.sms.POST".equals(intent.getAction())) return;
        if (!context.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(context))) return;
        String stage = intent.getStringExtra("stage");
        if (!"leo".equals(stage) && !"bob".equals(stage)) return;
        boolean leo = "leo".equals(stage);
        String name = leo ? "Synthetic Leo" : "Synthetic Bob";
        String shortcut = leo ? "fixture-thread-leo" : "fixture-thread-bob";
        Person owner = new Person.Builder().setName("Fixture owner").setKey("fixture-owner").build();
        Person sender = new Person.Builder().setName(name).setKey("fixture-person-" + stage).build();
        ShortcutManager shortcuts = context.getSystemService(ShortcutManager.class);
        if (shortcuts == null) throw new IllegalStateException("Shortcut service unavailable");
        Intent view = new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:"))
            .setClass(context, FixtureRoleComponents.SendTo.class);
        if (!shortcuts.addDynamicShortcuts(List.of(new ShortcutInfo.Builder(context, shortcut)
                .setShortLabel(name).setIntent(view).setPerson(sender).setLongLived(true).build()))) {
            throw new IllegalStateException("Fixture shortcut could not be created");
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) throw new IllegalStateException("Notifications unavailable");
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Synthetic SMS fixture",
                NotificationManager.IMPORTANCE_DEFAULT));
        long now = System.currentTimeMillis();
        Notification.MessagingStyle style = new Notification.MessagingStyle(owner).setGroupConversation(false);
        if (leo) {
            style.addMessage("Please get fruit for our fictional picnic.", now - 2000, sender);
            style.addMessage("Could you buy the fictional teal apples?", now - 1000, sender);
            style.addMessage("Owner outgoing fictional reply.", now, owner);
        } else {
            style.addMessage("Unrelated fictional purple notebook.", now, sender);
        }
        Notification notification = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setCategory(Notification.CATEGORY_MESSAGE).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setShortcutId(shortcut).setStyle(style).build();
        manager.notify(leo ? 101 : 102, notification);
        setResultCode(android.app.Activity.RESULT_OK);
    }
}
