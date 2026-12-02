package com.financas.app.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.financas.app.MainActivity;
import com.financas.app.R;
import com.financas.app.core.TextUtil;
import com.financas.app.data.Db;

/**
 * Pergunta a categoria de um lançamento novo por notificação:
 * "✓ Mercado" confirma a sugestão; "Outra categoria" abre o app para escolher ou criar uma.
 */
public final class AskCategory {
    private AskCategory() {}

    public static final String PREF_ASK_MODE = "ask_mode";
    /** Perguntar só quando o estabelecimento é novo (ainda sem categoria escolhida por você). */
    public static final String ASK_NEW = "new";
    public static final String ASK_ALWAYS = "always";
    public static final String ASK_NEVER = "never";

    public static final String EXTRA_PICK_TX = "pick_tx";
    static final String ACTION_CONFIRM = "com.financas.app.CONFIRM_CATEGORY";
    static final String EXTRA_TX = "tx";
    static final String EXTRA_CATEGORY = "category";
    private static final String CHANNEL = "new_tx";

    public static String mode(Context c) {
        return c.getSharedPreferences(BankNotificationListener.PREFS, Context.MODE_PRIVATE)
                .getString(PREF_ASK_MODE, ASK_NEW);
    }

    public static void setMode(Context c, String mode) {
        SharedPreferences p = c.getSharedPreferences(BankNotificationListener.PREFS, Context.MODE_PRIVATE);
        p.edit().putString(PREF_ASK_MODE, mode).apply();
    }

    /** Decide se este lançamento precisa da sua confirmação. */
    public static boolean shouldAsk(Context c, Db.Tx t, boolean hasLearnedRule) {
        if (t.income) return false;
        String m = mode(c);
        if (ASK_NEVER.equals(m)) return false;
        if (ASK_ALWAYS.equals(m)) return true;
        return !hasLearnedRule;
    }

    public static void notify(Context c, Db.Tx t) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Novos lançamentos", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Pergunta a categoria de cada compra ou Pix novo");
        nm.createNotificationChannel(ch);

        int id = (int) (t.id % Integer.MAX_VALUE);
        Intent open = new Intent(c, MainActivity.class).putExtra(EXTRA_PICK_TX, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(c, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent confirm = new Intent(c, CategoryActionReceiver.class).setAction(ACTION_CONFIRM)
                .putExtra(EXTRA_TX, t.id).putExtra(EXTRA_CATEGORY, t.category);
        PendingIntent confirmPi = PendingIntent.getBroadcast(c, id, confirm,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Db.Category cat = Db.get(c).category(t.category);
        String what = TextUtil.money(t.amount) + (t.merchant.isEmpty() ? "" : " em " + t.merchant);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_tx)
                .setColor(0xFF0F7A5A)
                .setContentTitle("Qual categoria?")
                .setContentText(what + " · sugestão: " + cat.name)
                .setStyle(new Notification.BigTextStyle().bigText(what + " (" + t.type + ")\nSugestão: " + cat.emoji + " " + cat.name))
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "✓ " + cat.name, confirmPi).build())
                .addAction(new Notification.Action.Builder(null, "Outra categoria", openPi).build())
                .build();
        try {
            nm.notify("tx", id, n);
        } catch (SecurityException ignored) {
            // Notificações desativadas: o lançamento continua em "A classificar" dentro do app.
        }
    }

    public static void cancel(Context c, long txId) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel("tx", (int) (txId % Integer.MAX_VALUE));
    }
}
