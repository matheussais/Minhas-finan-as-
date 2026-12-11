package com.financas.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.financas.app.core.Categorizer;
import com.financas.app.core.NotificationParser;
import com.financas.app.core.ParsedTransaction;
import com.financas.app.core.TextUtil;
import com.financas.app.data.Db;
import com.financas.app.service.AskCategory;
import com.financas.app.service.BankNotificationListener;
import com.financas.app.ui.DonutChart;
import com.financas.app.ui.SplitBar;
import com.financas.app.update.Updater;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    // ---------- Paleta ----------
    static final int BG = 0xFFF4F6F9;
    static final int SURFACE = 0xFFFFFFFF;
    static final int PRIMARY = 0xFF0F7A5A;
    static final int PRIMARY_DARK = 0xFF0A5641;
    static final int PRIMARY_SOFT = 0xFFE3F3EC;
    static final int TEXT = 0xFF0F172A;
    static final int MUTED = 0xFF64748B;
    static final int LINE = 0xFFEDF1F5;
    static final int RED = 0xFFDC2626;
    static final int GREEN = 0xFF16A34A;
    static final int FIXED_COLOR = 0xFF6366F1;
    static final int VARIABLE_COLOR = 0xFFF59E0B;
    static final int INVEST_COLOR = 0xFF0284C7;
    static final int AMBER_BG = 0xFFFFF4DE;
    static final int AMBER_TEXT = 0xFF92400E;
    private static final Locale BR = new Locale("pt", "BR");

    private static final String[] TABS = {"Resumo", "Lançamentos", "Investimentos", "Fixos", "Ajustes"};
    private static final int[] TAB_ICONS = {R.drawable.ic_nav_resumo, R.drawable.ic_nav_lancamentos,
            R.drawable.ic_nav_invest, R.drawable.ic_nav_fixos, R.drawable.ic_nav_ajustes};
    static final int TAB_INVEST = 2, TAB_FIXED = 3, TAB_SETTINGS = 4;
    private static final String[] EMOJIS = {"🏷️", "🛒", "🍔", "🚗", "🏠", "💊", "🛍️", "🎬", "🎓", "💸", "📦",
            "🐶", "🎮", "💼", "🏋️", "✈️", "🎁", "👶", "💄", "🔧", "📱", "🍺", "☕", "🧾", "⛽", "💡", "🏦", "❤️"};
    private static final String[] INVEST_EMOJIS = {"💻", "💾", "🚗", "🏍️", "📱", "🖥️", "🎮", "⌚", "🏠", "🪙", "📦", "🔧", "🎧", "📷", "🛠️", "💎"};

    private Db db;
    private int tab = 0;
    private long investFilter = 0; // tipo de investimento selecionado (0 = todos)
    private String drillCategory; // categoria aberta no Resumo (null = visão geral)
    private final Calendar month = Calendar.getInstance();
    private LinearLayout content;
    private ScrollView scroll;
    private LinearLayout nav;
    private View fab;
    private Updater.Release pendingUpdate;
    private boolean checkingUpdate;
    private boolean classifying;

    // =====================================================================
    // Ciclo de vida
    // =====================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = Db.get(this);
        month.set(Calendar.DAY_OF_MONTH, 1);
        clearTime(month);
        setupWindow();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(96));
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));
        column.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        nav = buildNav();
        column.addView(nav, new LinearLayout.LayoutParams(-1, dp(68)));
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));

        fab = buildFab();
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        flp.setMargins(0, 0, dp(18), dp(84));
        root.addView(fab, flp);
        setContentView(root);
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (y > oy + 4) fab.animate().translationY(dp(160)).setDuration(180).start();
            else if (y < oy - 4) fab.animate().translationY(0).setDuration(180).start();
        });

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Updater.schedule(this);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        checkUpdateInBackground(false);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (tab == 0 && drillCategory != null) {
            Db.Category c = db.category(drillCategory);
            drillCategory = c.isSub() ? c.parent : null;
            render();
        } else if (tab != 0) {
            tab = 0;
            render();
        } else {
            super.onBackPressed();
        }
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra(Updater.EXTRA_UPDATE, false)) {
            intent.removeExtra(Updater.EXTRA_UPDATE);
            openUpdateFromNotification();
        }
        long inv = intent.getLongExtra(AskCategory.EXTRA_PICK_INVEST, -1);
        if (inv > 0) {
            intent.removeExtra(AskCategory.EXTRA_PICK_INVEST);
            AskCategory.cancel(this, inv);
            Db.Tx t = db.getTx(inv);
            if (t != null) {
                db.changeCategory(t, Categorizer.INVESTIMENTO);
                content.post(() -> investmentChoice(t, null));
            }
        }
        long pick = intent.getLongExtra(AskCategory.EXTRA_PICK_TX, -1);
        if (pick > 0) {
            intent.removeExtra(AskCategory.EXTRA_PICK_TX);
            AskCategory.cancel(this, pick);
            Db.Tx t = db.getTx(pick);
            if (t != null) content.post(() -> pickCategoryFor(t, null));
        }
        // Atalhos usados só pelo teste automático (APK de teste).
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            if (intent.getBooleanExtra("demo", false)) DemoData.seed(db);
            if (intent.hasExtra("tab")) tab = intent.getIntExtra("tab", 0);
            if (intent.hasExtra("cat")) drillCategory = intent.getStringExtra("cat");
            if (intent.getBooleanExtra("pick_first", false)) content.post(this::classifyPending);
            if (intent.getBooleanExtra("invest_first", false)) {
                for (Db.Tx p : db.pendingTx()) if (!p.income) {
                    db.changeCategory(p, Categorizer.INVESTIMENTO);
                    content.post(() -> investmentChoice(p, null));
                    break;
                }
            }
            if (intent.getBooleanExtra("pick_income", false)) {
                for (Db.Tx p : db.pendingTx()) if (p.income) { content.post(() -> pickSaleFor(p, null)); break; }
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void setupWindow() {
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(SURFACE);
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    // =====================================================================
    // Navegação
    // =====================================================================

    private LinearLayout buildNav() {
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(SURFACE);
        bar.setElevation(dp(12));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setBackground(ripple(0, 0));
            ImageView icon = new ImageView(this);
            icon.setImageResource(TAB_ICONS[i]);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(56), dp(30));
            icon.setPadding(dp(16), dp(4), dp(16), dp(4));
            item.addView(icon, ilp);
            TextView label = text(TABS[i], 10, MUTED, false);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setPadding(0, dp(2), 0, 0);
            item.addView(label);
            item.setOnClickListener(v -> {
                if (tab == idx && idx == 0) drillCategory = null;
                tab = idx;
                scroll.scrollTo(0, 0);
                fab.setTranslationY(0);
                render();
            });
            bar.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
        }
        return bar;
    }

    private void updateNav() {
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) nav.getChildAt(i);
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView label = (TextView) item.getChildAt(1);
            boolean on = i == tab;
            icon.setImageTintList(ColorStateList.valueOf(on ? PRIMARY : MUTED));
            icon.setBackground(on ? round(PRIMARY_SOFT, 15) : null);
            label.setTextColor(on ? PRIMARY : MUTED);
            label.setTypeface(Typeface.create("sans-serif-medium", on ? Typeface.BOLD : Typeface.NORMAL));
        }
    }

    private View buildFab() {
        ImageView f = new ImageView(this);
        f.setImageResource(R.drawable.ic_add);
        f.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        f.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF14A375, PRIMARY_DARK});
        g.setShape(GradientDrawable.OVAL);
        f.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), g, null));
        f.setElevation(dp(8));
        f.setContentDescription("Adicionar");
        f.setOnClickListener(v -> {
            if (tab == TAB_FIXED) fixedDialog(null);
            else if (tab == TAB_INVEST) newItemFlow();
            else addTxDialog();
        });
        return f;
    }

    private void render() {
        updateNav();
        content.removeAllViews();
        fab.setVisibility(tab == TAB_SETTINGS ? View.GONE : View.VISIBLE);
        switch (tab) {
            case 0:
                if (drillCategory != null) renderCategoryDetail(drillCategory);
                else renderSummary();
                break;
            case 1: renderTransactions(); break;
            case TAB_INVEST: renderInvestments(); break;
            case TAB_FIXED: renderFixed(); break;
            default: renderSettings(); break;
        }
    }

    /** Avisos que aparecem no topo (atualização, permissão, lançamentos a classificar). */
    private void addTopNotices() {
        if (pendingUpdate != null) content.addView(updateBanner());
        if (!listenerEnabled()) content.addView(permissionBanner());
        int pending = db.pendingTx().size();
        if (pending > 0) content.addView(pendingBanner(pending));
    }

    // =====================================================================
    // Resumo
    // =====================================================================

    private void renderSummary() {
        content.addView(pageHeader("Resumo", "Seu dinheiro no mês"));
        addTopNotices();

        List<Db.Tx> txs = db.listTx(monthStart(), monthEnd());
        List<Db.Fixed> fixed = db.listFixed();
        long income = 0, variable = 0, fixedTotal = 0;
        Map<String, Long> byCat = new LinkedHashMap<>();
        for (Db.Tx t : txs) {
            if (t.income) {
                if (!Categorizer.VENDA.equals(t.category)) income += t.amount;
                continue;
            }
            if (Categorizer.INVESTIMENTO.equals(t.category)) continue;
            variable += t.amount;
            add(byCat, db.topOf(t.category), t.amount);
        }
        for (Db.Fixed f : fixed) fixedTotal += f.amount;
        Invest inv = investSummary();
        long spent = variable + fixedTotal;
        long balance = income + inv.sold - spent - inv.bought;

        // Cartão principal
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF0B5E46, 0xFF13956D});
        g.setCornerRadius(dp(26));
        hero.setBackground(g);
        hero.setElevation(dp(6));
        hero.setPadding(dp(20), dp(12), dp(20), dp(20));
        hero.addView(monthNav(Color.WHITE));
        hero.addView(text("Saldo do mês", 14, 0xCCFFFFFF, false));
        TextView bal = text(TextUtil.money(balance), 34, Color.WHITE, true);
        bal.setPadding(0, dp(2), 0, dp(16));
        hero.addView(bal);
        LinearLayout stats = new LinearLayout(this);
        stats.addView(heroStat("Entradas", income + inv.sold, "↑",
                inv.sold > 0 ? "vendas " + TextUtil.money(inv.sold) : null), new LinearLayout.LayoutParams(0, -2, 1));
        stats.addView(heroStat("Variáveis", variable, "↓"), new LinearLayout.LayoutParams(0, -2, 1));
        hero.addView(stats);
        LinearLayout stats2 = new LinearLayout(this);
        stats2.setPadding(0, dp(10), 0, 0);
        stats2.addView(heroStat("Fixos", fixedTotal, "↻"), new LinearLayout.LayoutParams(0, -2, 1));
        stats2.addView(heroStat("Lucro investimentos", inv.profit, "📈"), new LinearLayout.LayoutParams(0, -2, 1));
        hero.addView(stats2);
        content.addView(hero, cardParams());

        // Investimentos
        content.addView(investCard(inv));

        // Para onde foi o dinheiro
        long out = spent + inv.bought;
        LinearLayout split = card();
        split.addView(cardTitle("Para onde foi o dinheiro", out > 0 ? "Total que saiu: " + TextUtil.money(out) : null));
        SplitBar bar = new SplitBar(this);
        bar.setData(new float[]{fixedTotal, variable, inv.bought}, new int[]{FIXED_COLOR, VARIABLE_COLOR, INVEST_COLOR});
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(14);
        blp.bottomMargin = dp(12);
        split.addView(bar, blp);
        split.addView(legendRow(FIXED_COLOR, "Custos fixos", fixedTotal, out));
        split.addView(legendRow(VARIABLE_COLOR, "Gastos variáveis", variable, out));
        split.addView(legendRow(INVEST_COLOR, "Investimentos", inv.bought, out));
        content.addView(split);

        // Pizza dos variáveis
        LinearLayout pie = card();
        pie.addView(cardTitle("Gastos variáveis", "Seus gastos do dia a dia · toque numa categoria"));
        if (byCat.isEmpty()) {
            pie.addView(emptyState("🧾", "Nenhum gasto variável neste mês",
                    "Quando chegar uma compra ou Pix, ela aparece aqui."));
        } else {
            List<Map.Entry<String, Long>> list = new ArrayList<>(byCat.entrySet());
            list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
            float[] vals = new float[list.size()];
            int[] cols = new int[list.size()];
            for (int i = 0; i < list.size(); i++) {
                vals[i] = list.get(i).getValue();
                cols[i] = db.category(list.get(i).getKey()).color;
            }
            DonutChart chart = new DonutChart(this);
            chart.setData(vals, cols, TextUtil.money(variable), "em " + list.size() + (list.size() == 1 ? " categoria" : " categorias"));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.topMargin = dp(12);
            clp.bottomMargin = dp(8);
            pie.addView(chart, clp);
            for (int i = 0; i < list.size(); i++) {
                Map.Entry<String, Long> e = list.get(i);
                final int idx = i;
                View row = categoryRow(db.category(e.getKey()), e.getValue(), variable);
                row.setOnClickListener(v -> { drillCategory = e.getKey(); scroll.scrollTo(0, 0); render(); });
                row.setOnTouchListener((v, ev) -> { chart.highlight(idx); return false; });
                pie.addView(row);
            }
        }
        content.addView(pie);

        // Custos fixos
        LinearLayout fx = card();
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(cardTitle("Custos fixos", fixed.isEmpty() ? null : TextUtil.money(fixedTotal) + " por mês"),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView manage = text("Gerenciar", 14, PRIMARY, true);
        manage.setPadding(dp(10), dp(8), 0, dp(8));
        manage.setOnClickListener(v -> { tab = TAB_FIXED; render(); });
        head.addView(manage);
        fx.addView(head);
        if (fixed.isEmpty()) {
            fx.addView(emptyState("📅", "Nenhum custo fixo", "Cadastre aluguel, internet, luz, assinaturas…"));
        } else {
            for (Db.Fixed f : fixed) fx.addView(fixedRow(f));
        }
        content.addView(fx);
    }

    private View heroStat(String label, long value, String arrow, String sub) {
        LinearLayout l = (LinearLayout) heroStat(label, value, arrow);
        if (sub != null) l.addView(text(sub, 11, 0xBFFFFFFF, false));
        return l;
    }

    private View heroStat(String label, long value, String arrow) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(arrow + " " + label, 12, 0xBFFFFFFF, false));
        TextView v = text(TextUtil.money(value), 14, Color.WHITE, true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(v);
        return l;
    }

    private View legendRow(int color, String label, long value, long total) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(0, dp(4), 0, dp(4));
        View dot = new View(this);
        dot.setBackground(round(color, 6));
        LinearLayout.LayoutParams d = new LinearLayout.LayoutParams(dp(12), dp(12));
        d.rightMargin = dp(10);
        l.addView(dot, d);
        l.addView(text(label, 14, TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
        int pct = total > 0 ? (int) Math.round(value * 100.0 / total) : 0;
        l.addView(text(TextUtil.money(value), 14, TEXT, true));
        TextView p = text(pct + "%", 13, MUTED, false);
        p.setGravity(Gravity.END);
        l.addView(p, new LinearLayout.LayoutParams(dp(48), -2));
        return l;
    }

    private View categoryRow(Db.Category c, long value, long total) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));
        row.setBackground(ripple(SURFACE, 12));
        row.addView(emojiBadge(c), badgeParams());

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.addView(text(c.name, 15, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(text(TextUtil.money(value), 15, TEXT, true));
        col.addView(top);
        int pct = total > 0 ? (int) Math.round(value * 100.0 / total) : 0;
        LinearLayout barRow = new LinearLayout(this);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout track = new LinearLayout(this);
        track.setBackground(round(LINE, 4));
        View fill = new View(this);
        fill.setBackground(round(c.color, 4));
        track.addView(fill, new LinearLayout.LayoutParams(0, dp(6), Math.max(pct, 2)));
        track.addView(new View(this), new LinearLayout.LayoutParams(0, dp(6), Math.max(100 - pct, 0)));
        barRow.addView(track, new LinearLayout.LayoutParams(0, dp(6), 1));
        TextView p = text(pct + "%", 12, MUTED, false);
        p.setGravity(Gravity.END);
        barRow.addView(p, new LinearLayout.LayoutParams(dp(42), -2));
        LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(-1, -2);
        brp.topMargin = dp(6);
        col.addView(barRow, brp);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        TextView chev = text("›", 22, 0xFFB0BAC6, false);
        chev.setPadding(dp(10), 0, 0, 0);
        row.addView(chev);
        return row;
    }

    // =====================================================================
    // Investimentos (compra e venda: notebooks, SSD, carro… separados por tipo)
    // =====================================================================

    static class Invest {
        long bought, sold, profit, stockValue;
        int boughtCount, soldCount, stockCount;
        List<Db.Item> stock = new ArrayList<>(), soldItems = new ArrayList<>(), boughtItems = new ArrayList<>();
    }

    /** Números do mês; typeId = 0 soma todos os tipos. */
    private Invest investSummary(long typeId) {
        Invest r = new Invest();
        for (Db.Item i : db.itemsBought(monthStart(), monthEnd())) if (typeId == 0 || i.typeId == typeId) r.boughtItems.add(i);
        for (Db.Item i : db.itemsSold(monthStart(), monthEnd())) if (typeId == 0 || i.typeId == typeId) r.soldItems.add(i);
        for (Db.Item i : db.itemsInStock()) if (typeId == 0 || i.typeId == typeId) r.stock.add(i);
        for (Db.Item i : r.boughtItems) { r.bought += i.cost; r.boughtCount++; }
        r.bought += db.extrasBetween(monthStart(), monthEnd(), typeId); // peças e gastos do mês também são investimento
        for (Db.Item i : r.soldItems) { r.sold += i.saleValue; r.profit += i.profit(); r.soldCount++; }
        for (Db.Item i : r.stock) { r.stockValue += i.totalCost(); r.stockCount++; }
        return r;
    }

    private Invest investSummary() {
        return investSummary(0);
    }

    private String typeNames() {
        StringBuilder sb = new StringBuilder();
        for (Db.InvType t : db.invTypes()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(t.name);
        }
        return sb.toString();
    }

    /** Cartão de investimentos no Resumo: lucro total e uma linha por tipo. */
    private View investCard(Invest inv) {
        LinearLayout c = card();
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(cardTitle("📈 Investimentos", "Compra e venda no mês · " + typeNames()), new LinearLayout.LayoutParams(0, -2, 1));
        TextView open = text("Ver", 14, PRIMARY, true);
        open.setPadding(dp(10), dp(8), 0, dp(8));
        head.addView(open);
        c.addView(head);
        TextView lucro = text((inv.profit >= 0 ? "+ " : "- ") + TextUtil.money(Math.abs(inv.profit)), 28, inv.profit >= 0 ? GREEN : RED, true);
        lucro.setPadding(0, dp(10), 0, 0);
        c.addView(lucro);
        c.addView(text("de lucro em " + inv.soldCount + (inv.soldCount == 1 ? " venda" : " vendas"), 13, MUTED, false));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(14), 0, 0);
        row.addView(miniStat("Comprado", TextUtil.money(inv.bought), inv.boughtCount + " un."), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(miniStat("Vendido", TextUtil.money(inv.sold), inv.soldCount + " un."), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(miniStat("Em estoque", TextUtil.money(inv.stockValue), inv.stockCount + " un."), new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(row);
        List<Db.InvType> types = db.invTypes();
        if (types.size() > 1) {
            View line = new View(this);
            line.setBackgroundColor(LINE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
            lp.topMargin = dp(12);
            lp.bottomMargin = dp(4);
            c.addView(line, lp);
            for (Db.InvType t : types) {
                Invest ti = investSummary(t.id);
                View r = typeRow(t, ti, false);
                r.setOnClickListener(v -> { investFilter = t.id; tab = TAB_INVEST; scroll.scrollTo(0, 0); render(); });
                c.addView(r);
            }
        }
        c.setOnClickListener(v -> { investFilter = 0; tab = TAB_INVEST; scroll.scrollTo(0, 0); render(); });
        return c;
    }

    /** Linha de um tipo: ícone, nome, lucro do mês e estoque. */
    private View typeRow(Db.InvType t, Invest ti, boolean chevron) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));
        row.setBackground(ripple(SURFACE, 12));
        TextView b = text(t.emoji, 18, TEXT, false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(withAlpha(t.color, 0x22), 12));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(38), dp(38));
        bp.rightMargin = dp(12);
        row.addView(b, bp);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(t.name, 15, TEXT, true));
        col.addView(text(ti.stockCount + " em estoque (" + TextUtil.money(ti.stockValue) + ") · "
                + ti.soldCount + (ti.soldCount == 1 ? " venda" : " vendas"), 12, MUTED, false));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        right.addView(text((ti.profit >= 0 ? "+ " : "- ") + TextUtil.money(Math.abs(ti.profit)), 14, ti.profit > 0 ? GREEN : ti.profit < 0 ? RED : MUTED, true));
        TextView l = text("lucro", 11, MUTED, false);
        l.setGravity(Gravity.END);
        right.addView(l);
        row.addView(right);
        if (chevron) {
            TextView ch = text("›", 20, 0xFFB0BAC6, false);
            ch.setPadding(dp(10), 0, 0, 0);
            row.addView(ch);
        }
        return row;
    }

    private View miniStat(String label, String value, String sub) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(label, 12, MUTED, false));
        TextView v = text(value, 14, TEXT, true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(v);
        l.addView(text(sub, 12, MUTED, false));
        return l;
    }

    private void renderInvestments() {
        List<Db.InvType> types = db.invTypes();
        Db.InvType filter = null;
        for (Db.InvType t : types) if (t.id == investFilter) filter = t;
        if (filter == null) investFilter = 0;
        content.addView(pageHeader("Investimentos", filter == null ? "Compra e venda · " + typeNames() : filter.emoji + " " + filter.name));
        addTopNotices();

        // Filtro por tipo
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.addView(typeChip("Todos", 0, investFilter == 0));
        for (Db.InvType t : types) chips.addView(typeChip(t.emoji + " " + t.name, t.id, investFilter == t.id));
        TextView addType = text("＋ Novo tipo", 14, PRIMARY, true);
        addType.setBackground(round(PRIMARY_SOFT, 18));
        addType.setPadding(dp(14), dp(8), dp(14), dp(8));
        addType.setOnClickListener(v -> invTypeDialog(null, id -> { investFilter = id; render(); }));
        chips.addView(addType);
        hs.addView(chips);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.bottomMargin = dp(12);
        content.addView(hs, hp);

        Invest inv = investSummary(investFilter);
        int[] colors = filter == null ? new int[]{0xFF075985, 0xFF0EA5E9}
                : new int[]{darker(filter.color), filter.color};
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(dp(26));
        hero.setBackground(g);
        hero.setElevation(dp(6));
        hero.setPadding(dp(20), dp(12), dp(20), dp(20));
        hero.addView(monthNav(Color.WHITE));
        hero.addView(text(filter == null ? "Lucro do mês" : "Lucro do mês · " + filter.name, 14, 0xCCFFFFFF, false));
        TextView lucro = text((inv.profit < 0 ? "- " : "") + TextUtil.money(Math.abs(inv.profit)), 34, Color.WHITE, true);
        lucro.setPadding(0, dp(2), 0, dp(14));
        hero.addView(lucro);
        LinearLayout st = new LinearLayout(this);
        st.addView(heroStat("Comprado", inv.bought, "↓"), new LinearLayout.LayoutParams(0, -2, 1));
        st.addView(heroStat("Vendido", inv.sold, "↑"), new LinearLayout.LayoutParams(0, -2, 1));
        st.addView(heroStat("Estoque", inv.stockValue, "📦"), new LinearLayout.LayoutParams(0, -2, 1));
        hero.addView(st);
        content.addView(hero, cardParams());

        if (filter == null && types.size() > 1) {
            LinearLayout byType = card();
            byType.addView(cardTitle("Por tipo", "Toque para ver só um tipo"));
            for (Db.InvType t : types) {
                View r = typeRow(t, investSummary(t.id), true);
                r.setOnClickListener(v -> { investFilter = t.id; scroll.scrollTo(0, 0); render(); });
                byType.addView(r);
            }
            content.addView(byType);
        }
        if (filter != null) {
            final Db.InvType ft = filter;
            TextView edit = text("Renomear, trocar ícone ou excluir \"" + filter.name + "\"", 13, PRIMARY, true);
            edit.setPadding(dp(6), 0, 0, dp(12));
            edit.setOnClickListener(v -> invTypeOptions(ft));
            content.addView(edit);
        }

        LinearLayout stock = card();
        stock.addView(cardTitle("Em estoque · " + inv.stockCount,
                inv.stockCount == 0 ? null : TextUtil.money(inv.stockValue) + " investidos · toque para vender"));
        if (inv.stock.isEmpty()) {
            stock.addView(emptyState(filter == null ? "📦" : filter.emoji, "Nada em estoque",
                    "Quando uma compra chegar, escolha \"Investimento\". Ou toque em + para cadastrar."));
        } else {
            for (Db.Item i : inv.stock) stock.addView(itemRow(i, filter == null));
        }
        content.addView(stock);

        LinearLayout sold = card();
        sold.addView(cardTitle("Vendidos no mês · " + inv.soldCount,
                inv.soldCount == 0 ? null : "Lucro: " + TextUtil.money(inv.profit)));
        if (inv.soldItems.isEmpty()) {
            sold.addView(emptyState("💰", "Nenhuma venda neste mês",
                    "Quando cair um Pix ou transferência, o app pergunta se foi venda."));
        } else {
            for (Db.Item i : inv.soldItems) sold.addView(itemRow(i, filter == null));
        }
        content.addView(sold);
    }

    private View typeChip(String label, long id, boolean on) {
        TextView c = text(label, 14, on ? Color.WHITE : TEXT, on);
        c.setBackground(round(on ? PRIMARY : SURFACE, 18));
        c.setElevation(on ? 0 : dp(1));
        c.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8);
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(2);
        c.setLayoutParams(lp);
        c.setOnClickListener(v -> { investFilter = id; render(); });
        return c;
    }

    private static int darker(int color) {
        int r = (int) (((color >> 16) & 0xFF) * 0.62), g = (int) (((color >> 8) & 0xFF) * 0.62), b = (int) ((color & 0xFF) * 0.62);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    interface OnType {
        void picked(long typeId);
    }

    /** Criar (existing = null) ou editar um tipo de investimento. */
    private void invTypeDialog(Db.InvType existing, OnType onSaved) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText name = input("Nome (ex.: Notebooks, SSD, Carro, Celulares)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (existing != null) name.setText(existing.name);
        f.addView(name);
        f.addView(label("Ícone"));
        final String[] emoji = {existing != null ? existing.emoji : "📦"};
        f.addView(emojiChooser(emoji, INVEST_EMOJIS));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(existing == null ? "Novo tipo de investimento" : "Editar tipo")
                .setView(pad(f)).setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = cap(name.getText().toString().trim());
            if (n.isEmpty()) { name.setError("Digite um nome"); return; }
            for (Db.InvType t : db.invTypes()) {
                if (t.name.equalsIgnoreCase(n) && (existing == null || t.id != existing.id)) { name.setError("Já existe"); return; }
            }
            long id;
            if (existing != null) {
                existing.name = n;
                existing.emoji = emoji[0];
                db.updateInvType(existing);
                id = existing.id;
            } else {
                id = db.addInvType(n, emoji[0]);
            }
            dlg.dismiss();
            onSaved.picked(id);
        }));
        dlg.show();
    }

    private void invTypeOptions(Db.InvType t) {
        List<Db.InvType> others = new ArrayList<>();
        for (Db.InvType o : db.invTypes()) if (o.id != t.id) others.add(o);
        List<String> opts = new ArrayList<>();
        opts.add("Renomear ou trocar ícone");
        if (!others.isEmpty()) opts.add("Excluir tipo");
        new AlertDialog.Builder(this).setTitle(t.emoji + "  " + t.name).setItems(opts.toArray(new String[0]), (d, w) -> {
            if (w == 0) invTypeDialog(t, id -> render());
            else {
                String[] names = new String[others.size()];
                for (int i = 0; i < others.size(); i++) names[i] = others.get(i).emoji + "  " + others.get(i).name;
                new AlertDialog.Builder(this).setTitle("Os itens de \"" + t.name + "\" vão para:").setItems(names, (d2, w2) -> {
                    db.deleteInvType(t.id, others.get(w2).id);
                    investFilter = others.get(w2).id;
                    render();
                }).setNegativeButton("Cancelar", null).show();
            }
        }).show();
    }

    /** Escolher o tipo; se só existe um, escolhe direto. */
    private void pickInvType(String title, OnType onPick, Runnable onCancel) {
        List<Db.InvType> types = db.invTypes();
        if (types.size() == 1) { onPick.picked(types.get(0).id); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(8));
        box.addView(text(title, 20, TEXT, true));
        TextView sub = text("Qual tipo de investimento?", 14, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(10));
        box.addView(sub);
        final boolean[] handled = {false};
        AlertDialog dlg = new AlertDialog.Builder(this).setView(box)
                .setOnCancelListener(d -> { if (!handled[0] && onCancel != null) onCancel.run(); })
                .create();
        for (Db.InvType t : types) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(10), dp(8), dp(10));
            row.setBackground(ripple(SURFACE, 14));
            TextView b = text(t.emoji, 20, TEXT, false);
            b.setGravity(Gravity.CENTER);
            b.setBackground(round(withAlpha(t.color, 0x22), 14));
            row.addView(b, badgeParams());
            row.addView(text(t.name, 16, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> { handled[0] = true; dlg.dismiss(); onPick.picked(t.id); });
            box.addView(row);
        }
        TextView add = text("＋  Novo tipo", 15, PRIMARY, true);
        add.setPadding(dp(14), dp(14), dp(8), dp(14));
        add.setOnClickListener(v -> {
            handled[0] = true;
            dlg.dismiss();
            invTypeDialog(null, onPick);
        });
        box.addView(add);
        dlg.show();
    }

    private View itemRow(Db.Item i, boolean showType) {
        Db.InvType type = db.invType(i.typeId);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));
        row.setBackground(ripple(SURFACE, 12));
        TextView badge = text(i.sold() ? "💰" : (type != null ? type.emoji : "📦"), 20, TEXT, false);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(withAlpha(type != null ? type.color : INVEST_COLOR, 0x22), 14));
        row.addView(badge, badgeParams());
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(i.name, 15, TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(name);
        SimpleDateFormat f = new SimpleDateFormat("dd/MM", BR);
        String sub;
        if (i.sold()) {
            sub = "Custou " + TextUtil.money(i.totalCost()) + " → vendido " + TextUtil.money(i.saleValue);
        } else {
            long days = Math.max(0, (System.currentTimeMillis() - i.buyTs) / 86_400_000L);
            sub = "Comprado em " + f.format(new Date(i.buyTs)) + " · há " + days + (days == 1 ? " dia" : " dias");
        }
        if (i.extras > 0) {
            sub = TextUtil.money(i.cost) + " + " + TextUtil.money(i.extras) + " em peças · " + sub;
        }
        if (showType && type != null && db.invTypes().size() > 1) sub = type.name + " · " + sub;
        TextView s = text(sub, 12, MUTED, false);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(s);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        if (i.sold()) {
            long p = i.profit();
            right.addView(text((p >= 0 ? "+ " : "- ") + TextUtil.money(Math.abs(p)), 15, p >= 0 ? GREEN : RED, true));
            int margin = i.totalCost() > 0 ? (int) Math.round(p * 100.0 / i.totalCost()) : 0;
            TextView m = text(margin + "%", 12, MUTED, false);
            m.setGravity(Gravity.END);
            right.addView(m);
        } else {
            right.addView(text(TextUtil.money(i.totalCost()), 15, TEXT, true));
            if (i.extras > 0) {
                TextView tot = text("custo total", 11, MUTED, false);
                tot.setGravity(Gravity.END);
                right.addView(tot);
            }
        }
        right.setPadding(dp(8), 0, 0, 0);
        row.addView(right);
        row.setOnClickListener(v -> itemOptions(i));
        return row;
    }

    private void itemOptions(Db.Item i) {
        List<String> ol = new ArrayList<>();
        if (!i.sold()) ol.add("Registrar venda");
        ol.add("＋ Adicionar peça ou gasto");
        ol.add("Ver custos (" + TextUtil.money(i.totalCost()) + ")");
        ol.add("Editar");
        if (db.invTypes().size() > 1) ol.add("Mudar tipo");
        if (i.sold()) ol.add("Desfazer venda");
        ol.add("Excluir");
        String[] opts = ol.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle(i.name).setItems(opts, (d, w) -> {
            String o = opts[w];
            if (o.equals("Registrar venda")) sellDialog(i, -1, 0);
            else if (o.startsWith("＋")) addExtraDialog(i, null, null);
            else if (o.startsWith("Ver custos")) costsDialog(i);
            else if (o.equals("Editar")) itemDialog(i, i.typeId);
            else if (o.equals("Mudar tipo")) pickInvType(i.name, id -> { i.typeId = id; db.updateItem(i); render(); }, null);
            else if (o.equals("Desfazer venda")) { db.undoSale(i); render(); }
            else confirm("Excluir \"" + i.name + "\"?", () -> { db.deleteItem(i.id); render(); });
        }).show();
    }

    /** Botão +: escolhe o tipo (se houver mais de um) e cadastra o item comprado. */
    private void newItemFlow() {
        if (investFilter > 0) { itemDialog(null, investFilter); return; }
        pickInvType("Cadastrar compra", id -> itemDialog(null, id), null);
    }

    /** Cadastrar (ou editar) um item comprado, com a data da compra (e da venda, se vendido). */
    private void itemDialog(Db.Item existing, long typeId) {
        Db.InvType type = db.invType(typeId);
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText name = input("O que é (ex.: " + exampleFor(type) + ")", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText cost = moneyInput(existing != null ? "Preço de compra (ex.: 1200,00)" : "Valor (ex.: 90,00)");
        long[] buyDate = {existing != null ? existing.buyTs : timestampForSelectedMonth()};
        EditText qty = input("Quantidade", InputType.TYPE_CLASS_NUMBER);
        qty.setText("1");
        RadioGroup mode = new RadioGroup(this);
        mode.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton each = new RadioButton(this); each.setText("Valor de cada"); each.setId(View.generateViewId());
        RadioButton total = new RadioButton(this); total.setText("Valor total"); total.setId(View.generateViewId());
        mode.addView(each); mode.addView(total); mode.check(each.getId());
        TextView preview = text("", 13, PRIMARY, true);
        long[] saleDate = {existing != null && existing.sold() ? existing.saleTs : 0};
        if (existing != null) {
            name.setText(existing.name);
            cost.setText(TextUtil.money(existing.cost).replace("R$ ", ""));
        }
        f.addView(name);
        f.addView(cost);
        if (existing == null) {
            f.addView(label("Quantas unidades?"));
            f.addView(qty);
            f.addView(mode);
            f.addView(preview);
            Runnable upd = () -> preview.setText(unitsPreview(cost, qty, mode.getCheckedRadioButtonId() == total.getId()));
            android.text.TextWatcher w = new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
                public void onTextChanged(CharSequence a, int b, int c, int d) {}
                public void afterTextChanged(android.text.Editable e) { upd.run(); }
            };
            cost.addTextChangedListener(w);
            qty.addTextChangedListener(w);
            mode.setOnCheckedChangeListener((g, id) -> upd.run());
        }
        f.addView(label("Data da compra"));
        f.addView(dateField(buyDate));
        if (saleDate[0] > 0) {
            f.addView(label("Data da venda"));
            f.addView(dateField(saleDate));
        }
        f.addView(note("A data decide em qual mês a compra entra no Resumo."));
        String title = existing != null ? "Editar" : (type != null ? type.emoji + " " + type.name + ": compra" : "Compra");
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(title)
                .setView(pad(f)).setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            long c = TextUtil.parseMoney(cost.getText().toString());
            if (n.isEmpty()) { name.setError("Informe o que é"); return; }
            if (c <= 0) { cost.setError("Valor inválido"); return; }
            if (existing != null) {
                existing.name = n;
                existing.cost = c;
                existing.buyTs = buyDate[0];
                if (saleDate[0] > 0) existing.saleTs = saleDate[0];
                db.updateItem(existing);
            } else {
                int q = parseQty(qty);
                if (q < 1) { qty.setError("Mínimo 1"); return; }
                long totalCost = mode.getCheckedRadioButtonId() == total.getId() ? c : c * q;
                db.addItems(n, totalCost, q, buyDate[0], 0, typeId);
                if (q > 1) toast(q + " unidades de " + n + " no estoque");
            }
            dlg.dismiss();
            render();
        }));
        dlg.show();
    }

    /** Campo de data que abre o calendário. holder[0] guarda o horário em milissegundos. */
    private TextView dateField(long[] holder) {
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy", BR);
        TextView t = text("📅  " + fmt.format(new Date(holder[0])) + "   ▾", 16, TEXT, false);
        t.setBackground(round(LINE, 12));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(holder[0]);
            new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
                Calendar n = Calendar.getInstance();
                n.setTimeInMillis(holder[0]);
                n.set(y, m, d, 12, 0, 0);
                holder[0] = n.getTimeInMillis();
                t.setText("📅  " + fmt.format(new Date(holder[0])) + "   ▾");
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });
        return t;
    }

    private static String exampleFor(Db.InvType t) {
        if (t == null) return "Dell Latitude i5";
        String n = TextUtil.normalize(t.name);
        if (n.contains("ssd") || n.contains("hd")) return "SSD Kingston 480GB";
        if (n.contains("carro") || n.contains("veic") || n.contains("moto")) return "Gol 2012 1.0";
        if (n.contains("celular") || n.contains("iphone")) return "iPhone 11 64GB";
        if (n.contains("note")) return "Dell Latitude i5 8GB";
        return t.name + " — modelo";
    }

    /** Registrar a venda de um item (valor digitado ou vindo de uma entrada). */
    private void sellDialog(Db.Item i, long presetValue, long saleTx) {
        EditText value = moneyInput("Valor da venda (ex.: 1800,00)");
        if (presetValue > 0) value.setText(TextUtil.money(presetValue).replace("R$ ", ""));
        TextView hint = text("Custo total: " + TextUtil.money(i.totalCost())
                + (i.extras > 0 ? " (compra " + TextUtil.money(i.cost) + " + peças " + TextUtil.money(i.extras) + ")" : ""), 13, MUTED, false);
        long[] when = {saleTx > 0 ? db.getTx(saleTx).ts : timestampForSelectedMonth()};
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.addView(hint);
        f.addView(value);
        f.addView(label("Data da venda"));
        f.addView(dateField(when));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Venda: " + i.name).setView(pad(f))
                .setPositiveButton("Registrar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long val = TextUtil.parseMoney(value.getText().toString());
            if (val <= 0) { value.setError("Valor inválido"); return; }
            db.sellItem(i.id, val, when[0], saleTx);
            dlg.dismiss();
            long p = val - i.totalCost();
            toast((p >= 0 ? "Lucro de " : "Prejuízo de ") + TextUtil.money(Math.abs(p)) + " 💰");
            render();
        }));
        dlg.show();
    }

    /** Entrada recebida: foi venda? De qual item (agrupados por tipo)? */
    private void pickSaleFor(Db.Tx t, Runnable after) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(8));
        box.addView(text("Foi venda?", 20, TEXT, true));
        TextView sub = text("Recebeu " + TextUtil.money(t.amount) + (t.merchant.isEmpty() ? "" : " de " + t.merchant)
                + "\n" + t.type + (t.source == null || t.source.isEmpty() ? "" : " · " + t.source), 14, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(10));
        box.addView(sub);
        final AlertDialog[] self = new AlertDialog[1];
        box.addView(fixAmountLink(() -> { self[0].dismiss(); changeAmount(t, () -> pickSaleFor(t, after)); }));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, dp(380)));
        AlertDialog dlg = new AlertDialog.Builder(this).setView(box)
                .setNegativeButton("Depois", (d, w) -> { classifying = false; render(); })
                .setOnCancelListener(d -> { classifying = false; render(); })
                .create();
        self[0] = dlg;

        TextView no = text("Não, é outra entrada", 16, TEXT, true);
        no.setPadding(dp(14), dp(14), dp(8), dp(14));
        no.setBackground(ripple(LINE, 14));
        no.setOnClickListener(v -> {
            dlg.dismiss();
            db.changeCategory(t, Categorizer.ENTRADAS);
            AskCategory.cancel(this, t.id);
            render();
            if (after != null) after.run();
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.bottomMargin = dp(6);
        list.addView(no, np);

        List<Db.Item> stock = db.itemsInStock();
        for (Db.InvType type : db.invTypes()) {
            List<Db.Item> ofType = new ArrayList<>();
            for (Db.Item i : stock) if (i.typeId == type.id) ofType.add(i);
            if (ofType.isEmpty()) continue;
            list.addView(label(type.emoji + "  " + type.name.toUpperCase(BR)));
            for (Db.Item i : ofType) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(10), dp(8), dp(10));
                row.setBackground(ripple(SURFACE, 14));
                TextView b = text(type.emoji, 20, TEXT, false);
                b.setGravity(Gravity.CENTER);
                b.setBackground(round(withAlpha(type.color, 0x22), 14));
                row.addView(b, badgeParams());
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(text(i.name, 15, TEXT, true));
                long p = t.amount - i.totalCost();
                col.addView(text("Custou " + TextUtil.money(i.totalCost()) + " · lucro " + (p >= 0 ? "" : "-") + TextUtil.money(Math.abs(p)), 12, p >= 0 ? GREEN : RED, false));
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                row.setOnClickListener(v -> {
                    dlg.dismiss();
                    db.sellItem(i.id, t.amount, t.ts, t.id);
                    AskCategory.cancel(this, t.id);
                    toast(type.name + ": " + (p >= 0 ? "lucro de " : "prejuízo de ") + TextUtil.money(Math.abs(p)) + " 💰");
                    render();
                    if (after != null) after.run();
                });
                list.addView(row);
            }
        }
        TextView other = text("＋  Vendi algo que não está na lista", 15, PRIMARY, true);
        other.setPadding(dp(14), dp(14), dp(8), dp(14));
        other.setOnClickListener(v -> {
            dlg.dismiss();
            pickInvType("Venda de " + TextUtil.money(t.amount), id -> unlistedSaleDialog(t, id, after), () -> { classifying = false; render(); });
        });
        list.addView(other);
        list.addView(discardRow(() -> { dlg.dismiss(); discard(t, after); }));
        dlg.show();
    }

    private void unlistedSaleDialog(Db.Tx t, long typeId, Runnable after) {
        Db.InvType type = db.invType(typeId);
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText name = input("O que vendeu (ex.: " + exampleFor(type) + ")", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText cost = moneyInput("Quanto tinha pago");
        long[] bought = {t.ts};
        f.addView(text("Venda de " + TextUtil.money(t.amount), 13, MUTED, false));
        f.addView(name);
        f.addView(cost);
        f.addView(label("Quando comprou"));
        f.addView(dateField(bought));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle((type != null ? type.emoji + " " + type.name : "Item") + " vendido")
                .setView(pad(f)).setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            long c = TextUtil.parseMoney(cost.getText().toString());
            if (n.isEmpty()) { name.setError("Informe o que vendeu"); return; }
            if (c < 0) { cost.setError("Valor inválido"); return; }
            long id = db.addItem(n, c, bought[0], 0, typeId);
            db.sellItem(id, t.amount, t.ts, t.id);
            AskCategory.cancel(this, t.id);
            dlg.dismiss();
            render();
            if (after != null) after.run();
        }));
        dlg.show();
    }

    /**
     * Compra marcada como investimento: primeiro o tipo (Notebooks, SSD, Carro…),
     * depois se é um item novo para o estoque ou peça/gasto de um item desse tipo.
     */
    private void investmentChoice(Db.Tx t, Runnable after) {
        if (db.itemForTx(t.id) != null || db.extraForTx(t.id) != null) { if (after != null) after.run(); return; }
        pickInvType("📈 Investimento · " + TextUtil.money(t.amount),
                typeId -> investmentChoiceInType(t, typeId, after),
                () -> nameInvestment(t, db.invTypes().get(0).id, after));
    }

    private void investmentChoiceInType(Db.Tx t, long typeId, Runnable after) {
        Db.InvType type = db.invType(typeId);
        List<Db.Item> stock = new ArrayList<>();
        for (Db.Item i : db.itemsInStock()) if (i.typeId == typeId) stock.add(i);
        if (stock.isEmpty()) { nameInvestment(t, typeId, after); return; }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(8));
        box.addView(text(type.emoji + " " + type.name, 20, TEXT, true));
        TextView sub = text(TextUtil.money(t.amount) + (t.merchant.isEmpty() ? "" : " em " + t.merchant), 14, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(10));
        box.addView(sub);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, dp(360)));
        final boolean[] handled = {false};
        AlertDialog dlg = new AlertDialog.Builder(this).setView(box)
                .setOnCancelListener(d -> { if (!handled[0]) nameInvestment(t, typeId, after); })
                .create();

        LinearLayout novo = new LinearLayout(this);
        novo.setGravity(Gravity.CENTER_VERTICAL);
        novo.setPadding(dp(8), dp(12), dp(8), dp(12));
        novo.setBackground(ripple(PRIMARY_SOFT, 14));
        TextView nb = text("＋", 20, PRIMARY, true);
        nb.setGravity(Gravity.CENTER);
        nb.setBackground(round(SURFACE, 14));
        novo.addView(nb, badgeParams());
        LinearLayout nc = new LinearLayout(this);
        nc.setOrientation(LinearLayout.VERTICAL);
        nc.addView(text("Item novo para o estoque", 15, TEXT, true));
        nc.addView(text("Comprei para revender", 12, MUTED, false));
        novo.addView(nc, new LinearLayout.LayoutParams(0, -2, 1));
        novo.setOnClickListener(v -> { handled[0] = true; dlg.dismiss(); nameInvestment(t, typeId, after); });
        list.addView(novo);

        list.addView(label("Ou é peça/gasto de qual item? (peça, conserto, documento…)"));
        for (Db.Item i : stock) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(10), dp(8), dp(10));
            row.setBackground(ripple(SURFACE, 14));
            TextView b = text("🔧", 18, TEXT, false);
            b.setGravity(Gravity.CENTER);
            b.setBackground(round(withAlpha(type.color, 0x22), 14));
            row.addView(b, badgeParams());
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(i.name, 15, TEXT, true));
            col.addView(text("Custo " + TextUtil.money(i.totalCost()) + " → passa a " + TextUtil.money(i.totalCost() + t.amount), 12, MUTED, false));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                handled[0] = true;
                dlg.dismiss();
                addExtraDialog(i, t, after);
            });
            list.addView(row);
        }
        dlg.show();
    }

    /** Compra que vira item(ns) novo(s) no estoque do tipo escolhido. Pergunta a quantidade e divide o valor. */
    private void nameInvestment(Db.Tx t, long typeId, Runnable after) {
        if (db.itemForTx(t.id) != null) { if (after != null) after.run(); return; }
        Db.InvType type = db.invType(typeId);
        String def = t.merchant.isEmpty() ? (type != null ? type.name : "Item") : (type != null ? type.name + " · " : "") + t.merchant;
        EditText name = input("O que comprou (ex.: " + exampleFor(type) + ")", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setText(def);
        name.selectAll();
        EditText qty = input("Quantidade", InputType.TYPE_CLASS_NUMBER);
        qty.setText("1");
        TextView preview = text("1 × " + TextUtil.money(t.amount), 13, PRIMARY, true);
        qty.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
            public void onTextChanged(CharSequence a, int b, int c, int d) {}
            public void afterTextChanged(android.text.Editable e) {
                int q = parseQty(qty);
                preview.setText(q < 1 ? "Mínimo 1 unidade" : q + " × " + TextUtil.money(t.amount / q) + " = " + TextUtil.money(t.amount));
            }
        });
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.addView(text("Compra de " + TextUtil.money(t.amount) + " vai para o estoque", 13, MUTED, false));
        f.addView(name);
        f.addView(label("Quantas unidades vieram nessa compra?"));
        f.addView(qty);
        f.addView(preview);
        f.addView(note("O valor é dividido igualmente: cada unidade vira um item no estoque, para vender separado."));
        new AlertDialog.Builder(this).setTitle((type != null ? type.emoji + " " + type.name : "Investimento") + ": item novo").setView(pad(f))
                .setPositiveButton("Salvar", (d, w) -> {
                    String n = name.getText().toString().trim();
                    int q = Math.max(1, parseQty(qty));
                    db.addItems(n.isEmpty() ? def : n, t.amount, q, t.ts, t.id, typeId);
                    if (q > 1) toast(q + " unidades de " + TextUtil.money(t.amount / q) + " no estoque");
                    render();
                    if (after != null) after.run();
                })
                .setOnCancelListener(d -> {
                    db.addItem(def, t.amount, t.ts, t.id, typeId);
                    render();
                    if (after != null) after.run();
                })
                .show();
    }

    private static int parseQty(EditText e) {
        try {
            int q = Integer.parseInt(e.getText().toString().trim());
            return Math.min(q, 500);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** "3 × R$ 90,00 = R$ 270,00" */
    private String unitsPreview(EditText cost, EditText qty, boolean isTotal) {
        long c = TextUtil.parseMoney(cost.getText().toString());
        int q = parseQty(qty);
        if (c <= 0 || q < 1) return "";
        long each = isTotal ? c / q : c;
        long tot = isTotal ? c : c * q;
        return q + " × " + TextUtil.money(each) + " = " + TextUtil.money(tot);
    }

    /**
     * Adiciona uma peça ou gasto a um item. Com t (compra da notificação), o valor vem dela;
     * sem t, você digita o valor (ex.: comprou em dinheiro).
     */
    private void addExtraDialog(Db.Item item, Db.Tx t, Runnable after) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText desc = input("O que é (ex.: Teclado, bateria, SSD, conserto)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText value = moneyInput("Valor (ex.: 54,00)");
        f.addView(text("Para: " + item.name + " (custo atual " + TextUtil.money(item.totalCost()) + ")", 13, MUTED, false));
        f.addView(desc);
        if (t == null) f.addView(value);
        else f.addView(text("Valor: " + TextUtil.money(t.amount) + (t.merchant.isEmpty() ? "" : " · " + t.merchant), 14, TEXT, true));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("🔧 Peça ou gasto").setView(pad(f))
                .setPositiveButton("Adicionar", null)
                .setNegativeButton("Cancelar", null)
                .setOnCancelListener(d -> {
                    if (t != null) { // não deixar a compra solta: vira peça com o nome do estabelecimento
                        db.addExtra(item.id, t.merchant.isEmpty() ? "Peça" : t.merchant, t.amount, t.ts, t.id);
                        render();
                        if (after != null) after.run();
                    }
                })
                .create();
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> dlg.cancel());
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String d = desc.getText().toString().trim();
                if (d.isEmpty()) d = t != null && !t.merchant.isEmpty() ? t.merchant : "Peça";
                long amount = t != null ? t.amount : TextUtil.parseMoney(value.getText().toString());
                if (amount <= 0) { value.setError("Valor inválido"); return; }
                db.addExtra(item.id, cap(d), amount, t != null ? t.ts : timestampForSelectedMonth(), t != null ? t.id : 0);
                dlg.dismiss();
                toast(item.name + ": custo agora " + TextUtil.money(item.totalCost() + amount));
                render();
                if (after != null) after.run();
            });
        });
        dlg.show();
    }

    /** Detalhe do custo: compra + cada peça/gasto. Toque numa peça para excluir. */
    private void costsDialog(Db.Item i) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        SimpleDateFormat f = new SimpleDateFormat("dd/MM", BR);
        Db.InvType it = db.invType(i.typeId);
        box.addView(costLine((it != null ? it.emoji : "📦") + " Compra", f.format(new Date(i.buyTs)), i.cost, null));
        List<Db.Extra> extras = db.extras(i.id);
        AlertDialog[] holder = new AlertDialog[1];
        for (Db.Extra e : extras) {
            box.addView(costLine("🔧 " + e.description, f.format(new Date(e.ts)), e.amount, v -> {
                confirm("Remover \"" + e.description + "\" (" + TextUtil.money(e.amount) + ") deste item?"
                        + (e.tx > 0 ? "\nO lançamento continua em Investimento." : ""), () -> {
                    db.deleteExtra(e.id);
                    if (holder[0] != null) holder[0].dismiss();
                    render();
                });
            }));
        }
        View line = new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(8);
        box.addView(line, lp);
        LinearLayout tot = new LinearLayout(this);
        tot.addView(text("Custo total", 16, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        tot.addView(text(TextUtil.money(i.totalCost()), 16, TEXT, true));
        box.addView(tot);
        if (i.sold()) {
            LinearLayout s = new LinearLayout(this);
            s.setPadding(0, dp(6), 0, 0);
            s.addView(text("Vendido por", 14, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
            s.addView(text(TextUtil.money(i.saleValue), 14, TEXT, false));
            box.addView(s);
            LinearLayout pr = new LinearLayout(this);
            pr.addView(text("Lucro", 16, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            pr.addView(text(TextUtil.money(i.profit()), 16, i.profit() >= 0 ? GREEN : RED, true));
            box.addView(pr);
        }
        if (!extras.isEmpty()) box.addView(note("Toque numa peça para remover."));
        holder[0] = new AlertDialog.Builder(this).setTitle(i.name).setView(pad(box))
                .setPositiveButton("＋ Peça ou gasto", (d, w) -> addExtraDialog(i, null, null))
                .setNegativeButton("Fechar", null).show();
    }

    private View costLine(String label, String date, long amount, View.OnClickListener onClick) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(0, dp(8), 0, dp(8));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(label, 15, TEXT, false));
        col.addView(text(date, 12, MUTED, false));
        l.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(text(TextUtil.money(amount), 15, TEXT, true));
        if (onClick != null) {
            l.setBackground(ripple(SURFACE, 10));
            l.setOnClickListener(onClick);
        }
        return l;
    }

    // ---------- Detalhe de uma categoria ----------

    private void renderCategoryDetail(String name) {
        Db.Category c = db.category(name);
        boolean isSub = c.isSub();
        TextView back = text("‹  " + (isSub ? c.parent : "Resumo"), 15, PRIMARY, true);
        back.setPadding(dp(4), dp(14), dp(16), dp(10));
        back.setOnClickListener(v -> { drillCategory = isSub ? c.parent : null; render(); });
        content.addView(back);

        List<Db.Category> subs = isSub ? new ArrayList<>() : db.subcategories(c.name);
        List<Db.Tx> txs = new ArrayList<>();
        long total = 0;
        Map<String, Long> bySub = new LinkedHashMap<>();
        for (Db.Tx t : db.listTx(monthStart(), monthEnd())) {
            if (t.income || t.category == null) continue;
            boolean match = isSub ? name.equalsIgnoreCase(t.category) : name.equalsIgnoreCase(db.topOf(t.category));
            if (!match) continue;
            txs.add(t);
            total += t.amount;
            if (!isSub) add(bySub, t.category.equalsIgnoreCase(c.name) ? c.name : t.category, t.amount);
        }
        List<Db.Fixed> fixed = new ArrayList<>();
        long fixedTotal = 0;
        for (Db.Fixed f : db.listFixed()) {
            boolean match = isSub ? name.equalsIgnoreCase(f.category) : name.equalsIgnoreCase(db.topOf(f.category));
            if (match) { fixed.add(f); fixedTotal += f.amount; }
        }

        LinearLayout hero = card();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView em = text(c.emoji, 30, TEXT, false);
        em.setGravity(Gravity.CENTER);
        em.setBackground(round(withAlpha(c.color, 0x26), 32));
        hero.addView(em, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView nm = text(c.name, 22, TEXT, true);
        nm.setGravity(Gravity.CENTER);
        nm.setPadding(0, dp(10), 0, 0);
        hero.addView(nm);
        if (isSub) {
            TextView parent = text("dentro de " + c.parent, 13, MUTED, false);
            parent.setGravity(Gravity.CENTER);
            hero.addView(parent);
        }
        hero.addView(monthNav(TEXT));
        TextView tot = text(TextUtil.money(total), 30, c.color, true);
        tot.setGravity(Gravity.CENTER);
        hero.addView(tot);
        TextView cnt = text(txs.size() + (txs.size() == 1 ? " gasto variável" : " gastos variáveis")
                + (fixed.isEmpty() ? "" : " · " + TextUtil.money(fixedTotal) + " em fixos"), 13, MUTED, false);
        cnt.setGravity(Gravity.CENTER);
        hero.addView(cnt);
        TextView edit = text("Renomear ou criar subcategoria", 13, PRIMARY, true);
        edit.setGravity(Gravity.CENTER);
        edit.setPadding(0, dp(10), 0, 0);
        edit.setOnClickListener(v -> categoryOptions(c));
        hero.addView(edit);
        content.addView(hero);

        if (!subs.isEmpty()) {
            LinearLayout sc = card();
            sc.addView(cardTitle("Subcategorias", "Toque para ver os gastos de cada uma"));
            for (Db.Category sub : subs) {
                Long v = bySub.get(sub.name);
                View row = categoryRow(sub, v == null ? 0 : v, total);
                row.setOnClickListener(x -> { drillCategory = sub.name; scroll.scrollTo(0, 0); render(); });
                sc.addView(row);
            }
            Long direct = bySub.get(c.name);
            if (direct != null && direct > 0) {
                Db.Category none = new Db.Category();
                none.name = "Sem subcategoria";
                none.emoji = c.emoji;
                none.color = 0xFF94A3B8;
                sc.addView(categoryRow(none, direct, total));
            }
            content.addView(sc);
        }

        LinearLayout list = card();
        list.addView(cardTitle("Gastos variáveis", null));
        if (txs.isEmpty()) {
            list.addView(emptyState(c.emoji, "Nada nesta categoria neste mês", "Use ‹ › para ver outros meses."));
        } else {
            SimpleDateFormat f = new SimpleDateFormat("dd/MM · HH:mm", BR);
            for (Db.Tx t : txs) list.addView(txRow(t, f.format(new Date(t.ts))));
        }
        content.addView(list);

        if (!fixed.isEmpty()) {
            LinearLayout fx = card();
            fx.addView(cardTitle("Custos fixos desta categoria", null));
            for (Db.Fixed fi : fixed) fx.addView(fixedRow(fi));
            content.addView(fx);
        }
    }

    // =====================================================================
    // Lançamentos
    // =====================================================================

    private void renderTransactions() {
        content.addView(pageHeader("Lançamentos", null));
        addTopNotices();
        LinearLayout navCard = card();
        navCard.setPadding(dp(8), dp(4), dp(8), dp(4));
        navCard.addView(monthNav(TEXT));
        content.addView(navCard);

        List<Db.Tx> txs = db.listTx(monthStart(), monthEnd());
        long in = 0, out = 0;
        for (Db.Tx t : txs) { if (t.income) in += t.amount; else out += t.amount; }
        LinearLayout chips = new LinearLayout(this);
        chips.addView(statChip("Entradas", "+ " + TextUtil.money(in), GREEN), new LinearLayout.LayoutParams(0, -2, 1));
        View sp = new View(this);
        chips.addView(sp, new LinearLayout.LayoutParams(dp(10), 1));
        chips.addView(statChip("Saídas", "- " + TextUtil.money(out), RED), new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(chips, cardParams());
        if (!txs.isEmpty()) {
            TextView tip = text("Toque num lançamento para editar · segure para excluir", 12, MUTED, false);
            tip.setPadding(dp(6), 0, 0, dp(4));
            content.addView(tip);
        }

        if (txs.isEmpty()) {
            LinearLayout c = card();
            c.addView(emptyState("💳", "Nenhum lançamento neste mês", "Toque em + para adicionar um manualmente."));
            content.addView(c);
            return;
        }
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEEE, dd 'de' MMMM", BR);
        SimpleDateFormat hourFmt = new SimpleDateFormat("HH:mm", BR);
        String lastDay = "";
        LinearLayout c = null;
        for (Db.Tx t : txs) {
            String day = dayFmt.format(new Date(t.ts));
            if (!day.equals(lastDay)) {
                lastDay = day;
                TextView h = text(cap(day), 13, MUTED, true);
                h.setPadding(dp(6), dp(8), 0, dp(8));
                content.addView(h);
                c = card();
                c.setPadding(dp(10), dp(4), dp(10), dp(4));
                content.addView(c);
            }
            c.addView(txRow(t, hourFmt.format(new Date(t.ts))));
        }
    }

    private View statChip(String label, String value, int color) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(SURFACE, 18));
        l.setElevation(dp(1));
        l.setPadding(dp(16), dp(12), dp(16), dp(12));
        l.addView(text(label, 12, MUTED, false));
        TextView v = text(value, 16, color, true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(v);
        return l;
    }

    private View txRow(Db.Tx t, String when) {
        Db.Category c = db.category(t.category);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(10), dp(6), dp(10));
        row.setBackground(ripple(SURFACE, 12));
        row.addView(emojiBadge(c), badgeParams());

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(t.title(), 15, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);
        if (!t.confirmed) {
            TextView tag = text(t.income ? "Foi venda?" : "Escolher categoria", 12, AMBER_TEXT, true);
            tag.setBackground(round(AMBER_BG, 8));
            tag.setPadding(dp(8), dp(2), dp(8), dp(2));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.topMargin = dp(3);
            col.addView(tag, tl);
        } else {
            String sub = c.fullName() + " · " + t.type + " · " + when;
            if (Categorizer.INVESTIMENTO.equals(t.category) || Categorizer.VENDA.equals(t.category)) {
                Db.Item it = db.itemForTx(t.id);
                Db.Extra ex = it == null ? db.extraForTx(t.id) : null;
                int units = it != null && !t.income ? db.unitsForTx(t.id) : 1;
                if (it != null) sub = (t.income ? "Venda · " : "Estoque · ") + (units > 1 ? units + "× " : "") + it.name + " · " + when;
                else if (ex != null) {
                    Db.Item owner = db.getItem(ex.itemId);
                    sub = "Peça · " + ex.description + (owner != null ? " → " + owner.name : "") + " · " + when;
                }
            }
            TextView s = text(sub, 12, MUTED, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        TextView amt = text((t.income ? "+ " : "- ") + TextUtil.money(t.amount), 15,
                t.income ? GREEN : Categorizer.INVESTIMENTO.equals(t.category) ? INVEST_COLOR : TEXT, true);
        amt.setPadding(dp(8), 0, 0, 0);
        row.addView(amt);
        row.setOnClickListener(v -> {
            if (!t.confirmed) pickCategoryFor(t, null);
            else txOptions(t);
        });
        row.setOnLongClickListener(v -> { confirmDelete(t); return true; });
        return row;
    }

    private View discardRow(Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(12), dp(8), dp(12));
        row.setBackground(ripple(SURFACE, 14));
        row.addView(text("🗑  Descartar transação", 15, RED, true));
        TextView n = text("Não entra no app (ex.: transferência entre suas contas)", 12, MUTED, false);
        n.setPadding(dp(30), dp(2), 0, 0);
        row.addView(n);
        row.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private void confirmDelete(Db.Tx t) {
        new AlertDialog.Builder(this)
                .setTitle("Excluir lançamento?")
                .setMessage(t.title() + " · " + TextUtil.money(t.amount) + "\n\nEle sai do Resumo e dos totais.")
                .setPositiveButton("Excluir", (d, w) -> {
                    db.discardTx(t.id);
                    toast("Lançamento excluído");
                    render();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void txOptions(Db.Tx t) {
        String[] opts = {"Mudar categoria", "Mudar valor", "Mudar descrição", "Ver notificação original", "🗑  Excluir"};
        new AlertDialog.Builder(this)
                .setTitle(t.title() + " · " + TextUtil.money(t.amount))
                .setItems(opts, (d, which) -> {
                    if (which == 0) pickCategoryFor(t, null);
                    else if (which == 1) changeAmount(t, null);
                    else if (which == 2) renameTx(t);
                    else if (which == 3) info("Notificação original", t.raw == null || t.raw.isEmpty() ? "(lançamento manual)" : t.raw);
                    else confirmDelete(t);
                }).show();
    }

    /** Corrigir o valor lido da notificação. after roda depois de salvar (ex.: reabrir a pergunta). */
    private void changeAmount(Db.Tx t, Runnable after) {
        EditText e = moneyInput("Valor certo (ex.: 120,00)");
        e.setText(TextUtil.money(t.amount).replace("R$ ", ""));
        e.selectAll();
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.addView(text("Lido na notificação: " + TextUtil.money(t.amount), 13, MUTED, false));
        f.addView(e);
        Db.Item linked = db.itemForTx(t.id);
        if (linked != null || db.extraForTx(t.id) != null) {
            f.addView(note("O investimento ligado a este lançamento também é corrigido."));
        }
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Mudar valor").setView(pad(f))
                .setPositiveButton("Salvar", null).setNegativeButton("Cancelar", (d, w) -> { if (after != null) after.run(); }).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long cents = TextUtil.parseMoney(e.getText().toString());
            if (cents <= 0) { e.setError("Valor inválido"); return; }
            db.setTxAmount(t.id, cents);
            t.amount = cents;
            dlg.dismiss();
            toast("Valor corrigido para " + TextUtil.money(cents));
            render();
            if (after != null) after.run();
        }));
        dlg.show();
    }

    /** Link "valor errado?" usado nas perguntas de categoria e de venda. */
    private View fixAmountLink(Runnable onClick) {
        TextView t = text("✏️  Valor errado? Corrigir", 14, PRIMARY, true);
        t.setPadding(0, 0, 0, dp(8));
        t.setOnClickListener(v -> onClick.run());
        return t;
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
        EditText value = moneyInput("Valor (ex.: 25,90)");
        EditText desc = input("Descrição (ex.: Mercado Simpatia)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        RadioGroup kind = new RadioGroup(this);
        kind.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton out = new RadioButton(this); out.setText("Gasto"); out.setId(View.generateViewId());
        RadioButton in = new RadioButton(this); in.setText("Entrada"); in.setId(View.generateViewId());
        kind.addView(out); kind.addView(in); kind.check(out.getId());
        final String[] chosen = {Categorizer.OUTROS};
        TextView catField = categoryField(chosen[0]);
        catField.setOnClickListener(v -> showCategoryPicker("Categoria", null, chosen[0], name -> {
            chosen[0] = name;
            Db.Category c = db.category(name);
            catField.setText(c.emoji + "  " + c.fullName() + "   ▾");
        }, null));
        kind.setOnCheckedChangeListener((g, id) -> catField.setVisibility(id == out.getId() ? View.VISIBLE : View.GONE));
        f.addView(value); f.addView(desc); f.addView(kind); f.addView(label("Categoria")); f.addView(catField);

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
            t.category = t.income ? Categorizer.ENTRADAS : chosen[0];
            t.ts = timestampForSelectedMonth();
            if (!db.insertTx(t)) toast("Já existe um lançamento igual agora há pouco.");
            else if (Categorizer.INVESTIMENTO.equals(t.category)) {
                db.addItem(t.merchant.isEmpty() ? "Notebook" : t.merchant, t.amount, t.ts, t.id);
            }
            dlg.dismiss();
            render();
        }));
        dlg.show();
    }

    // =====================================================================
    // Escolha de categoria (pergunta ao chegar um lançamento + criar nova)
    // =====================================================================

    interface OnPick {
        void picked(String category);
    }

    /** Pergunta a categoria de um lançamento; ao escolher, aprende para o estabelecimento. */
    private void pickCategoryFor(Db.Tx t, Runnable after) {
        if (t.income) {
            pickSaleFor(t, after);
            return;
        }
        String subtitle = TextUtil.money(t.amount) + (t.merchant.isEmpty() ? "" : " · " + t.merchant)
                + "\n" + t.type + (t.source == null || t.source.isEmpty() ? "" : " · " + t.source);
        pickerFixAmount = () -> changeAmount(t, () -> pickCategoryFor(t, after));
        showCategoryPicker("Qual categoria?", subtitle, t.category, name -> {
            int n = db.changeCategory(t, name);
            AskCategory.cancel(this, t.id);
            if (Categorizer.INVESTIMENTO.equals(name)) {
                investmentChoice(t, after);
                return;
            }
            if (n > 1) toast(n + " lançamentos de \"" + t.merchant + "\" foram para " + name + ".");
            render();
            if (after != null) after.run();
        }, () -> {
            classifying = false;
            render();
        }, () -> discard(t, after));
    }

    /** Descartar uma transação que não deve entrar no app. */
    private void discard(Db.Tx t, Runnable after) {
        db.discardTx(t.id);
        AskCategory.cancel(this, t.id);
        toast("Transação descartada");
        render();
        if (after != null) after.run();
    }

    /** Classifica, um por um, os lançamentos que estão esperando categoria. */
    private void classifyPending() {
        List<Db.Tx> pending = db.pendingTx();
        if (pending.isEmpty()) {
            if (classifying) toast("Tudo classificado ✓");
            classifying = false;
            return;
        }
        classifying = true;
        pickCategoryFor(pending.get(0), this::classifyPending);
    }

    private void showCategoryPicker(String title, String subtitle, String suggested, OnPick onPick, Runnable onLater) {
        showCategoryPicker(title, subtitle, suggested, onPick, onLater, null);
    }

    /** Ação de "Valor errado?" para o próximo seletor de categoria aberto para um lançamento. */
    private Runnable pickerFixAmount;

    private void showCategoryPicker(String title, String subtitle, String suggested, OnPick onPick, Runnable onLater, Runnable onDiscard) {
        Runnable fix = onDiscard != null ? pickerFixAmount : null;
        pickerFixAmount = null;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(8));
        box.addView(text(title, 20, TEXT, true));
        if (subtitle != null) {
            TextView s = text(subtitle, 14, MUTED, false);
            s.setPadding(0, dp(4), 0, dp(8));
            box.addView(s);
        }
        final AlertDialog[] self = new AlertDialog[1];
        if (fix != null) box.addView(fixAmountLink(() -> { if (self[0] != null) self[0].dismiss(); fix.run(); }));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, dp(380)));

        AlertDialog dlg = new AlertDialog.Builder(this).setView(box)
                .setNegativeButton(onLater != null ? "Depois" : "Cancelar", (d, w) -> { if (onLater != null) onLater.run(); })
                .setOnCancelListener(d -> { if (onLater != null) onLater.run(); })
                .create();
        self[0] = dlg;

        List<Db.Category> cats = new ArrayList<>(db.categories());
        // Sugestão primeiro
        Db.Category sug = null;
        for (Db.Category c : cats) if (c.name.equalsIgnoreCase(suggested)) sug = c;
        if (sug != null) { cats.remove(sug); cats.add(0, sug); }
        for (Db.Category c : cats) {
            boolean isSug = c == sug;
            boolean indent = c.isSub() && !isSug;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(indent ? 36 : 8), dp(indent ? 6 : 10), dp(8), dp(indent ? 6 : 10));
            row.setBackground(ripple(isSug ? PRIMARY_SOFT : SURFACE, 14));
            TextView badge = emojiBadge(c);
            LinearLayout.LayoutParams bp = badgeParams();
            if (indent) { bp.width = dp(34); bp.height = dp(34); badge.setTextSize(16); }
            row.addView(badge, bp);
            row.addView(text(isSug ? c.fullName() : c.name, indent ? 15 : 16, TEXT, isSug), new LinearLayout.LayoutParams(0, -2, 1));
            if (isSug) row.addView(text("Sugestão", 12, PRIMARY, true));
            row.setOnClickListener(v -> { dlg.dismiss(); onPick.picked(c.name); });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.bottomMargin = dp(indent ? 2 : 4);
            list.addView(row, rp);
        }
        TextView create = text("＋  Criar nova categoria", 16, PRIMARY, true);
        create.setPadding(dp(14), dp(14), dp(8), dp(14));
        create.setBackground(ripple(SURFACE, 14));
        create.setOnClickListener(v -> { dlg.dismiss(); createCategoryDialog(null, onPick, onLater); });
        list.addView(create);
        if (onDiscard != null) list.addView(discardRow(() -> { dlg.dismiss(); onDiscard.run(); }));
        dlg.show();
    }

    /** Criar categoria; parent != null já abre como subcategoria dela. */
    private void createCategoryDialog(String parent, OnPick onCreated, Runnable onCancel) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        EditText name = input(parent == null ? "Nome (ex.: Assinaturas de IA, Pet)" : "Nome (ex.: Claude, Gemini)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        f.addView(name);
        f.addView(label("Dentro de"));
        final String[] chosenParent = {parent};
        TextView parentField = text(parentLabel(parent), 16, TEXT, false);
        parentField.setBackground(round(LINE, 12));
        parentField.setPadding(dp(14), dp(12), dp(14), dp(12));
        parentField.setOnClickListener(v -> {
            List<String> opts = new ArrayList<>();
            opts.add("Nenhuma (categoria principal)");
            for (Db.Category c : db.topCategories()) {
                if (!Categorizer.INVESTIMENTO.equalsIgnoreCase(c.name)) opts.add(c.emoji + "  " + c.name);
            }
            new AlertDialog.Builder(this).setTitle("Dentro de qual categoria?")
                    .setItems(opts.toArray(new String[0]), (d, w) -> {
                        if (w == 0) chosenParent[0] = null;
                        else {
                            String label = opts.get(w);
                            chosenParent[0] = label.substring(label.indexOf("  ") + 2);
                        }
                        parentField.setText(parentLabel(chosenParent[0]));
                    }).show();
        });
        f.addView(parentField);
        f.addView(label("Ícone"));
        Db.Category p = parent == null ? null : db.category(parent);
        final String[] emoji = {p != null ? p.emoji : EMOJIS[0]};
        f.addView(emojiChooser(emoji));

        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(parent == null ? "Nova categoria" : "Nova subcategoria")
                .setView(pad(f))
                .setPositiveButton("Criar", null)
                .setNegativeButton("Cancelar", (d, w) -> { if (onCancel != null) onCancel.run(); })
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) { name.setError("Digite um nome"); return; }
            if (n.equalsIgnoreCase(Categorizer.ENTRADAS) || n.equalsIgnoreCase(Categorizer.VENDA)) { name.setError("Nome reservado"); return; }
            for (Db.Category k : db.categories()) {
                if (k.name.equalsIgnoreCase(n)) { name.setError("Já existe \"" + k.name + "\""); return; }
            }
            Db.Category c = db.addCategory(cap(n), chosenParent[0]);
            db.setCategoryEmoji(c.name, emoji[0]);
            dlg.dismiss();
            onCreated.picked(c.name);
        }));
        dlg.show();
    }

    private String parentLabel(String parent) {
        if (parent == null) return "Nenhuma (categoria principal)   ▾";
        Db.Category p = db.category(parent);
        return p.emoji + "  " + p.name + "   ▾";
    }

    private View emojiChooser(String[] selected) {
        return emojiChooser(selected, EMOJIS);
    }

    private View emojiChooser(String[] selected, String[] options) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        List<TextView> items = new ArrayList<>();
        for (String e : options) {
            TextView t = text(e, 22, TEXT, false);
            t.setGravity(Gravity.CENTER);
            t.setBackground(round(e.equals(selected[0]) ? PRIMARY_SOFT : LINE, 22));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
            lp.rightMargin = dp(6);
            items.add(t);
            t.setOnClickListener(v -> {
                selected[0] = e;
                for (TextView o : items) o.setBackground(round(LINE, 22));
                t.setBackground(round(PRIMARY_SOFT, 22));
            });
            row.addView(t, lp);
        }
        hs.addView(row);
        return hs;
    }

    private TextView categoryField(String name) {
        Db.Category c = db.category(name);
        TextView t = text(c.emoji + "  " + c.fullName() + "   ▾", 16, TEXT, false);
        t.setBackground(round(LINE, 12));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        return t;
    }

    // =====================================================================
    // Custos fixos
    // =====================================================================

    private void renderFixed() {
        content.addView(pageHeader("Custos fixos", "Entram em todos os meses do Resumo"));
        List<Db.Fixed> list = db.listFixed();
        long total = 0;
        for (Db.Fixed f : list) total += f.amount;

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF4F46E5, 0xFF7C74F7});
        g.setCornerRadius(dp(24));
        head.setBackground(g);
        head.setElevation(dp(4));
        head.setPadding(dp(20), dp(18), dp(20), dp(18));
        head.addView(text("Total por mês", 14, 0xCCFFFFFF, false));
        head.addView(text(TextUtil.money(total), 30, Color.WHITE, true));
        head.addView(text(list.size() + (list.size() == 1 ? " conta fixa" : " contas fixas"), 13, 0xCCFFFFFF, false));
        content.addView(head, cardParams());

        LinearLayout c = card();
        if (list.isEmpty()) {
            c.addView(emptyState("📅", "Nenhum custo fixo ainda", "Toque em + para cadastrar aluguel, internet, luz, academia, assinaturas…"));
        } else {
            for (Db.Fixed f : list) c.addView(fixedRow(f));
        }
        content.addView(c);
    }

    private View fixedRow(Db.Fixed f) {
        Db.Category c = db.category(f.category);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));
        row.setBackground(ripple(SURFACE, 12));
        row.addView(emojiBadge(c), badgeParams());
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(f.name, 15, TEXT, true));
        col.addView(text((f.dueDay > 0 ? "Vence dia " + f.dueDay + " · " : "") + c.fullName(), 12, MUTED, false));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(TextUtil.money(f.amount), 15, TEXT, true));
        row.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(f.name)
                .setItems(new String[]{"Editar", "Excluir"}, (d, w) -> {
                    if (w == 0) fixedDialog(f);
                    else confirm("Excluir \"" + f.name + "\"?", () -> { db.deleteFixed(f.id); render(); });
                }).show());
        return row;
    }

    private void fixedDialog(Db.Fixed existing) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText name = input("Nome (ex.: Aluguel)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText value = moneyInput("Valor por mês (ex.: 1200,00)");
        EditText day = input("Dia do vencimento (opcional)", InputType.TYPE_CLASS_NUMBER);
        final String[] chosen = {existing != null && existing.category != null ? existing.category : Categorizer.CASA};
        TextView catField = categoryField(chosen[0]);
        catField.setOnClickListener(v -> showCategoryPicker("Categoria", null, chosen[0], n -> {
            chosen[0] = n;
            Db.Category c = db.category(n);
            catField.setText(c.emoji + "  " + c.fullName() + "   ▾");
        }, null));
        if (existing != null) {
            name.setText(existing.name);
            value.setText(TextUtil.money(existing.amount).replace("R$ ", ""));
            if (existing.dueDay > 0) day.setText(String.valueOf(existing.dueDay));
        }
        form.addView(name); form.addView(value); form.addView(day); form.addView(label("Categoria")); form.addView(catField);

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
            f.name = n; f.amount = cents; f.dueDay = d; f.category = chosen[0];
            db.saveFixed(f);
            dlg.dismiss();
            render();
        }));
        dlg.show();
    }

    // =====================================================================
    // Ajustes
    // =====================================================================

    private void renderSettings() {
        content.addView(pageHeader("Ajustes", null));
        if (pendingUpdate != null) content.addView(updateBanner());

        boolean on = listenerEnabled();
        LinearLayout perm = card();
        perm.addView(cardTitle("Leitura de notificações", null));
        TextView st = text(on ? "● Ativada — compras e Pix entram sozinhos" : "● Desativada — toque abaixo para ativar", 14, on ? GREEN : RED, true);
        st.setPadding(0, dp(6), 0, dp(10));
        perm.addView(st);
        perm.addView(button(on ? "Abrir configuração" : "Ativar agora", on ? 1 : 0, v -> openListenerSettings()));
        perm.addView(note("Se o Android mostrar \"Configuração restrita\": Configurações › Apps › Minhas Finanças › ⋮ › Permitir configurações restritas."));
        content.addView(perm);

        // Perguntar categoria
        LinearLayout ask = card();
        ask.addView(cardTitle("Perguntar a categoria", "Quando chegar uma compra ou Pix"));
        RadioGroup rg = new RadioGroup(this);
        String mode = AskCategory.mode(this);
        String[][] opts = {
                {AskCategory.ASK_NEW, "Só em estabelecimentos novos (recomendado)"},
                {AskCategory.ASK_ALWAYS, "Sempre perguntar"},
                {AskCategory.ASK_NEVER, "Nunca — usar a sugestão automática"}};
        for (String[] o : opts) {
            RadioButton rb = new RadioButton(this);
            rb.setText(o[1]);
            rb.setTextSize(15);
            rb.setTextColor(TEXT);
            rb.setButtonTintList(ColorStateList.valueOf(PRIMARY));
            rb.setId(View.generateViewId());
            rb.setPadding(dp(6), dp(8), 0, dp(8));
            rg.addView(rb);
            if (o[0].equals(mode)) rg.check(rb.getId());
            rb.setOnClickListener(v -> AskCategory.setMode(this, o[0]));
        }
        ask.addView(rg);
        content.addView(ask);

        // Categorias
        LinearLayout cats = card();
        cats.addView(cardTitle("Categorias", "Toque para renomear, criar subcategoria, trocar ícone ou excluir"));
        for (Db.Category c : db.categories()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            boolean sub = c.isSub();
            row.setPadding(dp(sub ? 34 : 4), dp(sub ? 5 : 8), dp(4), dp(sub ? 5 : 8));
            row.setBackground(ripple(SURFACE, 12));
            TextView badge = emojiBadge(c);
            LinearLayout.LayoutParams bp = badgeParams();
            if (sub) { bp.width = dp(34); bp.height = dp(34); badge.setTextSize(16); }
            row.addView(badge, bp);
            row.addView(text(c.name, sub ? 14 : 15, TEXT, !sub), new LinearLayout.LayoutParams(0, -2, 1));
            int n = sub ? 0 : db.subcategories(c.name).size();
            if (n > 0) row.addView(text(n + (n == 1 ? " sub" : " subs"), 12, MUTED, false));
            TextView chev = text("›", 20, 0xFFB0BAC6, false);
            chev.setPadding(dp(10), 0, dp(4), 0);
            row.addView(chev);
            row.setOnClickListener(v -> categoryOptions(c));
            cats.addView(row);
        }
        TextView add = text("＋  Nova categoria", 15, PRIMARY, true);
        add.setPadding(dp(8), dp(12), dp(8), dp(8));
        add.setOnClickListener(v -> createCategoryDialog(null, n -> render(), null));
        cats.addView(add);
        content.addView(cats);

        // Apps lidos
        SharedPreferences prefs = getSharedPreferences(BankNotificationListener.PREFS, MODE_PRIVATE);
        LinearLayout apps = card();
        Switch all = new Switch(this);
        all.setText("Ler notificações de todos os apps");
        all.setTextSize(15);
        all.setTextColor(TEXT);
        all.setChecked(prefs.getBoolean(BankNotificationListener.PREF_ALL_APPS, false));
        all.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean(BankNotificationListener.PREF_ALL_APPS, c).apply());
        apps.addView(all);
        apps.addView(note("Desligado (recomendado): só apps de banco, carteiras e SMS. WhatsApp, Instagram e similares nunca são lidos."));
        content.addView(apps);

        // Testar texto
        LinearLayout test = card();
        test.addView(cardTitle("Testar com um texto", "Cole o texto de uma notificação para ver como o app entende"));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = dp(10);
        test.addView(button("Testar texto", 1, v -> testDialog()), tp);
        content.addView(test);

        // Não reconhecidas
        List<String[]> unparsed = db.listUnparsed();
        LinearLayout un = card();
        un.addView(cardTitle("Notificações não reconhecidas", unparsed.isEmpty() ? null : "Toque para copiar e me mandar"));
        if (unparsed.isEmpty()) {
            un.addView(note("Nenhuma. Se alguma compra não entrar, ela aparece aqui."));
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm", BR);
            for (String[] u : unparsed) {
                TextView tv = text(fmt.format(new Date(Long.parseLong(u[0]))) + " · " + u[1] + "\n" + u[2], 13, TEXT, false);
                tv.setPadding(0, dp(8), 0, dp(8));
                tv.setOnClickListener(v -> copy(u[2]));
                un.addView(tv);
            }
        }
        content.addView(un);

        // Versão
        LinearLayout ver = card();
        ver.addView(cardTitle("Versão " + Updater.currentVersionName(this),
                pendingUpdate != null ? "Tem versão nova: " + pendingUpdate.name : "As atualizações chegam sozinhas por notificação"));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-1, -2);
        vp.topMargin = dp(10);
        ver.addView(button(pendingUpdate != null ? "Atualizar agora" : "Procurar atualização", pendingUpdate != null ? 0 : 1, v -> {
            if (pendingUpdate != null) startUpdate(pendingUpdate);
            else checkUpdateInBackground(true);
        }), vp);
        content.addView(ver);

        LinearLayout danger = card();
        danger.addView(note("🔒 Seus dados ficam só neste celular, sem servidor e sem senha de banco."));
        TextView clear = button("Apagar todos os dados", 2, v -> confirm(
                "Apagar TODOS os lançamentos, custos fixos e categorias criadas?", () -> { db.clearAll(); render(); }));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(10);
        danger.addView(clear, cp);
        content.addView(danger);
    }

    private void categoryOptions(Db.Category c) {
        boolean special = Categorizer.OUTROS.equalsIgnoreCase(c.name) || Categorizer.INVESTIMENTO.equalsIgnoreCase(c.name);
        List<String> opts = new ArrayList<>();
        if (Db.canRename(c)) opts.add("Renomear");
        if (!c.isSub() && !Categorizer.INVESTIMENTO.equalsIgnoreCase(c.name)) opts.add("Nova subcategoria");
        opts.add("Trocar ícone");
        if (!special) opts.add("Excluir");
        new AlertDialog.Builder(this).setTitle(c.emoji + "  " + c.fullName()).setItems(opts.toArray(new String[0]), (d, w) -> {
            String o = opts.get(w);
            if (o.equals("Renomear")) renameCategoryDialog(c);
            else if (o.equals("Nova subcategoria")) createCategoryDialog(c.name, n -> render(), null);
            else if (o.equals("Trocar ícone")) {
                final String[] e = {c.emoji};
                new AlertDialog.Builder(this).setTitle("Ícone de " + c.name).setView(pad(emojiChooser(e)))
                        .setPositiveButton("Salvar", (d2, w2) -> { db.setCategoryEmoji(c.name, e[0]); render(); })
                        .setNegativeButton("Cancelar", null).show();
            } else {
                int subs = c.isSub() ? 0 : db.subcategories(c.name).size();
                String msg = c.isSub()
                        ? "Excluir a subcategoria \"" + c.name + "\"? Os gastos dela voltam para \"" + c.parent + "\"."
                        : "Excluir \"" + c.name + "\"" + (subs > 0 ? " e suas " + subs + " subcategorias" : "") + "? Os gastos vão para \"Outros\".";
                confirm(msg, () -> {
                    if (c.name.equalsIgnoreCase(drillCategory)) drillCategory = c.isSub() ? c.parent : null;
                    db.deleteCategory(c.name);
                    render();
                });
            }
        }).show();
    }

    private void renameCategoryDialog(Db.Category c) {
        EditText e = input("Novo nome", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setText(c.name);
        e.selectAll();
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Renomear \"" + c.name + "\"").setView(pad(e))
                .setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = cap(e.getText().toString().trim());
            String err = db.renameCategory(c.name, n);
            if (err != null) { e.setError(err); return; }
            if (c.name.equalsIgnoreCase(drillCategory)) drillCategory = n;
            dlg.dismiss();
            render();
        }));
        dlg.show();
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
                            + "\nSugestão de categoria: " + cat;
                    new AlertDialog.Builder(this).setTitle("Resultado").setMessage(msg)
                            .setPositiveButton("Salvar como lançamento", (d2, w2) -> {
                                BankNotificationListener.save(this, "", s, "Teste", System.currentTimeMillis());
                                render();
                            })
                            .setNegativeButton("Fechar", null).show();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    // =====================================================================
    // Avisos
    // =====================================================================

    private View pendingBanner(int n) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(round(AMBER_BG, 20));
        b.setPadding(dp(16), dp(14), dp(12), dp(14));
        TextView icon = text("🔔", 22, TEXT, false);
        icon.setPadding(0, 0, dp(12), 0);
        b.addView(icon);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(n == 1 ? "1 lançamento novo" : n + " lançamentos novos", 15, AMBER_TEXT, true));
        col.addView(text("Escolha a categoria ou se foi venda", 13, AMBER_TEXT, false));
        b.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        TextView go = text("Classificar", 14, Color.WHITE, true);
        go.setBackground(round(0xFFD97706, 14));
        go.setPadding(dp(14), dp(9), dp(14), dp(9));
        b.addView(go);
        b.setOnClickListener(v -> classifyPending());
        go.setOnClickListener(v -> classifyPending());
        b.setLayoutParams(cardParams());
        return b;
    }

    private View permissionBanner() {
        LinearLayout b = card();
        b.setBackground(round(0xFFFFEDED, 20));
        b.setElevation(0);
        b.addView(text("Ative a leitura de notificações", 15, 0xFF991B1B, true));
        TextView t = text("Sem isso o app não consegue pegar suas compras e Pix automaticamente.", 13, 0xFF991B1B, false);
        t.setPadding(0, dp(2), 0, dp(10));
        b.addView(t);
        b.addView(button("Ativar", 2, v -> openListenerSettings()));
        return b;
    }

    private View updateBanner() {
        LinearLayout b = card();
        b.setBackground(round(PRIMARY_SOFT, 20));
        b.setElevation(0);
        b.addView(text("✨ Atualização disponível", 15, PRIMARY_DARK, true));
        String notes = pendingUpdate.notes == null || pendingUpdate.notes.isEmpty() ? "" : "\n" + firstLine(pendingUpdate.notes);
        TextView t = text(pendingUpdate.name + notes, 13, TEXT, false);
        t.setPadding(0, dp(2), 0, dp(10));
        b.addView(t);
        b.addView(button("Atualizar", 0, v -> startUpdate(pendingUpdate)));
        return b;
    }

    // =====================================================================
    // Atualização
    // =====================================================================

    private static final String PREF_LAST_CHECK = "last_update_check";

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
                if (manual && r == null) {
                    String err = Updater.lastError;
                    toast(err == null ? "Você já está na versão mais nova (" + Updater.currentVersionName(this) + ")."
                            : "Não consegui verificar agora: " + err + ". Tente de novo em instantes.");
                }
                if (!classifying) render();
            });
        }).start();
    }

    private void openUpdateFromNotification() {
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (r == null) {
                    String err = Updater.lastError;
                    toast(err == null ? "Você já está na versão mais nova." : "Não consegui verificar agora: " + err + ".");
                    return;
                }
                pendingUpdate = r;
                render();
                startUpdate(r);
            });
        }).start();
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

    // =====================================================================
    // Permissão de notificações
    // =====================================================================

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

    // =====================================================================
    // Mês
    // =====================================================================

    private View monthNav(int color) {
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(0, 0, 0, dp(6));
        TextView prev = text("‹", 28, color, false);
        prev.setGravity(Gravity.CENTER);
        prev.setOnClickListener(v -> { month.add(Calendar.MONTH, -1); render(); });
        TextView next = text("›", 28, color, false);
        next.setGravity(Gravity.CENTER);
        next.setOnClickListener(v -> { month.add(Calendar.MONTH, 1); render(); });
        TextView label = text(cap(new SimpleDateFormat("MMMM 'de' yyyy", BR).format(month.getTime())), 15, color, true);
        label.setGravity(Gravity.CENTER);
        nav.addView(prev, new LinearLayout.LayoutParams(dp(44), dp(44)));
        nav.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        nav.addView(next, new LinearLayout.LayoutParams(dp(44), dp(44)));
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

    // =====================================================================
    // Componentes visuais
    // =====================================================================

    private View pageHeader(String title, String subtitle) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(4), dp(14), dp(4), dp(14));
        TextView t = text(title, 28, TEXT, true);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        l.addView(t);
        if (subtitle != null) l.addView(text(subtitle, 14, MUTED, false));
        return l;
    }

    private View cardTitle(String title, String subtitle) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(title, 17, TEXT, true));
        if (subtitle != null) {
            TextView s = text(subtitle, 13, MUTED, false);
            s.setPadding(0, dp(2), 0, 0);
            l.addView(s);
        }
        return l;
    }

    private View emptyState(String emoji, String title, String body) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(dp(8), dp(20), dp(8), dp(12));
        TextView e = text(emoji, 34, TEXT, false);
        e.setGravity(Gravity.CENTER);
        l.addView(e);
        TextView t = text(title, 15, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(2));
        l.addView(t);
        TextView b = text(body, 13, MUTED, false);
        b.setGravity(Gravity.CENTER);
        l.addView(b);
        return l;
    }

    private TextView emojiBadge(Db.Category c) {
        TextView t = text(c.emoji, 20, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(withAlpha(c.color, 0x22), 14));
        return t;
    }

    private LinearLayout.LayoutParams badgeParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
        lp.rightMargin = dp(12);
        return lp;
    }

    private TextView note(String s) {
        TextView t = text(s, 12, MUTED, false);
        t.setPadding(0, dp(6), 0, 0);
        return t;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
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
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 12, MUTED, true);
        t.setPadding(dp(4), dp(14), 0, dp(6));
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private RippleDrawable ripple(int color, int radiusDp) {
        GradientDrawable mask = round(Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(0x1A0F172A), color == 0 ? null : round(color, radiusDp), mask);
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(14);
        return lp;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(SURFACE, 22));
        c.setPadding(dp(16), dp(16), dp(16), dp(14));
        c.setElevation(dp(1));
        c.setLayoutParams(cardParams());
        return c;
    }

    /** style: 0 = principal (verde), 1 = secundário (contorno), 2 = perigo (vermelho). */
    private TextView button(String s, int style, View.OnClickListener l) {
        int bg = style == 0 ? PRIMARY : style == 2 ? RED : PRIMARY_SOFT;
        int fg = style == 1 ? PRIMARY_DARK : Color.WHITE;
        TextView b = text(s, 15, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(bg, 14), null));
        b.setPadding(dp(16), dp(13), dp(16), dp(13));
        b.setOnClickListener(l);
        return b;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        return e;
    }

    private EditText moneyInput(String hint) {
        EditText e = input(hint, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789,."));
        e.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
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

    private static String firstLine(String s) {
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
