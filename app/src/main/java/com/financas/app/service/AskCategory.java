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
import com.financas.app.core.Categorizer;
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
    /** Botão "Investimento": abre o app para escolher se é notebook novo ou peça de um do estoque. */
    public static final String EXTRA_PICK_INVEST = "pick_invest";
    static final String ACTION_CONFIRM = "com.financas.app.CONFIRM_CATEGORY";
    static final String ACTION_DISCARD = "com.financas.app.DISCARD_TX";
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
        String m = mode(c);
        if (ASK_NEVER.equals(m)) return false;
        // Entrada: pergunta se foi venda de um item do estoque (só se houver estoque).
        if (t.income) return Db.get(c).hasStock();
        if (ASK_ALWAYS.equals(m)) return true;
        return !hasLearnedRule;
    }

    /** Nome padrão do item quando a compra vira investimento pelo botão da notificação. */
    public static String defaultItemName(Db.Tx t) {
        return t.merchant == null || t.merchant.isEmpty() ? "Notebook" : "Notebook · " + t.merchant;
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

        Intent discard = new Intent(c, CategoryActionReceiver.class).setAction(ACTION_DISCARD).putExtra(EXTRA_TX, t.id);
        PendingIntent discardPi = PendingIntent.getBroadcast(c, id + 2_000_000, discard,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String fromWho = t.merchant.isEmpty() ? "" : (t.income ? " de " : " em ") + t.merchant;
        String what = TextUtil.money(t.amount) + fromWho;
        if (t.income) {
            Intent no = new Intent(c, CategoryActionReceiver.class).setAction(ACTION_CONFIRM)
                    .putExtra(EXTRA_TX, t.id).putExtra(EXTRA_CATEGORY, Categorizer.ENTRADAS);
            PendingIntent noPi = PendingIntent.getBroadcast(c, id, no,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_tx)
                    .setColor(0xFF0F7A5A)
                    .setContentTitle("Recebeu " + what)
                    .setContentText("Foi venda de notebook? Toque para escolher qual.")
                    .setStyle(new Notification.BigTextStyle().bigText("Recebeu " + what + " (" + t.type + ").\nFoi venda de notebook? Toque para escolher qual."))
                    .setContentIntent(openPi)
                    .setAutoCancel(true)
                    .addAction(new Notification.Action.Builder(null, "💰 Foi venda", openPi).build())
                    .addAction(new Notification.Action.Builder(null, "Não", noPi).build())
                    .addAction(new Notification.Action.Builder(null, "🗑 Descartar", discardPi).build())
                    .build();
            post(nm, id, n);
            return;
        }

        Intent inv = new Intent(c, MainActivity.class).putExtra(EXTRA_PICK_INVEST, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent invPi = PendingIntent.getActivity(c, id + 1_000_000, inv,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Db.Category cat = Db.get(c).category(t.category);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_tx)
                .setColor(0xFF0F7A5A)
                .setContentTitle("Qual categoria?")
                .setContentText(what + " · sugestão: " + cat.name)
                .setStyle(new Notification.BigTextStyle().bigText(what + " (" + t.type + ")\nSugestão: " + cat.emoji + " " + cat.name
                        + "\nToque aqui para escolher outra categoria."))
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .addAction(new Notification.Action.Builder(null, "✓ " + cat.name, confirmPi).build())
                .addAction(new Notification.Action.Builder(null, "💻 Investimento", invPi).build())
                .addAction(new Notification.Action.Builder(null, "🗑 Descartar", discardPi).build())
                .build();
        post(nm, id, n);
    }

    private static void post(NotificationManager nm, int id, Notification n) {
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
