package com.financas.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.financas.app.core.Categorizer;
import com.financas.app.core.NotificationParser;
import com.financas.app.core.ParsedTransaction;
import com.financas.app.core.TextUtil;
import com.financas.app.data.Db;
import com.financas.app.service.BankNotificationListener;
import com.financas.app.update.Updater;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int BG = Color.parseColor("#F3F5F7");
    private static final int CARD = Color.WHITE;
    private static final int PRIMARY = Color.parseColor("#14805E");
    private static final int TEXT = Color.parseColor("#1F2933");
    private static final int MUTED = Color.parseColor("#6B7785");
    private static final int RED = Color.parseColor("#C94141");
    private static final int GREEN = Color.parseColor("#17935A");
    private static final Locale BR = new Locale("pt", "BR");

    private static final String[] TABS = {"Resumo", "Lançamentos", "Fixos", "Ajustes"};
    private static final int[] CAT_COLORS = {
            Color.parseColor("#14805E"), Color.parseColor("#E07B39"), Color.parseColor("#3A6FD8"),
            Color.parseColor("#8E5AC8"), Color.parseColor("#D64C7F"), Color.parseColor("#C9A227"),
            Color.parseColor("#2BA3B5"), Color.parseColor("#7A8B99"), Color.parseColor("#5C6BC0"),
            Color.parseColor("#9E9E9E")};

    private Db db;
    private int tab = 0;
    private final Calendar month = Calendar.getInstance();
    private LinearLayout content;
    private LinearLayout tabBar;
    private Updater.Release pendingUpdate;
    private boolean checkingUpdate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = Db.get(this);
        month.set(Calendar.DAY_OF_MONTH, 1);
        clearTime(month);
        getWindow().setStatusBarColor(PRIMARY);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);

        TextView header = text("Minhas Finanças", 20, Color.WHITE, true);
        header.setBackgroundColor(PRIMARY);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(24));
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        tabBar = new LinearLayout(this);
        tabBar.setBackgroundColor(CARD);
        tabBar.setElevation(dp(8));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView t = text(TABS[i], 14, MUTED, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(14), 0, dp(14));
            t.setOnClickListener(v -> { tab = idx; render(); });
            tabBar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(tabBar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Updater.schedule(this);
        handleUpdateIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleUpdateIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        checkUpdateInBackground(false);
    }

    private void render() {
        for (int i = 0; i < tabBar.getChildCount(); i++) {
            TextView t = (TextView) tabBar.getChildAt(i);
            t.setTextColor(i == tab ? PRIMARY : MUTED);
            t.setTypeface(null, i == tab ? Typeface.BOLD : Typeface.NORMAL);
        }
        content.removeAllViews();
        if (pendingUpdate != null) content.addView(updateBanner());
        if (!listenerEnabled() && tab != 3) content.addView(permissionBanner());
        switch (tab) {
            case 0: renderSummary(); break;
            case 1: renderTransactions(); break;
            case 2: renderFixed(); break;
            default: renderSettings(); break;
        }
    }

    // ================= Resumo =================

    private void renderSummary() {
        content.addView(monthNav());
        List<Db.Tx> txs = db.listTx(monthStart(), monthEnd());
        List<Db.Fixed> fixed = db.listFixed();

        long income = 0, variable = 0, fixedTotal = 0;
        Map<String, Long> byCat = new LinkedHashMap<>();
        for (Db.Tx t : txs) {
            if (t.income) { income += t.amount; continue; }
            variable += t.amount;
            add(byCat, t.category, t.amount);
        }
        for (Db.Fixed f : fixed) {
            fixedTotal += f.amount;
            add(byCat, f.category, f.amount);
        }
        long spent = variable + fixedTotal;
        long balance = income - spent;

        LinearLayout c = card();
        c.addView(text("Saldo do mês", 14, MUTED, false));
        c.addView(text(TextUtil.money(balance), 30, balance >= 0 ? GREEN : RED, true));
        c.addView(space(8));
        c.addView(kv("Entradas", TextUtil.money(income), GREEN));
        c.addView(kv("Gastos do dia a dia", TextUtil.money(variable), RED));
        c.addView(kv("Custos fixos", TextUtil.money(fixedTotal), RED));
        c.addView(kv("Total de gastos", TextUtil.money(spent), TEXT));
        content.addView(c);

        LinearLayout cats = card();
        cats.addView(text("Gastos por categoria", 16, TEXT, true));
        cats.addView(space(6));
        if (byCat.isEmpty()) {
            cats.addView(text("Nenhum gasto neste mês ainda. Quando chegar uma notificação de compra ou Pix, ela aparece aqui.", 14, MUTED, false));
        } else {
            List<Map.Entry<String, Long>> list = new ArrayList<>(byCat.entrySet());
            list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
            for (Map.Entry<String, Long> e : list) {
                int pct = spent > 0 ? (int) Math.round(e.getValue() * 100.0 / spent) : 0;
                cats.addView(categoryBar(e.getKey(), e.getValue(), pct, colorFor(e.getKey())));
            }
        }
        content.addView(cats);
    }

    private View categoryBar(String name, long value, int pct, int color) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(8), 0, dp(4));
        LinearLayout line = new LinearLayout(this);
        TextView n = text(name, 15, TEXT, false);
        line.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(text(TextUtil.money(value) + "  ·  " + pct + "%", 14, MUTED, false));
        box.addView(line);

        LinearLayout track = new LinearLayout(this);
        track.setBackground(round(Color.parseColor("#E6EAEE"), 6));
        View fill = new View(this);
        fill.setBackground(round(color, 6));
        track.addView(fill, new LinearLayout.LayoutParams(0, dp(8), Math.max(pct, 1)));
        View rest = new View(this);
        track.addView(rest, new LinearLayout.LayoutParams(0, dp(8), Math.max(100 - pct, 0)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(8));
        lp.topMargin = dp(4);
        box.addView(track, lp);
        return box;
    }

    // ================= Lançamentos =================

    private void renderTransactions() {
        content.addView(monthNav());
        content.addView(button("+ Adicionar lançamento", v -> addTxDialog()));
        List<Db.Tx> txs = db.listTx(monthStart(), monthEnd());
        if (txs.isEmpty()) {
            LinearLayout c = card();
            c.addView(text("Nenhum lançamento neste mês.", 14, MUTED, false));
            content.addView(c);
            return;
        }
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEEE, dd/MM", BR);
        SimpleDateFormat hourFmt = new SimpleDateFormat("HH:mm", BR);
        String lastDay = "";
        LinearLayout c = null;
        for (Db.Tx t : txs) {
            String day = dayFmt.format(new Date(t.ts));
            if (!day.equals(lastDay)) {
                lastDay = day;
                TextView h = text(cap(day), 13, MUTED, true);
                h.setPadding(dp(4), dp(10), 0, dp(4));
                content.addView(h);
                c = card();
                content.addView(c);
            }
            c.addView(txRow(t, hourFmt));
        }
    }

    private View txRow(Db.Tx t, SimpleDateFormat hourFmt) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));

        View dot = new View(this);
        dot.setBackground(round(t.income ? GREEN : colorFor(t.category), 20));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.rightMargin = dp(10);
        row.addView(dot, dlp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(t.title(), 15, TEXT, true));
        String sub = t.category + " · " + t.type + " · " + hourFmt.format(new Date(t.ts));
        if (t.source != null && !t.source.isEmpty()) sub += " · " + t.source;
        col.addView(text(sub, 12, MUTED, false));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        row.addView(text((t.income ? "+ " : "- ") + TextUtil.money(t.amount), 15, t.income ? GREEN : RED, true));
        row.setOnClickListener(v -> txOptions(t));
        return row;
    }

    private void txOptions(Db.Tx t) {
        String[] opts = {"Mudar categoria", "Mudar descrição", "Ver notificação original", "Excluir"};
        new AlertDialog.Builder(this)
                .setTitle(t.title() + " — " + TextUtil.money(t.amount))
                .setItems(opts, (d, which) -> {
                    if (which == 0) pickCategory(t);
                    else if (which == 1) renameTx(t);
                    else if (which == 2) info("Notificação original", t.raw == null || t.raw.isEmpty() ? "(lançamento manual)" : t.raw);
                    else confirm("Excluir este lançamento?", () -> { db.deleteTx(t.id); render(); });
                }).show();
    }

    private void pickCategory(Db.Tx t) {
        String[] cats = t.income ? new String[]{Categorizer.ENTRADAS} : Categorizer.EXPENSE_CATEGORIES;
        new AlertDialog.Builder(this).setTitle("Categoria").setItems(cats, (d, w) -> {
            int n = db.changeCategory(t, cats[w]);
            if (n > 1) toast("Atualizei " + n + " lançamentos de \"" + t.merchant + "\". Os próximos já vêm em " + cats[w] + ".");
            else if (t.merchant != null && !t.merchant.isEmpty()) toast("Os próximos de \"" + t.merchant + "\" já vêm em " + cats[w] + ".");
            render();
        }).show();
    }

    private void renameTx(Db.Tx t) {
        EditText e = input("Descrição", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setText(t.merchant);
        new AlertDialog.Builder(this).setTitle("Descrição").setView(pad(e))
                .setPositiveButton("Salvar", (d, w) -> { db.renameTx(t.id, e.getText().toString().trim()); render(); })
                .setNegativeButton("Cancelar", null).show();
    }

    private void addTxDialog() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText value = input("Valor (ex.: 25,90)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        value.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789,."));
        value.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText desc = input("Descrição (ex.: Mercado Simpatia)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        RadioGroup kind = new RadioGroup(this);
        kind.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton out = new RadioButton(this); out.setText("Gasto"); out.setId(View.generateViewId());
        RadioButton in = new RadioButton(this); in.setText("Entrada"); in.setId(View.generateViewId());
        kind.addView(out); kind.addView(in); kind.check(out.getId());
        Spinner cat = spinner(Categorizer.EXPENSE_CATEGORIES, Categorizer.OUTROS);
        kind.setOnCheckedChangeListener((g, id) -> cat.setEnabled(id == out.getId()));
        f.addView(value); f.addView(desc); f.addView(kind); f.addView(label("Categoria")); f.addView(cat);

        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Novo lançamento").setView(pad(f))
                .setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long cents = TextUtil.parseMoney(value.getText().toString());
            if (cents <= 0) { value.setError("Valor inválido"); return; }
            Db.Tx t = new Db.Tx();
            t.income = kind.getCheckedRadioButtonId() == in.getId();
            t.amount = cents;
            t.merchant = desc.getText().toString().trim();
            t.type = "Manual";
            t.source = "";
            t.raw = "";
            t.category = t.income ? Categorizer.ENTRADAS : (String) cat.getSelectedItem();
            t.ts = timestampForSelectedMonth();
            if (!db.insertTx(t)) toast("Já existe um lançamento igual agora há pouco.");
            dlg.dismiss();
            render();
        }));
        dlg.show();
    }

    // ================= Custos fixos =================

    private void renderFixed() {
        content.addView(button("+ Adicionar custo fixo", v -> fixedDialog(null)));
        List<Db.Fixed> list = db.listFixed();
        long total = 0;
        for (Db.Fixed f : list) total += f.amount;
        LinearLayout head = card();
        head.addView(text("Total de custos fixos por mês", 14, MUTED, false));
        head.addView(text(TextUtil.money(total), 26, RED, true));
        head.addView(text("Entram em todos os meses do Resumo.", 12, MUTED, false));
        content.addView(head);

        if (list.isEmpty()) {
            LinearLayout c = card();
            c.addView(text("Cadastre aqui aluguel, internet, luz, academia, assinaturas…", 14, MUTED, false));
            content.addView(c);
            return;
        }
        LinearLayout c = card();
        for (Db.Fixed f : list) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(f.name, 15, TEXT, true));
            col.addView(text((f.dueDay > 0 ? "Vence dia " + f.dueDay + " · " : "") + f.category, 12, MUTED, false));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(text(TextUtil.money(f.amount), 15, RED, true));
            row.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(f.name)
                    .setItems(new String[]{"Editar", "Excluir"}, (d, w) -> {
                        if (w == 0) fixedDialog(f);
                        else confirm("Excluir \"" + f.name + "\"?", () -> { db.deleteFixed(f.id); render(); });
                    }).show());
            c.addView(row);
        }
        content.addView(c);
    }

    private void fixedDialog(Db.Fixed existing) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText name = input("Nome (ex.: Aluguel)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText value = input("Valor por mês (ex.: 1200,00)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        value.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789,."));
        value.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText day = input("Dia do vencimento (opcional)", InputType.TYPE_CLASS_NUMBER);
        Spinner cat = spinner(Categorizer.EXPENSE_CATEGORIES, existing != null ? existing.category : Categorizer.CASA);
        if (existing != null) {
            name.setText(existing.name);
            value.setText(TextUtil.money(existing.amount).replace("R$ ", ""));
            if (existing.dueDay > 0) day.setText(String.valueOf(existing.dueDay));
        }
        form.addView(name); form.addView(value); form.addView(day); form.addView(label("Categoria")); form.addView(cat);

        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(existing == null ? "Novo custo fixo" : "Editar custo fixo")
                .setView(pad(form)).setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            long cents = TextUtil.parseMoney(value.getText().toString());
            if (n.isEmpty()) { name.setError("Informe o nome"); return; }
            if (cents <= 0) { value.setError("Valor inválido"); return; }
            int d = 0;
            try { d = Integer.parseInt(day.getText().toString().trim()); } catch (NumberFormatException ignored) {}
            if (d < 0 || d > 31) { day.setError("Dia entre 1 e 31"); return; }
            Db.Fixed f = existing != null ? existing : new Db.Fixed();
            f.name = n; f.amount = cents; f.dueDay = d; f.category = (String) cat.getSelectedItem();
            db.saveFixed(f);
            dlg.dismiss();
            render();
        }));
        dlg.show();
    }

    // ================= Ajustes =================

    private void renderSettings() {
        boolean on = listenerEnabled();
        LinearLayout perm = card();
        perm.addView(text("Leitura de notificações", 16, TEXT, true));
        perm.addView(text(on ? "✅ Ativada. Compras e Pix dos bancos entram sozinhos."
                : "⚠️ Desativada. Toque abaixo e ative \"Minhas Finanças\".", 14, on ? GREEN : RED, false));
        perm.addView(space(6));
        perm.addView(button(on ? "Abrir configuração" : "Ativar agora", v -> openListenerSettings()));
        perm.addView(text("Se o Android mostrar \"Configuração restrita\": vá em Configurações › Apps › Minhas Finanças › ⋮ (canto de cima) › Permitir configurações restritas, e tente de novo.", 12, MUTED, false));
        content.addView(perm);

        SharedPreferences prefs = getSharedPreferences(BankNotificationListener.PREFS, MODE_PRIVATE);
        LinearLayout apps = card();
        Switch all = new Switch(this);
        all.setText("Ler notificações de todos os apps");
        all.setTextSize(15);
        all.setTextColor(TEXT);
        all.setChecked(prefs.getBoolean(BankNotificationListener.PREF_ALL_APPS, false));
        all.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean(BankNotificationListener.PREF_ALL_APPS, c).apply());
        apps.addView(all);
        apps.addView(text("Desligado (recomendado): só apps de banco, carteiras e SMS. Ligue se algum banco seu não estiver sendo lido. WhatsApp, Instagram e similares nunca são lidos.", 12, MUTED, false));
        content.addView(apps);

        LinearLayout test = card();
        test.addView(text("Testar com um texto", 16, TEXT, true));
        test.addView(text("Cole o texto de uma notificação para ver como o app entende.", 12, MUTED, false));
        test.addView(space(6));
        test.addView(button("Testar texto", v -> testDialog()));
        content.addView(test);

        List<String[]> unparsed = db.listUnparsed();
        LinearLayout un = card();
        un.addView(text("Notificações de banco não reconhecidas", 16, TEXT, true));
        if (unparsed.isEmpty()) {
            un.addView(text("Nenhuma. Se alguma compra não entrar, ela aparece aqui pra você me mandar o texto.", 12, MUTED, false));
        } else {
            un.addView(text("Toque para copiar o texto.", 12, MUTED, false));
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm", BR);
            for (String[] u : unparsed) {
                TextView tv = text(fmt.format(new Date(Long.parseLong(u[0]))) + " · " + u[1] + "\n" + u[2], 13, TEXT, false);
                tv.setPadding(0, dp(8), 0, dp(8));
                tv.setOnClickListener(v -> copy(u[2]));
                un.addView(tv);
            }
        }
        content.addView(un);

        LinearLayout ver = card();
        ver.addView(text("Versão do app: " + Updater.currentVersionName(this), 16, TEXT, true));
        ver.addView(text(pendingUpdate != null ? "Tem versão nova: " + pendingUpdate.name
                : "As atualizações chegam sozinhas por notificação.", 12, MUTED, false));
        ver.addView(space(6));
        ver.addView(button(pendingUpdate != null ? "Atualizar agora" : "Procurar atualização", v -> {
            if (pendingUpdate != null) startUpdate(pendingUpdate);
            else checkUpdateInBackground(true);
        }));
        content.addView(ver);

        LinearLayout danger = card();
        danger.addView(text("Seus dados ficam só neste celular.", 12, MUTED, false));
        TextView clear = button("Apagar todos os dados", v -> confirm("Apagar TODOS os lançamentos, custos fixos e categorias aprendidas?", () -> { db.clearAll(); render(); }));
        clear.setBackground(round(RED, 10));
        danger.addView(clear);
        content.addView(danger);
    }

    private void testDialog() {
        EditText e = input("Ex.: Compra no crédito aprovada no valor de R$ 2,00 em MERCADO SIMPATIA", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(3);
        new AlertDialog.Builder(this).setTitle("Testar texto").setView(pad(e))
                .setPositiveButton("Analisar", (d, w) -> {
                    String s = e.getText().toString().trim();
                    ParsedTransaction p = NotificationParser.parse("", s);
                    if (p == null) {
                        info("Não reconhecido", "Esse texto não foi entendido como compra, Pix ou transferência.\n\nMe mande esse texto para eu ajustar o leitor.");
                        return;
                    }
                    String cat = Categorizer.categorize(p, db.rules());
                    String msg = (p.income ? "Entrada" : "Gasto") + ": " + TextUtil.money(p.amountCents)
                            + "\nTipo: " + p.type
                            + "\nEstabelecimento: " + (p.merchant.isEmpty() ? "(não identificado)" : p.merchant)
                            + "\nCategoria: " + cat;
                    new AlertDialog.Builder(this).setTitle("Resultado").setMessage(msg)
                            .setPositiveButton("Salvar como lançamento", (d2, w2) -> {
                                BankNotificationListener.save(this, "", s, "Teste", System.currentTimeMillis());
                                toast("Salvo.");
                                render();
                            })
                            .setNegativeButton("Fechar", null).show();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    // ================= Atualização =================

    private static final String PREF_LAST_CHECK = "last_update_check";

    /** Confere no GitHub se há versão nova (no máximo a cada 3h, a não ser que seja manual). */
    private void checkUpdateInBackground(boolean manual) {
        if (checkingUpdate) return;
        SharedPreferences prefs = getSharedPreferences(BankNotificationListener.PREFS, MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (!manual && now - prefs.getLong(PREF_LAST_CHECK, 0) < 3 * 3600_000L) return;
        checkingUpdate = true;
        if (manual) toast("Procurando atualização…");
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            runOnUiThread(() -> {
                checkingUpdate = false;
                if (isFinishing()) return;
                prefs.edit().putLong(PREF_LAST_CHECK, now).apply();
                pendingUpdate = r;
                if (manual && r == null) toast("Você já está na versão mais nova.");
                render();
            });
        }).start();
    }

    private void handleUpdateIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(Updater.EXTRA_UPDATE, false)) return;
        intent.removeExtra(Updater.EXTRA_UPDATE);
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (r == null) { toast("Você já está na versão mais nova."); return; }
                pendingUpdate = r;
                render();
                startUpdate(r);
            });
        }).start();
    }

    private View updateBanner() {
        LinearLayout b = card();
        b.setBackground(round(Color.parseColor("#E3F4EC"), 14));
        b.addView(text("Atualização disponível", 15, PRIMARY, true));
        String notes = pendingUpdate.notes == null || pendingUpdate.notes.isEmpty() ? "" : "\n" + pendingUpdate.notes;
        b.addView(text(pendingUpdate.name + notes, 13, TEXT, false));
        b.addView(space(6));
        b.addView(button("Atualizar", v -> startUpdate(pendingUpdate)));
        return b;
    }

    private void startUpdate(Updater.Release r) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this).setTitle("Permitir atualizações")
                    .setMessage("Para o app se atualizar sozinho, ative \"Permitir desta fonte\" na próxima tela. Depois volte e toque em Atualizar de novo.")
                    .setPositiveButton("Abrir", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_SETTINGS));
                        }
                    })
                    .setNegativeButton("Agora não", null).show();
            return;
        }
        TextView status = text("Baixando… 0%", 15, TEXT, false);
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Atualizando").setView(pad(status))
                .setCancelable(false).create();
        dlg.show();
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, r, pct -> runOnUiThread(() -> status.setText("Baixando… " + pct + "%")));
                runOnUiThread(dlg::dismiss);
            } catch (Exception e) {
                runOnUiThread(() -> {
                    dlg.dismiss();
                    info("Não deu pra atualizar", "Confira a internet e tente de novo.\n\n" + e.getMessage());
                });
            }
        }).start();
    }

    // ================= Permissão =================

    private boolean listenerEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void openListenerSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private View permissionBanner() {
        LinearLayout b = card();
        b.setBackground(round(Color.parseColor("#FFF4E5"), 14));
        b.addView(text("Ative a leitura de notificações", 15, Color.parseColor("#8A4B00"), true));
        b.addView(text("Sem isso o app não consegue pegar suas compras e Pix automaticamente.", 13, Color.parseColor("#8A4B00"), false));
        b.addView(space(6));
        b.addView(button("Ativar", v -> openListenerSettings()));
        return b;
    }

    // ================= Mês =================

    private View monthNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(0, 0, 0, dp(8));
        TextView prev = text("‹", 28, PRIMARY, true);
        prev.setPadding(dp(16), 0, dp(16), 0);
        prev.setOnClickListener(v -> { month.add(Calendar.MONTH, -1); render(); });
        TextView next = text("›", 28, PRIMARY, true);
        next.setPadding(dp(16), 0, dp(16), 0);
        next.setOnClickListener(v -> { month.add(Calendar.MONTH, 1); render(); });
        TextView label = text(cap(new SimpleDateFormat("MMMM 'de' yyyy", BR).format(month.getTime())), 17, TEXT, true);
        label.setGravity(Gravity.CENTER);
        nav.addView(prev);
        nav.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        nav.addView(next);
        return nav;
    }

    private long monthStart() {
        return month.getTimeInMillis();
    }

    private long monthEnd() {
        Calendar c = (Calendar) month.clone();
        c.add(Calendar.MONTH, 1);
        return c.getTimeInMillis();
    }

    /** Lançamento manual: agora, se o mês aberto é o atual; senão, dia 1 do mês aberto ao meio-dia. */
    private long timestampForSelectedMonth() {
        long now = System.currentTimeMillis();
        if (now >= monthStart() && now < monthEnd()) return now;
        return monthStart() + 12 * 3600_000L;
    }

    private static void clearTime(Calendar c) {
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
    }

    // ================= Helpers de interface =================

    private int colorFor(String category) {
        int i = Arrays.asList(Categorizer.EXPENSE_CATEGORIES).indexOf(category);
        return CAT_COLORS[(i < 0 ? CAT_COLORS.length - 1 : i) % CAT_COLORS.length];
    }

    private static void add(Map<String, Long> m, String k, long v) {
        if (k == null || k.isEmpty()) k = Categorizer.OUTROS;
        Long cur = m.get(k);
        m.put(k, (cur == null ? 0 : cur) + v);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 12, MUTED, false);
        t.setPadding(dp(4), dp(10), 0, 0);
        return t;
    }

    private View space(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 14));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setElevation(dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private View kv(String k, String v, int color) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(0, dp(3), 0, dp(3));
        l.addView(text(k, 14, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(text(v, 14, color, true));
        return l;
    }

    private TextView button(String s, View.OnClickListener l) {
        TextView b = text(s, 15, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(PRIMARY, 10));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        return e;
    }

    private Spinner spinner(String[] items, String selected) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        int i = Arrays.asList(items).indexOf(selected);
        if (i >= 0) s.setSelection(i);
        return s;
    }

    private View pad(View v) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(8), dp(20), 0);
        l.addView(v);
        return l;
    }

    private void confirm(String msg, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(msg)
                .setPositiveButton("Sim", (d, w) -> yes.run())
                .setNegativeButton("Não", null).show();
    }

    private void info(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void copy(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("notificação", s));
        toast("Copiado.");
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
