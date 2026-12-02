package com.financas.app.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.financas.app.core.TextUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Banco de dados local (fica só no celular). */
public class Db extends SQLiteOpenHelper {
    private static final int VERSION = 1;
    private static Db instance;

    public static synchronized Db get(Context c) {
        if (instance == null) instance = new Db(c.getApplicationContext());
        return instance;
    }

    private Db(Context c) {
        super(c, "financas.db", null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tx (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, amount INTEGER NOT NULL, " +
                "income INTEGER NOT NULL, type TEXT, merchant TEXT, mkey TEXT, category TEXT, " +
                "source TEXT, raw TEXT)");
        db.execSQL("CREATE INDEX tx_ts ON tx(ts)");
        db.execSQL("CREATE TABLE fixed (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount INTEGER NOT NULL, " +
                "category TEXT, due_day INTEGER)");
        db.execSQL("CREATE TABLE rules (mkey TEXT PRIMARY KEY, category TEXT NOT NULL)");
        db.execSQL("CREATE TABLE unparsed (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, source TEXT, text TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // Versões futuras: migrar aqui.
    }

    // ---------- Lançamentos ----------

    public static class Tx {
        public long id, ts, amount;
        public boolean income;
        public String type, merchant, category, source, raw;

        public String title() {
            if (merchant != null && !merchant.isEmpty()) return merchant;
            return type == null ? "Lançamento" : type;
        }
    }

    /**
     * Salva um lançamento. Ignora se já existe um igual (mesmo valor e estabelecimento) em até 3 minutos —
     * evita duplicar quando o banco manda a mesma compra por app e SMS, ou atualiza a notificação.
     * @return true se salvou.
     */
    public synchronized boolean insertTx(Tx t) {
        SQLiteDatabase db = getWritableDatabase();
        String mkey = TextUtil.merchantKey(t.merchant);
        try (Cursor c = db.rawQuery("SELECT 1 FROM tx WHERE amount=? AND income=? AND mkey=? AND ABS(ts-?) < 180000 LIMIT 1",
                new String[]{String.valueOf(t.amount), t.income ? "1" : "0", mkey, String.valueOf(t.ts)})) {
            if (c.moveToFirst()) return false;
        }
        ContentValues v = new ContentValues();
        v.put("ts", t.ts);
        v.put("amount", t.amount);
        v.put("income", t.income ? 1 : 0);
        v.put("type", t.type);
        v.put("merchant", t.merchant);
        v.put("mkey", mkey);
        v.put("category", t.category);
        v.put("source", t.source);
        v.put("raw", t.raw);
        t.id = db.insert("tx", null, v);
        return t.id > 0;
    }

    public List<Tx> listTx(long from, long to) {
        List<Tx> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, ts, amount, income, type, merchant, category, source, raw FROM tx WHERE ts>=? AND ts<? ORDER BY ts DESC",
                new String[]{String.valueOf(from), String.valueOf(to)})) {
            while (c.moveToNext()) {
                Tx t = new Tx();
                t.id = c.getLong(0); t.ts = c.getLong(1); t.amount = c.getLong(2); t.income = c.getInt(3) == 1;
                t.type = c.getString(4); t.merchant = c.getString(5); t.category = c.getString(6);
                t.source = c.getString(7); t.raw = c.getString(8);
                out.add(t);
            }
        }
        return out;
    }

    public void deleteTx(long id) {
        getWritableDatabase().delete("tx", "id=?", new String[]{String.valueOf(id)});
    }

    /**
     * Muda a categoria. Se o lançamento tem estabelecimento, aprende a regra e
     * aplica a todos os lançamentos desse mesmo estabelecimento.
     * @return quantos lançamentos foram alterados.
     */
    public int changeCategory(Tx t, String category) {
        SQLiteDatabase db = getWritableDatabase();
        String mkey = TextUtil.merchantKey(t.merchant);
        ContentValues v = new ContentValues();
        v.put("category", category);
        if (mkey.isEmpty() || t.income) {
            return db.update("tx", v, "id=?", new String[]{String.valueOf(t.id)});
        }
        ContentValues r = new ContentValues();
        r.put("mkey", mkey);
        r.put("category", category);
        db.insertWithOnConflict("rules", null, r, SQLiteDatabase.CONFLICT_REPLACE);
        return db.update("tx", v, "mkey=? AND income=0", new String[]{mkey});
    }

    public void renameTx(long id, String merchant) {
        ContentValues v = new ContentValues();
        v.put("merchant", merchant);
        v.put("mkey", TextUtil.merchantKey(merchant));
        getWritableDatabase().update("tx", v, "id=?", new String[]{String.valueOf(id)});
    }

    public Map<String, String> rules() {
        Map<String, String> m = new HashMap<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT mkey, category FROM rules", null)) {
            while (c.moveToNext()) m.put(c.getString(0), c.getString(1));
        }
        return m;
    }

    // ---------- Custos fixos ----------

    public static class Fixed {
        public long id, amount;
        public String name, category;
        public int dueDay;
    }

    public void saveFixed(Fixed f) {
        ContentValues v = new ContentValues();
        v.put("name", f.name);
        v.put("amount", f.amount);
        v.put("category", f.category);
        v.put("due_day", f.dueDay);
        if (f.id > 0) getWritableDatabase().update("fixed", v, "id=?", new String[]{String.valueOf(f.id)});
        else f.id = getWritableDatabase().insert("fixed", null, v);
    }

    public void deleteFixed(long id) {
        getWritableDatabase().delete("fixed", "id=?", new String[]{String.valueOf(id)});
    }

    public List<Fixed> listFixed() {
        List<Fixed> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, name, amount, category, due_day FROM fixed ORDER BY due_day, name", null)) {
            while (c.moveToNext()) {
                Fixed f = new Fixed();
                f.id = c.getLong(0); f.name = c.getString(1); f.amount = c.getLong(2);
                f.category = c.getString(3); f.dueDay = c.getInt(4);
                out.add(f);
            }
        }
        return out;
    }

    // ---------- Notificações de banco não reconhecidas (para ajustar o leitor) ----------

    public void addUnparsed(String source, String text) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("ts", System.currentTimeMillis());
        v.put("source", source);
        v.put("text", text);
        db.insert("unparsed", null, v);
        db.execSQL("DELETE FROM unparsed WHERE id NOT IN (SELECT id FROM unparsed ORDER BY id DESC LIMIT 50)");
    }

    public List<String[]> listUnparsed() {
        List<String[]> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT ts, source, text FROM unparsed ORDER BY id DESC", null)) {
            while (c.moveToNext()) out.add(new String[]{String.valueOf(c.getLong(0)), c.getString(1), c.getString(2)});
        }
        return out;
    }

    public void clearAll() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("tx", null, null);
        db.delete("fixed", null, null);
        db.delete("rules", null, null);
        db.delete("unparsed", null, null);
    }
}
