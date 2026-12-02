package com.financas.app.service;

import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import com.financas.app.core.Categorizer;
import com.financas.app.core.NotificationParser;
import com.financas.app.core.ParsedTransaction;
import com.financas.app.core.TextUtil;
import com.financas.app.data.Db;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Serviço que o Android chama a cada notificação nova.
 * Só lê; não guarda nada além das transações reconhecidas (e as notificações de banco
 * não reconhecidas, para você poder ajustar o leitor).
 */
public class BankNotificationListener extends NotificationListenerService {

    public static final String PREFS = "prefs";
    public static final String PREF_ALL_APPS = "all_apps";

    /** Apps de banco e carteiras conhecidos. */
    private static final Set<String> BANK_PACKAGES = new HashSet<>(Arrays.asList(
            "com.c6bank.app", "com.nu.production", "br.com.intermedium", "com.itau", "com.itau.iti",
            "com.bradesco", "br.com.bradesco.next", "com.santander.app", "br.com.bb.android",
            "br.com.gabba.Caixa", "br.gov.caixa.tem", "com.picpay", "com.mercadopago.wallet",
            "br.com.uol.ps.myaccount", "br.com.neon", "br.com.original.bank", "com.sicredi.app",
            "br.com.sicoobnet", "br.com.banrisul", "br.com.bancopan.cartoes", "br.com.digio",
            "com.btg.pactual.banking", "br.com.xp.carteira", "br.com.will.app",
            // SMS (muitos bancos também avisam por SMS)
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"));

    /** Apps de conversa e redes sociais: nunca ler (evita falsos lançamentos). */
    private static final Set<String> NEVER = new HashSet<>(Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android",
            "com.facebook.orca", "com.facebook.katana", "com.discord", "com.twitter.android",
            "com.zhiliaoapp.musically", "com.google.android.youtube", "com.android.chrome",
            "com.google.android.gm", "com.microsoft.office.outlook"));

    public static boolean isBank(String pkg) {
        if (BANK_PACKAGES.contains(pkg)) return true;
        if (debugBuild && "com.android.shell".equals(pkg)) return true; // só no APK de teste
        String p = pkg.toLowerCase();
        return p.contains("bank") || p.contains("banco");
    }

    private static boolean debugBuild;

    @Override
    public void onListenerConnected() {
        debugBuild = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            handle(sbn);
        } catch (Exception ignored) {
            // Nunca derrubar o serviço por causa de uma notificação estranha.
        }
    }

    private void handle(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.equals(getPackageName()) || NEVER.contains(pkg)) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;

        boolean bank = isBank(pkg);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (!bank && !prefs.getBoolean(PREF_ALL_APPS, false)) return;

        Bundle ex = n.extras;
        if (ex == null) return;
        String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (text.isEmpty()) text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        if (title.isEmpty() && text.isEmpty()) return;

        String source = appLabel(this, pkg);
        long ts = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        boolean saved = save(this, title, text, source, ts);
        if (!saved && bank && looksLikeMoney(title + " " + text)) {
            Db.get(this).addUnparsed(source, (title + " — " + text).trim());
        }
    }

    /**
     * Lê, categoriza e salva. Usado pelo serviço e pela tela "Testar texto".
     * @return true se reconheceu uma transação (mesmo que fosse duplicada).
     */
    public static boolean save(Context ctx, String title, String text, String source, long ts) {
        ParsedTransaction p = NotificationParser.parse(title, text);
        if (p == null) return false;
        Db db = Db.get(ctx);
        Map<String, String> rules = db.rules();
        Db.Tx t = new Db.Tx();
        t.ts = ts;
        t.amount = p.amountCents;
        t.income = p.income;
        t.type = p.type;
        t.merchant = p.merchant;
        t.category = Categorizer.categorize(p, rules);
        if (!t.income && !rules.containsValue(t.category)) {
            String current = db.nameForKey(t.category); // categoria padrão pode ter sido renomeada
            if (current != null) t.category = current;
        }
        if (!t.income && !categoryExists(db, t.category)) t.category = Categorizer.OUTROS;
        t.source = source;
        t.raw = (title + " — " + text).trim();
        boolean learned = rules.containsKey(TextUtil.merchantKey(t.merchant));
        t.confirmed = !AskCategory.shouldAsk(ctx, t, learned);
        if (db.insertTx(t) && !t.confirmed) AskCategory.notify(ctx, t);
        return true;
    }

    private static boolean categoryExists(Db db, String name) {
        for (Db.Category k : db.categories()) if (k.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static boolean looksLikeMoney(String s) {
        return s.contains("R$") || s.toLowerCase().contains("reais");
    }

    public static String appLabel(Context ctx, String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Exception e) {
            return pkg;
        }
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }
}
