package com.financas.app.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lê o texto de uma notificação de banco e tenta descobrir:
 * valor, se é gasto ou entrada, o tipo (crédito, débito, Pix...) e o estabelecimento.
 * Retorna null quando a notificação não é uma transação (propaganda, fatura, etc.).
 */
public final class NotificationParser {
    private NotificationParser() {}

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    // "R$ 1.234,56", "R$2", "R$ 10,5"
    private static final Pattern AMOUNT_RS = Pattern.compile(
            "r\\$\\s*(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:,\\d{1,2})?)", FLAGS);
    // "2 reais", "2,50 reais"
    private static final Pattern AMOUNT_REAIS = Pattern.compile(
            "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)\\s*reais", FLAGS);

    // Onde o nome do estabelecimento/pessoa termina.
    private static final String END =
            "(?=\\s+(?:(?:foi|foram|com sucesso|no valor|valor|em \\d|no dia|dia \\d|às|as \\d"
            + "|para o|para seu|para sua|no seu|no cart|com o cart|cart[aã]o|final \\d|via|realizad|aprovad"
            + "|efetuad|confirmad|autorizad|concluid|em seu|na sua|na conta|em sua)\\w*\\b|(?:de )?r\\$)"
            + "|\\s*[.!,;:(\\n|]|\\s+-\\s|$)";

    private static final Pattern PLACE = Pattern.compile("(?:^|\\s)(?:em|no|na|ao|à)\\s+(.+?)" + END, FLAGS);
    private static final Pattern TO = Pattern.compile("(?:^|\\s)(?:para|pra)\\s+(.+?)" + END, FLAGS);
    private static final Pattern AFTER_AMOUNT = Pattern.compile("r\\$\\s*[\\d.,]*\\d\\s+(.+?)" + END, FLAGS);
    private static final Pattern FROM = Pattern.compile("(?:^|\\s)(?:de|do|da|por)\\s+(.+?)" + END, FLAGS);

    private static final Set<String> STOP_FIRST_WORDS = new HashSet<>(Arrays.asList(
            "valor", "credito", "debito", "cartao", "seu", "sua", "seus", "dia", "final", "app",
            "aplicativo", "conta", "compra", "momento", "nome", "sucesso", "hoje", "ontem", "chave",
            "pix", "transferencia", "total", "limite", "fatura", "um", "uma", "voce", "forma",
            "maneira", "modo", "breve", "instantes", "andamento", "processamento", "sua", "seu",
            "c6", "nubank", "inter", "banco", "reais", "real"));

    public static ParsedTransaction parse(String title, String text) {
        String full = ((title == null ? "" : title) + ". " + (text == null ? "" : text))
                .replaceAll("\\s+", " ").trim();
        String n = TextUtil.normalize(full);

        // Coisas que não são transações concluídas.
        if (containsAny(n, "recusad", "negad", "nao aprovad", "nao foi aprovad", "cancelad",
                "nao autorizad", "bloquead", "agendad", "fatura fech", "fatura disponivel",
                "fatura vence", "vencimento", "oferta", "emprestimo", "pre-aprovad", "pre aprovad",
                "codigo de seguranca", "codigo de verificacao", "token")) {
            return null;
        }

        long amount = findAmount(full);
        if (amount <= 0) return null;

        boolean pix = n.contains("pix");
        boolean transfer = n.contains("transferencia") || n.matches(".*\\bted\\b.*") || n.matches(".*\\bdoc\\b.*");
        boolean receivedWord = containsAny(n, "recebeu", "recebido", "recebida", "voce recebeu", "caiu na sua conta",
                "creditado", "creditada");

        String type;
        boolean income;
        Pattern merchantPattern;

        if (n.contains("estorno") || n.contains("estornad")) {
            type = "Estorno"; income = true; merchantPattern = PLACE;
        } else if ((pix || transfer) && receivedWord) {
            type = pix ? "Pix recebido" : "Transferência recebida"; income = true; merchantPattern = FROM;
        } else if (n.contains("deposito") && receivedWord) {
            type = "Depósito"; income = true; merchantPattern = FROM;
        } else if (pix && containsAny(n, "enviad", "enviou", "realizad", "fez", "pagou", "pagamento", "efetuad", "transferiu", "saiu")) {
            type = "Pix enviado"; income = false; merchantPattern = TO;
        } else if (transfer && containsAny(n, "enviad", "enviou", "realizad", "fez", "efetuad", "transferiu")) {
            type = "Transferência enviada"; income = false; merchantPattern = TO;
        } else if (n.contains("compra") || n.contains("gastou") || n.contains("transacao aprovada")) {
            if (n.contains("debito")) type = "Débito";
            else if (n.contains("credito")) type = "Crédito";
            else type = "Cartão";
            if (!containsAny(n, "aprovad", "realizad", "efetuad", "confirmad", "gastou", "autorizad", "compra de", "compra no", "compra em", "nova compra")) {
                return null;
            }
            income = false; merchantPattern = PLACE;
        } else if (containsAny(n, "pagamento", "pagou", "boleto") && containsAny(n, "realizad", "efetuad", "confirmad", "pagou", "aprovad", "concluid")) {
            type = "Pagamento"; income = false; merchantPattern = TO;
        } else if (receivedWord) {
            type = "Entrada"; income = true; merchantPattern = FROM;
        } else {
            return null;
        }

        String merchant = findMerchant(full, merchantPattern);
        if (merchant.isEmpty() && merchantPattern == TO) merchant = findMerchant(full, PLACE);
        if (merchant.isEmpty() && merchantPattern == PLACE) merchant = findMerchant(full, TO);
        if (merchant.isEmpty()) merchant = findMerchant(full, AFTER_AMOUNT);
        return new ParsedTransaction(income, amount, type, merchant);
    }

    static long findAmount(String full) {
        Matcher m = AMOUNT_RS.matcher(full);
        if (m.find()) return TextUtil.parseMoney(m.group(1));
        m = AMOUNT_REAIS.matcher(full);
        if (m.find()) return TextUtil.parseMoney(m.group(1));
        return -1;
    }

    static String findMerchant(String full, Pattern p) {
        Matcher m = p.matcher(full);
        int pos = 0;
        while (pos < full.length() && m.find(pos)) {
            String cand = clean(m.group(1));
            if (isGood(cand)) return TextUtil.titleCase(cand);
            pos = m.start(1); // tenta de novo a partir daqui (pode haver outro "em ..." dentro)
        }
        return "";
    }

    private static String clean(String c) {
        String s = c.replace('*', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceFirst("(?i)^(o |a |os |as )?(estabelecimento|favorecido|destinatário|destinatario)\\s*:?\\s+", "");
        s = s.replaceAll("[\\s\\-–]+$", "");
        if (s.length() > 40) s = s.substring(0, 40).trim();
        return s;
    }

    private static boolean isGood(String cand) {
        if (cand.length() < 2) return false;
        if (!Character.isLetter(cand.charAt(0))) return false;
        String n = TextUtil.normalize(cand);
        if (n.startsWith("r$")) return false;
        String first = n.split(" ")[0].replaceAll("[^a-z0-9$]", "");
        return !STOP_FIRST_WORDS.contains(first);
    }

    private static boolean containsAny(String s, String... keys) {
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }
}
