package com.financas.app.core;

import java.text.Normalizer;
import java.util.Locale;

/** Utilidades de texto (sem dependência do Android, para poder testar). */
public final class TextUtil {
    private TextUtil() {}

    /** Minúsculas, sem acentos e com espaços simples. */
    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** Chave usada para lembrar a categoria de um estabelecimento. */
    public static String merchantKey(String merchant) {
        String n = normalize(merchant).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        return n;
    }

    /** "MERCADO SIMPATIA" -> "Mercado Simpatia". */
    public static String titleCase(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String w : s.trim().toLowerCase(new Locale("pt", "BR")).split("\\s+")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    /** Formata centavos como "R$ 1.234,56". */
    public static String money(long cents) {
        boolean neg = cents < 0;
        long abs = Math.abs(cents);
        String inteiro = String.format(Locale.ROOT, "%,d", abs / 100).replace(',', '.');
        String s = "R$ " + inteiro + "," + String.format(Locale.ROOT, "%02d", abs % 100);
        return neg ? "-" + s : s;
    }

    /** Converte "1.234,56", "2", "2,5" ou "10.50" em centavos. Retorna -1 se inválido. */
    public static long parseMoney(String raw) {
        if (raw == null) return -1;
        String s = raw.trim().replace("R$", "").replace(" ", "");
        if (s.isEmpty()) return -1;
        try {
            if (s.contains(",")) {
                s = s.replace(".", "").replace(",", ".");
            } else if (s.matches("\\d{1,3}(\\.\\d{3})+")) {
                s = s.replace(".", ""); // 1.234 = mil duzentos e trinta e quatro
            }
            double v = Double.parseDouble(s);
            if (v < 0) return -1;
            return Math.round(v * 100);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
