package com.financas.app.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.financas.app.core.Categorizer;
import com.financas.app.core.TextUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Banco de dados local (fica só no celular). */
public class Db extends SQLiteOpenHelper {
    private static final int VERSION = 7;
    private static Db instance;

    public static synchronized Db get(Context c) {
        if (instance == null) instance = new Db(c.getApplicationContext());
        return instance;
    }

    private Db(Context c) {
        super(c, "financas.db", null, VERSION);
    }

    /** Categorias padrão: nome, emoji, cor. */
    private static final Object[][] DEFAULT_CATEGORIES = {
            {Categorizer.MERCADO, "🛒", 0xFF16A34A},
            {Categorizer.ALIMENTACAO, "🍔", 0xFFF97316},
            {Categorizer.TRANSPORTE, "🚗", 0xFF2563EB},
            {Categorizer.CASA, "🏠", 0xFF7C3AED},
            {Categorizer.SAUDE, "💊", 0xFFE11D48},
            {Categorizer.COMPRAS, "🛍️", 0xFFDB2777},
            {Categorizer.LAZER, "🎬", 0xFF0891B2},
            {Categorizer.EDUCACAO, "🎓", 0xFFCA8A04},
            {Categorizer.TRANSFERENCIAS, "💸", 0xFF0D9488},
            {Categorizer.OUTROS, "📦", 0xFF64748B},
    };

    /** Cores para categorias criadas por você. */
    private static final int[] CUSTOM_COLORS = {
            0xFF9333EA, 0xFF059669, 0xFFEA580C, 0xFF4F46E5, 0xFFBE123C,
            0xFF0284C7, 0xFF65A30D, 0xFFC026D3, 0xFFB45309, 0xFF0F766E};

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tx (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, amount INTEGER NOT NULL, " +
                "income INTEGER NOT NULL, type TEXT, merchant TEXT, mkey TEXT, category TEXT, " +
                "source TEXT, raw TEXT, confirmed INTEGER NOT NULL DEFAULT 1)");
        db.execSQL("CREATE INDEX tx_ts ON tx(ts)");
        db.execSQL("CREATE TABLE fixed (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, amount INTEGER NOT NULL, " +
                "category TEXT, due_day INTEGER)");
        db.execSQL("CREATE TABLE rules (mkey TEXT PRIMARY KEY, category TEXT NOT NULL)");
        db.execSQL("CREATE TABLE unparsed (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, source TEXT, text TEXT)");
        createCategories(db);
        createItems(db);
        ensureCategorySchema(db);
        createDiscarded(db);
        ensureInvestmentTypes(db);
    }

    /** v7: tipos de investimento (Notebooks, SSD, Carro…). Itens antigos vão para "Notebooks". */
    private static void ensureInvestmentTypes(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS inv_types (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, emoji TEXT, color INTEGER)");
        boolean hasType = false;
        try (Cursor c = db.rawQuery("PRAGMA table_info(items)", null)) {
            while (c.moveToNext()) if ("type_id".equals(c.getString(1))) hasType = true;
        }
        if (!hasType) db.execSQL("ALTER TABLE items ADD COLUMN type_id INTEGER");
        long first;
        try (Cursor c = db.rawQuery("SELECT id FROM inv_types ORDER BY id LIMIT 1", null)) {
            first = c.moveToFirst() ? c.getLong(0) : -1;
        }
        if (first < 0) {
            ContentValues v = new ContentValues();
            v.put("name", "Notebooks");
            v.put("emoji", "💻");
            v.put("color", TYPE_COLORS[0]);
            first = db.insert("inv_types", null, v);
        }
        db.execSQL("UPDATE items SET type_id=? WHERE type_id IS NULL", new Object[]{first});
    }

    private static final int[] TYPE_COLORS = {
            0xFF0284C7, 0xFF7C3AED, 0xFFEA580C, 0xFF059669, 0xFFDB2777, 0xFFCA8A04, 0xFF4F46E5, 0xFF0D9488};

    /** v5: transações descartadas (para a mesma notificação não entrar de novo). */
    private static void createDiscarded(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS discarded (amount INTEGER, income INTEGER, mkey TEXT, ts INTEGER)");
        // v6: peças e gastos extras de cada item (teclado, bateria, conserto…)
        db.execSQL("CREATE TABLE IF NOT EXISTS item_costs (id INTEGER PRIMARY KEY AUTOINCREMENT, item_id INTEGER NOT NULL, " +
                "description TEXT, amount INTEGER NOT NULL, ts INTEGER NOT NULL, tx INTEGER)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        if (oldV < 2) {
            db.execSQL("ALTER TABLE tx ADD COLUMN confirmed INTEGER NOT NULL DEFAULT 1");
            createCategories(db);
        }
        if (oldV < 3) {
            createItems(db);
            addInvestmentCategory(db);
        }
        ensureCategorySchema(db);
        createDiscarded(db);
        ensureInvestmentTypes(db);
    }

    /** v4: subcategorias (coluna parent) e chave original das categorias padrão (ckey), para poder renomear. */
    private static void ensureCategorySchema(SQLiteDatabase db) {
        boolean hasParent = false, hasKey = false;
        try (Cursor c = db.rawQuery("PRAGMA table_info(categories)", null)) {
            while (c.moveToNext()) {
                String col = c.getString(1);
                if ("parent".equals(col)) hasParent = true;
                if ("ckey".equals(col)) hasKey = true;
            }
        }
        if (!hasParent) db.execSQL("ALTER TABLE categories ADD COLUMN parent TEXT");
        if (!hasKey) db.execSQL("ALTER TABLE categories ADD COLUMN ckey TEXT");
        for (Object[] d : DEFAULT_CATEGORIES) {
            db.execSQL("UPDATE categories SET ckey=? WHERE ckey IS NULL AND name=?", new Object[]{d[0], d[0]});
        }
        db.execSQL("UPDATE categories SET ckey=? WHERE ckey IS NULL AND name=?",
                new Object[]{Categorizer.INVESTIMENTO, Categorizer.INVESTIMENTO});
    }

    private void createItems(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, cost INTEGER NOT NULL, " +
                "buy_ts INTEGER NOT NULL, buy_tx INTEGER, sale_value INTEGER, sale_ts INTEGER, sale_tx INTEGER)");
    }

    private static void addInvestmentCategory(SQLiteDatabase db) {
        ContentValues v = new ContentValues();
        v.put("name", Categorizer.INVESTIMENTO);
        v.put("emoji", "💻");
        v.put("color", 0xFF0284C7);
        v.put("sort", -10); // sempre no topo
        db.insertWithOnConflict("categories", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void createCategories(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE categories (name TEXT PRIMARY KEY COLLATE NOCASE, emoji TEXT, color INTEGER, sort INTEGER)");
        for (int i = 0; i < DEFAULT_CATEGORIES.length; i++) {
            ContentValues v = new ContentValues();
            v.put("name", (String) DEFAULT_CATEGORIES[i][0]);
            v.put("emoji", (String) DEFAULT_CATEGORIES[i][1]);
            v.put("color", (Integer) DEFAULT_CATEGORIES[i][2]);
            v.put("sort", i * 10);
            db.insert("categories", null, v);
        }
        addInvestmentCategory(db);
    }

    // ---------- Categorias ----------

    public static class Category {
        public String name, emoji;
        public int color;
        /** Categoria principal, se esta for uma subcategoria (null = principal). */
        public String parent;
        /** Nome original das categorias padrão (não muda ao renomear). */
        public String key;

        public boolean isSub() { return parent != null && !parent.isEmpty(); }
        /** "Assinaturas de IA › Claude" */
        public String fullName() { return isSub() ? parent + " › " + name : name; }
    }

    private List<Category> categoryCache;

    /** Categorias de gasto, na ordem de exibição. */
    public synchronized List<Category> categories() {
        if (categoryCache == null) {
            List<Category> out = new ArrayList<>();
            List<Category> all = new ArrayList<>();
            try (Cursor c = getReadableDatabase().rawQuery("SELECT name, emoji, color, parent, ckey FROM categories ORDER BY sort, name COLLATE NOCASE", null)) {
                while (c.moveToNext()) {
                    Category k = new Category();
                    k.name = c.getString(0); k.emoji = c.getString(1); k.color = c.getInt(2);
                    k.parent = c.getString(3); k.key = c.getString(4);
                    all.add(k);
                }
            }
            // Ordem de exibição: cada principal seguida das suas subcategorias.
            for (Category top : all) {
                if (top.isSub()) continue;
                out.add(top);
                for (Category sub : all) if (sub.isSub() && sub.parent.equalsIgnoreCase(top.name)) out.add(sub);
            }
            for (Category sub : all) if (sub.isSub() && !out.contains(sub)) { sub.parent = null; out.add(sub); }
            categoryCache = out;
        }
        return categoryCache;
    }

    /** Dados de exibição de uma categoria (inclusive "Entradas" e nomes desconhecidos). */
    public Category category(String name) {
        if (name != null) {
            for (Category k : categories()) if (k.name.equalsIgnoreCase(name)) return k;
        }
        Category k = new Category();
        k.name = name == null || name.isEmpty() ? Categorizer.OUTROS : name;
        if (Categorizer.VENDA.equals(name)) {
            k.emoji = "💰";
            k.color = 0xFF0284C7;
            return k;
        }
        boolean income = Categorizer.ENTRADAS.equals(name);
        k.emoji = income ? "💰" : "🏷️";
        k.color = income ? 0xFF16A34A : 0xFF64748B;
        return k;
    }

    /** Cria uma categoria (ou devolve a existente com o mesmo nome). */
    public synchronized Category addCategory(String name) {
        return addCategory(name, null);
    }

    /** Cria uma categoria; com parent, cria uma subcategoria dentro dela (herda a cor). */
    public synchronized Category addCategory(String name, String parent) {
        String n = name.trim();
        for (Category k : categories()) if (k.name.equalsIgnoreCase(n)) return k;
        int count = categories().size();
        Category p = parent == null ? null : find(parent);
        ContentValues v = new ContentValues();
        v.put("name", n);
        v.put("emoji", p != null ? p.emoji : "🏷️");
        v.put("color", p != null ? p.color : CUSTOM_COLORS[count % CUSTOM_COLORS.length]);
        v.put("sort", p != null ? 0 : Categorizer.OUTROS_SORT - 1); // principais novas ficam antes de "Outros"
        if (p != null) v.put("parent", p.name);
        getWritableDatabase().insert("categories", null, v);
        categoryCache = null;
        return category(n);
    }

    private Category find(String name) {
        if (name == null) return null;
        for (Category k : categories()) if (k.name.equalsIgnoreCase(name)) return k;
        return null;
    }

    public List<Category> topCategories() {
        List<Category> out = new ArrayList<>();
        for (Category k : categories()) if (!k.isSub()) out.add(k);
        return out;
    }

    public List<Category> subcategories(String parent) {
        List<Category> out = new ArrayList<>();
        for (Category k : categories()) if (k.isSub() && k.parent.equalsIgnoreCase(parent)) out.add(k);
        return out;
    }

    /** Categoria principal de um nome (o próprio nome se já for principal). */
    public String topOf(String name) {
        Category k = find(name);
        return k != null && k.isSub() ? k.parent : (k != null ? k.name : name);
    }

    /** Nome atual de uma categoria padrão (pode ter sido renomeada). */
    public String nameForKey(String key) {
        for (Category k : categories()) if (key.equals(k.key)) return k.name;
        return find(key) != null ? find(key).name : null;
    }

    /** Pode renomear? "Outros" e "Investimento" têm funções especiais no app. */
    public static boolean canRename(Category c) {
        return !Categorizer.OUTROS.equalsIgnoreCase(c.name) && !Categorizer.INVESTIMENTO.equalsIgnoreCase(c.name);
    }

    /**
     * Renomeia a categoria e atualiza lançamentos, custos fixos, regras aprendidas e subcategorias.
     * @return mensagem de erro, ou null se deu certo.
     */
    public synchronized String renameCategory(String oldName, String newName) {
        String n = newName.trim();
        Category c = find(oldName);
        if (c == null) return "Categoria não encontrada.";
        if (!canRename(c)) return "\"" + c.name + "\" não pode ser renomeada.";
        if (n.isEmpty()) return "Digite um nome.";
        if (n.equalsIgnoreCase(Categorizer.ENTRADAS) || n.equalsIgnoreCase(Categorizer.VENDA)) return "Nome reservado.";
        Category other = find(n);
        if (other != null && other != c) return "Já existe uma categoria \"" + other.name + "\".";
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            String[] args = {n, c.name};
            db.execSQL("UPDATE categories SET name=? WHERE name=?", args);
            db.execSQL("UPDATE categories SET parent=? WHERE parent=?", args);
            db.execSQL("UPDATE tx SET category=? WHERE category=?", args);
            db.execSQL("UPDATE fixed SET category=? WHERE category=?", args);
            db.execSQL("UPDATE rules SET category=? WHERE category=?", args);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        categoryCache = null;
        return null;
    }

    public synchronized void setCategoryEmoji(String name, String emoji) {
        ContentValues v = new ContentValues();
        v.put("emoji", emoji);
        getWritableDatabase().update("categories", v, "name=?", new String[]{name});
        categoryCache = null;
    }

    /** Exclui a categoria; o que estava nela vai para "Outros". */
    public synchronized void deleteCategory(String name) {
        if (Categorizer.OUTROS.equalsIgnoreCase(name) || Categorizer.INVESTIMENTO.equalsIgnoreCase(name)) return;
        Category c = find(name);
        if (c == null) return;
        SQLiteDatabase db = getWritableDatabase();
        // Subcategoria: o que estava nela volta para a principal. Principal: tudo (inclusive subcategorias) vai para Outros.
        String target = c.isSub() ? c.parent : Categorizer.OUTROS;
        List<String> names = new ArrayList<>();
        names.add(c.name);
        if (!c.isSub()) for (Category s : subcategories(c.name)) names.add(s.name);
        ContentValues v = new ContentValues();
        v.put("category", target);
        for (String n : names) {
            db.update("tx", v, "category=?", new String[]{n});
            db.update("fixed", v, "category=?", new String[]{n});
            db.delete("rules", "category=?", new String[]{n});
            db.delete("categories", "name=?", new String[]{n});
        }
        categoryCache = null;
    }

    // ---------- Lançamentos ----------

    public static class Tx {
        public long id, ts, amount;
        public boolean income, confirmed = true;
        public String type, merchant, category, source, raw;

        public String title() {
            if (merchant != null && !merchant.isEmpty()) return merchant;
            return type == null ? "Lançamento" : type;
        }
    }

    private static final String TX_COLS = "id, ts, amount, income, type, merchant, category, source, raw, confirmed";

    private static Tx readTx(Cursor c) {
        Tx t = new Tx();
        t.id = c.getLong(0); t.ts = c.getLong(1); t.amount = c.getLong(2); t.income = c.getInt(3) == 1;
        t.type = c.getString(4); t.merchant = c.getString(5); t.category = c.getString(6);
        t.source = c.getString(7); t.raw = c.getString(8); t.confirmed = c.getInt(9) == 1;
        if (t.merchant == null) t.merchant = "";
        return t;
    }

    /**
     * Salva um lançamento. Ignora se já existe um igual (mesmo valor e estabelecimento) em até 3 minutos —
     * evita duplicar quando o banco manda a mesma compra por app e SMS, ou atualiza a notificação.
     * @return true se salvou (t.id fica preenchido).
     */
    public synchronized boolean insertTx(Tx t) {
        SQLiteDatabase db = getWritableDatabase();
        String mkey = TextUtil.merchantKey(t.merchant);
        try (Cursor c = db.rawQuery("SELECT 1 FROM tx WHERE amount=? AND income=? AND mkey=? AND ABS(ts-?) < 180000 LIMIT 1",
                new String[]{String.valueOf(t.amount), t.income ? "1" : "0", mkey, String.valueOf(t.ts)})) {
            if (c.moveToFirst()) return false;
        }
        try (Cursor c = db.rawQuery("SELECT 1 FROM discarded WHERE amount=? AND income=? AND mkey=? AND ABS(ts-?) < 600000 LIMIT 1",
                new String[]{String.valueOf(t.amount), t.income ? "1" : "0", mkey, String.valueOf(t.ts)})) {
            if (c.moveToFirst()) return false; // você descartou essa mesma transação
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
        v.put("confirmed", t.confirmed ? 1 : 0);
        t.id = db.insert("tx", null, v);
        return t.id > 0;
    }

    public List<Tx> listTx(long from, long to) {
        List<Tx> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + TX_COLS + " FROM tx WHERE ts>=? AND ts<? ORDER BY ts DESC",
                new String[]{String.valueOf(from), String.valueOf(to)})) {
            while (c.moveToNext()) out.add(readTx(c));
        }
        return out;
    }

    public Tx getTx(long id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT " + TX_COLS + " FROM tx WHERE id=?",
                new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? readTx(c) : null;
        }
    }

    /** Lançamentos esperando você escolher a categoria (mais antigos primeiro). */
    public List<Tx> pendingTx() {
        List<Tx> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT " + TX_COLS + " FROM tx WHERE confirmed=0 ORDER BY ts", null)) {
            while (c.moveToNext()) out.add(readTx(c));
        }
        return out;
    }

    /** Descarta: apaga e lembra, para a mesma notificação (reenviada pelo banco ou por SMS) não voltar. */
    public void discardTx(long id) {
        Tx t = getTx(id);
        if (t == null) return;
        ContentValues v = new ContentValues();
        v.put("amount", t.amount);
        v.put("income", t.income ? 1 : 0);
        v.put("mkey", TextUtil.merchantKey(t.merchant));
        v.put("ts", t.ts);
        SQLiteDatabase db = getWritableDatabase();
        db.insert("discarded", null, v);
        db.execSQL("DELETE FROM discarded WHERE ts < ?", new Object[]{System.currentTimeMillis() - 7L * 86_400_000L});
        deleteTx(id);
    }

    public void deleteTx(long id) {
        SQLiteDatabase db = getWritableDatabase();
        // Uma compra pode ter virado várias unidades (ex.: 3 SSDs): trata todas.
        for (Item i : queryItems("buy_tx=? OR sale_tx=?", new String[]{String.valueOf(id), String.valueOf(id)}, "id")) {
            if (i.saleTx == id) undoSale(i);
            else if (!i.sold()) db.delete("items", "id=?", new String[]{String.valueOf(i.id)});
            else {
                ContentValues v = new ContentValues();
                v.putNull("buy_tx");
                db.update("items", v, "id=?", new String[]{String.valueOf(i.id)});
            }
        }
        db.delete("item_costs", "tx=?", new String[]{String.valueOf(id)});
        db.delete("tx", "id=?", new String[]{String.valueOf(id)});
    }

    /**
     * Define a categoria (e confirma). Se o lançamento tem estabelecimento, aprende a regra e
     * aplica a todos os lançamentos desse mesmo estabelecimento.
     * @return quantos lançamentos foram alterados.
     */
    public int changeCategory(Tx t, String category) {
        SQLiteDatabase db = getWritableDatabase();
        String mkey = TextUtil.merchantKey(t.merchant);
        ContentValues v = new ContentValues();
        v.put("category", category);
        v.put("confirmed", 1);
        boolean wasInvestment = Categorizer.INVESTIMENTO.equals(t.category);
        if (wasInvestment && !Categorizer.INVESTIMENTO.equals(category)) {
            db.delete("items", "buy_tx=? AND sale_value IS NULL", new String[]{String.valueOf(t.id)});
            db.delete("item_costs", "tx=?", new String[]{String.valueOf(t.id)});
        }
        // Investimento e vendas são decididos caso a caso: não viram regra para o estabelecimento.
        if (mkey.isEmpty() || t.income || Categorizer.INVESTIMENTO.equals(category)) {
            int n = db.update("tx", v, "id=?", new String[]{String.valueOf(t.id)});
            t.category = category;
            t.confirmed = true;
            return n;
        }
        ContentValues r = new ContentValues();
        r.put("mkey", mkey);
        r.put("category", category);
        db.insertWithOnConflict("rules", null, r, SQLiteDatabase.CONFLICT_REPLACE);
        return db.update("tx", v, "mkey=? AND income=0", new String[]{mkey});
    }

    /**
     * Corrige o valor de um lançamento (quando o lido da notificação não é o real).
     * Acompanha o que estiver ligado: unidades compradas (redivide o valor), venda ou peça.
     */
    public void setTxAmount(long id, long amount) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("amount", amount);
        db.update("tx", v, "id=?", new String[]{String.valueOf(id)});
        String[] arg = {String.valueOf(id)};
        List<Item> bought = queryItems("buy_tx=?", arg, "id");
        if (!bought.isEmpty()) {
            int n = bought.size();
            long base = amount / n, rest = amount % n;
            for (int k = 0; k < n; k++) {
                ContentValues c = new ContentValues();
                c.put("cost", base + (k < rest ? 1 : 0));
                db.update("items", c, "id=?", new String[]{String.valueOf(bought.get(k).id)});
            }
        }
        ContentValues s = new ContentValues();
        s.put("sale_value", amount);
        db.update("items", s, "sale_tx=?", arg);
        ContentValues e = new ContentValues();
        e.put("amount", amount);
        db.update("item_costs", e, "tx=?", arg);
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

    // ---------- Investimentos (itens comprados para revender) ----------

    public static class Item {
        /** cost = preço de compra; extras = soma das peças e gastos adicionados depois. */
        public long id, cost, extras, buyTs, buyTx, saleValue = -1, saleTs, saleTx, typeId;
        public String name;

        public boolean sold() { return saleValue >= 0; }
        public long totalCost() { return cost + extras; }
        public long profit() { return sold() ? saleValue - totalCost() : 0; }
    }

    public static class Extra {
        public long id, itemId, amount, ts, tx;
        public String description;
    }

    private static final String ITEM_COLS = "id, name, cost, buy_ts, buy_tx, sale_value, sale_ts, sale_tx, "
            + "(SELECT IFNULL(SUM(amount), 0) FROM item_costs WHERE item_id = items.id), type_id";

    private static Item readItem(Cursor c) {
        Item i = new Item();
        i.id = c.getLong(0); i.name = c.getString(1); i.cost = c.getLong(2); i.buyTs = c.getLong(3);
        i.buyTx = c.isNull(4) ? 0 : c.getLong(4);
        i.saleValue = c.isNull(5) ? -1 : c.getLong(5);
        i.saleTs = c.isNull(6) ? 0 : c.getLong(6);
        i.saleTx = c.isNull(7) ? 0 : c.getLong(7);
        i.extras = c.getLong(8);
        i.typeId = c.isNull(9) ? 0 : c.getLong(9);
        return i;
    }

    private List<Item> queryItems(String where, String[] args, String order) {
        List<Item> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT " + ITEM_COLS + " FROM items WHERE " + where + " ORDER BY " + order, args)) {
            while (c.moveToNext()) out.add(readItem(c));
        }
        return out;
    }

    // ---------- Tipos de investimento ----------

    public static class InvType {
        public long id;
        public String name, emoji;
        public int color;
    }

    public List<InvType> invTypes() {
        List<InvType> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id, name, emoji, color FROM inv_types ORDER BY id", null)) {
            while (c.moveToNext()) {
                InvType t = new InvType();
                t.id = c.getLong(0); t.name = c.getString(1); t.emoji = c.getString(2); t.color = c.getInt(3);
                out.add(t);
            }
        }
        return out;
    }

    public InvType invType(long id) {
        List<InvType> all = invTypes();
        for (InvType t : all) if (t.id == id) return t;
        return all.isEmpty() ? null : all.get(0);
    }

    public long addInvType(String name, String emoji) {
        for (InvType t : invTypes()) if (t.name.equalsIgnoreCase(name.trim())) return t.id;
        ContentValues v = new ContentValues();
        v.put("name", name.trim());
        v.put("emoji", emoji);
        v.put("color", TYPE_COLORS[invTypes().size() % TYPE_COLORS.length]);
        return getWritableDatabase().insert("inv_types", null, v);
    }

    public void updateInvType(InvType t) {
        ContentValues v = new ContentValues();
        v.put("name", t.name);
        v.put("emoji", t.emoji);
        getWritableDatabase().update("inv_types", v, "id=?", new String[]{String.valueOf(t.id)});
    }

    /** Exclui o tipo; os itens dele vão para moveTo. Não exclui o último tipo. */
    public boolean deleteInvType(long id, long moveTo) {
        if (invTypes().size() <= 1 || id == moveTo) return false;
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE items SET type_id=? WHERE type_id=?", new Object[]{moveTo, id});
        db.delete("inv_types", "id=?", new String[]{String.valueOf(id)});
        return true;
    }

    public long addItem(String name, long cost, long buyTs, long buyTx) {
        List<InvType> types = invTypes();
        return addItem(name, cost, buyTs, buyTx, types.isEmpty() ? 0 : types.get(0).id);
    }

    /**
     * Cadastra várias unidades iguais de uma vez, dividindo o valor total entre elas
     * (os centavos que sobram vão para as primeiras). Retorna quantas criou.
     */
    public int addItems(String name, long totalCost, int qty, long buyTs, long buyTx, long typeId) {
        if (qty < 1) qty = 1;
        long base = totalCost / qty, rest = totalCost % qty;
        for (int k = 0; k < qty; k++) addItem(name, base + (k < rest ? 1 : 0), buyTs, buyTx, typeId);
        return qty;
    }

    /** Quantas unidades vieram de uma mesma compra. */
    public int unitsForTx(long txId) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM items WHERE buy_tx=?", new String[]{String.valueOf(txId)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public long addItem(String name, long cost, long buyTs, long buyTx, long typeId) {
        ContentValues v = new ContentValues();
        if (typeId > 0) v.put("type_id", typeId);
        v.put("name", name);
        v.put("cost", cost);
        v.put("buy_ts", buyTs);
        if (buyTx > 0) v.put("buy_tx", buyTx);
        return getWritableDatabase().insert("items", null, v);
    }

    public void updateItem(Item i) {
        ContentValues v = new ContentValues();
        v.put("name", i.name);
        v.put("cost", i.cost);
        if (i.typeId > 0) v.put("type_id", i.typeId);
        if (i.buyTs > 0) v.put("buy_ts", i.buyTs);
        if (i.sold() && i.saleTs > 0) v.put("sale_ts", i.saleTs);
        getWritableDatabase().update("items", v, "id=?", new String[]{String.valueOf(i.id)});
    }

    public void deleteItem(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("item_costs", "item_id=?", new String[]{String.valueOf(id)});
        db.delete("items", "id=?", new String[]{String.valueOf(id)});
    }

    public Item getItem(long id) {
        List<Item> l = queryItems("id=?", new String[]{String.valueOf(id)}, "id");
        return l.isEmpty() ? null : l.get(0);
    }

    /** Adiciona uma peça ou gasto (ex.: teclado) ao custo de um item. */
    public long addExtra(long itemId, String description, long amount, long ts, long txId) {
        ContentValues v = new ContentValues();
        v.put("item_id", itemId);
        v.put("description", description);
        v.put("amount", amount);
        v.put("ts", ts);
        if (txId > 0) v.put("tx", txId);
        return getWritableDatabase().insert("item_costs", null, v);
    }

    public List<Extra> extras(long itemId) {
        List<Extra> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, item_id, description, amount, ts, tx FROM item_costs WHERE item_id=? ORDER BY ts",
                new String[]{String.valueOf(itemId)})) {
            while (c.moveToNext()) out.add(readExtra(c));
        }
        return out;
    }

    private static Extra readExtra(Cursor c) {
        Extra e = new Extra();
        e.id = c.getLong(0); e.itemId = c.getLong(1); e.description = c.getString(2);
        e.amount = c.getLong(3); e.ts = c.getLong(4); e.tx = c.isNull(5) ? 0 : c.getLong(5);
        return e;
    }

    /** Peça ligada a um lançamento (compra que veio da notificação). */
    public Extra extraForTx(long txId) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, item_id, description, amount, ts, tx FROM item_costs WHERE tx=?", new String[]{String.valueOf(txId)})) {
            return c.moveToFirst() ? readExtra(c) : null;
        }
    }

    /** Soma das peças e gastos lançados no período (entram como investimento do mês). */
    public long extrasBetween(long from, long to) {
        return extrasBetween(from, to, 0);
    }

    /** typeId = 0: todos os tipos. */
    public long extrasBetween(long from, long to, long typeId) {
        String sql = "SELECT IFNULL(SUM(e.amount), 0) FROM item_costs e JOIN items i ON i.id = e.item_id WHERE e.ts>=? AND e.ts<?"
                + (typeId > 0 ? " AND i.type_id=" + typeId : "");
        try (Cursor c = getReadableDatabase().rawQuery(sql, new String[]{String.valueOf(from), String.valueOf(to)})) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    public void deleteExtra(long id) {
        getWritableDatabase().delete("item_costs", "id=?", new String[]{String.valueOf(id)});
    }

    /** Registra a venda. Se veio de uma entrada (Pix/transferência), marca a entrada como "Venda". */
    public void sellItem(long id, long value, long ts, long saleTx) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("sale_value", value);
        v.put("sale_ts", ts);
        if (saleTx > 0) v.put("sale_tx", saleTx);
        db.update("items", v, "id=?", new String[]{String.valueOf(id)});
        if (saleTx > 0) {
            ContentValues t = new ContentValues();
            t.put("category", Categorizer.VENDA);
            t.put("confirmed", 1);
            db.update("tx", t, "id=?", new String[]{String.valueOf(saleTx)});
        }
    }

    public void undoSale(Item i) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.putNull("sale_value");
        v.putNull("sale_ts");
        v.putNull("sale_tx");
        db.update("items", v, "id=?", new String[]{String.valueOf(i.id)});
        if (i.saleTx > 0) {
            ContentValues t = new ContentValues();
            t.put("category", Categorizer.ENTRADAS);
            db.update("tx", t, "id=?", new String[]{String.valueOf(i.saleTx)});
        }
    }

    public List<Item> itemsInStock() {
        return queryItems("sale_value IS NULL", null, "buy_ts");
    }

    public List<Item> itemsSold(long from, long to) {
        return queryItems("sale_value IS NOT NULL AND sale_ts>=? AND sale_ts<?",
                new String[]{String.valueOf(from), String.valueOf(to)}, "sale_ts DESC");
    }

    public List<Item> itemsBought(long from, long to) {
        return queryItems("buy_ts>=? AND buy_ts<?", new String[]{String.valueOf(from), String.valueOf(to)}, "buy_ts DESC");
    }

    public Item itemForTx(long txId) {
        List<Item> l = queryItems("buy_tx=? OR sale_tx=?", new String[]{String.valueOf(txId), String.valueOf(txId)}, "id");
        return l.isEmpty() ? null : l.get(0);
    }

    public boolean hasStock() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM items WHERE sale_value IS NULL LIMIT 1", null)) {
            return c.moveToFirst();
        }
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

    public synchronized void clearAll() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("tx", null, null);
        db.delete("fixed", null, null);
        db.delete("rules", null, null);
        db.delete("unparsed", null, null);
        db.delete("items", null, null);
        db.delete("item_costs", null, null);
        db.delete("inv_types", null, null);
        ensureInvestmentTypes(db);
        db.execSQL("DROP TABLE IF EXISTS categories");
        createCategories(db);
        ensureCategorySchema(db);
        categoryCache = null;
    }
}
