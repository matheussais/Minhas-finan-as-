package com.financas.app.core;

import java.util.Map;

/**
 * Decide a categoria de um lançamento.
 * 1º: regras aprendidas (quando você corrige a categoria de um estabelecimento).
 * 2º: palavras-chave padrão.
 */
public final class Categorizer {
    private Categorizer() {}

    public static final String MERCADO = "Mercado";
    public static final String ALIMENTACAO = "Alimentação";
    public static final String TRANSPORTE = "Transporte";
    public static final String SAUDE = "Saúde";
    public static final String CASA = "Casa e contas";
    public static final String LAZER = "Lazer e assinaturas";
    public static final String COMPRAS = "Compras";
    public static final String EDUCACAO = "Educação";
    public static final String TRANSFERENCIAS = "Pix e transferências";
    public static final String ENTRADAS = "Entradas";
    public static final String OUTROS = "Outros";
    /** Compra para revenda (ex.: notebooks). Não entra nos gastos variáveis. */
    public static final String INVESTIMENTO = "Investimento";
    /** Entrada que é a venda de um item de investimento. */
    public static final String VENDA = "Venda";
    /** Posição de "Outros" na lista (as categorias criadas por você ficam logo antes). */
    public static final int OUTROS_SORT = 90;

    /** Categorias de gasto, na ordem em que aparecem no app. */
    public static final String[] EXPENSE_CATEGORIES = {
            MERCADO, ALIMENTACAO, TRANSPORTE, CASA, SAUDE, COMPRAS, LAZER, EDUCACAO, TRANSFERENCIAS, OUTROS
    };

    /** Ordem importa: as mais específicas primeiro ("mercado livre" antes de "mercado"). */
    private static final String[][] RULES = {
            {COMPRAS, "mercado livre", "mercadolivre", "mercadolibre", "mercado pago", "mercadopago", "shopee",
                    "amazon", "magalu", "magazine luiza", "americanas", "shein", "aliexpress", "casas bahia",
                    "kabum", "renner", "riachuelo", "c&a", "centauro", "netshoes", "temu", "pernambucanas"},
            {LAZER, "netflix", "spotify", "disney", "prime video", "hbo", "max.com", "globoplay", "youtube",
                    "deezer", "steam", "playstation", "xbox", "nintendo", "cinema", "cinemark", "ingresso",
                    "sympla", "apple.com", "google one", "claude", "openai", "chatgpt", "paramount", "crunchyroll"},
            {ALIMENTACAO, "ifood", "rappi", "restaurante", "lanchonete", "lanches", "padaria", "panificadora",
                    "pizzaria", "pizza", "burger", "mcdonald", "mc donald", "bk ", "burger king", "subway",
                    "habib", "outback", "acai", "açai", "sorveteria", "cafe", "cafeteria", "starbucks",
                    "churrascaria", "espetinho", "pastelaria", "doceria", "confeitaria", "bar ", "boteco",
                    "choperia", "food", "sushi", "temaki", "giraffas", "bobs", "kfc", "coco bambu"},
            {MERCADO, "mercado", "supermercado", "mercearia", "atacadao", "atacado", "atacarejo", "assai",
                    "carrefour", "extra ", "pao de acucar", "hortifruti", "sacolao", "hortifrutti",
                    "acougue", "açougue", "emporio", "minimercado", "mini mercado", "big bompreco", "makro",
                    "sam's club", "sams club", "tenda", "guanabara", "zaffari", "savegnago", "comper"},
            {TRANSPORTE, "uber", "99app", "99 app", "99pop", "99 tecnologia", "cabify", "indriver", "posto",
                    "shell", "ipiranga", "petrobras", " br mania", "combustivel", "auto posto", "estacionamento",
                    "estapar", "pedagio", "sem parar", "conectcar", "veloe", "metro", "bilhete unico", "onibus",
                    "passagem", "buser", "latam", "gol linhas", "azul linhas", "oficina", "autopecas", "auto pecas",
                    "detran", "ipva"},
            {SAUDE, "farmacia", "drogaria", "droga", "drogasil", "droga raia", "drogaraia", "pague menos", "panvel", "pacheco",
                    "hospital", "clinica", "laboratorio", "odonto", "dentista", "medico", "unimed", "hapvida",
                    "amil", "academia", "smart fit", "smartfit", "bluefit", "otica"},
            {CASA, "energia", "enel", "cemig", "copel", "light ", "cpfl", "coelba", "celpe", "equatorial",
                    "neoenergia", "sabesp", "saneamento", "copasa", "embasa", "cedae", "compesa", "agua ",
                    "comgas", "gas ", "ultragaz", "liquigas", "internet", "vivo", "claro", "tim ", "oi ",
                    "net servicos", "aluguel", "condominio", "leroy", "telhanorte", "c&c", "tok&stok", "iptu",
                    "material de construcao", "madeireira", "ferragens"},
            {EDUCACAO, "escola", "colegio", "faculdade", "universidade", "curso", "udemy", "alura", "hotmart",
                    "livraria", "papelaria", "kiwify", "eduzz", "duolingo"},
    };

    /**
     * @param learned regras aprendidas: chave do estabelecimento (TextUtil.merchantKey) -> categoria
     */
    public static String categorize(ParsedTransaction t, Map<String, String> learned) {
        if (t.income) return ENTRADAS;
        String key = TextUtil.merchantKey(t.merchant);
        if (!key.isEmpty() && learned != null) {
            String c = learned.get(key);
            if (c != null) return c;
        }
        String byKeyword = byKeyword(t.merchant);
        if (byKeyword != null) return byKeyword;
        if (t.type.startsWith("Pix") || t.type.startsWith("Transferência")) return TRANSFERENCIAS;
        return OUTROS;
    }

    /** Categoria pelas palavras-chave padrão, ou null. */
    public static String byKeyword(String merchant) {
        String n = " " + TextUtil.normalize(merchant) + " ";
        if (n.trim().isEmpty()) return null;
        for (String[] rule : RULES) {
            for (int i = 1; i < rule.length; i++) {
                String k = TextUtil.normalize(rule[i]);
                boolean needsSpace = rule[i].endsWith(" ") || rule[i].startsWith(" ");
                if (needsSpace ? n.contains(" " + k.trim() + " ") : n.contains(k)) return rule[0];
            }
        }
        return null;
    }
}
