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
                {2, 520000, true, "Pix recebido", "Venda Notebook Dell", Categorizer.ENTRADAS, true},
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
        db.addCategory("Pet");
        db.setCategoryEmoji("Pet", "🐶");
    }
}
