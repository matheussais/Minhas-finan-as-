package com.financas.app;

import com.financas.app.core.Categorizer;
import com.financas.app.data.Db;

import java.util.Calendar;

/** Dados de exemplo usados só no APK de teste (prints e teste automático). Nunca roda no app instalado. */
final class DemoData {
    private DemoData() {}

    static void seed(Db db) {
        Calendar now = Calendar.getInstance();
        if (!db.listTx(0, Long.MAX_VALUE).isEmpty()) return;
        Object[][] txs = {
                // dias atrás, centavos, entrada?, tipo, estabelecimento, categoria, confirmado
                {0, 4590, false, "Crédito", "Mercado Simpatia", Categorizer.MERCADO, true},
                {0, 3290, false, "Débito", "Padaria Pão Quente", Categorizer.ALIMENTACAO, false},
                {1, 18990, false, "Crédito", "Atacadão", Categorizer.MERCADO, true},
                {1, 2450, false, "Crédito", "Uber Trip", Categorizer.TRANSPORTE, true},
                {2, 350000, true, "Pix recebido", "Empresa Ltda", Categorizer.ENTRADAS, true},
                {2, 6790, false, "Crédito", "Ifood", Categorizer.ALIMENTACAO, true},
                {3, 15000, false, "Débito", "Posto Shell", Categorizer.TRANSPORTE, true},
                {3, 8950, false, "Crédito", "Drogasil", Categorizer.SAUDE, true},
                {4, 3990, false, "Crédito", "Netflix", Categorizer.LAZER, true},
                {5, 12000, false, "Pix enviado", "Joao Silva", Categorizer.TRANSFERENCIAS, false},
                {6, 23490, false, "Crédito", "Shopee", Categorizer.COMPRAS, true},
                {7, 9870, false, "Crédito", "Carrefour", Categorizer.MERCADO, true},
        };
        for (Object[] r : txs) {
            Calendar c = (Calendar) now.clone();
            c.add(Calendar.DAY_OF_MONTH, -Math.min((Integer) r[0], now.get(Calendar.DAY_OF_MONTH) - 1));
            c.add(Calendar.HOUR_OF_DAY, -((Integer) r[0] * 3 % 9));
            Db.Tx t = new Db.Tx();
            t.ts = c.getTimeInMillis();
            t.amount = ((Integer) r[1]).longValue();
            t.income = (Boolean) r[2];
            t.type = (String) r[3];
            t.merchant = (String) r[4];
            t.category = (String) r[5];
            t.confirmed = (Boolean) r[6];
            t.source = t.income ? "Nubank" : "C6 Bank";
            t.raw = "";
            db.insertTx(t);
        }
        String[][] fixed = {
                {"Aluguel", "120000", Categorizer.CASA, "5"},
                {"Internet", "9990", Categorizer.CASA, "10"},
                {"Academia", "11990", Categorizer.SAUDE, "15"},
                {"Spotify", "2190", Categorizer.LAZER, "20"},
        };
        for (String[] f : fixed) {
            Db.Fixed x = new Db.Fixed();
            x.name = f[0];
            x.amount = Long.parseLong(f[1]);
            x.category = f[2];
            x.dueDay = Integer.parseInt(f[3]);
            db.saveFixed(x);
        }
        // Investimentos: notebooks comprados e vendidos
        long day = 86_400_000L, nowMs = now.getTimeInMillis();
        long dom = now.get(Calendar.DAY_OF_MONTH) - 1;
        long d1 = Math.min(1, dom), d3 = Math.min(3, dom), d5 = Math.min(5, dom), d6 = Math.min(6, dom);
        Db.Tx buy = new Db.Tx();
        buy.ts = nowMs - d1 * day; buy.amount = 100000; buy.type = "Pix enviado"; buy.merchant = "Carlos Souza";
        buy.category = Categorizer.INVESTIMENTO; buy.source = "C6 Bank"; buy.raw = "";
        db.insertTx(buy);
        long nb = db.invTypes().get(0).id; // "Notebooks"
        long ssd = db.addInvType("SSD", "💾");
        long carro = db.addInvType("Carro", "🚗");
        long dell = db.addItem("Dell Latitude 5490 i5 8GB", 100000, buy.ts, buy.id, nb);
        db.addExtra(dell, "Teclado", 5400, nowMs - 3_600_000L, 0);
        db.addItem("Lenovo IdeaPad 3 i3", 85000, nowMs - d3 * day, 0, nb);
        long a1 = db.addItem("Acer Aspire 5 Ryzen 5", 140000, nowMs - 20 * day, 0, nb);
        db.sellItem(a1, 210000, nowMs - d5 * day, 0);
        long a2 = db.addItem("HP 246 G8 i5", 95000, nowMs - 15 * day, 0, nb);
        db.sellItem(a2, 145000, nowMs - d6 * day, 0);
        db.addItem("SSD Kingston 480GB", 11000, nowMs - d3 * day, 0, ssd);
        db.addItem("SSD WD Green 240GB", 7500, nowMs - d3 * day, 0, ssd);
        long s1 = db.addItem("SSD Kingston 480GB", 11000, nowMs - 10 * day, 0, ssd);
        db.sellItem(s1, 18000, nowMs - d1 * day, 0);
        long gol = db.addItem("Gol 2012 1.0", 1800000, nowMs - 25 * day, 0, carro);
        db.addExtra(gol, "Funilaria e pintura", 120000, nowMs - d6 * day, 0);
        // Pix recebido esperando: foi venda?
        Db.Tx in = new Db.Tx();
        in.ts = nowMs - 3_600_000L; in.amount = 160000; in.income = true; in.type = "Pix recebido";
        in.merchant = "Marina Alves"; in.category = Categorizer.ENTRADAS; in.confirmed = false;
        in.source = "C6 Bank"; in.raw = "";
        db.insertTx(in);

        db.addCategory("Assinaturas de IA");
        db.setCategoryEmoji("Assinaturas de IA", "🤖");
        db.addCategory("Claude", "Assinaturas de IA");
        db.addCategory("Gemini", "Assinaturas de IA");
        Object[][] ai = {{"Claude.ai Subscription", 11000L, "Claude"}, {"Google Gemini", 9690L, "Gemini"}};
        for (Object[] r : ai) {
            Db.Tx t = new Db.Tx();
            t.ts = nowMs - 2 * 3_600_000L; t.amount = (Long) r[1]; t.type = "Crédito"; t.merchant = (String) r[0];
            t.category = (String) r[2]; t.source = "C6 Bank"; t.raw = "";
            db.insertTx(t);
        }
        db.addCategory("Pet");
        db.setCategoryEmoji("Pet", "🐶");
    }
}
